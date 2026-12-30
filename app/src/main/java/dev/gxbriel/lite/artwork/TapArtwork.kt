package dev.gxbriel.lite.artwork

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gxbriel.lite.*

private data class Burst(val point: Offset, val born: Long, val isCelebration: Boolean = false, val damageMilli: Int = 0) {
    val damageLabel: String? = when {
        damageMilli <= 0 -> null
        damageMilli % 1000 == 0 -> "+${damageMilli / 1000}"
        else -> "+%.1f".format(java.util.Locale.ROOT, damageMilli / 1000f)
    }
}

/** One draw layer, bounded particles, and no independent animation coroutine per tap. */
@Composable
internal fun TapArtwork(character: Character, index: Int, accent: Color,
                       enabled: Boolean, progress: State<Float>, targetProgress: Float,
                       reducedEffects: Boolean, completionPulse: Boolean,
                       modifier: Modifier, onTap: () -> TapCalculationResult) {
    val motionReduced = reducedEffects || !android.animation.ValueAnimator.areAnimatorsEnabled()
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
        { bursts.lastOrNull()?.let { burst ->
            ((now.longValue - burst.born) / 380_000_000f).coerceIn(0f, 1f)
        } ?: 1f }
    }
    val heart = remember { Path() }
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
    val damageLabels = remember(labelDensity) {
        android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(8)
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
    Box(modifier.clip(Corners).background(Panel)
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
        .clickable(interactionSource = interaction, indication = null, enabled = enabled,
            role = Role.Button, onClickLabel = "Коснуться изображения") {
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
            if (!motionReduced) {
                val time = System.nanoTime()
                if (bursts.size >= 5) bursts.removeAt(0)
                bursts.add(Burst(origin, time, damageMilli = result.totalMilliHp))
                hasActiveBursts = true
                now.longValue = time
            }
        }) {
        FogRevealBox(
            progress = progress,
            accent = accent,
            lastTouchNormalized = lastTouchNorm,
            touchPulse = touchWave,
            reducedEffects = motionReduced,
            modifier = Modifier.fillMaxSize()
        ) {
            Crossfade(targetState = index, animationSpec = tween(180), label = "art transition",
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
                }) {
                stage -> Artwork(
                    character = character,
                    index = stage,
                    modifier = Modifier.fillMaxSize(),
                    saturation = artSaturation,
                    revealProgress = progress,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter
                )
            }
        }
    val heartBitmap = remember { lazy {
                val sizePx = 48
                val bmp = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888)
                val c = android.graphics.Canvas(bmp)
                val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.WHITE
                    style = android.graphics.Paint.Style.FILL
                }
                val cx = sizePx / 2f
                val cy = sizePx / 2f
                val s = sizePx * 0.26f
                val path = android.graphics.Path().apply {
                    moveTo(cx, cy + s)
                    cubicTo(cx - s * 2f, cy - s * 0.5f, cx - s * 0.8f, cy - s * 1.7f, cx, cy - s * 0.35f)
                    cubicTo(cx + s * 0.8f, cy - s * 1.7f, cx + s * 2f, cy - s * 0.5f, cx, cy + s)
                    close()
                }
                c.drawPath(path, p)
                bmp.asImageBitmap()
            } }
    val accentFilter = remember(accent) { androidx.compose.ui.graphics.ColorFilter.tint(accent) }
    val paperFilter = remember { androidx.compose.ui.graphics.ColorFilter.tint(Paper) }
        if (hasActiveBursts) {
            Canvas(Modifier.matchParentSize()) {
                if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.beginSection("Particles.draw")
                try {
                val time = now.longValue
                for (burst in bursts) {
                    val duration = if (burst.isCelebration) 1_050_000_000f else 380_000_000f
                    val t = ((time - burst.born) / duration).coerceIn(0f, 1f)
                    val alpha = (1f - t) * 0.85f
                    drawCircle(
                        color = accent.copy(alpha = alpha * 0.22f),
                        radius = (26f + 32f * t).dp.toPx(),
                        center = burst.point
                    )
                    drawCircle(accent.copy(alpha = alpha * 0.7f),
                        radius = (12f + 64f * t).dp.toPx(), center = burst.point,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.4.dp.toPx()))
                    val count = if (burst.isCelebration) 8 else 3
                    val step = if (burst.isCelebration) 36f else 40f
                    val startAngle = if (burst.isCelebration) 0f else -150f
                    if (burst.damageMilli > 0) {
                        val x = burst.point.x.coerceIn(22.dp.toPx(), (size.width - 22.dp.toPx()).coerceAtLeast(22.dp.toPx()))
                        val y = (burst.point.y - (18f + 38f * t).dp.toPx()).coerceAtLeast(20.dp.toPx())
                        val label = burst.damageLabel ?: continue
                        val bitmap = damageLabels.get(label) ?: run {
                            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
                                textAlign = android.graphics.Paint.Align.CENTER
                                textSize = 17.sp.toPx()
                            }
                            val padding = 4.dp.toPx()
                            val image = android.graphics.Bitmap.createBitmap(
                                (paint.measureText(label) + padding * 2).toInt().coerceAtLeast(1),
                                (paint.textSize * 1.5f + padding * 2).toInt().coerceAtLeast(1),
                                android.graphics.Bitmap.Config.ARGB_8888
                            )
                            val canvas = android.graphics.Canvas(image)
                            val baseline = image.height / 2f - (paint.ascent() + paint.descent()) / 2f
                            paint.style = android.graphics.Paint.Style.STROKE
                            paint.strokeWidth = 3.dp.toPx()
                            paint.color = android.graphics.Color.rgb(35, 15, 37)
                            canvas.drawText(label, image.width / 2f, baseline, paint)
                            paint.style = android.graphics.Paint.Style.FILL
                            paint.color = android.graphics.Color.rgb(255, 224, 238)
                            canvas.drawText(label, image.width / 2f, baseline, paint)
                            image.asImageBitmap().also { damageLabels.put(label, it) }
                        }
                        val w = (bitmap.width * (1f - 0.1f * t)).toInt().coerceAtLeast(1)
                        val h = (bitmap.height * (1f - 0.1f * t)).toInt().coerceAtLeast(1)
                        drawImage(bitmap, dstOffset = androidx.compose.ui.unit.IntOffset((x - w / 2f).toInt(), (y - h / 2f).toInt()),
                            dstSize = androidx.compose.ui.unit.IntSize(w, h), alpha = alpha)
                    }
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
                            image = heartBitmap.value,
                            dstOffset = androidx.compose.ui.unit.IntOffset(x.toInt() - half, y.toInt() - half),
                            dstSize = androidx.compose.ui.unit.IntSize(drawSize, drawSize),
                            alpha = alpha,
                            colorFilter = if (i % 2 == 0) accentFilter else paperFilter
                        )
                    }
                }
                } finally {
                    if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.endSection()
                }
            }
        }
    }
}
