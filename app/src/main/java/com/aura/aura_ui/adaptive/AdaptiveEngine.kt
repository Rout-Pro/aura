package com.aura.aura_ui.adaptive

/**
 * Adaptive Intelligence Engine: learns patterns from task outcomes and
 * user feedback, turns them into improvement proposals, and applies a
 * proposal ONLY after explicit user approval. No approval = no change.
 */
class AdaptiveEngine(
    initialConfig: Map<String, String> = emptyMap(),
    private val repeatedErrorThreshold: Int = 3,
    private val successThreshold: Int = 3,
) {
    private val outcomes = mutableListOf<TaskOutcome>()
    private val proposals = linkedMapOf<String, ImprovementProposal>()
    private val configHistory = mutableListOf(
        AdaptiveConfigVersion(version = 1, values = initialConfig, note = "initial"),
    )
    private var proposalSeq = 0

    val currentConfig: AdaptiveConfigVersion get() = configHistory.last()
    fun configHistory(): List<AdaptiveConfigVersion> = configHistory.toList()
    fun outcomes(): List<TaskOutcome> = outcomes.toList()
    fun proposals(): List<ImprovementProposal> = proposals.values.toList()

    fun recordOutcome(outcome: TaskOutcome) { outcomes += outcome }

    // ── Pattern detection (deterministic, evidence-linked) ────────────────
    fun detectPatterns(): List<DetectedPattern> {
        val patterns = mutableListOf<DetectedPattern>()

        // Repeated errors: same error signature at/over threshold.
        outcomes.filter { it.status == OutcomeStatus.FAILED && it.errorSignature.isNotBlank() }
            .groupBy { it.errorSignature }
            .filterValues { it.size >= repeatedErrorThreshold }
            .forEach { (sig, hits) ->
                patterns += DetectedPattern(
                    id = "pat-err-$sig", kind = PatternKind.REPEATED_ERROR,
                    summary = "Error '$sig' repeated ${hits.size} times",
                    evidenceOutcomeIds = hits.map { it.id }, occurrences = hits.size,
                    claim = LabelledClaim(
                        "Error '$sig' occurred ${hits.size} times in recorded outcomes",
                        ClaimLabel.VERIFIED_FACT, source = "task outcomes"),
                )
            }

        // Successful workflows: verified successes for a task kind.
        outcomes.filter { it.countsAsComplete }
            .groupBy { it.taskKind }
            .filterValues { it.size >= successThreshold }
            .forEach { (kind, hits) ->
                patterns += DetectedPattern(
                    id = "pat-ok-$kind", kind = PatternKind.SUCCESSFUL_WORKFLOW,
                    summary = "'$kind' succeeded and verified ${hits.size} times",
                    evidenceOutcomeIds = hits.map { it.id }, occurrences = hits.size,
                    claim = LabelledClaim(
                        "'$kind' has ${hits.size} verified successes",
                        ClaimLabel.VERIFIED_FACT, source = "task outcomes"),
                )
            }

        // Inefficient patterns: same kind, many more steps than its best run.
        outcomes.filter { it.stepsTaken > 0 }.groupBy { it.taskKind }.forEach { (kind, hits) ->
            if (hits.size < 3) return@forEach
            val best = hits.minOf { it.stepsTaken }
            val slow = hits.filter { it.stepsTaken >= best * 2 && it.stepsTaken > best }
            if (slow.size >= 2) {
                patterns += DetectedPattern(
                    id = "pat-slow-$kind", kind = PatternKind.INEFFICIENT_PATTERN,
                    summary = "'$kind' often takes >=2x the steps of its best run ($best)",
                    evidenceOutcomeIds = slow.map { it.id }, occurrences = slow.size,
                    claim = LabelledClaim(
                        "'$kind' may have an inefficient path; best run used $best steps",
                        ClaimLabel.AI_CONCLUSION, source = "step counts", confidence = 0.6),
                )
            }
        }

        // Better tool/agent selection: same kind, one tool clearly more reliable.
        outcomes.groupBy { it.taskKind }.forEach { (kind, hits) ->
            val byTool = hits.groupBy { it.toolOrAgent }
                .filterValues { it.size >= 2 }
            if (byTool.size < 2) return@forEach
            val rates = byTool.mapValues { (_, v) ->
                v.count { it.countsAsComplete }.toDouble() / v.size
            }
            val best = rates.maxByOrNull { it.value } ?: return@forEach
            val worst = rates.minByOrNull { it.value } ?: return@forEach
            if (best.value - worst.value >= 0.5) {
                patterns += DetectedPattern(
                    id = "pat-tool-$kind", kind = PatternKind.BETTER_TOOL_SELECTION,
                    summary = "For '$kind', '${best.key}' verified-success rate " +
                        "${(best.value * 100).toInt()}% vs '${worst.key}' ${(worst.value * 100).toInt()}%",
                    evidenceOutcomeIds = hits.map { it.id }, occurrences = hits.size,
                    claim = LabelledClaim(
                        "Prefer '${best.key}' for '$kind' based on recorded outcomes",
                        ClaimLabel.AI_CONCLUSION, source = "task outcomes", confidence = 0.7),
                )
            }
        }

        // Negative feedback clusters.
        outcomes.filter { it.userFeedback < 0 }.groupBy { it.taskKind }
            .filterValues { it.size >= 2 }
            .forEach { (kind, hits) ->
                patterns += DetectedPattern(
                    id = "pat-fb-$kind", kind = PatternKind.NEGATIVE_FEEDBACK_CLUSTER,
                    summary = "User gave negative feedback on '$kind' ${hits.size} times",
                    evidenceOutcomeIds = hits.map { it.id }, occurrences = hits.size,
                    claim = LabelledClaim(
                        "User disliked '$kind' results ${hits.size} times",
                        ClaimLabel.USER_PREFERENCE, source = "user feedback"),
                )
            }
        return patterns
    }

    // ── Proposal lifecycle with a hard approval gate ──────────────────────
    fun proposeFromPattern(
        pattern: DetectedPattern,
        configChanges: Map<String, String>,
        expectedBenefit: String,
        risk: String,
        nowEpochMs: Long = 0L,
    ): ImprovementProposal {
        require(configChanges.isNotEmpty()) { "proposal must describe a change" }
        val proposal = ImprovementProposal(
            id = "prop-${++proposalSeq}",
            title = "Improve: ${pattern.summary}",
            rationale = pattern.claim.render(),
            basedOnPatternIds = listOf(pattern.id),
            configChanges = configChanges,
            expectedBenefit = expectedBenefit, risk = risk,
            createdAtEpochMs = nowEpochMs,
        )
        proposals[proposal.id] = proposal
        return proposal
    }

    fun approve(proposalId: String, nowEpochMs: Long = 0L): ImprovementProposal =
        decide(proposalId, ProposalStatus.APPROVED, nowEpochMs)

    fun reject(proposalId: String, nowEpochMs: Long = 0L): ImprovementProposal =
        decide(proposalId, ProposalStatus.REJECTED, nowEpochMs)

    private fun decide(id: String, to: ProposalStatus, now: Long): ImprovementProposal {
        val p = proposals[id] ?: throw IllegalArgumentException("unknown proposal $id")
        check(p.status == ProposalStatus.PENDING_APPROVAL) {
            "proposal $id already decided (${p.status})"
        }
        val updated = p.copy(status = to, decidedAtEpochMs = now)
        proposals[id] = updated
        return updated
    }

    /**
     * THE GATE: configuration changes only for an APPROVED proposal.
     * Returns the new config version, or null (and changes nothing) when
     * the proposal is pending/rejected/unknown.
     */
    fun applyProposal(proposalId: String, nowEpochMs: Long = 0L): AdaptiveConfigVersion? {
        val p = proposals[proposalId] ?: return null
        if (p.status != ProposalStatus.APPROVED) return null
        val next = AdaptiveConfigVersion(
            version = currentConfig.version + 1,
            values = currentConfig.values + p.configChanges,
            appliedFromProposalId = p.id, atEpochMs = nowEpochMs,
            note = p.title,
        )
        configHistory += next
        proposals[proposalId] = p.copy(status = ProposalStatus.APPLIED)
        return next
    }

    /** Roll back to any earlier config version (kept in history). */
    fun rollbackTo(version: Int, nowEpochMs: Long = 0L): AdaptiveConfigVersion? {
        val target = configHistory.firstOrNull { it.version == version } ?: return null
        if (target.version == currentConfig.version) return currentConfig
        val restored = AdaptiveConfigVersion(
            version = currentConfig.version + 1,
            values = target.values,
            appliedFromProposalId = target.appliedFromProposalId,
            atEpochMs = nowEpochMs, note = "rollback to v$version",
        )
        configHistory += restored
        return restored
    }
}
