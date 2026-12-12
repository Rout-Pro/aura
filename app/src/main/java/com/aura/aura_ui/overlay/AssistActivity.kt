package com.aura.aura_ui.overlay

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.aura.aura_ui.MainActivity

/**
 * What makes AURA pickable as the phone's digital assistant (Settings → Apps → Default apps →
 * Digital assistant app) and what the assist gesture — long-press power or home, on devices that
 * map it — opens. Android's assistant role qualifies any app with an ACTION_ASSIST activity, so
 * this invisible bounce is enough; a full VoiceInteractionService adds nothing AURA uses.
 *
 * Starting the overlay from an Activity also makes the service start foreground-eligible, which a
 * background broadcast would not be.
 *
 * Also the launcher long-press "Baat karo" shortcut's target (res/xml/shortcuts.xml), which
 * passes source=shortcut for the `aura_open` analytics event.
 */
class AssistActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (AuraOverlayService.canDrawOverlays(this)) {
            AuraOverlayService.showAndListen(
                this,
                source = intent?.getStringExtra("source") ?: "assist",
            )
        } else {
            // Without the overlay permission showAndListen can only log and
            // vanish — the user pressed something and nothing happened. Land
            // on Home instead, whose health banner carries the one-tap fix.
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        finish()
    }
}
