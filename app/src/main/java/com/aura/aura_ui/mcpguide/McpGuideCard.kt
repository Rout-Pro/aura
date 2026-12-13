package com.aura.aura_ui.mcpguide

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.liquidGlass
import com.aura.mcp.McpServerHealth

/**
 * "Where am I stuck?" card for MCP Center (Iris v18): one headline, the
 * single next step, and the setup checklist with only real ticks.
 * Diagnosis logic lives in [McpSetupGuide]; this is rendering only.
 */
@Composable
fun McpGuideCard(
    health: McpServerHealth,
    hasLanAddress: Boolean,
    connectedClients: Int,
) {
    val diagnosis = McpSetupGuide.diagnose(
        health = when (health) {
            is McpServerHealth.Listening -> McpSetupGuide.HealthKind.LISTENING
            McpServerHealth.Starting -> McpSetupGuide.HealthKind.STARTING
            McpServerHealth.Stopped -> McpSetupGuide.HealthKind.STOPPED
            is McpServerHealth.Crashed -> McpSetupGuide.HealthKind.CRASHED
        },
        hasLanAddress = hasLanAddress ||
            (health is McpServerHealth.Listening && health.reachableAddresses.isNotEmpty()),
        pinPresent = health is McpServerHealth.Listening &&
            !health.webRtcPin.isNullOrBlank(),
        connectedClients = connectedClients,
        crashReason = (health as? McpServerHealth.Crashed)?.reason,
    )
    val accent = when (diagnosis.severity) {
        McpSetupGuide.Severity.OK -> LiquidGlass.AccentGreen
        McpSetupGuide.Severity.WAITING -> LiquidGlass.InkDim
        McpSetupGuide.Severity.ACTION_NEEDED -> Color(0xFFFFB340)
        McpSetupGuide.Severity.PROBLEM -> LiquidGlass.Danger
    }
    Surface(
        shape = LiquidGlass.ShapeCard,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth().liquidGlass(LiquidGlass.ShapeCard),
    ) {
        Column(
            Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "SETUP GUIDE",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    letterSpacing = 1.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                ),
                color = LiquidGlass.InkFaint,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(accent)
                        .border(1.dp, accent.copy(alpha = 0.4f), CircleShape),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    diagnosis.headline,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = LiquidGlass.Ink,
                )
            }
            Text(
                diagnosis.nextStep,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = LiquidGlass.InkDim,
            )
            Spacer(Modifier.height(2.dp))
            diagnosis.checklist.forEach { step ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (step.done) {
                            Icons.Filled.CheckCircle
                        } else {
                            Icons.Filled.RadioButtonUnchecked
                        },
                        contentDescription = null,
                        tint = if (step.done) LiquidGlass.AccentGreen else LiquidGlass.InkFaint,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        step.label,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = if (step.done) LiquidGlass.Ink else LiquidGlass.InkFaint,
                    )
                }
            }
        }
    }
}
