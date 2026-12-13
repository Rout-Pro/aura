package com.aura.aura_ui.creatorpost

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.aura.aura_ui.services.startActivityAsAura
import java.io.File

/**
 * Executes a [PostGate.Verdict.Ready] draft (Iris v18).
 *
 * Routes, all user-finished by design:
 *  - Instagram / WhatsApp: ACTION_SEND with the real image (FileProvider
 *    URI, read grant) + caption, targeted at that app. The app opens
 *    with the photo ready; the final Post/Send tap is the user's. Iris
 *    reports exactly that — "taiyaar kar diya", never "post ho gaya",
 *    because she cannot see the tap that posts it.
 *  - Share sheet: same payload, user picks the app.
 *  - Gallery: MediaStore insert (Pictures/Iris), verified by the
 *    returned URI.
 *
 * Every failure returns the honest reason; the caller offers the
 * gallery-save fallback so a created photo is never lost.
 */
object CreationSharer {

    data class Outcome(val ok: Boolean, val message: String)

    fun isInstalled(context: Context, target: PostGate.Target): Boolean {
        val pkg = target.packageName ?: return true
        return runCatching {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        }.getOrDefault(false)
    }

    fun imageFileReady(imagePath: String): Boolean =
        imagePath.isNotBlank() && runCatching {
            val file = File(imagePath)
            file.isFile && file.length() > 0
        }.getOrDefault(false)

    /** Build the gate draft for a creation, with live installed/file facts. */
    fun draft(
        context: Context,
        imagePath: String,
        caption: String,
        target: PostGate.Target,
    ): PostGate.Draft = PostGate.Draft(
        imagePath = imagePath,
        caption = caption,
        target = target,
        targetInstalled = isInstalled(context, target),
        imageFileReady = imageFileReady(imagePath),
    )

    /**
     * Run a confirmed draft. Callers MUST have passed [PostGate.evaluate]
     * with userConfirmed=true first — this function re-checks and refuses
     * an unconfirmed or impossible draft rather than trusting the caller.
     */
    fun execute(context: Context, draft: PostGate.Draft, userConfirmed: Boolean): Outcome {
        when (val verdict = PostGate.evaluate(draft, userConfirmed)) {
            is PostGate.Verdict.NeedsConfirmation ->
                return Outcome(false, "Confirmation ke bina kuch post nahi karti.")
            is PostGate.Verdict.Blocked -> return Outcome(false, verdict.reason)
            PostGate.Verdict.Ready -> Unit
        }
        val app = context.applicationContext
        return when (draft.target) {
            PostGate.Target.SAVE_GALLERY -> saveToGallery(app, draft)
            PostGate.Target.INSTAGRAM, PostGate.Target.WHATSAPP,
            PostGate.Target.SYSTEM_SHARE -> sendIntent(app, draft)
        }
    }

    private fun sendIntent(context: Context, draft: PostGate.Draft): Outcome {
        val intent = Intent(Intent.ACTION_SEND).apply {
            if (draft.hasImage) {
                val uri = runCatching {
                    FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        File(draft.imagePath),
                    )
                }.getOrElse {
                    return Outcome(
                        false,
                        "Photo share ke liye taiyaar nahi ho payi (${it.message}). " +
                            "Gallery mein save karke wahan se post kar sakte ho.",
                    )
                }
                type = "image/jpeg"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = android.content.ClipData.newRawUri("Iris creation", uri)
            } else {
                type = "text/plain"
            }
            if (draft.hasCaption) putExtra(Intent.EXTRA_TEXT, draft.caption)
            draft.target.packageName?.let { setPackage(it) }
        }
        val launch = if (draft.target == PostGate.Target.SYSTEM_SHARE) {
            Intent.createChooser(intent, "Share creation")
        } else {
            intent
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            context.startActivityAsAura(launch)
            Outcome(
                true,
                when (draft.target) {
                    PostGate.Target.INSTAGRAM ->
                        "Instagram khol diya, photo taiyaar hai. Caption wahan " +
                            "paste/check karke Post tumhe dabana hoga — main " +
                            "\"post ho gaya\" tabhi bolungi jab tum bataoge."
                    PostGate.Target.WHATSAPP ->
                        "WhatsApp khol diya, photo taiyaar hai. Kisko bhejna hai " +
                            "chuno aur Send tum dabao — bina tumhare dabaye kuch " +
                            "nahi jayega."
                    else -> "Share sheet khol di — app chuno, aakhri tap tumhara hoga."
                },
            )
        }.getOrElse {
            Outcome(
                false,
                "${draft.target.label} khul nahi paya (${it.message}). Photo " +
                    "gallery mein save karke wahan se post kar sakte ho.",
            )
        }
    }

    private fun saveToGallery(context: Context, draft: PostGate.Draft): Outcome {
        val file = File(draft.imagePath)
        val name = "iris-${System.currentTimeMillis()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Iris")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri: Uri = runCatching {
            resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        }.getOrNull() ?: return Outcome(
            false,
            "Gallery mein save nahi ho paya — storage permission ya jagah " +
                "check karo. Photo Creator Studio mein surakshit hai.",
        )
        val written = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            } ?: error("no output stream")
            true
        }.getOrDefault(false)
        if (!written) {
            runCatching { resolver.delete(uri, null, null) }
            return Outcome(
                false,
                "Gallery mein photo likh nahi payi. Photo Creator Studio " +
                    "mein surakshit hai, wahan se phir try kar sakte ho.",
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            // If clearing IS_PENDING fails the photo stays invisible in
            // the gallery — claiming "save ho gayi" then would be false.
            val published = runCatching { resolver.update(uri, values, null, null) }
                .getOrDefault(0)
            if (published <= 0) {
                return Outcome(
                    false,
                    "Photo likh di lekin gallery mein publish nahi ho payi. " +
                        "Creator Studio se phir try karo.",
                )
            }
        }
        return Outcome(true, "Photo gallery mein save ho gayi (Pictures/Iris).")
    }

    /** Save an in-memory camera photo to the gallery (explicit user save only). */
    fun saveBitmapToGallery(context: Context, bitmap: android.graphics.Bitmap): Outcome {
        val name = "iris-camera-${System.currentTimeMillis()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Iris")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val uri = runCatching {
            resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        }.getOrNull() ?: return Outcome(false, "Gallery mein save nahi ho paya.")
        val written = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, out)
            } ?: false
        }.getOrDefault(false)
        if (!written) {
            runCatching { resolver.delete(uri, null, null) }
            return Outcome(false, "Gallery mein photo likh nahi payi.")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            val published = runCatching { resolver.update(uri, values, null, null) }
                .getOrDefault(0)
            if (published <= 0) {
                return Outcome(false, "Photo gallery mein publish nahi ho payi.")
            }
        }
        return Outcome(true, "Photo gallery mein save ho gayi (Pictures/Iris).")
    }
}
