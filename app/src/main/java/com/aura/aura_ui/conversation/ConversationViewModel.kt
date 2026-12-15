package com.aura.aura_ui.conversation

import android.util.Log
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/**
 * Agent output entry for thinking/reasoning trace
 */
data class AgentOutput(
    val id: String = UUID.randomUUID().toString(),
    val agent: String,
    val output: String,
    val timestamp: Long = System.currentTimeMillis(),
)

data class TaskProgress(
    val goal: String,
    val tasks: List<String>,
    val current: Int,
    val total: Int,
    val isComplete: Boolean,
)

/** Lifecycle of a single on-device agent step (one tool call). */
enum class AgentStepStatus { RUNNING, DONE, FAILED }

/**
 * One step in the on-device agent's run, shown in the chat's agent-process timeline.
 * A step is created RUNNING when a tool starts and transitions to DONE/FAILED when it
 * finishes — so the UI shows the call and its outcome as one grouped entry (an "agent
 * feel"), not two flat log lines. Fed by [ConversationViewModel.startAgentStep] /
 * [completeAgentStep] / [failAgentStep] from the agent event stream.
 */
data class AgentStep(
    val id: String = UUID.randomUUID().toString(),
    val tool: String,
    val title: String,   // human verb, e.g. "Opening", "Seeing", "Checking"
    val detail: String,  // short args (RUNNING/DONE) or error (FAILED)
    val status: AgentStepStatus,
    val timestamp: Long = System.currentTimeMillis(),
)

/**
 * ViewModel managing conversation state and lifecycle
 */
class ConversationViewModel : ViewModel() {
    private val _state = MutableStateFlow(ConversationState())
    val state: StateFlow<ConversationState> = _state.asStateFlow()

    private val _messages = MutableStateFlow<List<ConversationMessage>>(emptyList())
    val messages: StateFlow<List<ConversationMessage>> = _messages.asStateFlow()

    /**
     * Render-isolation flows (v19): the in-flight streaming text on its own
     * flow, so a UI collecting only this recomposes just the live bubble per
     * delta instead of the whole message list / conversation state. The
     * bubble inside [messages] is still updated for existing collectors.
     * Null = no streaming turn on that side.
     */
    private val _streamingUserText = MutableStateFlow<String?>(null)
    val streamingUserText: StateFlow<String?> = _streamingUserText.asStateFlow()
    private val _streamingAiText = MutableStateFlow<String?>(null)
    val streamingAiText: StateFlow<String?> = _streamingAiText.asStateFlow()
    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    // IDs of in-progress streaming bubbles (updated in place as words arrive)
    private var streamingUserMessageId: String? = null
    private var streamingAiMessageId: String? = null

    // Agent outputs for "thinking" trace - shows agent pipeline activity
    private val _agentOutputs = MutableStateFlow<List<AgentOutput>>(emptyList())
    val agentOutputs: StateFlow<List<AgentOutput>> = _agentOutputs.asStateFlow()
    
    // Latest agent output for animated toast display
    private val _latestAgentOutput = MutableStateFlow<AgentOutput?>(null)
    val latestAgentOutput: StateFlow<AgentOutput?> = _latestAgentOutput.asStateFlow()

    companion object {
        private const val TAG = "ConversationViewModel"
        private const val MAX_AGENT_OUTPUTS = 50 // Keep last 50 agent outputs
        // Long-conversation bound: an all-day session must not grow the list
        // (and every per-delta copy of it) without limit.
        private const val MAX_MESSAGES = 1000
        private const val DUPLICATE_SUPPRESSION_WINDOW_MS = 6000L
    }

    private fun normalizeTranscript(text: String): String =
        text.trim().lowercase().replace(Regex("\\s+"), " ")

    /** Atomic append with the long-conversation cap (oldest drop first). */
    private fun appendMessage(message: ConversationMessage) {
        _messages.update { (it + message).takeLast(MAX_MESSAGES) }
    }

    /**
     * Replace one bubble by id, searching from the end (the streaming bubble
     * is virtually always last, so a per-delta update stays O(1)-ish instead
     * of mapping the whole history). Returns false when the id is gone.
     */
    private fun replaceMessage(id: String, transform: (ConversationMessage) -> ConversationMessage): Boolean {
        var found = false
        _messages.update { list ->
            val idx = list.indexOfLast { it.id == id }
            if (idx < 0) {
                list
            } else {
                found = true
                val old = list[idx]
                val new = transform(old)
                if (new == old) list else list.toMutableList().also { it[idx] = new }
            }
        }
        return found
    }

