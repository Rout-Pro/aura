package com.aura.aura_ui.newsroom

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.aura_ui.agent.commands.LatestNews
import com.aura.aura_ui.agent.commands.NewsHeadline
import kotlin.math.hypot

/**
 * World Monitor screen (Iris v19, Team I) — khabar naksha + AI khabar saar.
 *
 * Self-contained in the newsroom package; navigation wiring is one call:
 * `WorldMonitorScreen(onBack = { ... })` from wherever the shell routes
 * (suggested: Agent tab → Studios/Command Center → "World Monitor").
 *
 * The naksha is a light canvas (graticule + bindu), no map library.
 * A bindu appears only where a headline itself names a place; headlines
 * without a named place stay in the honest list below the map. Tapping a
 * bindu selects that place and shows its headlines; tapping a headline
 * opens the publisher link the feed carried (user's own tap).
 */

private val Bg = Color(0xFF0B0E14)
private val Card = Color(0xFF151A24)
private val Stroke = Color(0xFF2A3242)
private val TextMain = Color(0xFFF2F4F8)
private val TextDim = Color(0xFF9AA6B8)
private val Accent = Color(0xFF4CC38A)
private val Caution = Color(0xFFF5A524)

private enum class NewsroomTab { AI_KHABAR, WORLD_MAP }

@Composable
fun WorldMonitorScreen(onBack: () -> Unit) {
    var tab by remember { mutableStateOf(NewsroomTab.WORLD_MAP) }
    var refresh by remember { mutableIntStateOf(0) }

    var worldState by remember { mutableStateOf<WorldMonitorResult?>(null) }
    var aiState by remember { mutableStateOf<AiNewsResult?>(null) }

    LaunchedEffect(refresh) {
        worldState = null
        aiState = null
        worldState = WorldMonitorFetcher().fetch()
        aiState = AiNewsFetcher().fetchDigest()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "‹",
                color = TextMain,
                fontSize = 26.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onBack() }
                    .padding(horizontal = 10.dp, vertical = 2.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text("World Monitor", color = TextMain, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "Asal feed ki khabar — bindu sirf wahan, jahan khabar ne jagah ka naam liya.",
                    color = TextDim,
                    fontSize = 12.sp,
                )
            }
            Text(
                "Refresh",
                color = Accent,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .border(1.dp, Stroke, RoundedCornerShape(10.dp))
                    .clickable { refresh++ }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Card)
                .border(1.dp, Stroke, RoundedCornerShape(12.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TabButton("World Map", tab == NewsroomTab.WORLD_MAP, Modifier.weight(1f)) {
                tab = NewsroomTab.WORLD_MAP
            }
            TabButton("AI Khabar", tab == NewsroomTab.AI_KHABAR, Modifier.weight(1f)) {
                tab = NewsroomTab.AI_KHABAR
            }
        }
        Spacer(Modifier.height(12.dp))

        when (tab) {
            NewsroomTab.WORLD_MAP -> WorldMapTab(worldState)
            NewsroomTab.AI_KHABAR -> AiKhabarTab(aiState)
        }
    }
}

@Composable
private fun TabButton(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) Color(0xFF24304A) else Color.Transparent)
            .clickable { onClick() }
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) TextMain else TextDim,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun WorldMapTab(state: WorldMonitorResult?) {
    val context = LocalContext.current
    var selectedPlace by remember { mutableStateOf<String?>(null) }

    when (state) {
        null -> StatusCard("Duniya ki taaza khabar la rahi hoon…")
        is WorldMonitorResult.Failure -> StatusCard(
            "Abhi world khabar nahi mil payi (${state.reason}). " +
                "Purani khabar ko taaza kehkar nahi dikhaungi — Refresh dabakar phir dekho.",
        )
        is WorldMonitorResult.Success -> {
            val data = state.data
            val selected = data.points.firstOrNull { it.place.name == selectedPlace }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Card)
                            .border(1.dp, Stroke, RoundedCornerShape(16.dp))
                            .padding(12.dp),
                    ) {
                        Text(
                            "${data.points.size} jagah par bindu · ${data.unlocated.size} khabar bina jagah ke",
                            color = TextDim,
                            fontSize = 12.sp,
                        )
                        Spacer(Modifier.height(8.dp))
                        WorldCanvas(
                            points = data.points,
                            selectedPlace = selectedPlace,
                            onSelect = { selectedPlace = it },
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (data.points.isEmpty()) {
                                "Is fetch ki kisi khabar ne jaani-pehchani jagah ka naam nahi liya, " +
                                    "isliye naksha khaali hai — nakli bindu nahi banaya."
                            } else {
                                "Bindu par tap karo, wahan ki khabar neeche dikhegi."
                            },
                            color = TextDim,
                            fontSize = 12.sp,
                        )
                    }
                }
                if (selected != null) {
                    item {
                        SectionTitle("${selected.place.name} — ${selected.headlines.size} khabar")
                    }
                    items(selected.headlines) { headline ->
                        HeadlineCard(headline) { openLink(context, headline) }
                    }
                } else if (data.points.isNotEmpty()) {
                    item { SectionTitle("Jagah chuno") }
                    items(data.points) { point ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Card)
                                .border(1.dp, Stroke, RoundedCornerShape(12.dp))
                                .clickable { selectedPlace = point.place.name }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                point.place.name,
                                color = TextMain,
                                fontSize = 14.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text("${point.headlines.size} khabar", color = TextDim, fontSize = 12.sp)
                        }
                    }
                }
                if (data.unlocated.isNotEmpty()) {
                    item {
                        SectionTitle("Jagah khabar mein nahi mili — list mein hi hai")
                    }
                    items(data.unlocated) { headline ->
                        HeadlineCard(headline) { openLink(context, headline) }
                    }
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}

