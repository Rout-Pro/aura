package com.aura.aura_ui.personal

import android.content.Context
import com.aura.aura_ui.agent.commands.CommandParse
import com.aura.aura_ui.agent.commands.NaturalCommandParser
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.intelligence.IntelligenceStore
import com.aura.aura_ui.intelligence.RoutineParser
import com.aura.aura_ui.intelligence.RoutineRunner
import com.aura.aura_ui.intelligence.RoutineScheduler
import com.aura.aura_ui.intelligence.RoutineStepKind
import com.aura.aura_ui.intelligence.SmartRoutine
import com.aura.aura_ui.services.AgentStatusRegistry
import com.aura.aura_ui.services.WakeWordListeningService
import java.util.UUID

// ============================================================================
// MACRO COMMANDS (v18) — voice/chat execution for MacroParser intents, on
// the same deterministic fast path as FeatureCommands (hooked at the top of
// NaturalCommandExecutor.tryHandle, so voice task lane and typed chat both
// reach it).
//
// Routines live in IntelligenceStore and run through RoutineRunner — the
// existing engine, not a second one. A voice-run macro stops at the first
// failed step and says exactly where it stopped; scheduled runs keep the
// unattended partial-report behaviour. Tool proposals never run from here
// without the approval gate (ProposalGate), and renaming goes through
// AssistantIdentity + a persona-prompt refresh so every surface agrees.
// ============================================================================

object MacroCommands {

    // A routine step must never start another routine ("subah routine
    // chalao" inside a routine) — that way lies an endless chain.
    private val macroRunning = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Reply when [goal] is a macro/proposal/rename intent, else null. */
    suspend fun tryHandle(context: Context, goal: String): String? {
        val app = context.applicationContext
        return when (val intent = MacroParser.parse(goal)) {
            MacroIntent.NotMacro -> null
            is MacroIntent.CreateMacro -> createMacro(app, intent)
            is MacroIntent.RunMacro -> runMacro(app, intent.name)
            MacroIntent.ListMacros -> listMacros(app)
            is MacroIntent.DeleteMacro -> deleteMacro(app, intent.name)
            is MacroIntent.ProposeTool -> proposeTool(app, intent.goal)
            MacroIntent.ApproveProposal -> approveLatest(app)
            MacroIntent.RejectProposal -> rejectLatest(app)
            MacroIntent.ListProposals -> listProposals(app)
            is MacroIntent.RenameAssistant -> renameAssistant(app, intent.name)
            MacroIntent.ResetAssistantName -> renameAssistant(app, AssistantIdentity.DEFAULT_NAME)
            MacroIntent.AssistantNameQuery -> {
                val name = AssistantIdentity.current(app)
                if (name == AssistantIdentity.DEFAULT_NAME) {
                    "Mera naam Iris hai, Boss. Chaho to Settings se ya bolkar badal sakte ho — " +
                        "\"tumhara naam Zoya rakho\"."
                } else {
                    "Mera naam $name hai, Boss — tumne rakha tha. " +
                        "\"Wake up Iris\" bhi ab bhi chalega."
                }
            }
        }
    }

    // ── Routines / macros ────────────────────────────────────────────────

    private fun createMacro(context: Context, intent: MacroIntent.CreateMacro): String {
        val parsed = RoutineParser.parse(intent.stepsText)
            ?: return "Routine samajh nahi aaya, Boss. Steps saaf bolo — jaise " +
                "\"Subah wala routine banao: khabar sunao, WhatsApp kholo, volume badhao\"."
        val name = intent.name
            ?.replaceFirstChar { it.uppercase() }
            ?: parsed.name
        val routine = SmartRoutine(
            id = "",
            name = name,
            steps = parsed.steps,
            hour = parsed.hour,
            minute = parsed.minute,
            repeatDaily = parsed.repeatDaily,
            enabled = true,
            createdAtEpochMs = System.currentTimeMillis(),
        )
        val saved = IntelligenceStore.saveRoutine(context, routine)
        RoutineScheduler.schedule(context, saved)
        status("Routine \"${saved.name}\" saved")
        val stepList = saved.steps.mapIndexed { i, s -> "${i + 1}. ${s.text}" }
            .joinToString(" ")
        val schedule = if (saved.scheduled) {
            " Har roz ${timeLabel(saved.hour, saved.minute)} par apne aap chalega."
        } else {
            " Bolna bas: \"${saved.name} wala routine chalao\"."
        }
        val unclaimed = saved.steps.filter { step ->
            !step.consequential &&
                step.stepKind !in setOf(
                    RoutineStepKind.WEATHER, RoutineStepKind.MUSIC,
                    RoutineStepKind.OPEN_APP, RoutineStepKind.SEARCH,
                    RoutineStepKind.BRIEFING, RoutineStepKind.REMINDER,
                ) &&
                NaturalCommandParser.parse(step.text) !is CommandParse.Plan
        }
        val unclaimedWarning = if (unclaimed.isNotEmpty()) {
            " Ek imaandaar chetaavni: ye step main deterministically nahi " +
                "chala sakti, routine wahi ruk jayega — " +
                unclaimed.joinToString("; ") { "\"${it.text}\"" } + "."
        } else {
            ""
        }
        val consequential = saved.steps.count { it.consequential }
        val warning = if (consequential > 0) {
            " Dhyaan do: $consequential step bhejne/post karne wala hai — woh hamesha " +
                "tumse confirm karke hi chalega, apne aap kabhi nahi."
        } else {
            ""
        }
        return "Ho gaya Boss, \"${saved.name}\" routine bana diya. Steps: $stepList.$schedule$warning$unclaimedWarning"
    }

