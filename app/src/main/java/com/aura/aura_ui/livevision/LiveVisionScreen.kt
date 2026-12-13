package com.aura.aura_ui.livevision

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aura.aura_ui.creatorpost.CreationSharer
import com.aura.aura_ui.ecosystem.EcoBody
import com.aura.aura_ui.ecosystem.EcoButton
import com.aura.aura_ui.ecosystem.EcoCard
import com.aura.aura_ui.ecosystem.EcoPrimaryButton
import com.aura.aura_ui.ecosystem.EcoScreen
import com.aura.aura_ui.ecosystem.EcoSectionLabel
import com.aura.aura_ui.ecosystem.EcoStatusPill
import com.aura.aura_ui.ecosystem.EcoTextField
import com.aura.aura_ui.ecosystem.EcoTitle
import com.aura.aura_ui.presentation.components.LiquidGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Live Vision (Iris v18): Screen Commentary + Camera Vision in one place.
 *
 * Commentary: start/stop here or by voice ("commentary chalu/band karo");
 * the last spoken line shows live. Banking screens stop it, password
 * screens pause it, low battery/screen-off/30 min stop it — all stated
 * on the card, none hidden.
 *
 * Camera: permission first (explained), preview with a red LIVE dot so
 * "camera chalu hai" is unmistakable, capture only on tap, answer from
 * on-device OCR and/or the configured vision model, photo kept only if
 * the user taps Save.
 */
