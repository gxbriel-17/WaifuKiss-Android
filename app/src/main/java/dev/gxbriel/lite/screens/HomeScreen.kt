package dev.gxbriel.lite.screens

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gxbriel.lite.artwork.Artwork
import dev.gxbriel.lite.Catalog
import dev.gxbriel.lite.Corners
import dev.gxbriel.lite.GameStore
import dev.gxbriel.lite.HomePink
import dev.gxbriel.lite.HomeStoryLabel
import dev.gxbriel.lite.Ink
import dev.gxbriel.lite.JellyButton
import dev.gxbriel.lite.JellyButtonStyle
import dev.gxbriel.lite.Muted
import dev.gxbriel.lite.Panel
import dev.gxbriel.lite.Paper
import dev.gxbriel.lite.PrimaryButton
import dev.gxbriel.lite.ProgressPercent
import dev.gxbriel.lite.ProgressTrack
import kotlin.math.round

@Composable
internal fun Home(
    catalog: Catalog,
    store: GameStore,
    accent: Color,
    onPlay: () -> Unit,
    onGallery: () -> Unit
) {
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
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(Modifier.fillMaxWidth().weight(1f).clip(Corners)) {
            Artwork(
                character = character,
                index = stage,
                modifier = Modifier.matchParentSize().let {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !store.reducedEffects) {
                        it.blur(10.dp)
                    } else it
                }
            )
            Box(
                Modifier.matchParentSize().background(
                    Brush.verticalGradient(
                        0.45f to Color.Transparent,
                        0.72f to Ink.copy(alpha = 0.55f),
                        1.0f to Ink.copy(alpha = 0.94f)
                    )
                )
            )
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
                    Canvas(modifier = Modifier.size(18.dp)) {
                        val w = size.width
                        val h = size.height
                        val stroke = Stroke(width = 1.8.dp.toPx())
                        drawRoundRect(
                            color = Paper,
                            topLeft = Offset(w * 0.08f, h * 0.14f),
                            size = Size(w * 0.84f, h * 0.72f),
                            cornerRadius = CornerRadius(3.dp.toPx()),
                            style = stroke
                        )
                        drawCircle(
                            color = Paper,
                            radius = w * 0.09f,
                            center = Offset(w * 0.32f, h * 0.36f)
                        )
                        val path = Path().apply {
                            moveTo(w * 0.18f, h * 0.74f)
                            lineTo(w * 0.42f, h * 0.50f)
                            lineTo(w * 0.58f, h * 0.64f)
                            lineTo(w * 0.70f, h * 0.52f)
                            lineTo(w * 0.84f, h * 0.74f)
                        }
                        drawPath(
                            path = path,
                            color = Paper,
                            style = Stroke(
                                width = 1.6.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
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

internal fun formatCollectionProgressPercent(done: Int, total: Int): String = when {
    total <= 0 || done <= 0 -> "0%"
    done >= total -> "100%"
    else -> {
        val tenths = round((done.toDouble() / total.toDouble()) * 1000.0).toInt().coerceIn(0, 1000)
        if (tenths % 10 == 0) "${tenths / 10}%" else "${tenths / 10},${tenths % 10}%"
    }
}