    private fun shouldSuppressDuplicateFinalMessage(text: String, isUser: Boolean): Boolean {
        val normalized = normalizeTranscript(text)
        val now = System.currentTimeMillis()
        val lastFinal = _messages.value
            .asReversed()
            .firstOrNull { it.isUser == isUser && !it.isStreaming }
            ?: return false

        val sameText = normalizeTranscript(lastFinal.text) == normalized
        val withinWindow = (now - lastFinal.timestamp) <= DUPLICATE_SUPPRESSION_WINDOW_MS
        return sameText && withinWindow
    }

    /**
     * Initialize a new conversation session
     */
    fun startSession(sessionId: String = UUID.randomUUID().toString()) {
        Log.d(TAG, "Starting conversation session: $sessionId")
        streamingUserMessageId = null
        streamingAiMessageId = null
        _streamingUserText.value = null
        _streamingAiText.value = null
        _partialTranscript.value = ""
        _state.update {
            it.copy(
                sessionId = sessionId,
                conversationState = ConversationPhase.IDLE,
                isActive = true,
                error = null,
                connectionStatus = null,
            )
        }
        _messages.value = emptyList()
    }

    /**
     * Update conversation phase
     */
    fun updatePhase(phase: ConversationPhase) {
        if (_state.value.conversationState == phase) return
        _state.update { it.copy(conversationState = phase) }
    }

    /** Build 3: set/clear the resumable-run offer shown as a chip on the resting overlay. */
    fun setResumeOffer(offer: com.aura.aura_ui.agent.ledger.ResumeOffer?) {
        _state.update { it.copy(resumeOffer = offer) }
    }

    /**
     * Add user transcript
     */
    fun addUserMessage(transcript: String) {
        if (transcript.isBlank()) return
        // Synchronous + atomic (v19): mutations used to mix viewModelScope
        // launches with direct writes, so a sync finalize could overtake a
        // queued streaming update and resurrect a stuck streaming bubble.
        if (shouldSuppressDuplicateFinalMessage(transcript, isUser = true)) return
        appendMessage(
            ConversationMessage(text = transcript, isUser = true, timestamp = System.currentTimeMillis()),
        )
    }

    /**
     * Add a user bubble synchronously and return its id, so the caller can later
     * mark it SENT/ERROR when the transport actually accepts or drops it. The
     * async [addUserMessage] cannot do that — a typed Live/backend message that
     * died in a reconnect used to vanish with no bubble and no error at all.
     * A duplicate-suppressed repeat returns the existing bubble's id (and
     * refreshes its status) instead of adding a second copy.
     */
    fun addUserMessageTracked(
        transcript: String,
        status: MessageStatus = MessageStatus.SENDING,
    ): String? {
        if (transcript.isBlank()) return null
        if (shouldSuppressDuplicateFinalMessage(transcript, isUser = true)) {
            val existing = _messages.value.asReversed()
                .firstOrNull { it.isUser && !it.isStreaming }
            if (existing != null) {
                markMessageStatus(existing.id, status)
                return existing.id
            }
        }
        val message = ConversationMessage(
            text = transcript,
            isUser = true,
            timestamp = System.currentTimeMillis(),
            status = status,
        )
        appendMessage(message)
        return message.id
    }

    /** Update one bubble's delivery status (SENDING → SENT, or ERROR when dropped). */
    fun markMessageStatus(messageId: String?, status: MessageStatus) {
        if (messageId == null) return
        replaceMessage(messageId) { if (it.status != status) it.copy(status = status) else it }
    }

    /**
     * Lock any in-progress streaming bubbles in place without changing their
     * text. For a link that died mid-turn: the partial bubble the user already
     * saw stays, but it must stop being "streaming" or the next turn's text
     * appends into the dead turn's bubble.
     */
    fun finalizeInterruptedStreaming() {
        val userId = streamingUserMessageId
        val aiId = streamingAiMessageId
        streamingUserMessageId = null
        streamingAiMessageId = null
        _streamingUserText.value = null
        _streamingAiText.value = null
        if (userId == null && aiId == null) return
        _messages.update { list ->
            list.map {
                if ((it.id == userId || it.id == aiId) && it.isStreaming) it.copy(isStreaming = false) else it
            }
        }
    }

