package dev.gxbriel.lite.screens

import dev.gxbriel.lite.Artwork
import dev.gxbriel.lite.Catalog
import dev.gxbriel.lite.Character
import dev.gxbriel.lite.Corners
import dev.gxbriel.lite.GameStore
import dev.gxbriel.lite.HomePink
import dev.gxbriel.lite.HomeStoryLabel
import dev.gxbriel.lite.Ink
import dev.gxbriel.lite.JellyButton
import dev.gxbriel.lite.JellyButtonStyle
import dev.gxbriel.lite.Muted
import dev.gxbriel.lite.Paper
import dev.gxbriel.lite.Panel
import dev.gxbriel.lite.PrimaryButton
import dev.gxbriel.lite.ProgressPercent
import dev.gxbriel.lite.ProgressTrack
import dev.gxbriel.lite.formatCollectionProgressPercent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
internal fun GameHeaderSlot(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .heightIn(min = 52.dp)
            .testTag("game_header"),
        content = content
    )
}

@Composable
internal fun GameHeader(character: Character, store: GameStore, accent: Color, modifier: Modifier) {
    var completed by remember(character.id) { mutableIntStateOf(0) }
    LaunchedEffect(character.id, store) {
        snapshotFlow { store.progress.getValue(character.id).completed }
            .distinctUntilChanged()
            .collectLatest { completed = it }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            character.name,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        StageProgressDots(stageCount = character.stages.size, completed = completed, accent = accent)
    }
}

@Composable
internal fun Home(catalog: Catalog, store: GameStore, accent: Color,
                 onPlay: () -> Unit, onGallery: () -> Unit) {
    val total = catalog.characters.sumOf { it.stages.size }
    val done = store.progress.values.sumOf { it.completed }
    val activeId = store.resolveLaunchCharacterId()
    val character = catalog.characters.firstOrNull { it.id == activeId } ?: catalog.characters.first()
    val stage = store.progress.getValue(character.id).completed.coerceAtMost(character.stages.lastIndex)
    fun quantity(value: Int, one: String, few: String, many: String): String = when {
        value % 100 in 11..14 -> many
        value % 10 == 1 -> one
        value % 10 in 2..4 -> few
        else -> many
    }
    Column(Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxWidth().weight(1f).clip(Corners)) {
            Artwork(
                character = character,
                index = stage,
                modifier = Modifier.matchParentSize().let {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && !store.reducedEffects) {
                        it.blur(10.dp)
                    } else it
                }
            )
            Box(Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    0.45f to Color.Transparent,
                    0.72f to Ink.copy(alpha = 0.55f),
                    1.0f to Ink.copy(alpha = 0.94f)
                )
            ))
            Column(
                Modifier.align(Alignment.BottomStart).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Текущая история",
                    color = HomeStoryLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    character.name,
                    color = Paper,
                    fontSize = 26.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                PrimaryButton(
                    text = when {
                        done == 0 && store.progress.values.all { it.taps == 0 } -> "Играть"
                        done == total -> "Открыть галерею"
                        else -> "Продолжить"
                    },
                    onClick = onPlay,
                    fontSize = 18.sp,
                    accent = accent,
                    hapticsEnabled = store.haptics,
                    reducedEffects = store.reducedEffects,
                    shineDelayMillis = 0
                )
            }
        }
        if (done < total) {
            JellyButton(
                onClick = onGallery,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                style = JellyButtonStyle.Secondary,
                accent = accent,
                hapticsEnabled = store.haptics,
                reducedEffects = store.reducedEffects,
                shineDelayMillis = 900
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    androidx.compose.foundation.Canvas(modifier = Modifier.size(18.dp)) {
                        val w = size.width
                        val h = size.height
                        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.8.dp.toPx())
                        drawRoundRect(
                            color = Paper,
                            topLeft = androidx.compose.ui.geometry.Offset(w * 0.08f, h * 0.14f),
                            size = androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.72f),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
                            style = stroke
                        )
                        drawCircle(
                            color = Paper,
                            radius = w * 0.09f,
                            center = androidx.compose.ui.geometry.Offset(w * 0.32f, h * 0.36f)
                        )
                        val path = androidx.compose.ui.graphics.Path().apply {
                            moveTo(w * 0.18f, h * 0.74f)
                            lineTo(w * 0.42f, h * 0.50f)
                            lineTo(w * 0.58f, h * 0.64f)
                            lineTo(w * 0.70f, h * 0.52f)
                            lineTo(w * 0.84f, h * 0.74f)
                        }
                        drawPath(
                            path = path,
                            color = Paper,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = 1.6.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                                join = androidx.compose.ui.graphics.StrokeJoin.Round
                            )
                        )
                    }
                    Text(
                        "Коллекция",
                        color = Paper,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = Corners) {
            val fraction = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
            val percentText = formatCollectionProgressPercent(done, total)
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Твоя коллекция",
                        color = Paper,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "$done из $total",
                        color = HomePink,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(9.dp)
                        .clip(CircleShape)
                        .background(ProgressTrack)
                ) {
                    if (fraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(HomePink)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${catalog.characters.size} ${quantity(catalog.characters.size, "героиня", "героини", "героинь")}",
                        color = Muted,
                        fontSize = 12.sp
                    )
                    Text(
                        percentText,
                        color = ProgressPercent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun StageProgressDots(stageCount: Int, completed: Int, accent: Color) {
    val listState = rememberLazyListState()
    LaunchedEffect(completed, stageCount) {
        if (stageCount > 16) {
            listState.animateScrollToItem(completed.coerceIn(0, stageCount - 1))
        }
    }
    val current = completed.coerceAtMost(stageCount - 1)
    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth().height(14.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(stageCount, key = { it }, contentType = { "stage_chip" }) { index ->
            val target = when {
                index < completed -> accent
                index == current && completed < stageCount -> Paper
                else -> Panel
            }
            val color by animateColorAsState(target, label = "stage_dot")
            Box(
                Modifier
                    .size(if (index == current && completed < stageCount) 8.dp else 6.dp)
                    .background(color, CircleShape)
            )
        }
    }
}


