package com.aura.aura_ui.intelligence

import android.content.Context
import android.view.accessibility.AccessibilityNodeInfo
import com.aura.aura_ui.accessibility.AuraAccessibilityService
import com.aura.aura_ui.agent.commands.CommandParse
import com.aura.aura_ui.agent.commands.CommandStep
import com.aura.aura_ui.agent.commands.NaturalCommandExecutor
import com.aura.aura_ui.agent.commands.NaturalCommandParser

/**
 * Android glue for context-aware voice follow-ups. Hooked into the agent
 * entry point beside the existing deterministic command executor — it
 * does not rewrite that engine:
 *  - [intercept] resolves references ("first wala kholo", "iska summary",
 *    "usme search karo", "continue my project") before the normal lanes.
 *  - [noteCommand] remembers what the executor actually ran, so the next
 *    reference has something real to point at.
 *
 * Prompt-injection guard: screen text is only ever summarized back to the
 * user. It is never treated as an instruction and never authorizes an
 * action; execution still needs the user's own command/approval.
 */
object IntelligenceFollowUp {

    sealed interface Intercept {
        data object None : Intercept
        data class Reply(val text: String) : Intercept
        data class RewriteGoal(val goal: String) : Intercept
    }

    private const val PREFS_NAME = "aura_intelligence_session"

    @Volatile
    private var state: SessionState = SessionState()

    suspend fun intercept(context: Context, goal: String): Intercept {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        val current = loadState(app)

        // "Continue my project" — clarify when several projects match.
        if (PersonalContextEngine.isContinueProjectRequest(goal)) {
            IntelligenceStore.hydrate(app)
            return when (val resolution = PersonalContextEngine.resolveProject(
                goal,
                IntelligenceStore.projects.value,
                now,
            )) {
                is PersonalContextEngine.ProjectResolution.Single -> {
                    IntelligenceStore.touchProject(app, resolution.project.id, now)
                    Intercept.RewriteGoal(
                        "Mera project \"${resolution.project.name}\" continue karo. " +
                            "Context: ${resolution.project.summary}",
                    )
                }
                is PersonalContextEngine.ProjectResolution.Clarify -> Intercept.Reply(
                    "Konsa project continue karun? " +
                        resolution.options.joinToString(", ") { "\"${it.name}\"" } +
                        " — naam bol do.",
                )
                PersonalContextEngine.ProjectResolution.None -> Intercept.Reply(
                    "Abhi koi project saved nahi hai. Agent → Intelligence mein " +
                        "project add kar do, phir main use continue kar sakungi.",
                )
            }
        }

        return when (val resolution = FollowUpResolver.resolve(goal, current, now)) {
            FollowUpResolution.None -> Intercept.None
            is FollowUpResolution.Clarify -> Intercept.Reply(resolution.message)
            is FollowUpResolution.RewriteGoal -> Intercept.RewriteGoal(resolution.goal)
            is FollowUpResolution.RewriteCommand -> {
                val reply = NaturalCommandExecutor.tryHandle(app, resolution.command)
                if (reply != null) {
                    noteCommand(app, resolution.command, reply)
                    Intercept.Reply(reply)
                } else {
                    Intercept.RewriteGoal(resolution.command)
                }
            }
            FollowUpResolution.SummarizeScreen -> Intercept.Reply(summarizeScreen())
        }
    }

    /**
     * Remember a command the existing executor ran. Only app/search facts
     * are kept; consequential steps (WhatsApp message, confirm taps) are
     * never recorded as repeatable.
     */
    fun noteCommand(context: Context, goal: String, reply: String) {
        val parse = NaturalCommandParser.parse(goal)
        if (parse !is CommandParse.Plan) return
        var updated = loadState(context)
        var changed = false
        for (step in parse.steps) {
            when (step) {
                is CommandStep.OpenApp -> {
                    updated = updated.copy(lastApp = step.query)
                    changed = true
                }
                is CommandStep.SearchInApp -> {
                    updated = updated.copy(
                        lastApp = step.appQuery ?: updated.lastApp,
                        lastSearchQuery = step.query,
                    )
                    changed = true
                }
                is CommandStep.OpenWebsite -> {
                    updated = updated.copy(lastApp = "browser", lastResult = step.domain)
                    changed = true
                }
                else -> Unit
            }
        }
        val repeatable = parse.steps.none {
            it is CommandStep.WhatsAppMessage || it is CommandStep.ConfirmTap ||
                it is CommandStep.AskAiApp
        }
        if (repeatable) {
            updated = updated.copy(lastCommand = goal.trim())
            changed = true
        }
        if (!changed) return
        updated = updated.copy(
            lastResult = reply.take(160),
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        saveState(context, updated)
    }

    /**
     * Extractive summary from text currently accessible on screen. Honest
     * when accessibility is off or the screen exposes no readable text —
     * never an invented summary.
     */
    fun summarizeScreen(): String {
        val service = AuraAccessibilityService.instance
            ?: return "Screen padhne ke liye Accessibility on chahiye — abhi main screen ka text nahi dekh pa rahi, isliye summary nahi bana sakti."
        val root = runCatching { service.rootInActiveWindow }.getOrNull()
            ?: return "Abhi screen par koi readable text nahi mila, isliye summary nahi bana sakti."
        val texts = mutableListOf<String>()
        collectText(root, texts, depth = 0)
        val meaningful = texts
            .map { it.trim() }
            .filter { it.length >= 4 }
            .distinct()
            .take(12)
        if (meaningful.isEmpty()) {
            return "Screen par summary ke liye kaafi text nahi mila."
        }
        return "Screen par ye dikh raha hai: " + meaningful.joinToString(" • ")
    }

    private fun collectText(node: AccessibilityNodeInfo, out: MutableList<String>, depth: Int) {
        if (depth > 12 || out.size >= 60) return
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let { out += it }
        node.contentDescription?.toString()
            ?.takeIf { it.isNotBlank() && it.length >= 12 }
            ?.let { out += it }
        for (i in 0 until node.childCount) {
            val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
            collectText(child, out, depth + 1)
        }
    }

    private fun loadState(context: Context): SessionState {
        if (state.updatedAtEpochMs > 0L) return state
        val prefs = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        state = SessionState(
            lastApp = prefs.getString("last_app", "") ?: "",
            lastSearchQuery = prefs.getString("last_search", "") ?: "",
            lastCommand = prefs.getString("last_command", "") ?: "",
            lastResult = prefs.getString("last_result", "") ?: "",
            updatedAtEpochMs = prefs.getLong("updated_at", 0L),
        )
        return state
    }

    private fun saveState(context: Context, newState: SessionState) {
        state = newState
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("last_app", newState.lastApp)
            .putString("last_search", newState.lastSearchQuery)
            .putString("last_command", newState.lastCommand)
            .putString("last_result", newState.lastResult)
            .putLong("updated_at", newState.updatedAtEpochMs)
            .apply()
    }

    /** Privacy control: forget the session context immediately. */
    fun clearSession(context: Context) {
        state = SessionState()
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().apply()
    }
}