    /**
     * Add assistant response
     */
    fun addAssistantMessage(response: String) {
        if (response.isBlank()) return
        if (shouldSuppressDuplicateFinalMessage(response, isUser = false)) return
        appendMessage(
            ConversationMessage(text = response, isUser = false, timestamp = System.currentTimeMillis()),
        )
    }

    /**
     * Start or update a streaming user message bubble (grows in place as words arrive).
     * Call with each partial transcript fragment; the same bubble is updated each time.
     */
    fun startOrUpdateStreamingUserMessage(text: String) {
        if (text.isBlank()) return
        if (_streamingUserText.value == text && streamingUserMessageId != null) return
        _streamingUserText.value = text
        val id = streamingUserMessageId
        val updated = id != null && replaceMessage(id) {
            if (it.text != text) it.copy(text = text, isStreaming = true) else it
        }
        if (!updated) {
            // No bubble yet — or it was deleted/cleared under us; (re)create
            // instead of mapping over a list that no longer holds the id
            // (the old code lost every later delta that way).
            val newId = UUID.randomUUID().toString()
            streamingUserMessageId = newId
            appendMessage(ConversationMessage(id = newId, text = text, isUser = true, isStreaming = true))
        }
    }

    /**
     * Finalize the in-progress streaming user bubble with the definitive transcript text.
     * If no streaming bubble exists, adds a normal message instead.
     */
    fun finalizeStreamingUserMessage(text: String) {
        if (text.isBlank()) return
        val id = streamingUserMessageId
        streamingUserMessageId = null
        _streamingUserText.value = null
        if (shouldSuppressDuplicateFinalMessage(text, isUser = true)) {
            // Drop the streaming copy: the identical final bubble already
            // exists. Leaving it (old behaviour) stranded an isStreaming
            // bubble forever.
            if (id != null) _messages.update { list -> list.filter { it.id != id } }
            return
        }
        val updated = id != null && replaceMessage(id) { it.copy(text = text, isStreaming = false) }
        if (!updated) appendMessage(ConversationMessage(text = text, isUser = true))
    }

    /** Start or update a streaming AI message bubble (grows in place as words arrive). */
    fun startOrUpdateStreamingAiMessage(text: String) {
        if (text.isBlank()) return
        if (_streamingAiText.value == text && streamingAiMessageId != null) return
        _streamingAiText.value = text
        val id = streamingAiMessageId
        val updated = id != null && replaceMessage(id) {
            if (it.text != text) it.copy(text = text, isStreaming = true) else it
        }
        if (!updated) {
            val newId = UUID.randomUUID().toString()
            streamingAiMessageId = newId
            appendMessage(ConversationMessage(id = newId, text = text, isUser = false, isStreaming = true))
        }
    }

    /**
     * Finalize the in-progress streaming AI bubble with the definitive transcript text.
     * If no streaming bubble exists, adds a normal message instead.
     */
    fun finalizeStreamingAiMessage(text: String) {
        if (text.isBlank()) return
        val id = streamingAiMessageId
        streamingAiMessageId = null
        _streamingAiText.value = null
        if (shouldSuppressDuplicateFinalMessage(text, isUser = false)) {
            if (id != null) _messages.update { list -> list.filter { it.id != id } }
            return
        }
        val updated = id != null && replaceMessage(id) { it.copy(text = text, isStreaming = false) }
        if (!updated) appendMessage(ConversationMessage(text = text, isUser = false))
    }

    /**
     * Cancel any in-progress streaming bubbles (e.g. on barge-in or session end).
     * Removes partial-only messages; keeps finalized ones.
     */
    fun cancelStreamingMessages() {
        val userIdToRemove = streamingUserMessageId
        val aiIdToRemove = streamingAiMessageId
        streamingUserMessageId = null
        streamingAiMessageId = null
        _streamingUserText.value = null
        _streamingAiText.value = null
        if (userIdToRemove != null || aiIdToRemove != null) {
            _messages.update { list ->
                list.filter { it.id != userIdToRemove && it.id != aiIdToRemove }
            }
        }
    }

    /**
     * Update partial transcript (live preview)
     */
    fun updatePartialTranscript(text: String) {
        if (_partialTranscript.value == text) return
        _partialTranscript.value = text
        _state.update { it.copy(partialTranscript = text) }
        // v29: publish for the Flow Bar live caption.
        com.aura.aura_ui.services.VoiceStatusRegistry.setCaption(text)
    }

