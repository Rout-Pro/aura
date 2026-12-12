package com.aura.aura_ui.core6

import kotlinx.serialization.Serializable
import java.io.File
import java.security.MessageDigest

// ============================================================================
// Verification Engine — checks that claimed work actually happened.
//
// Rules:
//   - Output must exist (non-blank text, or a real non-empty file).
//   - File integrity: size > 0 and, when a hash was recorded at creation,
//     the file still hashes to the same SHA-256.
//   - Research/document answers must carry sources.
//   - Missing steps (never ran, skipped, failed) are detected from the plan.
//   - Confidence is verified-steps / total-steps with limitations listed.
//   - UNVERIFIED IS NEVER SUCCESS: a step without a passing check cannot
//     contribute to a Completed verdict, whatever the runner claimed.
// ============================================================================

@Serializable
enum class VerificationVerdict {
    /** Every step ran and passed its check. */
    Verified,

    /** Some steps verified, some did not — partial work, said plainly. */
    PartiallyVerified,

    /** Nothing could be verified. Never present this as success. */
    Unverified,

    /** Checks ran and found concrete failures (missing/corrupt output). */
    Failed,
}

@Serializable
data class StepVerification(
    val stepId: String,
    val title: String,
    val passed: Boolean,
    /** Human-readable check lines, e.g. "Output exists (412 chars)". */
    val checks: List<String> = emptyList(),
    val problems: List<String> = emptyList(),
)

@Serializable
data class VerificationReport(
    val planId: String,
    val verdict: VerificationVerdict,
    val steps: List<StepVerification> = emptyList(),
    /** verified steps / total steps, 0.0–1.0. Real counts only. */
    val confidence: Double = 0.0,
    val limitations: List<String> = emptyList(),
    val checkedAtEpochMs: Long = 0L,
) {
    val verifiedStepIds: Set<String>
        get() = steps.filter { it.passed }.map { it.stepId }.toSet()
}

/** Extra condition a caller can attach to a step's output. */
sealed interface OutputCondition {
    data class ContainsText(val needle: String) : OutputCondition
    data class MinLength(val chars: Int) : OutputCondition
    data class MinSources(val count: Int) : OutputCondition
    data class FileAtLeastBytes(val bytes: Long) : OutputCondition
}

object VerificationEngine {

    /**
     * Verify a whole plan against the outputs its runner produced.
     * [conditions] optionally adds per-step output conditions by step id.
     * The final QA step itself is verified by "all other steps checked" —
     * it cannot pass while an earlier step is missing.
     */
    fun verifyPlan(
        plan: ExecutionPlan,
        outputs: Map<String, StepOutput>,
        nowEpochMs: Long,
        conditions: Map<String, List<OutputCondition>> = emptyMap(),
        fileExists: (String) -> Boolean = { path -> File(path).isFile },
        fileSize: (String) -> Long = { path -> File(path).length() },
        fileSha256: (String) -> String? = { path -> sha256Hex(File(path)) },
    ): VerificationReport {
        val workSteps = plan.steps.filter { it.specialist != SpecialistId.QA }
        val results = mutableListOf<StepVerification>()
        val limitations = mutableListOf<String>()

        for (step in workSteps) {
            results += verifyStep(
                step = step,
                output = outputs[step.id],
                conditions = conditions[step.id].orEmpty(),
                fileExists = fileExists,
                fileSize = fileSize,
                fileSha256 = fileSha256,
            )
        }

        // QA step passes only when every work step was actually checked and
        // passed; a missing step makes QA fail too (no rubber-stamping).
        plan.steps.filter { it.specialist == SpecialistId.QA }.forEach { qa ->
            val missing = workSteps.filter { outputs[it.id] == null }
            val failed = results.filter { !it.passed }
            val passed = qa.state == StepState.Completed &&
                missing.isEmpty() && failed.isEmpty()
            results += StepVerification(
                stepId = qa.id,
                title = qa.title,
                passed = passed,
                checks = listOf(
                    "Checked ${results.size} step(s): " +
                        "${results.count { it.passed }} passed, ${failed.size} did not.",
                ),
                problems = buildList {
                    if (qa.state != StepState.Completed) {
                        add("QA review did not run (state: ${qa.state}).")
                    }
                    if (missing.isNotEmpty()) {
                        add(
                            "Missing output for: " +
                                missing.joinToString { it.title },
                        )
                    }
                },
            )
        }

        val total = plan.steps.size
        val passedCount = results.count { it.passed }
        val confidence = if (total == 0) 0.0 else passedCount.toDouble() / total

        if (workSteps.any { it.verification == VerificationRequirement.UserVisibleResult }) {
            limitations += "Phone-action steps are verified from the executor's " +
                "on-screen confirmation, not by re-opening the app."
        }
        if (results.any { r -> r.problems.any { "source" in it.lowercase() } }) {
            limitations += "Some answers have no sources attached, so their " +
                "facts are unverified."
        }
        if (plan.steps.any { it.isBlocked }) {
            limitations += "NOT CONFIGURED steps could not run at all; " +
                "configure the provider and retry."
        }

        val verdict = when {
            total == 0 -> VerificationVerdict.Unverified
            passedCount == total -> VerificationVerdict.Verified
            passedCount == 0 &&
                results.any { it.problems.isNotEmpty() } &&
                outputs.isNotEmpty() -> VerificationVerdict.Failed
            passedCount == 0 -> VerificationVerdict.Unverified
            else -> VerificationVerdict.PartiallyVerified
        }

        return VerificationReport(
            planId = plan.id,
            verdict = verdict,
            steps = results,
            confidence = confidence,
            limitations = limitations,
            checkedAtEpochMs = nowEpochMs,
        )
    }