@Composable
fun LiveVisionScreen(
    onBack: () -> Unit,
    initialQuestion: String = "",
    cameraFirst: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val commentary by ScreenCommentary.state.collectAsStateWithLifecycle()
    var commentaryMessage by remember { mutableStateOf("") }
    var duckGameAudio by rememberSaveable { mutableStateOf(true) }

    // ── Camera state ──
    var question by rememberSaveable(initialQuestion) {
        mutableStateOf(initialQuestion.ifBlank { "Ye kya hai?" })
    }
    var askedBefore by rememberSaveable { mutableStateOf(false) }
    var permissionStage by remember {
        mutableStateOf(
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                CameraVisionPolicy.PermissionStage.GRANTED
            } else {
                CameraVisionPolicy.PermissionStage.NOT_ASKED
            },
        )
    }
    var cameraWanted by rememberSaveable { mutableStateOf(cameraFirst) }
    var cameraError by remember { mutableStateOf("") }
    var captured by remember { mutableStateOf<Bitmap?>(null) }
    var answer by remember { mutableStateOf<CameraVisionPolicy.Answer?>(null) }
    var busy by remember { mutableStateOf(false) }
    var saveMessage by remember { mutableStateOf("") }
    val capturedState = rememberUpdatedState(captured)
    DisposableEffect(Unit) {
        onDispose { capturedState.value?.recycle() }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            permissionStage = CameraVisionPolicy.PermissionStage.GRANTED
            cameraWanted = true
        } else {
            val activity = context as? Activity
            val rationale = activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(
                    it, Manifest.permission.CAMERA,
                )
            } ?: false
            permissionStage = CameraVisionPolicy.stageAfterDenial(askedBefore, rationale)
            askedBefore = true
            cameraWanted = false
        }
    }

    fun answerPhoto(bitmap: Bitmap) {
        busy = true
        answer = null
        saveMessage = ""
        scope.launch {
            val kind = CameraVisionPolicy.questionKind(question)
            val ocr = VisionModelClient.ocrLines(bitmap)
            val vision = if (kind == CameraVisionPolicy.QuestionKind.READ_TEXT &&
                ocr.isNotEmpty()
            ) {
                null
            } else {
                VisionModelClient.visionAnswer(context, bitmap, question)
            }
            val (visionText, provider, configured) = when (vision) {
                is VisionModelClient.VisionResult.Answered ->
                    Triple(vision.text, vision.providerLabel, true)
                VisionModelClient.VisionResult.NotConfigured -> Triple(null, null, false)
                is VisionModelClient.VisionResult.Failed -> Triple(null, null, true)
                null -> Triple(null, null, VisionModelClient.hasVisionBrain(context))
            }
            answer = CameraVisionPolicy.composeAnswer(kind, ocr, visionText, provider, configured)
            busy = false
        }
    }

    EcoScreen(
        title = "Live Vision",
        subtitle = "Screen commentary and camera vision — only when you ask.",
        onBack = onBack,
    ) {
        item { EcoSectionLabel("Screen commentary") }
        item {
            EcoCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.RecordVoiceOver,
                            contentDescription = null,
                            tint = LiquidGlass.Ink,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        EcoTitle("Commentary", modifier = Modifier.weight(1f))
                        EcoStatusPill(
                            label = if (commentary.running) "ON" else "OFF",
                            ready = commentary.running,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    EcoBody(
                        "Say \"commentary chalu karo\" and Iris narrates what changes " +
                            "on screen — game, video or app. She speaks on real " +
                            "changes only, not every second. Banking screens stop " +
                            "commentary, password screens pause it, and low battery, " +
                            "screen-off or 30 minutes stop it to save power.",
                    )
                    if (commentary.lastLine.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        EcoBody("Last said: ${commentary.lastLine}", dim = true)
                    }
                    if (commentaryMessage.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        EcoBody(commentaryMessage)
                    }
                    Spacer(Modifier.height(12.dp))
                    if (commentary.running) {
                        EcoPrimaryButton("Stop commentary") {
                            commentaryMessage = ScreenCommentary.stop()
                        }
                    } else {
                        EcoPrimaryButton("Start commentary") {
                            commentaryMessage = ScreenCommentary.start(context)
                        }
                    }
                }
            }
        }

        item { EcoSectionLabel("Game Hindi dub") }
        item {
            EcoCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.RecordVoiceOver,
                            contentDescription = null,
                            tint = LiquidGlass.Ink,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        EcoTitle("Game Hindi Dub", modifier = Modifier.weight(1f))
                        EcoStatusPill(
                            label = if (
                                commentary.running &&
                                commentary.mode ==
                                ScreenCommentary.Mode.GAME_DUB_HINDI
                            ) {
                                "DUB ON"
                            } else {
                                "OFF"
                            },
                            ready = commentary.running &&
                                commentary.mode ==
                                ScreenCommentary.Mode.GAME_DUB_HINDI,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    EcoBody(
                        "Game khelo, Iris Hindi dubbing andaaz mein bolti " +
                            "rahegi — sirf jo screen par dikhega wahi, banaya " +
                            "hua kuch nahi. Banking screen par khud band, " +
                            "password screen par chup. Battery bachane ke " +
                            "liye 20 minute ya 20% battery par khud rukti hai. " +
                            "Band karna ho to bolo \"commentary band karo\" ya " +
                            "yahan Stop dabao.",
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            EcoTitle("Game ki awaaz halki karo")
                            Spacer(Modifier.height(2.dp))
                            EcoBody(
                                "Bolte waqt Android se game ka volume kam " +
                                    "karne ko kahegi — kuch games maan lete " +
                                    "hain, kuch nahi.",
                                dim = true,
                            )
                        }
                        Switch(
                            checked = duckGameAudio,
                            onCheckedChange = { duckGameAudio = it },
                            enabled = !commentary.running,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    if (commentary.running &&
                        commentary.mode == ScreenCommentary.Mode.GAME_DUB_HINDI
                    ) {
                        EcoPrimaryButton("Stop Hindi dub") {
                            commentaryMessage = ScreenCommentary.stop()
                        }
                    } else {
                        EcoPrimaryButton(
                            "Start Hindi dub",
                            enabled = !commentary.running,
                        ) {
                            commentaryMessage = ScreenCommentary.start(
                                context,
                                ScreenCommentary.Mode.GAME_DUB_HINDI,
                                duckGameAudio,
                            )
                        }
                    }
                }
            }
        }

        item { EcoSectionLabel("Camera vision") }
        item {
            EcoCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.PhotoCamera,
                            contentDescription = null,
                            tint = LiquidGlass.Ink,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        EcoTitle("Ask the camera", modifier = Modifier.weight(1f))
                        EcoStatusPill(
                            label = when {
                                cameraWanted &&
                                    permissionStage ==
                                    CameraVisionPolicy.PermissionStage.GRANTED -> "CAMERA ON"
                                permissionStage ==
                                    CameraVisionPolicy.PermissionStage.GRANTED -> "READY"
                                else -> "PERMISSION NEEDED"
                            },
                            ready = permissionStage ==
                                CameraVisionPolicy.PermissionStage.GRANTED,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    EcoBody(
                        "\"Camera se dekho, ye kya hai\" — point the camera, tap " +
                            "Capture, and Iris reads the text on-device and, when a " +
                            "vision model is configured in Agent → Brain, describes " +
                            "the thing. The photo is not saved unless you tap Save.",
                    )
                    Spacer(Modifier.height(10.dp))
                    EcoTextField(
                        value = question,
                        onValueChange = { question = it },
                        placeholder = "Ye kya hai? / Ispar kya likha hai?",
                    )
                    Spacer(Modifier.height(12.dp))

                    when (CameraVisionPolicy.nextStep(permissionStage)) {
                        CameraVisionPolicy.NextStep.EXPLAIN_AND_ASK -> {
                            EcoBody(
                                "Camera permission is needed so Iris can see what you " +
                                    "point at. The preview stays on this screen with a " +
                                    "red LIVE dot — nothing is captured in the background.",
                            )
                            Spacer(Modifier.height(10.dp))
                            EcoPrimaryButton("Allow camera") {
                                permissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        }
                        CameraVisionPolicy.NextStep.EXPLAIN_AND_SETTINGS -> {
                            EcoBody(
                                "Camera permission is switched off for Iris. Android " +
                                    "will not show the dialog again — turn it on in " +
                                    "system Settings, then come back.",
                            )
                            Spacer(Modifier.height(10.dp))
                            EcoPrimaryButton("Open app settings") {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.parse("package:${context.packageName}"),
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            }
                        }
                        CameraVisionPolicy.NextStep.OPEN_CAMERA -> {
                            if (!cameraWanted) {
                                EcoPrimaryButton("Open camera") {
                                    cameraError = ""
                                    cameraWanted = true
                                }
                            } else {
                                CameraPreviewBox(
                                    onError = { cameraError = it },
                                    captureRequest = { engine ->
                                        busy = true
                                        engine.capture { bitmap ->
                                            scope.launch(Dispatchers.Main) {
                                                if (bitmap == null) {
                                                    busy = false
                                                    cameraError =
                                                        "Photo nahi le payi — dobara " +
                                                            "Capture dabao."
                                                } else {
                                                    captured?.recycle()
                                                    captured = bitmap
                                                    answerPhoto(bitmap)
                                                }
                                            }
                                        }
                                    },
                                    busy = busy,
                                    onClose = { cameraWanted = false },
                                )
                            }
                        }
                    }

                    if (cameraError.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        EcoBody(cameraError)
                    }

                    captured?.let { bitmap ->
                        Spacer(Modifier.height(12.dp))
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "Captured photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .border(1.dp, LiquidGlass.StrokeSoft, RoundedCornerShape(18.dp)),
                        )
                    }
                    if (busy) {
                        Spacer(Modifier.height(10.dp))
                        EcoBody("Dekh rahi hoon…", dim = true)
                    }
                    answer?.let { a ->
                        Spacer(Modifier.height(10.dp))
                        EcoBody(a.text)
                        Spacer(Modifier.height(4.dp))
                        EcoBody("Source: ${a.sourceLabel}", dim = true)
                    }
                    if (saveMessage.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        EcoBody(saveMessage)
                    }
                    if (captured != null) {
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            EcoButton("Save photo") {
                                val bitmap = captured
                                if (bitmap != null &&
                                    CameraVisionPolicy.mayKeepPhoto(userTappedSave = true)
                                ) {
                                    scope.launch {
                                        val outcome = withContext(Dispatchers.IO) {
                                            CreationSharer.saveBitmapToGallery(context, bitmap)
                                        }
                                        saveMessage = outcome.message
                                    }
                                }
                            }
                            EcoButton("Clear photo") {
                                captured?.recycle()
                                captured = null
                                answer = null
                                saveMessage = "Photo hata diya — kahin save nahi hua tha."
                            }
                        }
                    }
                }
            }
        }
    }

    // Returning from system Settings with permission granted: re-check
    // on every resume, not only when the stage value changes.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                permissionStage = CameraVisionPolicy.PermissionStage.GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

