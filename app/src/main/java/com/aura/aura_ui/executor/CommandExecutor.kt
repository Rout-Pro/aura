package com.aura.aura_ui.executor

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.aura.aura_ui.MainActivity
import com.aura.aura_ui.accessibility.AuraAccessibilityService
import com.aura.aura_ui.accessibility.gesture.*
import com.aura.aura_ui.data.Command
import com.aura.aura_ui.data.CommandResult
import com.aura.aura_ui.utils.AgentLogger
import java.util.UUID

class CommandExecutor(private val context: Context) {

    suspend fun executeCommand(command: Command): CommandResult {
        return try {
            AgentLogger.Auto.i(
                "Executing command",
                mapOf("type" to command.commandType, "id" to command.commandId),
            )
            val payload = command.payload ?: emptyMap()
            when (command.commandType) {
                "launch_app" -> executeLaunchApp(payload)
                "launch_deep_link" -> executeLaunchDeepLink(payload)
                "gesture" -> executeGesture(payload)
                "capture_screenshot" -> executeCaptureScreenshot()
                "send_message" -> executeSendMessage()
                else -> {
                    AgentLogger.Auto.w("Unknown command type: ${command.commandType}")
                    CommandResult(success = false, error = "Unknown command type: ${command.commandType}")
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            AgentLogger.Auto.e("Command execution error", e)
            CommandResult(success = false, error = "Execution failed: ${e.message}")
        }
    }

    private fun executeLaunchApp(payload: Map<String, Any?>): CommandResult {
        val packageName = payload["package_name"] as? String
        if (packageName.isNullOrEmpty()) {
            return CommandResult(success = false, error = "Missing package_name in payload")
        }
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                AgentLogger.Auto.i("Launched app: $packageName")
                CommandResult(success = true)
            } else {
                // Installed-but-no-launcher is not "not found": saying so
                // sends the caller hunting for an app that is right there.
                val installed = runCatching {
                    context.packageManager.getApplicationInfo(packageName, 0)
                }.isSuccess
                AgentLogger.Auto.w("No launch intent: $packageName installed=$installed")
                CommandResult(
                    success = false,
                    error = if (installed) {
                        "App installed hai lekin uska launcher nahi hai: $packageName"
                    } else {
                        "App not installed: $packageName"
                    },
                )
            }
        } catch (e: Exception) {
            AgentLogger.Auto.e("Failed to launch app", e)
            CommandResult(success = false, error = "Launch failed: ${e.message}")
        }
    }