    private suspend fun runMacro(context: Context, name: String): String {
        val routine = findRoutine(context, name)
            ?: return "\"$name\" naam ka koi routine nahi mila, Boss. " +
                listMacros(context)
        if (!routine.enabled) {
            return "\"${routine.name}\" routine abhi OFF hai, Boss. " +
                "Settings → Routines & Tools se ON karo, phir chalati hoon."
        }
        if (!macroRunning.compareAndSet(false, true)) {
            return "Ek routine pehle se chal raha hai, Boss — doosra uske " +
                "andar se nahi chalaungi."
        }
        status("Running routine \"${routine.name}\"")
        return try {
            // Interactive run: stop at the first failed step, report where.
            RoutineRunner.runNow(context, routine, stopOnFailure = true)
        } finally {
            macroRunning.set(false)
        }
    }

    private fun listMacros(context: Context): String {
        IntelligenceStore.hydrate(context)
        val routines = IntelligenceStore.routines.value
        if (routines.isEmpty()) {
            return "Abhi koi routine nahi hai, Boss. Bolo: \"Subah wala routine banao: " +
                "khabar sunao, WhatsApp kholo, volume badhao\" — ek line mein ban jayega."
        }
        val list = routines.joinToString("; ") { r ->
            val whenText = if (r.scheduled) {
                "har roz ${timeLabel(r.hour, r.minute)}"
            } else {
                "bolne par"
            }
            val state = if (r.enabled) "" else ", OFF"
            "\"${r.name}\" (${r.steps.size} steps, $whenText$state)"
        }
        return "Tumhare routines, Boss: $list. Chalane ke liye bolo \"<naam> wala routine chalao\"."
    }

    private fun deleteMacro(context: Context, name: String): String {
        val routine = findRoutine(context, name)
            ?: return "\"$name\" naam ka koi routine nahi mila, Boss, to mitaya bhi kuch nahi."
        IntelligenceStore.deleteRoutine(context, routine.id)
        RoutineScheduler.cancel(context, routine.id)
        status("Routine \"${routine.name}\" deleted")
        return "\"${routine.name}\" routine mita diya, Boss. Uska schedule bhi band kar diya."
    }

    /**
     * Exact name first, then a UNIQUE prefix, then a UNIQUE contains.
     * Ambiguous or blank names return null: running or deleting the wrong
     * routine because two names share a word is worse than asking again.
     */
    internal fun findRoutine(context: Context, name: String): SmartRoutine? {
        IntelligenceStore.hydrate(context)
        val routines = IntelligenceStore.routines.value
        val needle = name.lowercase().trim()
        if (needle.length < 2) return null
        routines.firstOrNull { it.name.lowercase() == needle }?.let { return it }
        val prefix = routines.filter { it.name.lowercase().startsWith(needle) }
        if (prefix.size == 1) return prefix.single()
        if (prefix.size > 1) return null
        val contains = routines.filter { needle in it.name.lowercase() }
        return contains.singleOrNull()
    }

    // ── Tool proposals ───────────────────────────────────────────────────

    private fun proposeTool(context: Context, goal: String): String {
        val proposal = ToolProposalComposer.compose(
            goal = goal,
            id = UUID.randomUUID().toString(),
            nowEpochMs = System.currentTimeMillis(),
        ) ?: return "Is kaam ko main surakshit steps mein nahi tod payi, Boss — " +
            "isliye jhootha tool bhi nahi banaungi. Kaam ko chhote steps mein bolo, " +
            "jaise \"tool banao jo khabar sunaye aur WhatsApp khole\"."
        val saved = MacroStore.save(context, proposal)
        status("Tool proposal drafted: ${saved.title}")
        val stepList = saved.steps.mapIndexed { i, s -> "${i + 1}. ${s.text}" }
            .joinToString(" ")
        val unmapped = if (saved.unmapped.isNotEmpty()) {
            " Ye hissa safe action mein nahi badla, isliye shamil nahi hai: " +
                saved.unmapped.joinToString("; ") + "."
        } else {
            ""
        }
        return "Ek prastaav banaya hai, Boss — abhi kuch chalaya nahi hai. " +
            "\"${saved.title}\" ye karega: $stepList. " +
            "Permissions: ${saved.permissions.joinToString(", ")}. " +
            "Risk: ${saved.risks.first()}$unmapped " +
            "Poora prastaav Settings → Routines & Tools mein dekho. " +
            "Manzoor ho to bolo \"prastaav approve karo\", warna \"prastaav reject karo\"."
    }

    private fun approveLatest(context: Context): String {
        val pending = MacroStore.latestPending(context)
            ?: return "Koi pending prastaav nahi hai, Boss. Pehle bolo \"ek naya tool banao jo …\"."
        return approve(context, pending)
    }

