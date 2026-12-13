package com.aura.aura_ui.presentation.screens.settings

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Backup
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.aura.aura_ui.presentation.components.MonoCardGroup
import com.aura.aura_ui.presentation.components.MonoDivider
import com.aura.aura_ui.presentation.components.MonoRow
import com.aura.aura_ui.presentation.components.MonoSectionLabel
import com.aura.aura_ui.sync.SettingsBackupManager
import com.aura.aura_ui.sync.SyncCrypto
import com.aura.aura_ui.ui.theme.MonoScheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ============================================================================
// Backup & Restore — passphrase-encrypted export/import of API keys and
// their settings (see SettingsBackup.kt for the security contract).
//
// The point: uninstalling Iris deletes the encrypted key store, so a new
// build used to mean re-typing the Gemini key (and every other key) by
// hand. Export once here, import once on the new install, and every key
// is back. The exported file is useless without the passphrase, so it can
// safely live in Downloads, Drive, or a chat with yourself.
// ============================================================================

private const val BACKUP_FILE_NAME = "iris-settings-backup.json"
private const val MAX_BACKUP_BYTES = 1_000_000

@Composable
fun SettingsBackupSection(scheme: MonoScheme) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    // Export dialog state. The passphrase lives only in these fields and is
    // cleared the moment encryption starts; only ciphertext is kept after.
    var showExport by remember { mutableStateOf(false) }
    var exportPass by remember { mutableStateOf("") }
    var exportPassConfirm by remember { mutableStateOf("") }
    var exportError by remember { mutableStateOf<String?>(null) }
    var pendingExportText by remember { mutableStateOf<String?>(null) }

    // Import dialog state: the picked file's (encrypted) text + passphrase.
    var importText by remember { mutableStateOf<String?>(null) }
    var importPass by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }

    fun toast(message: String) {
        status = message
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val text = pendingExportText
        pendingExportText = null
        if (uri == null || text == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(text.toByteArray(Charsets.UTF_8))
                    } ?: error("no output stream")
                }.isSuccess
            }
            toast(
                if (ok) {
                    "Backup saved. Keep the passphrase safe — without it the file cannot be opened."
                } else {
                    "Backup could not be saved to that location."
                },
            )
        }
    }

    val openLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val bytes = input.readBytes()
                        if (bytes.size > MAX_BACKUP_BYTES) error("file too large")
                        bytes.toString(Charsets.UTF_8)
                    }
                }.getOrNull()
            }
            if (text.isNullOrBlank()) {
                toast("That file could not be read as a settings backup.")
            } else {
                importPass = ""
                importError = null
                importText = text
            }
        }
    }

    fun runExport(share: Boolean) {
        val pass = exportPass
        when {
            pass.length < SyncCrypto.MIN_PASSPHRASE_LENGTH -> {
                exportError = "Passphrase must be at least " +
                    "${SyncCrypto.MIN_PASSPHRASE_LENGTH} characters."
                return
            }
            pass != exportPassConfirm -> {
                exportError = "Passphrases do not match."
                return
            }
        }
        exportError = null
        busy = true
        scope.launch {
            val text = withContext(Dispatchers.Default) {
                SettingsBackupManager.exportToString(context, pass.toCharArray())
            }
            // Clear the typed passphrase from UI state immediately.
            exportPass = ""
            exportPassConfirm = ""
            busy = false
            if (text == null) {
                exportError = "Backup could not be created. Try a longer passphrase."
                return@launch
            }
            showExport = false
            if (share) {
                val shared = withContext(Dispatchers.IO) {
                    runCatching {
                        val file = File(context.cacheDir, BACKUP_FILE_NAME)
                        file.writeText(text, Charsets.UTF_8)
                        val uri = FileProvider.getUriForFile(
                            context, "${context.packageName}.fileprovider", file,
                        )
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/json"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            putExtra(Intent.EXTRA_SUBJECT, BACKUP_FILE_NAME)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(
                            Intent.createChooser(intent, "Share settings backup"),
                        )
                    }.isSuccess
                }
                toast(
                    if (shared) {
                        "Backup ready to share. It only opens with your passphrase."
                    } else {
                        "Backup could not be shared from this phone."
                    },
                )
            } else {
                pendingExportText = text
                saveLauncher.launch(BACKUP_FILE_NAME)
            }
        }
    }

    fun runImport() {
        val text = importText ?: return
        val pass = importPass
        if (pass.isEmpty()) {
            importError = "Enter the passphrase you set when exporting."
            return
        }
        importError = null
        busy = true
        scope.launch {
            val outcome = withContext(Dispatchers.Default) {
                SettingsBackupManager.importFromString(context, text, pass.toCharArray())
            }
            importPass = ""
            busy = false
            when (outcome) {
                is SettingsBackupManager.ImportOutcome.Restored -> {
                    importText = null
                    toast(
                        "Restored ${outcome.keyCount} API key(s) and your settings. " +
                            "No need to type any key again.",
                    )
                }
                SettingsBackupManager.ImportOutcome.WrongPassphrase ->
                    importError = "Wrong passphrase, or this file is damaged. " +
                        "Nothing was changed — check the passphrase and try again."
                is SettingsBackupManager.ImportOutcome.Unsupported ->
                    importError = outcome.reason
            }
        }
    }

    MonoSectionLabel("Backup & Restore", scheme)
    MonoCardGroup(scheme) {
        MonoRow(
            icon = Icons.Outlined.Backup,
            title = "Export backup",
            subtitle = "Encrypted file with your API keys & settings. " +
                "Protected by a passphrase you choose.",
            onClick = {
                exportPass = ""
                exportPassConfirm = ""
                exportError = null
                showExport = true
            },
        )
        MonoDivider()
        MonoRow(
            icon = Icons.Outlined.Restore,
            title = "Import backup",
            subtitle = "Restore keys & settings after reinstalling. " +
                "One import and every key is back.",
            onClick = { openLauncher.launch(arrayOf("*/*")) },
        )
    }
    status?.let { message ->
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.textSecondary,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp),
        )
    }

    if (showExport) {
        AlertDialog(
            onDismissRequest = { if (!busy) showExport = false },
            title = { Text("Export backup") },
            text = {
                Column {
                    Text(
                        "Your API keys and settings go into one encrypted file. " +
                            "Choose a passphrase (at least " +
                            "${SyncCrypto.MIN_PASSPHRASE_LENGTH} characters) and " +
                            "remember it — it is never stored, and without it " +
                            "nobody, including Iris, can open the file.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = exportPass,
                        onValueChange = { exportPass = it },
                        label = { Text("Passphrase") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = exportPassConfirm,
                        onValueChange = { exportPassConfirm = it },
                        label = { Text("Repeat passphrase") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    exportError?.let { error ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = { runExport(share = true) }, enabled = !busy) {
                        Text(if (busy) "Working…" else "Share")
                    }
                    TextButton(onClick = { runExport(share = false) }, enabled = !busy) {
                        Text("Save file")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        exportPass = ""
                        exportPassConfirm = ""
                        showExport = false
                    },
                    enabled = !busy,
                ) { Text("Cancel") }
            },
        )
    }

    if (importText != null) {
        AlertDialog(
            onDismissRequest = { if (!busy) importText = null },
            title = { Text("Import backup") },
            text = {
                Column {
                    Text(
                        "Enter the passphrase you set when this backup was " +
                            "exported. Keys and settings inside will be restored " +
                            "on this phone.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = importPass,
                        onValueChange = { importPass = it },
                        label = { Text("Passphrase") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    importError?.let { error ->
                        Spacer(Modifier.height(8.dp))
                        Text(
                            error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { runImport() }, enabled = !busy) {
                    Text(if (busy) "Working…" else "Restore")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        importPass = ""
                        importText = null
                    },
                    enabled = !busy,
                ) { Text("Cancel") }
            },
        )
    }
}