/** Light canvas naksha: graticule lines + one bindu per named place. */
@Composable
private fun WorldCanvas(
    points: List<WorldPoint>,
    selectedPlace: String?,
    onSelect: (String) -> Unit,
) {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF0E1420))
            .pointerInput(points) {
                detectTapGestures { tap ->
                    // Nearest bindu within a finger-friendly radius wins.
                    val nearest = points.minByOrNull { point ->
                        hypot(
                            (point.xFraction * size.width - tap.x).toFloat(),
                            (point.yFraction * size.height - tap.y).toFloat(),
                        )
                    }
                    if (nearest != null) {
                        val distance = hypot(
                            (nearest.xFraction * size.width - tap.x).toFloat(),
                            (nearest.yFraction * size.height - tap.y).toFloat(),
                        )
                        if (distance <= 44f) onSelect(nearest.place.name)
                    }
                }
            },
    ) {
        val grid = Color(0xFF22304A)
        // Longitude lines every 30°, latitude every 30°; equator brighter.
        for (lon in -150..150 step 30) {
            val x = ((lon + 180) / 360f) * size.width
            drawLine(grid, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
        }
        for (lat in -60..60 step 30) {
            val y = ((90 - lat) / 180f) * size.height
            drawLine(
                if (lat == 0) Color(0xFF33486E) else grid,
                Offset(0f, y),
                Offset(size.width, y),
                strokeWidth = 1f,
            )
        }
        for (point in points) {
            val center = Offset(
                (point.xFraction * size.width).toFloat(),
                (point.yFraction * size.height).toFloat(),
            )
            val isSelected = point.place.name == selectedPlace
            val radius = if (isSelected) 9f else 6f + minOf(point.headlines.size, 4).toFloat()
            drawCircle(
                color = if (isSelected) Caution else Accent,
                radius = radius,
                center = center,
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.85f),
                radius = radius,
                center = center,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f),
            )
        }
    }
}

@Composable
private fun AiKhabarTab(state: AiNewsResult?) {
    val context = LocalContext.current
    when (state) {
        null -> StatusCard("AI ki taaza khabar la rahi hoon…")
        is AiNewsResult.Failure -> StatusCard(AiNewsDigest.UNAVAILABLE_REPLY)
        is AiNewsResult.Success -> {
            val items = state.digest.items
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Text(
                        "Label imaandaar andaaza hai: kai sources = pakki taraf, " +
                            "hype shabd = afwah watch. Headline asal feed se hai.",
                        color = TextDim,
                        fontSize = 12.sp,
                    )
                }
                items(items) { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Card)
                            .border(1.dp, Stroke, RoundedCornerShape(14.dp))
                            .clickable { openLink(context, item.headline) }
                            .padding(14.dp),
                    ) {
                        Text(
                            AiNewsDigest.labelText(item.label),
                            color = if (item.label == NewsLabel.HYPE_WATCH) Caution else Accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(5.dp))
                        Text(item.headline.title, color = TextMain, fontSize = 15.sp)
                        Spacer(Modifier.height(5.dp))
                        Text(
                            attribution(item.headline),
                            color = TextDim,
                            fontSize = 12.sp,
                        )
                        Text(
                            "Wajah: ${item.labelReason}",
                            color = TextDim,
                            fontSize = 12.sp,
                        )
                    }
                }
                item { Spacer(Modifier.height(20.dp)) }
            }
        }
    }
}

@Composable
private fun HeadlineCard(headline: NewsHeadline, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Card)
            .border(1.dp, Stroke, RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .padding(14.dp),
    ) {
        Text(headline.title, color = TextMain, fontSize = 15.sp)
        Spacer(Modifier.height(5.dp))
        Text(attribution(headline), color = TextDim, fontSize = 12.sp)
    }
}

private fun attribution(headline: NewsHeadline): String {
    val source = headline.source?.takeIf { it.isNotBlank() } ?: "source feed mein nahi diya"
    val time = headline.publishedAtEpochMs
        ?.let { LatestNews.relativeTime(it, System.currentTimeMillis()) }
        ?: "samay feed mein nahi diya"
    return "$source · $time"
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun StatusCard(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Card)
            .border(1.dp, Stroke, RoundedCornerShape(14.dp))
            .padding(16.dp),
    ) {
        Text(text, color = TextDim, fontSize = 14.sp)
    }
}

/** Open the publisher link exactly as the feed carried it. User tap only. */
private fun openLink(context: android.content.Context, headline: NewsHeadline) {
    val link = headline.link?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
        ?: return
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
    }
}
