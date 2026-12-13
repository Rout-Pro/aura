package com.aura.aura_ui.homecontrol

import com.aura.aura_ui.ambient.EnvironmentScenes

/**
 * Smart home — what actually connects today (Iris v18).
 *
 * Two honest halves:
 *  1. The phone's OWN controls and scenes (torch, Do Not Disturb, volume,
 *     brightness, Wi-Fi/Bluetooth state) — real OS state, read live, and
 *     scene steps executed by the existing SceneRunner after confirmation.
 *  2. House hardware (lights, locks, AC, TV): NOT CONFIGURED. No provider
 *     is connected, so Iris lists exactly what would be needed and never
 *     shows a fake device or claims a light changed.
 *
 * The model below is pure (inputs are plain facts the Android reader
 * gathers), so the honesty table unit-tests on the JVM.
 */
object PhoneHome {

    data class PhoneControl(
        val id: String,
        val label: String,
        /** Live state as read from the OS, e.g. "On", "40%", "Needs permission". */
        val stateLabel: String,
        /** True when Iris can actually change it (permission in hand). */
        val controllable: Boolean,
        val detail: String,
    )

    /** Plain facts read from the OS by [PhoneHomeReader]. */
    data class Facts(
        val torchAvailable: Boolean,
        val dndAccessGranted: Boolean,
        val dndOn: Boolean,
        val canWriteSettings: Boolean,
        /** Null when the OS value could not be read — never shown as 0%. */
        val brightnessPct: Int?,
        val musicVolumePct: Int,
        val wifiOn: Boolean?,
        val bluetoothOn: Boolean?,
    )

    fun controls(facts: Facts): List<PhoneControl> = listOf(
        PhoneControl(
            id = "torch",
            label = "Torch",
            stateLabel = if (facts.torchAvailable) "Ready" else "No flashlight",
            controllable = facts.torchAvailable,
            detail = if (facts.torchAvailable) {
                "Scenes and voice (\"torch on karo\") control the real flashlight."
            } else {
                "This phone reports no flashlight Iris can control."
            },
        ),
        PhoneControl(
            id = "dnd",
            label = "Do Not Disturb",
            stateLabel = when {
                !facts.dndAccessGranted -> "Needs access"
                facts.dndOn -> "On"
                else -> "Off"
            },
            controllable = facts.dndAccessGranted,
            detail = if (facts.dndAccessGranted) {
                "Scenes can switch Do Not Disturb on and off."
            } else {
                "Grant Do Not Disturb access once (a scene run opens the right " +
                    "settings page) and scenes can control it."
            },
        ),
        PhoneControl(
            id = "volume",
            label = "Media volume",
            stateLabel = "${facts.musicVolumePct.coerceIn(0, 100)}%",
            controllable = true,
            detail = "Scenes can raise, lower or mute the media volume.",
        ),
        PhoneControl(
            id = "brightness",
            label = "Brightness",
            stateLabel = when {
                !facts.canWriteSettings -> "Needs permission"
                facts.brightnessPct == null -> "Unknown"
                else -> "${facts.brightnessPct.coerceIn(0, 100)}%"
            },
            controllable = facts.canWriteSettings,
            detail = if (facts.canWriteSettings) {
                "Scenes can set brightness low or high."
            } else {
                "Allow \"modify system settings\" once (a scene run opens the " +
                    "right page) and scenes can set brightness."
            },
        ),
        PhoneControl(
            id = "wifi",
            label = "Wi-Fi",
            stateLabel = when (facts.wifiOn) {
                true -> "On"
                false -> "Off"
                null -> "Unknown"
            },
            controllable = false,
            detail = "Android does not let apps switch Wi-Fi directly — Iris " +
                "reads the real state and can open Wi-Fi settings for you.",
        ),
        PhoneControl(
            id = "bluetooth",
            label = "Bluetooth",
            stateLabel = when (facts.bluetoothOn) {
                true -> "On"
                false -> "Off"
                null -> "Unknown"
            },
            controllable = false,
            detail = "Android does not let apps switch Bluetooth directly — " +
                "Iris reads the real state and can open Bluetooth settings.",
        ),
    )

    /** House hardware Iris cannot control until a provider is connected. */
    val NOT_CONFIGURED_DEVICES: List<String> = listOf(
        "Lights & bulbs",
        "Smart locks",
        "AC / fans / plugs",
        "TV & speakers",
    )

    /** The one label shown for house hardware. Never softened. */
    const val NOT_CONFIGURED_LABEL: String = EnvironmentScenes.SMART_HOME_NOT_CONFIGURED

    /**
     * What a real connection would take — shown so the user can decide,
     * not half-built behind their back. (Proposal, not a promise: each
     * route needs the user's own hub/account and a security review of
     * local-network control before any code ships.)
     */
    val CONNECTION_ROUTES: List<String> = listOf(
        "Home Assistant (your own hub on your Wi-Fi): Iris would talk to its " +
            "local API with a token you create — lights, plugs and sensors " +
            "that Home Assistant already controls.",
        "Matter / Thread border router: needs Android's Matter commissioning " +
            "flow and a hub in the house.",
        "Vendor apps (Mi Home, Smart Life, Alexa…): no safe public local API " +
            "for Iris; controlling them would mean automating their app " +
            "screens, which Iris will not do silently.",
    )
}