    /**
     * Set error state
     */
    fun setError(error: String) {
        Log.e(TAG, "Error state set (${error.length} chars)")
        _state.update { it.copy(error = error, conversationState = ConversationPhase.ERROR) }
    }

    /**
     * Clear error (and any transient connection status riding with it).
     */
    fun clearError() {
        if (_state.value.error == null && _state.value.connectionStatus == null) return
        _state.update { it.copy(error = null, connectionStatus = null) }
    }

    /**
     * Transient connection status the user can actually see ("Connecting…",
     * "Reconnecting…", "Queued…"). Separate from [ConversationState.error]:
     * a reconnect in flight is not an error state and must not flip the phase
     * to ERROR, but silence while the link is dead reads as "AURA atak gayi".
     * Null clears it. Never set this to something that is not really happening.
     */
    fun setConnectionStatus(status: String?) {
        if (_state.value.connectionStatus == status) return
        _state.update { it.copy(connectionStatus = status) }
    }

    /**
     * End conversation session
     */
    fun endSession() {
        // Lock any streaming bubble: leaving it streaming let the NEXT
        // session's deltas append into the dead session's bubble.
        finalizeInterruptedStreaming()
        _state.update {
            it.copy(isActive = false, conversationState = ConversationPhase.IDLE, connectionStatus = null)
        }
    }

    /**
     * Reset to idle state
     */
    fun resetToIdle() {
        finalizeInterruptedStreaming()
        _partialTranscript.value = ""
        com.aura.aura_ui.services.VoiceStatusRegistry.setCaption("")
        _state.update {
            it.copy(
                conversationState = ConversationPhase.IDLE,
                partialTranscript = "",
                error = null,
                connectionStatus = null,
            )
        }
    }

    /**
     * Update server connection status
     */
    fun updateServerConnection(isConnected: Boolean) {
        if (_state.value.isServerConnected != isConnected) {
            _state.update { it.copy(isServerConnected = isConnected) }
        }
    }

    /**
     * Delete a message by ID
     */
    fun deleteMessage(messageId: String) {
        if (messageId == streamingUserMessageId) {
            streamingUserMessageId = null; _streamingUserText.value = null
        }
        if (messageId == streamingAiMessageId) {
            streamingAiMessageId = null; _streamingAiText.value = null
        }
        _messages.update { list -> list.filter { it.id != messageId } }
    }

    /**
     * Clear all messages in conversation
     */
    fun clearAllMessages() {
        streamingUserMessageId = null
        streamingAiMessageId = null
        _streamingUserText.value = null
        _streamingAiText.value = null
        _messages.value = emptyList()
    }

    /**
     * Update processing context (what AURA is doing)
     */
    fun updateProcessingContext(context: String) {
        _state.update { it.copy(processingContext = context) }
    }

    /**
     * Update suggested commands
     */
    fun updateSuggestedCommands(commands: List<String>) {
        _state.update { it.copy(suggestedCommands = commands) }
    }

    /**
     * Add to recent commands (max 5)
     */
    fun addRecentCommand(command: String) {
        _state.update {
            it.copy(recentCommands = (listOf(command) + it.recentCommands.filter { c -> c != command }).take(5))
        }
    }
    
    /**
     * Add agent output to thinking trace
     * Shows real-time agent activity during command execution
     */
    fun addAgentOutput(agent: String, output: String) {
        val agentOutput = AgentOutput(
            agent = agent,
            output = output,
            timestamp = System.currentTimeMillis()
        )
        
        // Update latest for animated toast
        _latestAgentOutput.value = agentOutput
        
        _agentOutputs.update { (it + agentOutput).takeLast(MAX_AGENT_OUTPUTS) }
    }
    
    /**
     * Clear agent outputs (call when new command starts)
     */
    fun clearAgentOutputs() {
        _agentOutputs.value = emptyList()
        _latestAgentOutput.value = null
        _taskProgress.value = null
        Log.d(TAG, "Agent outputs cleared")
    }

    // ── On-device agent step timeline ────────────────────────────────────────
    private val _agentSteps = MutableStateFlow<List<AgentStep>>(emptyList())
    val agentSteps: StateFlow<List<AgentStep>> = _agentSteps.asStateFlow()

