package com.aura.aura_ui.personal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aura.aura_ui.ecosystem.EcoBody
import com.aura.aura_ui.ecosystem.EcoButton
import com.aura.aura_ui.ecosystem.EcoCard
import com.aura.aura_ui.ecosystem.EcoPrimaryButton
import com.aura.aura_ui.ecosystem.EcoSectionLabel
import com.aura.aura_ui.ecosystem.EcoTextField
import com.aura.aura_ui.ecosystem.EcoTitle
import com.aura.aura_ui.presentation.components.AuraScreenScaffold

// ============================================================================
// ASSISTANT NAME (v18) — rename Iris. The name applies everywhere the
// assistant names itself: wordmark, home greeting, persona and voice. The
// wake-word limit is stated plainly here, before the user commits: the new
// phrase is best-effort, "Wake up Sora" always keeps working.
// ============================================================================

@Composable
fun AssistantNameScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AssistantIdentity.hydrate(context) }
    val currentName by AssistantIdentity.name.collectAsStateWithLifecycle()

    var input by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<String?>(null) }

    AuraScreenScaffold(
        title = "Assistant name",
        subtitle = "Your assistant, your name for it.",
        onBack = onBack,
    ) {
        EcoSectionLabel("Current name")
        EcoCard {
            Column {
                EcoTitle(currentName)
                Spacer(Modifier.height(4.dp))
                EcoBody(
                    if (currentName == AssistantIdentity.DEFAULT_NAME) {
                        "This is the original name. Give it your own below, or " +
                            "just say: \"Tumhara naam Zoya rakho\"."
                    } else {
                        "You renamed your assistant. The new name shows on the " +
                            "home screen, in greetings, and in its persona."
                    },
                    dim = true,
                )
            }
        }

        EcoSectionLabel("New name")
        EcoCard {
            Column {
                EcoTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = "e.g. Zoya",
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EcoPrimaryButton(
                        text = "Save name",
                        enabled = input.isNotBlank(),
                    ) {
                        // Same path as voice rename: identity + persona
                        // refresh + wake-word keyword rebuild.
                        status = MacroCommands.renameAssistant(context, input.trim())
                        input = ""
                    }
                    if (currentName != AssistantIdentity.DEFAULT_NAME) {
                        EcoButton(text = "Back to Sora") {
                            status = MacroCommands.renameAssistant(
                                context,
                                AssistantIdentity.DEFAULT_NAME,
                            )
                        }
                    }
                }
                status?.let { line ->
                    Spacer(Modifier.height(10.dp))
                    EcoBody(line)
                }
            }
        }

        EcoSectionLabel("Wake word — the honest limit")
        EcoCard {
            Column {
                EcoBody(
                    "\"Wake up Sora\" always works (purane Wake up Iris/Aura bhi), whatever name you choose — " +
                        "it is the phrase the offline wake-word engine was tuned for.",
                )
                Spacer(Modifier.height(6.dp))
                EcoBody(
                    if (currentName == AssistantIdentity.DEFAULT_NAME) {
                        "After renaming, \"Wake up <new name>\" is added as an " +
                            "extra phrase. Recognition of a custom name can be " +
                            "weaker than \"Wake up Sora\", so if it ever misses, " +
                            "the original phrase is your reliable one."
                    } else {
                        "\"Wake up $currentName\" is active as an extra phrase, " +
                            "but its recognition can be weaker than " +
                            "\"Wake up Sora\". If it misses, use the original."
                    },
                    dim = true,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
