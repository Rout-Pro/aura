package com.aura.aura_ui.ecosystem

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.presentation.components.OrbReaction
import com.aura.aura_ui.presentation.components.ReactionKind
import com.aura.aura_ui.presentation.components.ReactionMediaAssignment
import com.aura.aura_ui.presentation.components.ReactionMediaStore
import com.aura.aura_ui.presentation.components.ReactionMediaType
import com.aura.aura_ui.presentation.components.ReactionMediaView
import com.aura.aura_ui.presentation.components.reactionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ============================================================================
// ORB REACTIONS (v29) — assign your own photo/video to every reaction.
// The media lives on this phone only; Iris never downloads reference
// artwork. Photo background is removed on-device (edge flood-fill
// cutout — best on plain backgrounds), shown static in the Orb.
// Video loops muted inside the Orb. Unassigned reactions keep the
// built-in Canvas reaction. Uninstall wipes these files unless a
// Backup was exported first.
// ============================================================================

@Composable
fun OrbReactionsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var assignments by remember {
        mutableStateOf<Map<ReactionKind, ReactionMediaAssignment>>(emptyMap())
    }
    var pendingKind by remember { mutableStateOf<ReactionKind?>(null) }
    var pendingIsPhoto by remember { mutableStateOf(true) }
    var preview by remember {
        mutableStateOf<Pair<ReactionKind, ReactionMediaStore.PreparedPhoto>?>(null)
    }
    var removeBg by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun refresh() {
        scope.launch {
            assignments = withContext(Dispatchers.IO) {
                ReactionMediaStore.all(context)
            }
        }
    }
    LaunchedEffect(Unit) { refresh() }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val kind = pendingKind
        val isPhoto = pendingIsPhoto
        pendingKind = null
        if (uri == null || kind == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            if (isPhoto) {
                // v36: auto-fit first (face/subject detection, whole
                // subject inside the circle), preview, then save.
                val prepared = ReactionMediaStore.preparePhoto(context, uri, removeBg)
                busy = false
                prepared.fold(
                    onSuccess = { preview = kind to it },
                    onFailure = { e ->
                        status = "Nahi laga: ${e.message ?: "file ki dikkat"}"
                    },
                )
                return@launch
            }
            val result = ReactionMediaStore.import(context, kind, uri, removeBg)
            busy = false
            status = result.fold(
                onSuccess = { a ->
                    when {
                        a.type == ReactionMediaType.VIDEO ->
                            "${reactionLabel(kind)} — video lag gaya, Orb mein loop chalega."
                        a.bgRemoved ->
                            "${reactionLabel(kind)} — photo lag gayi, background hat gaya."
                        else ->
                            "${reactionLabel(kind)} — photo lag gayi. Background saaf " +
                                "nahi hata (busy background hoga), photo waisi hi dikhegi."
                    }
                },
                onFailure = { e -> "Nahi laga: ${e.message ?: "file ki dikkat"}" },
            )
            refresh()
        }
    }

    // v34 Abuse Reaction Sound slots (his own audio, phone only).
    var abuseSlotNames by remember { mutableStateOf<List<String?>>(emptyList()) }
    var pendingSlot by remember { mutableStateOf<Int?>(null) }
    val abuseEnabled by com.aura.aura_ui.voice.AbuseReactionSounds.enabled
        .collectAsState()
    fun refreshSlots() {
        abuseSlotNames = (0 until com.aura.aura_ui.voice.AbuseReactionSounds.SLOT_COUNT)
            .map { com.aura.aura_ui.voice.AbuseReactionSounds.slotName(context, it) }
    }
    LaunchedEffect(Unit) { refreshSlots() }
    val audioPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val slot = pendingSlot
        pendingSlot = null
        if (uri == null || slot == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                com.aura.aura_ui.voice.AbuseReactionSounds.assign(context, slot, uri)
            }
            status = result.fold(
                onSuccess = { "Slot ${slot + 1} mein audio lag gaya: $it" },
                onFailure = { "Nahi laga: ${it.message ?: "file ki dikkat"}" },
            )
            refreshSlots()
        }
    }

    var naughtySlotNames by remember { mutableStateOf<List<String?>>(emptyList()) }
    var pendingNaughtySlot by remember { mutableStateOf<Int?>(null) }
    val naughtyEnabled by com.aura.aura_ui.voice.NaughtySoundSlots.enabled
        .collectAsState()
    fun refreshNaughtySlots() {
        naughtySlotNames =
            (0 until com.aura.aura_ui.voice.NaughtySoundSlots.SLOT_COUNT)
                .map { com.aura.aura_ui.voice.NaughtySoundSlots.slotName(context, it) }
    }
    LaunchedEffect(Unit) { refreshNaughtySlots() }
    val naughtyPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        val slot = pendingNaughtySlot
        pendingNaughtySlot = null
        if (uri == null || slot == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                com.aura.aura_ui.voice.NaughtySoundSlots.assign(context, slot, uri)
            }
            status = result.fold(
                onSuccess = { "Naughty Slot ${slot + 1} mein audio lag gaya: $it" },
                onFailure = { "Nahi laga: ${it.message ?: "file ki dikkat"}" },
            )
            refreshNaughtySlots()
        }
    }

    val kinds = ReactionKind.entries.filter { it != ReactionKind.NONE }

    EcoScreen(
        title = "Orb Reactions",
        subtitle = "Apni photo/video har reaction mein lagao — Orb ke andar dikhegi, photo hilegi nahi.",
        onBack = onBack,
    ) {
        item {
            EcoCard {
                Column {
                    EcoTitle("Kaise kaam karta hai")
                    Spacer(Modifier.height(4.dp))
                    EcoBody(
                        "Har reaction par Assign Photo ya Assign Video dabao aur apni " +
                            "gallery se file chuno. Photo khud Orb ke andar fit ho jati hai " +
                            "(face/subject pehchankar, poora subject circle ke andar, " +
                            "sir nahi katega) aur save se pehle preview dikhta hai jahan " +
                            "zoom/pan khud bhi badal sakte ho. Photo ka background phone par hi " +
                            "hataya jata hai (saade/plain background par sabse saaf), " +
                            "photo Orb mein sthir dikhti hai — hilti nahi. Video bina " +
                            "awaaz loop chalta hai. Jo reaction khaali hai, usmein " +
                            "built-in reaction dikhega. Files phone par rehti hain; " +
                            "app uninstall karne se mit jayengi (Backup mein ye media " +
                            "shamil nahi hai), isliye asal photo/video gallery mein bhi rakho.",
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        EcoBody("Photo background remove karo")
                        Switch(checked = removeBg, onCheckedChange = { removeBg = it })
                    }
                    status?.let {
                        Spacer(Modifier.height(6.dp))
                        EcoBody(it)
                    }
                    if (busy) {
                        Spacer(Modifier.height(6.dp))
                        EcoBody("Laga raha hoon…", dim = true)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        item {
            EcoCard {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        EcoTitle("Abuse Reaction Sounds")
                        Switch(
                            checked = abuseEnabled,
                            onCheckedChange = { v ->
                                com.aura.aura_ui.voice.AbuseReactionSounds
                                    .setEnabled(context, v)
                            },
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    EcoBody(
                        "Koi gali de to yahan lagayi hui audio sunegi — pehle " +
                            "Slot 1, phir dobara gali par Slot 2, phir 3... " +
                            "aise hi order mein chalegi. Kuch der shaanti rahi " +
                            "to wapas Slot 1 se shuru hogi. Apni audio file " +
                            "phone se lagao; files sirf isi phone par rehti " +
                            "hain, Backup mein shamil nahi hain, aur app " +
                            "uninstall karne se mit jayengi. Koi slot khaali " +
                            "hai to sirf shaant jawab aur annoyed reaction " +
                            "aayega. Silent mode, call ya BIG MUTE mein awaaz " +
                            "nahi bajegi.",
                    )
                    (0 until com.aura.aura_ui.voice.AbuseReactionSounds.SLOT_COUNT)
                        .forEach { slot ->
                            Spacer(Modifier.height(10.dp))
                            EcoTitle("Slot ${slot + 1}")
                            EcoBody(
                                abuseSlotNames.getOrNull(slot)
                                    ?: "Khaali hai — audio lagao",
                                dim = true,
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                EcoButton("Assign Audio") {
                                    pendingSlot = slot
                                    audioPicker.launch(arrayOf("audio/*"))
                                }
                                if (abuseSlotNames.getOrNull(slot) != null) {
                                    EcoButton("Test") {
                                        val played = com.aura.aura_ui.voice
                                            .AbuseReactionSounds.test(context, slot)
                                        if (!played) {
                                            status = "Awaaz nahi baji — silent " +
                                                "mode, call ya BIG MUTE check karo."
                                        }
                                    }
                                    EcoButton("Remove") {
                                        com.aura.aura_ui.voice.AbuseReactionSounds
                                            .remove(context, slot)
                                        status = "Slot ${slot + 1} khaali kar diya."
                                        refreshSlots()
                                    }
                                }
                            }
                        }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        item {
            EcoCard {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        EcoTitle("Naughty Sound Slots")
                        Switch(
                            checked = naughtyEnabled,
                            onCheckedChange = { v ->
                                com.aura.aura_ui.voice.NaughtySoundSlots
                                    .setEnabled(context, v)
                            },
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    EcoBody(
                        "\"Naughty suna do\" bolne ya likhne par yahan " +
                            "lagayi hui audio bajegi — pehle Slot 1, phir " +
                            "dobara bolne par Slot 2, phir 3... aise hi " +
                            "order mein. Apni audio file phone se lagao; " +
                            "files sirf isi phone par rehti hain, Backup " +
                            "mein shamil nahi hain, aur app uninstall " +
                            "karne se mit jayengi. Silent mode, call ya " +
                            "BIG MUTE mein awaaz nahi bajegi.",
                    )
                    (0 until com.aura.aura_ui.voice.NaughtySoundSlots.SLOT_COUNT)
                        .forEach { slot ->
                            Spacer(Modifier.height(10.dp))
                            EcoTitle("Slot ${slot + 1}")
                            EcoBody(
                                naughtySlotNames.getOrNull(slot)
                                    ?: "Khaali hai — audio lagao",
                                dim = true,
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                EcoButton("Assign Audio") {
                                    pendingNaughtySlot = slot
                                    naughtyPicker.launch(arrayOf("audio/*"))
                                }
                                if (naughtySlotNames.getOrNull(slot) != null) {
                                    EcoButton("Test") {
                                        val played = com.aura.aura_ui.voice
                                            .NaughtySoundSlots.test(context, slot)
                                        if (!played) {
                                            status = "Awaaz nahi baji — silent " +
                                                "mode, call ya BIG MUTE check karo."
                                        }
                                    }
                                    EcoButton("Remove") {
                                        com.aura.aura_ui.voice.NaughtySoundSlots
                                            .remove(context, slot)
                                        status = "Naughty Slot ${slot + 1} khaali kar diya."
                                        refreshNaughtySlots()
                                    }
                                }
                            }
                        }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        items(kinds, key = { it.name }) { kind ->
            val assignment = assignments[kind]
            EcoCard {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (assignment != null) {
                            ReactionMediaView(assignment = assignment, size = 54.dp)
                            Spacer(Modifier.width(12.dp))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            EcoTitle(reactionLabel(kind) ?: kind.name)
                            EcoBody(
                                when {
                                    assignment == null -> "Built-in reaction (koi photo/video nahi)"
                                    assignment.type == ReactionMediaType.VIDEO ->
                                        "Video laga hai" +
                                            if (assignment.audio) " · awaaz ON" else " · muted loop"
                                    assignment.bgRemoved -> "Photo lagi hai · background hata hua"
                                    else -> "Photo lagi hai"
                                },
                                dim = true,
                            )
                        }
                        EcoStatusPill(
                            label = if (assignment != null) "YOUR MEDIA" else "BUILT-IN",
                            ready = assignment != null,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EcoButton("Assign Photo") {
                            pendingKind = kind
                            pendingIsPhoto = true
                            picker.launch(arrayOf("image/*"))
                        }
                        EcoButton("Assign Video") {
                            pendingKind = kind
                            pendingIsPhoto = false
                            picker.launch(arrayOf("video/*"))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EcoButton("Preview") { OrbReaction.trigger(kind) }
                        if (assignment != null) {
                            EcoButton("Remove") {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        ReactionMediaStore.remove(context, kind)
                                    }
                                    status = "${reactionLabel(kind)} — media hata diya."
                                    refresh()
                                }
                            }
                        }
                    }
                    if (assignment != null) {
                        Spacer(Modifier.height(8.dp))
                        EcoBody("Zoom", dim = true)
                        Slider(
                            value = assignment.zoom,
                            onValueChange = { v ->
                                val next = assignment.copy(zoom = v)
                                assignments = assignments + (kind to next)
                            },
                            onValueChangeFinished = {
                                assignments[kind]?.let {
                                    scope.launch(Dispatchers.IO) {
                                        ReactionMediaStore.save(context, it)
                                    }
                                }
                            },
                            valueRange = 0.5f..3f,
                        )
                        EcoBody("Left – Right", dim = true)
                        Slider(
                            value = assignment.panX,
                            onValueChange = { v ->
                                assignments = assignments + (kind to assignment.copy(panX = v))
                            },
                            onValueChangeFinished = {
                                assignments[kind]?.let {
                                    scope.launch(Dispatchers.IO) {
                                        ReactionMediaStore.save(context, it)
                                    }
                                }
                            },
                            valueRange = -1f..1f,
                        )
                        EcoBody("Up – Down", dim = true)
                        Slider(
                            value = assignment.panY,
                            onValueChange = { v ->
                                assignments = assignments + (kind to assignment.copy(panY = v))
                            },
                            onValueChangeFinished = {
                                assignments[kind]?.let {
                                    scope.launch(Dispatchers.IO) {
                                        ReactionMediaStore.save(context, it)
                                    }
                                }
                            },
                            valueRange = -1f..1f,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            EcoBody(if (assignment.fill) "Fill Orb" else "Fit whole")
                            Switch(
                                checked = assignment.fill,
                                onCheckedChange = { v ->
                                    val next = assignment.copy(fill = v)
                                    assignments = assignments + (kind to next)
                                    scope.launch(Dispatchers.IO) {
                                        ReactionMediaStore.save(context, next)
                                    }
                                },
                            )
                        }
                        if (assignment.type == ReactionMediaType.VIDEO) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                EcoBody("Video awaaz")
                                Switch(
                                    checked = assignment.audio,
                                    onCheckedChange = { v ->
                                        val next = assignment.copy(audio = v)
                                        assignments = assignments + (kind to next)
                                        scope.launch(Dispatchers.IO) {
                                            ReactionMediaStore.save(context, next)
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    // v36 photo preview: auto-fitted circle preview + manual zoom/pan,
    // saved only when the user taps Save.
    preview?.let { (kind, prepared) ->
        var zoom by remember(kind) { mutableStateOf(1f) }
        var panX by remember(kind) { mutableStateOf(0f) }
        var panY by remember(kind) { mutableStateOf(0f) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { preview = null },
            title = { EcoTitle("${reactionLabel(kind)} — photo preview") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .width(190.dp)
                            .height(190.dp)
                            .androidx.compose.ui.draw.clip(
                                androidx.compose.foundation.shape.CircleShape,
                            )
                            .androidx.compose.foundation.background(
                                androidx.compose.ui.graphics.Color(0xFF10131E),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.foundation.Image(
                            bitmap = prepared.bitmap.asImageBitmap(),
                            contentDescription = "Orb photo preview",
                            contentScale =
                                androidx.compose.ui.layout.ContentScale.Fit,
                            modifier = Modifier
                                .width(190.dp)
                                .height(190.dp)
                                .androidx.compose.ui.graphics.graphicsLayer {
                                    scaleX = zoom
                                    scaleY = zoom
                                    translationX = panX * 190f * 0.35f
                                    translationY = panY * 190f * 0.35f
                                },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    EcoBody(
                        when {
                            prepared.faceFound && prepared.bgRemoved ->
                                "Face pehchana, background hata, poora subject " +
                                    "circle ke andar fit hai."
                            prepared.faceFound ->
                                "Face pehchana, poora subject circle ke " +
                                    "andar fit hai."
                            prepared.subjectFound ->
                                "Subject pehchankar fit kiya — poora " +
                                    "circle ke andar hai."
                            else ->
                                "Poori photo circle ke andar fit ki hai."
                        },
                        dim = true,
                    )
                    Spacer(Modifier.height(8.dp))
                    EcoBody("Zoom", dim = true)
                    Slider(
                        value = zoom,
                        onValueChange = { zoom = it },
                        valueRange = 0.5f..3f,
                    )
                    EcoBody("Left – Right", dim = true)
                    Slider(
                        value = panX,
                        onValueChange = { panX = it },
                        valueRange = -1f..1f,
                    )
                    EcoBody("Up – Down", dim = true)
                    Slider(
                        value = panY,
                        onValueChange = { panY = it },
                        valueRange = -1f..1f,
                    )
                }
            },
            confirmButton = {
                EcoPrimaryButton("Save photo") {
                    val toSave = preview
                    preview = null
                    if (toSave != null) {
                        busy = true
                        scope.launch {
                            ReactionMediaStore.savePreparedPhoto(
                                context, toSave.first, toSave.second,
                                zoom, panX, panY,
                            )
                            busy = false
                            status = "${reactionLabel(toSave.first)} — photo " +
                                "lag gayi, Orb mein poori fit dikhegi."
                            refresh()
                        }
                    }
                }
            },
            dismissButton = {
                EcoButton("Cancel") { preview = null }
            },
        )
    }
}