    /** A tool call started → append a RUNNING step. */
    fun startAgentStep(tool: String, title: String, detail: String) {
        val step = AgentStep(
            tool = tool, title = title, detail = detail, status = AgentStepStatus.RUNNING,
        )
        _agentSteps.update { (it + step).takeLast(MAX_AGENT_OUTPUTS) }
    }

    /** The most recent RUNNING step for [tool] finished successfully. */
    fun completeAgentStep(tool: String, detail: String) {
        _agentSteps.update { markLatestRunning(it, tool, AgentStepStatus.DONE, detail) }
    }

    /** The most recent RUNNING step for [tool] failed. */
    fun failAgentStep(tool: String, detail: String) {
        _agentSteps.update { markLatestRunning(it, tool, AgentStepStatus.FAILED, detail) }
    }

    /** Transition the latest RUNNING step for [tool] (agent runs tools sequentially). */
    private fun markLatestRunning(
        list: List<AgentStep>,
        tool: String,
        status: AgentStepStatus,
        detail: String,
    ): List<AgentStep> {
        val idx = list.indexOfLast { it.tool == tool && it.status == AgentStepStatus.RUNNING }
        if (idx < 0) return list
        return list.toMutableList().also { mutable ->
            val prev = mutable[idx]
            mutable[idx] = prev.copy(status = status, detail = detail.ifBlank { prev.detail })
        }
    }

    /** Clear the step timeline (call when a new command starts). */
    fun clearAgentSteps() {
        _agentSteps.value = emptyList()
    }
    
    // Task progress state for skeleton steps display
    private val _taskProgress = MutableStateFlow<TaskProgress?>(null)
    val taskProgress: StateFlow<TaskProgress?> = _taskProgress.asStateFlow()
    
    /**
     * Update task progress (skeleton steps from planner)
     */
    fun updateTaskProgress(goal: String, tasks: List<String>, current: Int, total: Int, isComplete: Boolean) {
        _taskProgress.value = TaskProgress(goal, tasks, current, total, isComplete)
    }
    
    /**
     * Dismiss latest agent output (after animation completes)
     */
    fun dismissLatestAgentOutput() {
        _latestAgentOutput.value = null
    }

    override fun onCleared() {
        super.onCleared()
        Log.d(TAG, "ViewModel cleared")
    }
}

/**
 * Conversation state data class
 */
data class ConversationState(
    val sessionId: String? = null,
    val conversationState: ConversationPhase = ConversationPhase.IDLE,
    val isActive: Boolean = false,
    val partialTranscript: String = "",
    val error: String? = null,
    // Transient, user-visible connection status ("Reconnecting…"). See
    // ConversationViewModel.setConnectionStatus. Null = nothing to report.
    val connectionStatus: String? = null,
    val isServerConnected: Boolean = false,
    val processingContext: String = "",
    val suggestedCommands: List<String> = listOf(
        "Open camera",
        "Turn on WiFi",
        "What's on screen?"
    ),
    val recentCommands: List<String> = emptyList(),
    // Build 3: a persisted interrupted run worth resuming, surfaced as a chip. Null = no offer.
    val resumeOffer: com.aura.aura_ui.agent.ledger.ResumeOffer? = null,
)

/**
 * Conversation phases matching backend states
 */
enum class ConversationPhase {
    IDLE, // Ready to start
    LISTENING, // Capturing audio
    THINKING, // Processing backend request
    RESPONDING, // Playing audio response
    ERROR, // Error state
}

/**
 * Conversation message model with enhanced properties
 */
data class ConversationMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val text: String,
    val isUser: Boolean,
    val timestamp: Long = System.currentTimeMillis(),
    val isPartial: Boolean = false,
    val isStreaming: Boolean = false,
    val status: MessageStatus = MessageStatus.SENT,
) {
    /**
     * Format timestamp as relative time string
     */
    fun getRelativeTime(): String {
        val now = System.currentTimeMillis()
        val diff = now - timestamp
        
        return when {
            diff < 60_000 -> "Just now"
            diff < 3600_000 -> "${diff / 60_000}m ago"
            diff < 86400_000 -> "${diff / 3600_000}h ago"
            else -> "${diff / 86400_000}d ago"
        }
    }
}

/**
 * Message delivery status
 */
enum class MessageStatus {
    SENDING,
    SENT,
    DELIVERED,
    ERROR
}
