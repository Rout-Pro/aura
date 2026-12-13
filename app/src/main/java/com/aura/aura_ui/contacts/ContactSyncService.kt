package com.aura.aura_ui.contacts

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.util.Log
import androidx.core.content.ContextCompat
import com.aura.aura_ui.data.database.dao.AuraContactDao
import com.aura.aura_ui.data.database.dao.SttCorrectionDao
import com.aura.aura_ui.data.database.entities.AuraContactEntity
import com.aura.aura_ui.data.database.entities.SttCorrectionEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages contact sync from the device ContactsContract into the local Room DB.
 *
 * Responsibilities:
 *  1. Permission check — on denial emits [HITLSignal.PermissionRequired] to [HITLBroker]
 *  2. Bulk sync — reads all device contacts, computes phonetic keys, upserts to DB
 *  3. Change observer — re-syncs when ContactsContract notifies of changes
 *  4. Learning loop — [recordCorrection] tracks user disambiguation choices;
 *     when a (sttHeard, contactId) pair reaches [SttCorrectionEntity.ALIAS_THRESHOLD]
 *     confirmations, the STT spelling is promoted to that contact's aliases list
 *
 * Contact data NEVER leaves the device.
 */
@Singleton
class ContactSyncService @Inject constructor(
    private val contactDao: AuraContactDao,
    private val correctionDao: SttCorrectionDao,
    private val resolver: ContactResolver
) {
    companion object {
        private const val TAG = "ContactSyncService"
        private const val MAX_CONTACTS = 10_000
        private const val MAX_PER_CONTACT = 10
        private const val MAX_ALIASES = 20
        private const val MAX_ALIAS_CHARS = 80
        private const val RESYNC_DEBOUNCE_MS = 2_000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var observer: ContentObserver? = null

    /** Serializes syncs: observer bursts + manual sync must not interleave writes. */
    private val syncMutex = Mutex()
    @Volatile private var pendingResync: Job? = null

    // ─────────────────────────────────────────────────────────────────────────
    // Permission + sync entry point
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Call this from a coroutine context (e.g. from onStart in MainActivity).
     * Checks READ_CONTACTS permission; if denied, emits a HITL signal so the
     * broker can show a Settings deeplink. If granted, runs a full sync and
     * registers the ContentObserver for future changes.
     */
    suspend fun syncWithPermissionCheck(context: Context) {
        if (!hasContactsPermission(context)) {
            Log.w(TAG, "READ_CONTACTS not granted — emitting HITL signal")
            HITLBroker.emit(
                HITLSignal.PermissionRequired(
                    permissionName = Manifest.permission.READ_CONTACTS,
                    rationale = "Iris needs access to your contacts to resolve names " +
                            "from voice commands. Your contact data never leaves your device.",
                    onOpenSettings = {
                        // Caller is responsible for launching the Settings intent
                        Log.i(TAG, "User chose to open Settings for READ_CONTACTS")
                    },
                    onCancelled = {
                        Log.i(TAG, "User declined READ_CONTACTS — contact commands degraded")
                    }
                )
            )
            return
        }

        syncContacts(context)
        registerObserver(context)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Sync
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Reads all contacts from ContactsContract, computes phonetic keys, upserts
     * into [AuraContactDao]. Runs on the calling coroutine (already on IO).
     */
    suspend fun syncContacts(context: Context) {
        if (!hasContactsPermission(context)) return
        syncMutex.withLock {
            Log.i(TAG, "Starting contact sync…")
            val syncStamp = System.currentTimeMillis()
            // Preserve learned aliases: REPLACE-inserting fresh rows used to
            // wipe them on every sync, silently un-learning every correction.
            val existingAliases = runCatching {
                contactDao.getAllContacts().associate { it.contactId to it.aliases }
            }.getOrDefault(emptyMap())
            // A provider failure (permission revoked mid-sync, OEM provider
            // crash) must abort the sync, NOT look like "zero contacts" —
            // the stamp sweep would then delete the whole local copy.
            val deviceContacts = try {
                readDeviceContacts(context, syncStamp, existingAliases)
            } catch (t: Throwable) {
                Log.w(TAG, "contact read failed, sync aborted: ${t.javaClass.simpleName}")
                return@withLock
            }
            Log.i(TAG, "Read ${deviceContacts.size} contacts from device")

            // Chunked insert + stamp-based stale sweep (an IN-list delete
            // crashes past SQLite's bound-variable cap, and an empty device
            // list must still clear rows for contacts deleted on-device).
            deviceContacts.chunked(400).forEach { contactDao.insertAll(it) }
            contactDao.deleteStaleBefore(syncStamp)

            Log.i(TAG, "Sync complete — ${deviceContacts.size} contacts in DB")
        }
    }

    private fun readDeviceContacts(
        context: Context,
        syncStamp: Long,
        existingAliases: Map<String, String>,
    ): List<AuraContactEntity> {
        val contactMap = mutableMapOf<String, MutableAuraContact>()

        // Query phone numbers grouped by contactId
        val phoneProjection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.PHOTO_URI
        )

        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            phoneProjection,
            null, null,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
            val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numberIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            val photoIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_URI)

            if (idIdx < 0 || nameIdx < 0 || numberIdx < 0) return@use
            while (cursor.moveToNext()) {
                if (contactMap.size >= MAX_CONTACTS) break
                val id = cursor.getString(idIdx)?.take(64) ?: continue
                val name = cursor.getString(nameIdx)?.take(200) ?: continue
                val number = cursor.getString(numberIdx)?.take(32) ?: continue
                val photo = if (photoIdx >= 0) cursor.getString(photoIdx)?.take(512) else null

                val entry = contactMap.getOrPut(id) {
                    MutableAuraContact(id, name, photo)
                }
                if (number !in entry.phones && entry.phones.size < MAX_PER_CONTACT) {
                    entry.phones.add(number)
                }
            }
        }

        // Query email addresses
        val emailProjection = arrayOf(
            ContactsContract.CommonDataKinds.Email.CONTACT_ID,
            ContactsContract.CommonDataKinds.Email.ADDRESS
        )
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Email.CONTENT_URI,
            emailProjection,
            null, null, null
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.CONTACT_ID)
            val emailIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS)
            if (idIdx < 0 || emailIdx < 0) return@use
            while (cursor.moveToNext()) {
                val id = cursor.getString(idIdx) ?: continue
                val email = cursor.getString(emailIdx)?.take(254) ?: continue
                val entry = contactMap[id] ?: continue
                if (email !in entry.emails && entry.emails.size < MAX_PER_CONTACT) {
                    entry.emails.add(email)
                }
            }
        }

        // Convert to Room entities with phonetic keys
        return contactMap.values.map { c ->
            val firstToken = c.displayName.trim().split(" ").firstOrNull() ?: c.displayName
            val phoneticKey = resolver.computePhoneticKey(firstToken)
            val phoneticKeyAlt = resolver.computePhoneticKeyAlt(firstToken)

            AuraContactEntity(
                contactId = c.id,
                displayName = c.displayName,
                phoneNumbers = c.phones.toJsonArray(),
                emails = c.emails.toJsonArray(),
                photoUri = c.photoUri,
                phoneticKey = phoneticKey,
                phoneticKeyAlt = phoneticKeyAlt,
                aliases = existingAliases[c.id] ?: "[]",
                lastSyncedAt = syncStamp
            )
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ContentObserver
    // ─────────────────────────────────────────────────────────────────────────

    @Synchronized
    private fun registerObserver(context: Context) {
        if (observer != null) return
        // Application context only: the observer outlives any Activity that
        // happened to trigger the first sync.
        val app = context.applicationContext
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                // ContactsContract fires in bursts (one per row during an
                // import); debounce so a burst becomes one re-sync.
                pendingResync?.cancel()
                pendingResync = scope.launch {
                    delay(RESYNC_DEBOUNCE_MS)
                    syncContacts(app)
                }
            }
        }
        runCatching {
            app.contentResolver.registerContentObserver(
                ContactsContract.Contacts.CONTENT_URI,
                true,
                obs
            )
        }.onSuccess {
            observer = obs
            Log.d(TAG, "ContentObserver registered")
        }.onFailure {
            Log.w(TAG, "ContentObserver registration failed: ${it.javaClass.simpleName}")
        }
    }

    @Synchronized
    fun unregisterObserver(context: Context) {
        pendingResync?.cancel()
        pendingResync = null
        observer?.let {
            runCatching { context.applicationContext.contentResolver.unregisterContentObserver(it) }
            observer = null
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Learning loop (Task 5)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Call this every time the user confirms a contact via the disambiguation sheet.
     *
     * After [SttCorrectionEntity.ALIAS_THRESHOLD] confirmations for the same
     * (sttHeard, contactId) pair, [sttHeard] is appended to that contact's
     * `aliases` list. Future Stage 1 exact matches will resolve it instantly
     * without going through fuzzy stages.
     */
    fun recordCorrection(sttHeard: String, contactId: String) {
        val normalized = sttHeard.lowercase().trim().take(MAX_ALIAS_CHARS)
        if (normalized.isBlank() || contactId.isBlank()) return
        scope.launch {
            runCatching {
                correctionDao.recordCorrection(normalized, contactId)
                val updated = correctionDao.find(normalized, contactId) ?: return@runCatching
                if (updated.correctionCount >= SttCorrectionEntity.ALIAS_THRESHOLD) {
                    promoteAlias(normalized, contactId)
                }
            }.onFailure {
                Log.w(TAG, "recordCorrection failed: ${it.javaClass.simpleName}")
            }
        }
    }

    private suspend fun promoteAlias(sttHeard: String, contactId: String) {
        val contact = contactDao.getById(contactId) ?: return

        val aliases = try {
            val arr = org.json.JSONArray(contact.aliases)
            (0 until arr.length()).mapNotNull {
                arr.optString(it).takeIf { v -> v.isNotBlank() }
            }.toMutableList()
        } catch (e: Exception) { mutableListOf() }

        if (sttHeard !in aliases && aliases.size < MAX_ALIASES) {
            aliases.add(sttHeard)
            contactDao.update(contact.copy(aliases = aliases.toJsonArray()))
            // No alias/name in the log: both are the user's contact data.
            Log.i(TAG, "Alias promoted (${aliases.size} aliases on contact)")
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Helpers
    // ─────────────────────────────────────────────────────────────────────────

    private fun hasContactsPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                PackageManager.PERMISSION_GRANTED

    private data class MutableAuraContact(
        val id: String,
        val displayName: String,
        val photoUri: String?,
        val phones: MutableList<String> = mutableListOf(),
        val emails: MutableList<String> = mutableListOf()
    )

    private fun List<String>.toJsonArray(): String {
        val arr = JSONArray()
        forEach { arr.put(it) }
        return arr.toString()
    }
}