    /** Verify one step's output against its declared requirement. */
    fun verifyStep(
        step: PlanStep,
        output: StepOutput?,
        conditions: List<OutputCondition> = emptyList(),
        fileExists: (String) -> Boolean = { path -> File(path).isFile },
        fileSize: (String) -> Long = { path -> File(path).length() },
        fileSha256: (String) -> String? = { path -> sha256Hex(File(path)) },
    ): StepVerification {
        val checks = mutableListOf<String>()
        val problems = mutableListOf<String>()

        if (step.state != StepState.Completed) {
            problems += when (step.state) {
                StepState.Failed ->
                    "Step failed: ${step.failureMessage.ifBlank { "no reason recorded" }}"
                StepState.Skipped -> "Step was skipped and never ran."
                StepState.Cancelled -> "Step was cancelled before finishing."
                else -> "Step has not completed (state: ${step.state})."
            }
            return StepVerification(step.id, step.title, false, checks, problems)
        }
        if (output == null) {
            problems += "Step claims completion but produced no output — unverified."
            return StepVerification(step.id, step.title, false, checks, problems)
        }

        // Output exists: real text or a real file. Blank is not success.
        val hasText = output.text.isNotBlank()
        val hasFile = output.filePath.isNotBlank()
        when {
            hasText -> checks += "Output exists (${output.text.length} chars)."
            hasFile -> checks += "Output file recorded: ${output.filePath}"
            else -> problems += "Output is empty — nothing was produced."
        }

        if (hasFile) {
            when {
                !fileExists(output.filePath) ->
                    problems += "Output file is missing: ${output.filePath}"
                fileSize(output.filePath) <= 0L ->
                    problems += "Output file is empty (0 bytes): ${output.filePath}"
                else -> {
                    checks += "File exists (${fileSize(output.filePath)} bytes)."
                    if (output.fileSha256.isNotBlank()) {
                        val actual = fileSha256(output.filePath)
                        if (actual == null) {
                            problems += "Could not read the output file to check integrity."
                        } else if (!actual.equals(output.fileSha256, ignoreCase = true)) {
                            problems += "File integrity check failed: content changed " +
                                "since it was created."
                        } else {
                            checks += "File integrity OK (SHA-256 matches)."
                        }
                    }
                }
            }
        } else if (step.verification == VerificationRequirement.FileIntegrity) {
            problems += "This step must produce a file, but no file was recorded."
        }

        if (step.verification == VerificationRequirement.SourcesRequired) {
            if (output.sources.isEmpty()) {
                problems += "No sources attached — facts in this answer are unverified."
            } else {
                checks += "${output.sources.size} source(s) attached."
            }
        }

        for (condition in conditions) {
            when (condition) {
                is OutputCondition.ContainsText ->
                    if (condition.needle.lowercase() in output.text.lowercase()) {
                        checks += "Output contains \"${condition.needle}\"."
                    } else {
                        problems += "Output does not contain \"${condition.needle}\"."
                    }
                is OutputCondition.MinLength ->
                    if (output.text.length >= condition.chars) {
                        checks += "Output length OK (${output.text.length} ≥ ${condition.chars})."
                    } else {
                        problems += "Output too short (${output.text.length} < ${condition.chars} chars)."
                    }
                is OutputCondition.MinSources ->
                    if (output.sources.size >= condition.count) {
                        checks += "Sources OK (${output.sources.size} ≥ ${condition.count})."
                    } else {
                        problems += "Only ${output.sources.size} source(s), " +
                            "need at least ${condition.count}."
                    }
                is OutputCondition.FileAtLeastBytes -> {
                    val size = if (hasFile && fileExists(output.filePath)) {
                        fileSize(output.filePath)
                    } else {
                        0L
                    }
                    if (size >= condition.bytes) {
                        checks += "File size OK ($size ≥ ${condition.bytes} bytes)."
                    } else {
                        problems += "File too small ($size < ${condition.bytes} bytes)."
                    }
                }
            }
        }

        return StepVerification(
            stepId = step.id,
            title = step.title,
            passed = problems.isEmpty(),
            checks = checks,
            problems = problems,
        )
    }

    /** SHA-256 hex of a file, or null when it cannot be read. */
    fun sha256Hex(file: File): String? = runCatching {
        if (!file.isFile) return null
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8_192)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()
}
