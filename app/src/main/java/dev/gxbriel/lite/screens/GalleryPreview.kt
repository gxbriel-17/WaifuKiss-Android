package dev.gxbriel.lite.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import dev.gxbriel.lite.artwork.Artwork
import dev.gxbriel.lite.Character
import dev.gxbriel.lite.Corners
import dev.gxbriel.lite.Ink
import dev.gxbriel.lite.Muted
import dev.gxbriel.lite.Panel
import dev.gxbriel.lite.Paper
import dev.gxbriel.lite.Progress

@Composable
private fun GalleryLockIcon(modifier: Modifier = Modifier) {
    Canvas(modifier.size(25.dp)) {
        val strokeWidth = 2.dp.toPx()
        val lockWidth = size.width * 0.66f
        val lockLeft = (size.width - lockWidth) / 2f
        drawArc(
            color = Paper.copy(alpha = 0.9f),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(size.width * 0.29f, size.height * 0.12f),
            size = Size(size.width * 0.42f, size.height * 0.48f),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        )
        drawRoundRect(
            color = Paper.copy(alpha = 0.95f),
            topLeft = Offset(lockLeft, size.height * 0.42f),
            size = Size(lockWidth, size.height * 0.48f),
            cornerRadius = CornerRadius(size.width * 0.08f)
        )
        drawCircle(
            color = Ink,
            radius = size.width * 0.055f,
            center = Offset(size.width * 0.5f, size.height * 0.59f)
        )
        drawLine(
            color = Ink,
            start = Offset(size.width * 0.5f, size.height * 0.62f),
            end = Offset(size.width * 0.5f, size.height * 0.77f),
            strokeWidth = strokeWidth * 0.65f
        )
    }
}

@Composable
internal fun GalleryPreview(character: Character, progress: Progress, initialIndex: Int, accent: Color) {
    val unlocked = remember(character.id, progress.completed) {
        character.stages.indices.filter { it < progress.completed }
    }
    if (unlocked.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Panel,
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GalleryLockIcon(modifier = Modifier.size(36.dp))
                    Text(
                        "Этот этап ещё не открыт",
                        style = MaterialTheme.typography.titleMedium,
                        color = Paper,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        "Откройте хотя бы один этап героини в игре, чтобы просматривать арты.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Muted,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        return
    }
    val n = unlocked.size
    val isCarousel = n > 1
    val initialIdx = unlocked.indexOf(initialIndex).coerceAtLeast(0)
    val startPage = if (isCarousel) (Int.MAX_VALUE / 2) - ((Int.MAX_VALUE / 2) % n) + initialIdx else 0
    val pagerState = rememberPagerState(
        initialPage = startPage,
        pageCount = { if (isCarousel) Int.MAX_VALUE else 1 }
    )
    val currentPos = pagerState.currentPage % n
    val currentStageIdx = unlocked[currentPos]
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(character.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(character.stages[currentStageIdx].title, color = accent, fontSize = 14.sp)
            }
            Text(
                "${currentPos + 1} / $n",
                color = Muted,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            pageSpacing = 12.dp
        ) { page ->
            val stageIdx = unlocked[page % n]
            var targetScale by remember(stageIdx) { mutableFloatStateOf(1f) }
            var targetOffset by remember(stageIdx) { mutableStateOf(Offset.Zero) }
            var imageSize by remember(stageIdx) { mutableStateOf(IntSize.Zero) }
            val smoothScale by animateFloatAsState(
                targetValue = targetScale,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                label = "preview_scale"
            )
            val smoothOffset by animateOffsetAsState(
                targetValue = targetOffset,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                label = "preview_offset"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(Corners)
                    .pointerInput(stageIdx) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (targetScale > 1.05f) {
                                    targetScale = 1f
                                    targetOffset = Offset.Zero
                                } else {
                                    targetScale = 2.2f
                                }
                            }
                        )
                    }
                    .pointerInput(stageIdx) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2 || targetScale > 1.02f) {
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    if (zoom != 1f || targetScale > 1.02f) {
                                        val nextScale = (targetScale * zoom).coerceIn(1f, 3f)
                                        targetScale = nextScale
                                        if (nextScale <= 1.02f) {
                                            targetOffset = Offset.Zero
                                        } else {
                                            val imageRatio = if (imageSize.width > 0 && imageSize.height > 0) {
                                                imageSize.width.toFloat() / imageSize.height
                                            } else size.width.toFloat() / size.height.coerceAtLeast(1)
                                            val boundsRatio = size.width.toFloat() / size.height.coerceAtLeast(1)
                                            val fittedWidth = if (imageRatio > boundsRatio) {
                                                size.width.toFloat()
                                            } else size.height * imageRatio
                                            val fittedHeight = if (imageRatio > boundsRatio) {
                                                size.width / imageRatio
                                            } else size.height.toFloat()
                                            val maxX = ((fittedWidth * nextScale - size.width) * 0.5f).coerceAtLeast(0f)
                                            val maxY = ((fittedHeight * nextScale - size.height) * 0.5f).coerceAtLeast(0f)
                                            targetOffset = Offset(
                                                (targetOffset.x + pan.x).coerceIn(-maxX, maxX),
                                                (targetOffset.y + pan.y).coerceIn(-maxY, maxY)
                                            )
                                        }
                                        if (pressedCount >= 2 || pan != Offset.Zero) {
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
            ) {
                val stage = character.stages[stageIdx]
                if (stage.art != null) {
                    AsyncImage(
                        model = "file:///android_asset/" + stage.art,
                        contentDescription = character.name + " · " + stage.title,
                        contentScale = ContentScale.Fit,
                        onSuccess = { result ->
                            imageSize = IntSize(
                                result.result.drawable.intrinsicWidth.coerceAtLeast(1),
                                result.result.drawable.intrinsicHeight.coerceAtLeast(1)
                            )
                        },
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = smoothScale
                            scaleY = smoothScale
                            translationX = smoothOffset.x
                            translationY = smoothOffset.y
                        }
                    )
                } else {
                    Artwork(
                        character = character,
                        index = stageIdx,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = smoothScale
                            scaleY = smoothScale
                            translationX = smoothOffset.x
                            translationY = smoothOffset.y
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