    private fun executeLaunchDeepLink(payload: Map<String, Any?>): CommandResult {
        val uri = payload["uri"] as? String
        val packageName = payload["package_name"] as? String
        if (uri.isNullOrEmpty()) {
            return CommandResult(success = false, error = "Missing uri in payload")
        }
        // Never fire arbitrary schemes from a payload: intent://, file://,
        // content:// and javascript: are not deep links, they are escapes.
        val scheme = android.net.Uri.parse(uri).scheme?.lowercase()
        if (scheme !in setOf("https", "http")) {
            return CommandResult(
                success = false,
                error = "Deep link scheme not allowed: ${scheme ?: "none"}",
            )
        }
        return try {
            val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(uri))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (!packageName.isNullOrEmpty()) {
                intent.setPackage(packageName)
            }
            val resolveInfo = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            if (resolveInfo != null) {
                context.startActivity(intent)
                AgentLogger.Auto.i("Launched deep link: $uri${if (packageName != null) " via $packageName" else ""}")
                CommandResult(success = true)
            } else {
                AgentLogger.Auto.w("No app can handle URI: $uri")
                CommandResult(success = false, error = "No app available to handle: $uri")
            }
        } catch (e: Exception) {
            AgentLogger.Auto.e("Failed to launch deep link", e)
            CommandResult(success = false, error = "Deep link launch failed: ${e.message}")
        }
    }

    private suspend fun executeGesture(payload: Map<String, Any?>): CommandResult {
        val service = AuraAccessibilityService.instance
            ?: return CommandResult(success = false, error = "AccessibilityService not available")

        val hasNewFormat = payload.containsKey("target") || payload.containsKey("gesture_type")
        if (hasNewFormat) {
            return executeNewGestureFormat(payload, service)
        }

        val action = payload["action"] as? String
            ?: return CommandResult(success = false, error = "Missing action in gesture payload")

        AgentLogger.Auto.i("Executing gesture (legacy): action=$action")
        return executeLegacyGesture(action, payload, service)
    }

    private suspend fun executeNewGestureFormat(
        payload: Map<String, Any?>,
        service: AuraAccessibilityService,
    ): CommandResult {
        val command = parseGestureCommand(payload)
            ?: return CommandResult(success = false, error = "Failed to parse gesture command")

        AgentLogger.Auto.i(
            "Executing gesture (new format)",
            mapOf("type" to command.gestureType.name, "id" to command.commandId),
        )

        return when (val result = service.gestureInjector.executeAndAwait(command)) {
            is GestureResult.Success -> CommandResult(success = true)
            is GestureResult.Failure -> CommandResult(success = false, error = "${result.error.name}: ${result.details ?: ""}")
            is GestureResult.Cancelled -> CommandResult(success = false, error = "Gesture cancelled")
        }
    }

    private fun parseGestureCommand(payload: Map<String, Any?>): GestureCommand? {
        return try {
            val commandId = (payload["command_id"] as? String) ?: "cmd_${UUID.randomUUID()}"
            // Unknown type must fail parsing, never silently become a TAP
            // ("pinch" tapping whatever is under the point is a wrong action).
            val gestureType = when ((payload["gesture_type"] as? String)?.lowercase()) {
                null, "tap", "click" -> GestureType.TAP
                "long_press" -> GestureType.LONG_PRESS
                "swipe" -> GestureType.SWIPE
                "scroll" -> GestureType.SCROLL
                else -> return null
            }
            val target = parseGestureTarget(payload["target"]) ?: return null
            val endTarget = (payload["end_target"] as? Map<*, *>)?.let { endMap ->
                @Suppress("UNCHECKED_CAST")
                parseCoordinatesTarget(endMap as Map<String, Any?>)
            }
            val options = parseGestureOptions(payload["options"] as? Map<*, *>)
            GestureCommand(
                commandId = commandId,
                gestureType = gestureType,
                target = target,
                endTarget = endTarget,
                options = options,
            )
        } catch (e: Exception) {
            AgentLogger.Auto.e("Failed to parse gesture command", e)
            null
        }
    }

    private fun parseGestureTarget(targetObj: Any?): GestureTarget? {
        if (targetObj == null) return null
        @Suppress("UNCHECKED_CAST")
        val targetMap = targetObj as? Map<String, Any?> ?: return null
        return when ((targetMap["type"] as? String)?.lowercase()) {
            "coordinates" -> parseCoordinatesTarget(targetMap)
            "ui_element" -> parseUIElementTarget(targetMap)
            "direction" -> parseDirectionTarget(targetMap)
            else -> when {
                targetMap.containsKey("x") && targetMap.containsKey("y") -> parseCoordinatesTarget(targetMap)
                targetMap.containsKey("direction") -> parseDirectionTarget(targetMap)
                targetMap.containsKey("text") || targetMap.containsKey("resource_id") -> parseUIElementTarget(targetMap)
                else -> null
            }
        }
    }

    private fun parseCoordinatesTarget(map: Map<String, Any?>): GestureTarget.Coordinates? {
        val x = (map["x"] as? Number)?.toFloat()?.takeIf { it.isFinite() } ?: return null
        val y = (map["y"] as? Number)?.toFloat()?.takeIf { it.isFinite() } ?: return null
        val normalized = when {
            map.containsKey("normalized") -> map["normalized"] as? Boolean ?: false
            map.containsKey("format") -> (map["format"] as? String) != "pixels"
            else -> {
                AgentLogger.Auto.e("Invalid gesture: missing format/normalized field")
                return null
            }
        }
        return GestureTarget.Coordinates(x, y, normalized)
    }

    private fun parseUIElementTarget(map: Map<String, Any?>): GestureTarget.UIElement {
        return GestureTarget.UIElement(
            text = map["text"] as? String,
            resourceId = (map["resource_id"] ?: map["resourceId"]) as? String,
            contentDesc = (map["content_desc"] ?: map["contentDesc"]) as? String,
            index = ((map["index"] as? Number)?.toInt() ?: 0).coerceAtLeast(0),
        )
    }

    private fun parseDirectionTarget(map: Map<String, Any?>): GestureTarget.Direction? {
        val dirStr = (map["direction"] as? String)?.uppercase() ?: return null
        val direction = try {
            SwipeDirection.valueOf(dirStr)
        } catch (e: Exception) {
            return null
        }
        val distanceRatio = ((map["distance_ratio"] as? Number)?.toFloat() ?: 0.5f)
            .takeIf { it.isFinite() }?.coerceIn(0.05f, 0.95f) ?: 0.5f
        return GestureTarget.Direction(direction, distanceRatio)
    }

    private fun parseGestureOptions(optionsMap: Map<*, *>?): GestureOptions {
        if (optionsMap == null) return GestureOptions()
        // Bounded: a payload asking for retry_count=100000 or a 1-hour
        // duration must not pin the phone in a gesture loop.
        return GestureOptions(
            durationMs = ((optionsMap["duration_ms"] as? Number)?.toLong() ?: 100L)
                .coerceIn(1L, 10_000L),
            holdMs = ((optionsMap["hold_ms"] as? Number)?.toLong() ?: 0L)
                .coerceIn(0L, 10_000L),
            retryCount = ((optionsMap["retry_count"] as? Number)?.toInt() ?: 2)
                .coerceIn(0, 3),
            retryDelayMs = ((optionsMap["retry_delay_ms"] as? Number)?.toLong() ?: 500L)
                .coerceIn(0L, 5_000L),
            timeoutMs = ((optionsMap["timeout_ms"] as? Number)?.toLong() ?: 5000L)
                .coerceIn(500L, 30_000L),
        )
    }

    private suspend fun executeLegacyGesture(
        action: String,
        payload: Map<String, Any?>,
        service: AuraAccessibilityService,
    ): CommandResult {
        return when (action.lowercase()) {
            "tap", "click" -> {
                val x = (payload["x"] as? Number)?.toInt()
                    ?: return CommandResult(success = false, error = "Missing x coordinate")
                val y = (payload["y"] as? Number)?.toInt()
                    ?: return CommandResult(success = false, error = "Missing y coordinate")
                // tapAwait verifies the app reacted (semantic fallback
                // included); performClick only proved dispatch.
                val tapped = service.tapAwait(x, y)
                CommandResult(
                    success = tapped,
                    error = if (tapped) null else "Tap did not land",
                )
            }
            "swipe" -> {
                val x1 = (payload["x1"] as? Number)?.toInt() ?: (payload["startX"] as? Number)?.toInt()
                    ?: return CommandResult(success = false, error = "Missing start x coordinate")
                val y1 = (payload["y1"] as? Number)?.toInt() ?: (payload["startY"] as? Number)?.toInt()
                    ?: return CommandResult(success = false, error = "Missing start y coordinate")
                val x2 = (payload["x2"] as? Number)?.toInt() ?: (payload["endX"] as? Number)?.toInt()
                    ?: return CommandResult(success = false, error = "Missing end x coordinate")
                val y2 = (payload["y2"] as? Number)?.toInt() ?: (payload["endY"] as? Number)?.toInt()
                    ?: return CommandResult(success = false, error = "Missing end y coordinate")
                val duration = ((payload["duration"] as? Number)?.toLong() ?: 300L)
                    .coerceIn(50L, 10_000L)
                val swiped = service.swipeAwait(x1, y1, x2, y2, duration)
                CommandResult(
                    success = swiped,
                    error = if (swiped) null else "Swipe did not complete",
                )
            }
            "scroll_up" -> CommandResult(
                success = service.scrollAwait("up"),
            )
            "scroll_down" -> CommandResult(
                success = service.scrollAwait("down"),
            )
            "back" -> CommandResult(success = service.performBackResult())
            "home" -> CommandResult(success = service.performHomeResult())
            "recents", "recent_apps" ->
                CommandResult(success = service.performRecentsResult())
            "dismiss_keyboard" -> {
                service.dismissKeyboard()
                CommandResult(
                    success = android.os.Build.VERSION.SDK_INT >=
                        android.os.Build.VERSION_CODES.N,
                )
            }
            "press_enter" -> {
                val success = service.performEnterAction()
                CommandResult(success = success)
            }
            "press_search" -> CommandResult(
                success = service.pressKeyEvent(android.view.KeyEvent.KEYCODE_SEARCH),
            )
            "type", "text_input", "input" -> {
                val text = payload["text"] as? String
                    ?: return CommandResult(success = false, error = "Missing text for input")
                val success = service.performTextInput(text)
                if (success) {
                    CommandResult(success = true)
                } else {
                    CommandResult(success = false, error = "Text input failed - no focused input field")
                }
            }
            "capture_screenshot" -> captureResult(service)
            "control_torch", "control_flashlight", "toggle_flashlight",
            "wifi_on", "wifi_off", "toggle_wifi",
            "bluetooth_on", "bluetooth_off", "toggle_bluetooth",
            "volume_up", "volume_down", "mute", "unmute",
            "brightness_up", "brightness_down",
            -> CommandResult(success = service.executeSystemAction(action))
            else -> CommandResult(success = false, error = "Unknown gesture action: $action")
        }
    }

    private suspend fun executeCaptureScreenshot(): CommandResult {
        val service = AuraAccessibilityService.instance
            ?: return CommandResult(success = false, error = "AccessibilityService not available")
        return captureResult(service)
    }

    /**
     * Capture through the service's single policy-gated entry point
     * (banking/password/restricted screens refuse there). The old code
     * demanded MediaProjection — the disabled mirror — and acked success
     * while discarding captureScreen()'s null.
     */
    private suspend fun captureResult(
        service: AuraAccessibilityService,
    ): CommandResult = try {
        when (val shot = service.captureScreenshot()) {
            is com.aura.aura_ui.accessibility.AccessibilityShot.Ok ->
                CommandResult(success = true)
            is com.aura.aura_ui.accessibility.AccessibilityShot.Failed ->
                CommandResult(success = false, error = shot.message)
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        AgentLogger.Auto.e("Screenshot capture failed", e)
        CommandResult(success = false, error = "Screenshot capture failed: ${e.message}")
    }

    private fun requestScreenCapturePermissionPrompt() {
        try {
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra("REQUEST_SCREEN_CAPTURE", true)
                putExtra("REQUEST_SOURCE", "command")
                putExtra("FINISH_AFTER_PERMISSION", true)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            AgentLogger.Auto.e("Failed to start permission request activity", e)
        }
    }

    private fun executeSendMessage(): CommandResult =
        CommandResult(success = false, error = "Message sending not yet implemented")
}