/** Preview surface + LIVE dot + Capture/Close. Camera runs only while composed. */
@Composable
private fun CameraPreviewBox(
    onError: (String) -> Unit,
    captureRequest: (CameraEngine) -> Unit,
    busy: Boolean,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val engine = remember { CameraEngine(context.applicationContext) }
    DisposableEffect(engine) {
        onDispose { engine.close() }
    }
    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color.Black)
                .border(1.dp, LiquidGlass.StrokeSoft, RoundedCornerShape(18.dp)),
        ) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(
                                surface: android.graphics.SurfaceTexture,
                                width: Int,
                                height: Int,
                            ) {
                                engine.start(this@apply, onError)
                            }

                            override fun onSurfaceTextureSizeChanged(
                                surface: android.graphics.SurfaceTexture,
                                width: Int,
                                height: Int,
                            ) = Unit

                            override fun onSurfaceTextureDestroyed(
                                surface: android.graphics.SurfaceTexture,
                            ): Boolean {
                                engine.close()
                                return true
                            }

                            override fun onSurfaceTextureUpdated(
                                surface: android.graphics.SurfaceTexture,
                            ) = Unit
                        }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF3B30)),
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    "CAMERA ON",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            EcoPrimaryButton(if (busy) "Dekh rahi hoon…" else "Capture", enabled = !busy) {
                captureRequest(engine)
            }
            EcoButton("Close camera") {
                engine.close()
                onClose()
            }
        }
    }
}
