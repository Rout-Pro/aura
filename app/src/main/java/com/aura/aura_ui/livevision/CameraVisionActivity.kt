package com.aura.aura_ui.livevision

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import com.aura.aura_ui.services.startActivityAsAura
import com.aura.aura_ui.ui.theme.AuraUITheme

/**
 * Voice entry into Camera Vision (Iris v18): "camera se dekho, ye kya
 * hai" opens this screen directly — camera preview visible, permission
 * explained if needed, capture only on the user's tap. The same screen
 * lives in-app at Agent → Command Center → Live Vision.
 */
class CameraVisionActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val question = intent?.getStringExtra(EXTRA_QUESTION).orEmpty()
        setContent {
            AuraUITheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    LiveVisionScreen(
                        onBack = { finish() },
                        initialQuestion = question,
                        cameraFirst = true,
                    )
                }
            }
        }
    }

    companion object {
        private const val EXTRA_QUESTION = "iris_camera_question"

        /** Open Camera Vision with the user's question prefilled. */
        fun open(context: Context, question: String) {
            val intent = Intent(context, CameraVisionActivity::class.java).apply {
                putExtra(EXTRA_QUESTION, question)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivityAsAura(intent)
        }
    }
}
