package com.aura.aura_ui.creatorpost

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.aura.aura_ui.services.startActivityAsAura

/**
 * Small hook (Iris v19, TEAM H): share an exported video the same honest
 * way [CreationSharer] shares a photo. Nothing leaves the phone without
 * [userConfirmed]; Iris opens the target app / share sheet with the
 * video and caption ready, and the final Post/Send tap stays the
 * user's. She never claims "post ho gaya" for a tap she cannot see.
 */
object VideoSharer {

    data class Outcome(val ok: Boolean, val message: String)

    fun share(
        context: Context,
        videoUri: Uri,
        caption: String,
        target: PostGate.Target,
        userConfirmed: Boolean,
    ): Outcome {
        if (!userConfirmed) {
            return Outcome(false, "Confirmation ke bina video kahin nahi bhejti.")
        }
        if (target == PostGate.Target.SAVE_GALLERY) {
            return Outcome(
                false,
                "Video pehle se tumhari chuni jagah par save hai — gallery " +
                    "mein alag se save karne ki zaroorat nahi.",
            )
        }
        val pkg = target.packageName
        if (pkg != null && !CreationSharer.isInstalled(context, target)) {
            return Outcome(
                false,
                "${target.label} is phone par installed nahi hai. Share sheet " +
                    "se kisi aur app mein bhej sakte ho.",
            )
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, videoUri)
            if (caption.isNotBlank()) putExtra(Intent.EXTRA_TEXT, caption)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = android.content.ClipData.newRawUri("Iris video", videoUri)
            pkg?.let { setPackage(it) }
        }
        val launch = if (target == PostGate.Target.SYSTEM_SHARE) {
            Intent.createChooser(intent, "Share video")
        } else {
            intent
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.applicationContext.startActivityAsAura(launch)
            Outcome(
                true,
                when (target) {
                    PostGate.Target.INSTAGRAM ->
                        "Instagram khol diya, video taiyaar hai. Caption check " +
                            "karke Post tumhe dabana hoga."
                    PostGate.Target.WHATSAPP ->
                        "WhatsApp khol diya, video taiyaar hai. Kisko bhejna " +
                            "hai chuno aur Send tum dabao."
                    else -> "Share sheet khol di — app chuno, aakhri tap tumhara hoga."
                },
            )
        }.getOrElse {
            Outcome(false, "${target.label} khul nahi paya (${it.message}).")
        }
    }
}
