package com.aura.aura_ui.sharein

import android.graphics.BitmapFactory
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.io.File

/**
 * Share-to-Iris receiving screen (v19, Team J). Declared in the manifest with
 * ACTION_SEND / ACTION_SEND_MULTIPLE filters, so Iris appears in every app's
 * share sheet. Arrival does NOTHING by itself — this sheet only captures the
 * payload into Iris's private inbox and asks the user what to do with it.
 * Summarise / remember / OCR / agent task run solely on the user's tap, and
 * shared content is never forwarded anywhere from here.
 */
class ShareReceiveActivity : ComponentActivity() {

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate() // a second share while the sheet is open replaces the first
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    ShareSheet(
                        capture = { ShareInbox.capture(this@ShareReceiveActivity, intent) },
                        onDiscard = { stored ->
                            ShareInbox.discard(this, stored.id)
                            finish()
                        },
                        onClose = { finish() },
                    )
                }
            }
        }
    }
}

@Composable
private fun ShareSheet(
    capture: suspend () -> StoredShare?,
    onDiscard: (StoredShare) -> Unit,
    onClose: () -> Unit,
) {
    var stored by remember { mutableStateOf<StoredShare?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var linkToFetch by remember { mutableStateOf<String?>(null) }
    var instruction by remember { mutableStateOf("") }
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    androidx.compose.runtime.LaunchedEffect(Unit) {
        stored = capture()
        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0F0E))
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Shared with Iris", style = MaterialTheme.typography.headlineSmall, color = Color.White)
        Text(
            "Nothing is sent anywhere. Choose what Iris should do with this.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFFB9C4C0),
        )

        val current = stored
        if (current == null) {
            if (!loading) {
                Text(
                    "This share had nothing Iris can use.",
                    color = Color.White,
                )
                OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
                    Text("Close")
                }
            } else {
                CircularProgressIndicator()
            }
            return@Column
        }

        Text(current.item.preview(), color = Color.White, style = MaterialTheme.typography.bodyLarge)
        current.item.links.firstOrNull()?.let {
            Text(it, color = Color(0xFF7FD6AE), style = MaterialTheme.typography.bodySmall)
        }
        if (current.item.textTruncated) {
            Text(
                "Long text was trimmed to the first ${SharedItem.MAX_TEXT_CHARS} characters.",
                color = Color(0xFFB9C4C0),
                style = MaterialTheme.typography.bodySmall,
            )
        }

        val imageFile = current.localFiles.firstOrNull { File(it).exists() }
        if (current.item.hasImage && imageFile != null) {
            val bitmap = remember(imageFile) {
                runCatching { BitmapFactory.decodeFile(imageFile) }.getOrNull()
            }
            bitmap?.let {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = "Shared photo",
                    contentScale = ContentScale.FillWidth,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .clip(RoundedCornerShape(16.dp)),
                )
            }
        }

        fun act(block: suspend () -> ShareActions.Outcome) {
            busy = true
            result = null
            scope.launch {
                val outcome = block()
                busy = false
                result = outcome.message
                linkToFetch = (outcome as? ShareActions.Outcome.NeedsLinkFetch)?.url
            }
        }

        val context = androidx.compose.ui.platform.LocalContext.current
        Button(
            onClick = { act { ShareActions.summarise(context, current) } },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Summarise") }

        if (linkToFetch != null) {
            Button(
                onClick = { act { ShareActions.summarise(context, current, fetchLink = true) } },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Open the link and summarise") }
        }

        OutlinedButton(
            onClick = { act { ShareActions.remember(context, current) } },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Remember this") }

        if (current.item.hasImage) {
            OutlinedButton(
                onClick = { act { ShareActions.readPhotoText(current) } },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Read text in photo (on-device)") }
        }

        OutlinedTextField(
            value = instruction,
            onValueChange = { instruction = it },
            label = { Text("Ask Iris to do something with this…") },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
            onClick = { act { ShareActions.askIris(context, current, instruction) } },
            enabled = !busy && instruction.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Ask Iris") }

        if (busy) CircularProgressIndicator()
        result?.let {
            Text(it, color = Color.White, style = MaterialTheme.typography.bodyMedium)
        }

        OutlinedButton(
            onClick = { onDiscard(current) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Delete this share") }
        OutlinedButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) {
            Text("Close")
        }
    }
}
