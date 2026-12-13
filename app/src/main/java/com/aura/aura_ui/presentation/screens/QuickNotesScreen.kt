package com.aura.aura_ui.presentation.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.data.preferences.QuickNote
import com.aura.aura_ui.data.preferences.QuickNotesStore
import com.aura.aura_ui.presentation.components.AuraLazyScreenScaffold
import com.aura.aura_ui.presentation.components.MonoCanvasCard
import com.aura.aura_ui.presentation.components.MonoPillButton
import com.aura.aura_ui.presentation.components.MonoSectionLabel
import com.aura.aura_ui.presentation.components.rememberMonoScheme
import com.aura.aura_ui.presentation.components.rememberTapGuard
import com.aura.aura_ui.presentation.utils.AuraHapticType
import com.aura.aura_ui.presentation.utils.rememberHapticFeedback
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

// ============================================================================
// QUICK NOTES — short notes typed or dictated, stored only on this device
// (QuickNotesStore). Dictation uses the phone's built-in speech recognizer
// in the foreground; the recognised text lands in the field for review
// before saving, so nothing is stored that the user has not seen.
// ============================================================================

@Composable
fun QuickNotesScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = rememberMonoScheme()
    val context = LocalContext.current
    val haptic = rememberHapticFeedback()

    remember(context) { QuickNotesStore.hydrate(context) }
    val notes by QuickNotesStore.notes.collectAsStateWithLifecycle()

    var draft by rememberSaveable { mutableStateOf("") }
    val saveGuard = rememberTapGuard() // double-tap must not save the note twice

    val dictationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (spoken.isNotEmpty()) {
                draft = if (draft.isBlank()) spoken else "${draft.trim()} $spoken"
            }
        }
    }

    AuraLazyScreenScaffold(
        title = "Quick Notes",
        subtitle = "Stored only on this device. Nothing is uploaded.",
        onBack = onNavigateBack,
        modifier = modifier,
    ) {
      item {
       Column {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            label = { Text("Write a note") },
            placeholder = { Text("Type here, or tap the microphone to dictate") },
            minLines = 2,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MonoPillButton(
                text = "Dictate",
                icon = Icons.Filled.Mic,
                onClick = {
                    haptic(AuraHapticType.LIGHT)
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                        )
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your note")
                    }
                    runCatching { dictationLauncher.launch(intent) }
                        .onFailure {
                            Toast.makeText(
                                context,
                                "Voice dictation is not available on this device",
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                },
                modifier = Modifier.weight(1f),
            )
            MonoPillButton(
                text = "Save note",
                enabled = draft.isNotBlank(),
                onClick = {
                    if (!saveGuard.tryAcquire()) return@MonoPillButton
                    haptic(AuraHapticType.LIGHT)
                    if (QuickNotesStore.add(context, draft) != null) {
                        draft = ""
                        Toast.makeText(context, "Note saved", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.weight(1f),
            )
        }

        MonoSectionLabel("Saved notes", scheme)
       }
      }
      if (notes.isEmpty()) {
        item {
            Text(
                text = "No notes yet. Your saved notes will appear here, newest first.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.textSecondary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
      } else {
        // Lazy rows: a long notes list no longer composes every card on
        // the first frame. 10dp gap between cards, as before.
        itemsIndexed(notes, key = { _, note -> note.id }) { index, note ->
            Column {
                QuickNoteCard(
                    note = note,
                    onCopy = {
                        copyNote(context, note.text)
                        Toast.makeText(context, "Note copied", Toast.LENGTH_SHORT).show()
                    },
                    onDelete = {
                        haptic(AuraHapticType.LIGHT)
                        QuickNotesStore.delete(context, note.id)
                        Toast.makeText(context, "Note deleted", Toast.LENGTH_SHORT).show()
                    },
                )
                if (index < notes.lastIndex) Spacer(Modifier.height(10.dp))
            }
        }
      }
      item { Spacer(Modifier.height(28.dp)) }
    }
}

@Composable
private fun QuickNoteCard(
    note: QuickNote,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    val scheme = rememberMonoScheme()
    MonoCanvasCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp)) {
            Text(
                text = note.text,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                color = scheme.textPrimary,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = remember(note.atEpochMs) { noteTimeLabel(note.atEpochMs) },
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onCopy, modifier = Modifier.size(44.dp)) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "Copy note",
                        tint = scheme.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(44.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete note",
                        tint = scheme.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

private fun copyNote(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("Quick note", text))
}

private fun noteTimeLabel(atEpochMs: Long): String {
    val now = System.currentTimeMillis()
    val clock = SimpleDateFormat("h:mm a", Locale.ENGLISH).format(atEpochMs)
    val day = Calendar.getInstance().apply { timeInMillis = atEpochMs }
    val today = Calendar.getInstance().apply { timeInMillis = now }
    val yesterday = Calendar.getInstance().apply { timeInMillis = now - 24 * 60 * 60_000L }
    fun sameDay(a: Calendar, b: Calendar) =
        a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    return when {
        sameDay(day, today) -> "Today, $clock"
        sameDay(day, yesterday) -> "Yesterday, $clock"
        else -> SimpleDateFormat("d MMM yyyy, h:mm a", Locale.ENGLISH).format(atEpochMs)
    }
}
