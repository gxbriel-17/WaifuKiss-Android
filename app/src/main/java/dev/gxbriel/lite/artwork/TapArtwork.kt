package dev.gxbriel.lite.artwork

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.Typeface
import android.os.Trace
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gxbriel.lite.BuildConfig
import dev.gxbriel.lite.Character
import dev.gxbriel.lite.Corners
import dev.gxbriel.lite.FogRevealBox
import dev.gxbriel.lite.Panel
import dev.gxbriel.lite.Paper
import dev.gxbriel.lite.TapCalculationResult
import java.util.Locale
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private data class Burst(
    val point: Offset,
    val born: Long,
    val isCelebration: Boolean = false,
    val damageMilli: Int = 0
) {
    val damageLabel: String? = when {
        damageMilli <= 0 -> null
        damageMilli % 1000 == 0 -> "+${damageMilli / 1000}"
        else -> "+%.1f".format(Locale.ROOT, damageMilli / 1000f)
    }
}

/** One draw layer, bounded particles, and no independent animation coroutine per tap. */
@Composable
internal fun TapArtwork(
    character: Character,
    index: Int,
    accent: Color,
    enabled: Boolean,
    progress: State<Float>,
    targetProgress: Float,
    reducedEffects: Boolean,
    completionPulse: Boolean,
    modifier: Modifier,
    onTap: () -> TapCalculationResult
) {
    val motionReduced = reducedEffects || !ValueAnimator.areAnimatorsEnabled()
    val normalizedProgress = targetProgress.coerceIn(0f, 1f)
    val blurT = ((normalizedProgress - 0.55f) / 0.45f).coerceIn(0f, 1f)
    val smoothReveal = blurT * blurT * (3f - 2f * blurT)
    val artSaturation = 0.35f + 0.65f * smoothReveal
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val tapScale = remember { Animatable(1f) }
    val artworkBaseScale = 1.05f
    var artSize by remember { mutableStateOf(IntSize.Zero) }
    val pointerPosition = remember { mutableStateOf<Offset?>(null) }
    // Keep the latest position for the click callback without invalidating composition.
    val touch = remember { arrayOfNulls<Offset>(1) }
    LaunchedEffect(pressed, enabled, motionReduced) {
        if (!enabled || motionReduced) {
            tapScale.snapTo(1f)
        } else if (pressed) {
            tapScale.snapTo(0.985f)
        } else {
            tapScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.58f, stiffness = 700f)
            )
        }
    }
    val bursts = remember(character.id, index) { mutableListOf<Burst>() }
    var hasActiveBursts by remember(character.id, index) { mutableStateOf(false) }
    val now = remember(character.id, index) { mutableLongStateOf(0L) }
    var lastTouchNorm by remember(character.id) { mutableStateOf(Offset(0.5f, 0.5f)) }
    val touchWave = remember(character.id, index) {
        {
            bursts.lastOrNull()?.let { burst ->
                ((now.longValue - burst.born) / 380_000_000f).coerceIn(0f, 1f)
            } ?: 1f
        }
    }
    LaunchedEffect(hasActiveBursts, character.id, index) {
        if (hasActiveBursts) {
            while (bursts.isNotEmpty()) {
                withFrameNanos {
                    val time = System.nanoTime()
                    now.longValue = time
                    bursts.removeAll {
                        time - it.born >= if (it.isCelebration) 1_050_000_000L else 380_000_000L
                    }
                    if (bursts.isEmpty()) hasActiveBursts = false
                }
            }
        }
    }
    val labelDensity = LocalDensity.current
    val damageLabelStrokePaint = remember(labelDensity) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textAlign = AndroidPaint.Align.CENTER
            textSize = with(labelDensity) { 17.sp.toPx() }
            style = AndroidPaint.Style.STROKE
            strokeWidth = with(labelDensity) { 3.dp.toPx() }
            color = AndroidColor.rgb(35, 15, 37)
        }
    }
    val damageLabelFillPaint = remember(labelDensity) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textAlign = AndroidPaint.Align.CENTER
            textSize = with(labelDensity) { 17.sp.toPx() }
            style = AndroidPaint.Style.FILL
            color = AndroidColor.rgb(255, 224, 238)
        }
    }
    var celebrationPlayed by remember(character.id, index) { mutableStateOf(false) }
    LaunchedEffect(completionPulse, artSize) {
        if (completionPulse && !motionReduced && !celebrationPlayed && artSize.width > 0 && artSize.height > 0) {
            celebrationPlayed = true
            val time = System.nanoTime()
            bursts.add(Burst(Offset(artSize.width / 2f, artSize.height / 2f), time, isCelebration = true))
            hasActiveBursts = true
            now.longValue = time
        }
    }
    Box(
        modifier.clip(Corners).background(Panel)
            .border(1.dp, accent.copy(alpha = 0.26f), Corners)
            .onSizeChanged { artSize = it }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial
                    )
                    var released = false
                    pointerPosition.value = down.position
                    touch[0] = down.position
                    try {
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial)
                                .changes.firstOrNull { it.id == down.id } ?: break
                            pointerPosition.value = change.position
                            touch[0] = change.position
                            if (!change.pressed) {
                                released = true
                                break
                            }
                        }
                    } finally {
                        pointerPosition.value = null
                        if (!released) touch[0] = null
                    }
                }
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClickLabel = "Коснуться изображения"
            ) {
                val result = onTap()
                if (result.totalMilliHp <= 0) return@clickable
                val origin = touch[0] ?: Offset(artSize.width / 2f, artSize.height / 2f)
                if (artSize.width > 0 && artSize.height > 0) {
                    lastTouchNorm = Offset(
                        (origin.x / artSize.width).coerceIn(0f, 1f),
                        (origin.y / artSize.height).coerceIn(0f, 1f)
                    )
                }
                touch[0] = null
                val time = System.nanoTime()
                if (bursts.size >= 5) bursts.removeAt(0)
                bursts.add(Burst(origin, time, damageMilli = result.totalMilliHp))
                hasActiveBursts = true
                now.longValue = time
            }
    ) {
        FogRevealBox(
            progress = progress,
            accent = accent,
            lastTouchNormalized = lastTouchNorm,
            touchPulse = touchWave,
            reducedEffects = motionReduced,
            modifier = Modifier.fillMaxSize()
        ) {
            Crossfade(
                targetState = index,
                animationSpec = tween(if (motionReduced) 70 else 180),
                label = "art transition",
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    val point = pointerPosition.value
                    val canTilt = point != null && enabled && !motionReduced &&
                        artSize.width > 0 && artSize.height > 0
                    val nx = if (canTilt) {
                        ((point!!.x / artSize.width).coerceIn(0f, 1f) - 0.5f) * 2f
                    } else 0f
                    val ny = if (canTilt) {
                        ((point!!.y / artSize.height).coerceIn(0f, 1f) - 0.5f) * 2f
                    } else 0f
                    scaleX = artworkBaseScale * tapScale.value
                    scaleY = artworkBaseScale * tapScale.value
                    transformOrigin = TransformOrigin.Center
                    rotationX = -ny * 1.75f
                    rotationY = nx * 1.75f
                    cameraDistance = 14f * density
                }
            ) { stage ->
                Artwork(
                    character = character,
                    index = stage,
                    modifier = Modifier.fillMaxSize(),
                    saturation = artSaturation,
                    revealProgress = if (motionReduced) null else progress,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter
                )
            }
        }
        // Build the tiny particle sprite during composition only when particles are enabled.
        val heartBitmap = remember(motionReduced) {
            if (motionReduced) null else {
                val sizePx = 48
                val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                val c = AndroidCanvas(bmp)
                val p = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                    color = AndroidColor.WHITE
                    style = AndroidPaint.Style.FILL
                }
                val cx = sizePx / 2f
                val cy = sizePx / 2f
                val s = sizePx * 0.26f
                val path = AndroidPath().apply {
                    moveTo(cx, cy + s)
                    cubicTo(cx - s * 2f, cy - s * 0.5f, cx - s * 0.8f, cy - s * 1.7f, cx, cy - s * 0.35f)
                    cubicTo(cx + s * 0.8f, cy - s * 1.7f, cx + s * 2f, cy - s * 0.5f, cx, cy + s)
                    close()
                }
                c.drawPath(path, p)
                bmp.asImageBitmap()
            }
        }
        val accentFilter = remember(accent, motionReduced) { if (motionReduced) null else ColorFilter.tint(accent) }
        val paperFilter = remember(motionReduced) { if (motionReduced) null else ColorFilter.tint(Paper) }
        val damageLabelBaseline = remember(damageLabelFillPaint) {
            -(damageLabelFillPaint.ascent() + damageLabelFillPaint.descent()) / 2f
        }
        val burstRingStroke = remember(labelDensity) {
            Stroke(width = with(labelDensity) { 2.4.dp.toPx() })
        }
        if (hasActiveBursts) {
            Canvas(Modifier.matchParentSize()) {
                if (BuildConfig.BENCHMARK_TRACE) Trace.beginSection("Particles.draw")
                try {
                    val time = now.longValue
                    for (burst in bursts) {
                        val duration = if (burst.isCelebration) 1_050_000_000f else 380_000_000f
                        val t = ((time - burst.born) / duration).coerceIn(0f, 1f)
                        val alpha = (1f - t) * 0.85f
                        if (!motionReduced) {
                            drawCircle(
                                color = accent.copy(alpha = alpha * 0.22f),
                                radius = (26f + 32f * t).dp.toPx(),
                                center = burst.point
                            )
                            drawCircle(
                                accent.copy(alpha = alpha * 0.7f),
                                radius = (12f + 64f * t).dp.toPx(),
                                center = burst.point,
                                style = burstRingStroke
                            )
                        }
                        if (burst.damageMilli > 0) {
                            val x = burst.point.x.coerceIn(
                                22.dp.toPx(),
                                (size.width - 22.dp.toPx()).coerceAtLeast(22.dp.toPx())
                            )
                            val y = (burst.point.y - (18f + 38f * t).dp.toPx()).coerceAtLeast(20.dp.toPx())
                            val label = burst.damageLabel ?: continue
                            val scale = if (motionReduced) 1f else 1f - 0.1f * t
                            val labelAlpha = (alpha * 255f).roundToInt().coerceIn(0, 255)
                            damageLabelStrokePaint.alpha = labelAlpha
                            damageLabelFillPaint.alpha = labelAlpha
                            drawIntoCanvas { canvas ->
                                val nativeCanvas = canvas.nativeCanvas
                                nativeCanvas.save()
                                nativeCanvas.translate(x, y)
                                if (scale != 1f) nativeCanvas.scale(scale, scale)
                                nativeCanvas.drawText(label, 0f, damageLabelBaseline, damageLabelStrokePaint)
                                nativeCanvas.drawText(label, 0f, damageLabelBaseline, damageLabelFillPaint)
                                nativeCanvas.restore()
                            }
                        }
                        if (!motionReduced && heartBitmap != null) {
                            val count = if (burst.isCelebration) 8 else 3
                            val step = if (burst.isCelebration) 36f else 40f
                            val startAngle = if (burst.isCelebration) 0f else -150f
                            repeat(count) { i ->
                                val angle = (startAngle + i * step) * Math.PI.toFloat() / 180f
                                val maxDist = if (burst.isCelebration) 96f else 54f
                                val distance = (12f + maxDist * t).dp.toPx()
                                val x = burst.point.x + cos(angle) * distance
                                val y = burst.point.y + sin(angle) * distance - 15.dp.toPx() * t
                                val s = (5f + 2f * (1f - t)).dp.toPx()
                                val drawSize = (s * 4f).toInt().coerceAtLeast(1)
                                val half = drawSize / 2
                                drawImage(
                                    image = heartBitmap,
                                    dstOffset = IntOffset(x.toInt() - half, y.toInt() - half),
                                    dstSize = IntSize(drawSize, drawSize),
                                    alpha = alpha,
                                    colorFilter = if (i % 2 == 0) accentFilter else paperFilter
                                )
                            }
                        }
                    }
                } finally {
                    if (BuildConfig.BENCHMARK_TRACE) Trace.endSection()
                }
            }
        }
    }
}
