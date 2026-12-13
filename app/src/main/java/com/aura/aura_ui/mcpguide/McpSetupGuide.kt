package com.aura.aura_ui.mcpguide

/**
 * MCP / PC saathi — phone-side setup diagnosis (Iris v18).
 *
 * The on-device MCP server, PIN pairing and the step-by-step MCP Center
 * already exist. What was missing is one honest "where am I stuck?"
 * answer: given the real server health, LAN presence, pairing-code and
 * connected-client facts, name the single next step and show the
 * checklist with what is actually done — never a green tick for a step
 * that has not happened. Pure, so the table unit-tests on the JVM;
 * `McpGuideCard` renders it inside MCP Center.
 */
object McpSetupGuide {

    enum class HealthKind { STOPPED, STARTING, LISTENING, CRASHED }

    enum class Severity { OK, WAITING, ACTION_NEEDED, PROBLEM }

    data class CheckStep(val label: String, val done: Boolean)

    data class Diagnosis(
        val headline: String,
        val nextStep: String,
        val severity: Severity,
        val checklist: List<CheckStep>,
    )

    fun diagnose(
        health: HealthKind,
        hasLanAddress: Boolean,
        pinPresent: Boolean,
        connectedClients: Int,
        crashReason: String? = null,
    ): Diagnosis {
        val listening = health == HealthKind.LISTENING
        val checklist = listOf(
            CheckStep("Server running on this phone", listening),
            CheckStep("Phone on Wi-Fi / local network", hasLanAddress),
            CheckStep("Pairing code ready", listening && pinPresent),
            CheckStep("Computer connected", connectedClients > 0),
        )
        return when {
            health == HealthKind.CRASHED -> Diagnosis(
                headline = "Server crashed",
                nextStep = crashAdvice(crashReason),
                severity = Severity.PROBLEM,
                checklist = checklist,
            )
            health == HealthKind.STARTING -> Diagnosis(
                headline = "Server is starting",
                nextStep = "Wait a second — the pairing code appears here as soon as " +
                    "the server is listening. If it stays on Starting, tap Restart.",
                severity = Severity.WAITING,
                checklist = checklist,
            )
            health == HealthKind.STOPPED && !hasLanAddress -> Diagnosis(
                headline = "Connect this phone to Wi-Fi first",
                nextStep = "Your computer reaches this phone over the local network, " +
                    "and right now the phone has no local address. Join the same " +
                    "Wi-Fi as your computer (or turn on this phone's hotspot and " +
                    "join it from the computer), then tap Start server.",
                severity = Severity.ACTION_NEEDED,
                checklist = checklist,
            )
            health == HealthKind.STOPPED -> Diagnosis(
                headline = "Server is off",
                nextStep = "Tap Start server below. You will get a one-time pairing " +
                    "code and the exact commands to run on your computer. Nothing " +
                    "can connect while the server is off.",
                severity = Severity.ACTION_NEEDED,
                checklist = checklist,
            )
            listening && !hasLanAddress -> Diagnosis(
                headline = "Running, but no local network",
                nextStep = "The server is up, yet this phone has no Wi-Fi/local " +
                    "address, so your computer cannot reach it to pair. Connect " +
                    "the phone to the same Wi-Fi as the computer — the pairing " +
                    "steps below start working as soon as both share a network.",
                severity = Severity.PROBLEM,
                checklist = checklist,
            )
            listening && !pinPresent -> Diagnosis(
                headline = "Running — no pairing code right now",
                nextStep = "Tap New Code to make a fresh one-time pairing code. " +
                    "A code is single-use: it changes after each pairing and " +
                    "after too many wrong guesses, so an old copied command " +
                    "stops working on purpose.",
                severity = Severity.ACTION_NEEDED,
                checklist = checklist,
            )
            listening && connectedClients == 0 -> Diagnosis(
                headline = "Ready to pair",
                nextStep = "Run the pair command below on your computer, then " +
                    "approve on this phone only if both screens show the same " +
                    "verification code. Never share the pairing code with anyone " +
                    "else — whoever pairs can see and control this phone.",
                severity = Severity.OK,
                checklist = checklist,
            )
            else -> Diagnosis(
                headline = "Connected",
                nextStep = "$connectedClients computer(s) connected. Ask your AI app " +
                    "on the computer: \"What's on my phone screen?\" You can " +
                    "disconnect any computer below, or stop the server to cut " +
                    "every connection at once.",
                severity = Severity.OK,
                checklist = checklist,
            )
        }
    }

    /** Turn a crash reason into the fix that actually applies. */
    fun crashAdvice(reason: String?): String {
        val r = reason?.lowercase().orEmpty()
        return when {
            "port" in r || "bind" in r || "address already in use" in r ->
                "The local network port could not be opened — another copy may " +
                    "still be holding it. Tap Restart; if it keeps failing, " +
                    "restart the phone once and start the server again."
            "permission" in r || "denied" in r ->
                "Android refused something the server needs. Check Settings → " +
                    "Check Permissions, then tap Restart."
            "network" in r || "wifi" in r || "wi-fi" in r ->
                "The local network dropped. Reconnect this phone to Wi-Fi, " +
                    "then tap Restart."
            else ->
                "Tap Restart to try again. If it keeps crashing, the Activity " +
                    "Log below shows the real cause — Iris will not pretend " +
                    "the server is running when it is not."
        }
    }
}