    /** The one approval path, shared by voice and the review screen. */
    fun approve(context: Context, proposal: ToolProposal): String {
        // Re-read from the store: a stale UI copy of an already-decided
        // proposal must not approve twice and create a duplicate routine.
        MacroStore.hydrate(context)
        val current = MacroStore.proposals.value.firstOrNull { it.id == proposal.id }
            ?: return "\"${proposal.title}\" prastaav ab list mein nahi hai, Boss — " +
                "kuch approve nahi kiya."
        val routine = ProposalGate.routineFor(
            current,
            routineId = UUID.randomUUID().toString(),
            nowEpochMs = System.currentTimeMillis(),
        ) ?: return "\"${proposal.title}\" prastaav approve nahi ho sakta — " +
            "ya to woh pehle se decide ho chuka hai, ya usme koi step nahi hai."
        val saved = IntelligenceStore.saveRoutine(context, routine)
        RoutineScheduler.schedule(context, saved)
        MacroStore.save(
            context,
            current.copy(
                status = ProposalStatus.APPROVED.name,
                routineId = saved.id,
            ),
        )
        status("Tool approved: ${saved.name}")
        val schedule = if (saved.scheduled) {
            " Har roz ${timeLabel(saved.hour, saved.minute)} par chalega."
        } else {
            " Bolna bas: \"${saved.name} wala routine chalao\"."
        }
        return "Manzoor, Boss. \"${saved.name}\" ab ek routine ban gaya hai " +
            "(${saved.steps.size} steps).$schedule Delete karna ho to bolo " +
            "\"${saved.name} routine delete karo\"."
    }

    private fun rejectLatest(context: Context): String {
        val pending = MacroStore.latestPending(context)
            ?: return "Koi pending prastaav nahi hai, Boss."
        return reject(context, pending)
    }

    fun reject(context: Context, proposal: ToolProposal): String {
        MacroStore.hydrate(context)
        val current = MacroStore.proposals.value.firstOrNull { it.id == proposal.id }
            ?: return "\"${proposal.title}\" prastaav ab list mein nahi hai, Boss."
        if (!ProposalGate.canReject(current)) {
            return "\"${proposal.title}\" prastaav pehle se decide ho chuka hai, Boss."
        }
        MacroStore.save(
            context,
            current.copy(status = ProposalStatus.REJECTED.name),
        )
        status("Tool proposal rejected: ${proposal.title}")
        return "Theek hai Boss, \"${proposal.title}\" prastaav reject kar diya. " +
            "Kuch banaya ya chalaya nahi gaya."
    }

    private fun listProposals(context: Context): String {
        MacroStore.hydrate(context)
        val pending = MacroStore.proposals.value
            .filter { it.proposalStatus == ProposalStatus.PENDING }
        if (pending.isEmpty()) return "Koi pending prastaav nahi hai, Boss."
        val list = pending.joinToString("; ") { "\"${it.title}\" (${it.steps.size} steps)" }
        return "Pending prastaav, Boss: $list. Settings → Routines & Tools mein " +
            "dekhkar approve ya reject karo, ya bolo \"prastaav approve karo\"."
    }

    // ── Assistant name ───────────────────────────────────────────────────

    /** Rename path shared by voice and Settings → Assistant name. */
    fun renameAssistant(context: Context, rawName: String): String {
        val saved = AssistantIdentity.rename(context, rawName)
            ?: return "\"$rawName\" naam ke roop mein nahi chalega, Boss — " +
                "ek ya do shabdon ka chhota naam rakho, jaise Zoya."
        // Persona prompt carries the name; rebuild it now so the next
        // conversation already uses the new name everywhere.
        runCatching { VoicePreferences.refreshPersonaPrompt(context) }
        // Wake-word keywords are built when the detector is created;
        // restarting the listening service (only if it was on) picks the
        // new phrase up without touching the user's toggle.
        runCatching { WakeWordListeningService.restartDetector(context) }
        status("Assistant renamed to $saved")
        return if (saved == AssistantIdentity.DEFAULT_NAME) {
            "Ho gaya Boss, mera naam wapas Iris hai. \"Wake up Iris\" bolo, main hazir."
        } else {
            "Ho gaya Boss, ab mera naam $saved hai — greeting, persona aur screen par " +
                "har jagah yahi dikhega. Ek seema saaf bol doon: \"Wake up $saved\" ki " +
                "pehchan \"Wake up Iris\" se kamzor ho sakti hai, isliye purana wala " +
                "hamesha chalega."
        }
    }

    private fun timeLabel(hour: Int, minute: Int): String {
        val h12 = when {
            hour == 0 -> 12
            hour > 12 -> hour - 12
            else -> hour
        }
        val suffix = if (hour < 12) "AM" else "PM"
        return "%d:%02d %s".format(h12, minute, suffix)
    }

    private fun status(text: String) {
        runCatching {
            AgentStatusRegistry.setBeat(
                AgentStatusRegistry.Beat(AgentStatusRegistry.Kind.DONE, text),
            )
        }
    }
}
