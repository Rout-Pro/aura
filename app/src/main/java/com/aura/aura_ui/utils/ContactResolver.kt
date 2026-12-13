package com.aura.aura_ui.utils

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.util.Log

/**
 * Contact resolver for querying Android contacts database.
 * Finds phone numbers for contact names to enable deep link messaging.
 */
object ContactResolver {
    private const val TAG = "ContactResolver"

    data class Contact(
        val name: String,
        val phoneNumber: String,
        val normalized: String
    )

    /**
     * Find phone number for a contact name.
     * Supports case-insensitive partial matching.
     * 
     * @param context Android context
     * @param contactName Name to search for (e.g., "Shankar", "Shankar IT")
     * @return Phone number if found, null otherwise
     */
    fun findPhoneNumber(context: Context, contactName: String): String? {
        if (contactName.isBlank()) return null
        
        val contacts = searchContacts(context, contactName)
        
        // Return first match
        return contacts.firstOrNull()?.phoneNumber
    }

    /**
     * Search contacts by name with fuzzy matching.
     * 
     * @param context Android context
     * @param query Search query (case-insensitive)
     * @return List of matching contacts
     */
    fun searchContacts(context: Context, query: String): List<Contact> {
        if (query.isBlank()) return emptyList()
        
        val contacts = mutableListOf<Contact>()
        val queryLower = query.lowercase().trim().take(80)
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "READ_CONTACTS not granted")
            return emptyList()
        }
        
        try {
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER
            )
            
            // Selection-side filter instead of scanning the whole address
            // book into memory; LIKE wildcards in the query are escaped.
            val escaped = queryLower.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
            val cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ? ESCAPE '\\'",
                arrayOf("%$escaped%"),
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " ASC"
            )
            
            cursor?.use {
                val nameIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val normalizedIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER)
                
                if (nameIndex < 0 || numberIndex < 0) return@use
                while (it.moveToNext() && contacts.size < MAX_RESULTS) {
                    val name = it.getString(nameIndex)?.take(200) ?: continue
                    val number = it.getString(numberIndex)?.take(32) ?: continue
                    val normalized = (if (normalizedIndex >= 0) it.getString(normalizedIndex) else null)
                        ?: number
                    
                    // Fuzzy match: check if query matches start or is contained in name
                    val nameLower = name.lowercase()
                    if (nameLower.startsWith(queryLower) || 
                        nameLower.contains(queryLower) ||
                        queryLower in nameLower) {
                        contacts.add(Contact(name, number, normalized))
                    }
                }
            }
            
            Log.i(TAG, "Contact search found ${contacts.size} matches")
            
        } catch (e: SecurityException) {
            Log.e(TAG, "❌ Permission denied: READ_CONTACTS required", e)
        } catch (e: Exception) {
            Log.e(TAG, "❌ Contact search failed", e)
        }
        
        return contacts
    }

    /**
     * Clean phone number for deep link usage.
     * Removes spaces, dashes, parentheses.
     * 
     * @param phoneNumber Raw phone number
     * @return Cleaned number (e.g., "+919876543210" or "9876543210")
     */
    fun cleanPhoneNumber(phoneNumber: String): String {
        val trimmed = phoneNumber.trim()
        val digits = trimmed.filter { it.isDigit() }
        // Keep a single leading + (country code); drop everything else so a
        // crafted "number" cannot smuggle URI syntax into a deep link.
        return if (trimmed.startsWith("+")) "+$digits" else digits
    }

    private const val MAX_RESULTS = 20
}
