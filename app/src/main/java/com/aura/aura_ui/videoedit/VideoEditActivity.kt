package com.aura.aura_ui.videoedit

import android.content.Context
import android.content.Intent
import android.net.Uri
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
 * Entry into Video Auto-Edit (Iris v19): "video edit karo" opens this
 * screen; the user picks the video there. NEEDS a manifest entry —
 * see the TEAM H report (manifest is not edited by this team).
 */
class VideoEditActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            AuraUITheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    VideoEditScreen(onBack = { finish() }, initialUri = intent.data)
                }
            }
        }
    }

    companion object {
        fun open(context: Context, videoUri: Uri? = null) {
            val intent = Intent(context, VideoEditActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (videoUri != null) {
                // Chat Hub (v26) hands the picked video straight to the editor.
                intent.data = videoUri
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivityAsAura(intent)
        }
    }
}
