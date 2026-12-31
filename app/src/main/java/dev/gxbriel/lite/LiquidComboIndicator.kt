package dev.gxbriel.lite

import android.os.Build
import android.graphics.LinearGradient
import android.graphics.Paint as NativePaint
import android.graphics.Path as NativePath
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.animation.PathInterpolator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect
import kotlin.math.floor

data class ComboVisualState(
    val multiplier: Float = 1f,
    val energy: Float = 0f
)

/** Transparent, non-interactive rendering of the approved Liquid Combo reference. */
@Composable
fun LiquidComboIndicator(
    visualState: State<ComboVisualState>,
    reducedEffects: Boolean,
    isForeground: Boolean,
    modifier: Modifier = Modifier
) {
    val comboVisible = remember { mutableStateOf(false) }
    val lastActiveMultiplier = remember { mutableFloatStateOf(1f) }
    LaunchedEffect(visualState) {
        snapshotFlow { visualState.value.energy > 0f }
            .distinctUntilChanged()
            .collect { comboVisible.value = it }
    }
    LaunchedEffect(visualState) {
        snapshotFlow { visualState.value.multiplier }
            .distinctUntilChanged()
            .collect { multiplier ->
                if (multiplier > 1f) lastActiveMultiplier.floatValue = multiplier
            }
    }
    val animationEnabled = comboVisible.value && !reducedEffects && isForeground

    val staticPhase = remember { mutableFloatStateOf(0f) }
    val pulsePhase: State<Float>
    val liquidPhase: State<Float>
    val sparkPhase: State<Float>
    if (animationEnabled) {
        val transition = rememberInfiniteTransition(label = "liquidCombo")
        pulsePhase = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1_200, easing = LinearEasing), RepeatMode.Restart),
            label = "liquidComboPulse"
        )
        liquidPhase = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1_800, easing = LinearEasing), RepeatMode.Restart),
            label = "liquidComboWave"
        )
        sparkPhase = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1_500, easing = LinearEasing), RepeatMode.Restart),
            label = "liquidComboSparks"
        )
    } else {
        pulsePhase = staticPhase
        liquidPhase = staticPhase
        sparkPhase = staticPhase
    }

    val typeface = remember { Typeface.create("sans-serif-black", Typeface.BOLD_ITALIC) }
    val glyphs = remember(typeface) { buildGlyphStyles(typeface) }
    Box(
        modifier = modifier
            .semantics {
                if (comboVisible.value) contentDescription = "Индикатор комбо"
            }
            .graphicsLayer {
                if (animationEnabled) {
                    val pulse = benchmarkTraceSection("LiquidCombo.animation") {
                        pulseFrame(pulsePhase.value)
                    }
                    val unit = size.width / VIEWBOX_WIDTH
                    scaleX = pulse.scale
                    scaleY = pulse.scale
                    rotationZ = pulse.rotationDegrees
                    translationX = pulse.translationX * unit
                } else {
                    scaleX = 1f
                    scaleY = 1f
                    rotationZ = 0f
                    translationX = 0f
                }
            }
    ) {
        AnimatedVisibility(
            visible = comboVisible.value,
            modifier = Modifier.matchParentSize(),
            enter = if (reducedEffects) fadeIn(tween(70)) else fadeIn(tween(130)) + scaleIn(
                initialScale = 0.82f,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f)
            ),
            exit = if (reducedEffects) fadeOut(tween(90)) else fadeOut(tween(190)) + scaleOut(
                targetScale = 0.92f,
                animationSpec = tween(190)
            )
        ) {
            Box(Modifier.fillMaxSize()) {
        if (!reducedEffects) {
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val radius = 7f * size.width / VIEWBOX_WIDTH
                        renderEffect = BlurEffect(radius, radius)
                    } else {
                        renderEffect = null
                    }
                }
                .drawWithCache {
                    onDrawBehind {
                        val energy = visualState.value.energy.coerceIn(0f, 1f)
                        if (energy <= 0f) return@onDrawBehind
                        val multiplier = visualState.value.multiplier
                        val tierIndex = tierIndexForMultiplier(multiplier)
                        val canvas = drawContext.canvas.nativeCanvas
                        val style = glyphs[tierIndex]
                        canvas.save()
                        canvas.scale(size.width / VIEWBOX_WIDTH, size.width / VIEWBOX_WIDTH)
                        val sourceAlpha = (255f * (energy / 1.5f).coerceIn(0f, 1f)).toInt()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            style.glowPaint.alpha = sourceAlpha
                            canvas.drawPath(style.glyphPath, style.glowPaint)
                        } else {
                            style.glowFallbackPaints.forEachIndexed { index, paint ->
                                paint.alpha = (sourceAlpha * GLOW_FALLBACK_OPACITY[index]).toInt()
                                canvas.drawPath(style.glyphPath, paint)
                            }
                        }
                        canvas.restore()
                    }
                }
        ) { }
        }

        Canvas(
            modifier = Modifier
                .matchParentSize()
                .drawWithCache {
                    val wavePath = NativePath()
                    val sparklePaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
                        color = SPARK_COLOR
                        style = NativePaint.Style.FILL
                    }
                    val starPath = makeStarPath()
                    val tinyStarPath = makeTinyStarPath()
                    onDrawBehind {
                        if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.beginSection("LiquidCombo.waveDraw")
                        try {
                        val visual = visualState.value
                        val energy = visual.energy.coerceIn(0f, 1f)
                        if (energy <= 0f && comboVisible.value) return@onDrawBehind

                        val visibleMultiplier = if (energy > 0f) visual.multiplier else lastActiveMultiplier.floatValue
                        val tierIndex = tierIndexForMultiplier(visibleMultiplier)
                        val nativeCanvas = drawContext.canvas.nativeCanvas
                        val style = glyphs[tierIndex]
                        nativeCanvas.save()
                        nativeCanvas.scale(size.width / VIEWBOX_WIDTH, size.width / VIEWBOX_WIDTH)
                        nativeCanvas.drawPath(style.glyphPath, DARK_GLYPH_PAINT)

                        if (reducedEffects) {
                            if (energy > 0f) {
                                nativeCanvas.drawPath(style.glyphPath, style.liquidPaint)
                            }
                            nativeCanvas.drawPath(style.glyphPath, style.outlinePaint)
                        } else {
                            if (energy <= 0f) {
                                wavePath.rewind()
                            } else if (energy >= 1f) {
                                wavePath.rewind()
                                wavePath.addRect(-48f, 0f, 440f, VIEWBOX_HEIGHT, NativePath.Direction.CW)
                            } else {
                                buildWavePath(wavePath, energy, if (!isForeground) 0f else liquidPhase.value)
                            }
                            nativeCanvas.save()
                            nativeCanvas.clipPath(style.glyphPath)
                            nativeCanvas.drawPath(wavePath, style.liquidPaint)
                            nativeCanvas.restore()
                            nativeCanvas.drawPath(style.glyphPath, style.outlinePaint)
                        }

                        if (animationEnabled) {
                            val tierIntensity = when (tierIndex) {
                                0 -> 0.72f
                                1 -> 0.80f
                                2 -> 0.88f
                                3 -> 0.94f
                                else -> 1f
                            }
                            drawSparks(nativeCanvas, sparklePaint, starPath, tinyStarPath,
                                energy * tierIntensity, sparkPhase.value)
                        }
                        nativeCanvas.restore()
                        } finally {
                            if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.endSection()
                        }
                    }
                }
        ) { }
            }
        }
    }
}

private data class GlyphStyle(
    val glyphPath: NativePath,
    val liquidPaint: NativePaint,
    val outlinePaint: NativePaint,
    val glowPaint: NativePaint,
    val glowFallbackPaints: Array<NativePaint>
)

private data class PulseFrame(val scale: Float, val rotationDegrees: Float, val translationX: Float)

private fun tierIndexForMultiplier(multiplier: Float): Int = when {
    multiplier >= 1.5f -> 4
    multiplier >= 1.4f -> 3
    multiplier >= 1.3f -> 2
    multiplier >= 1.2f -> 1
    else -> 0
}

private fun buildGlyphStyles(typeface: Typeface): Array<GlyphStyle> = Array(5) { tier ->
    val text = when (tier) {
        0 -> "×1.1"
        1 -> "×1.2"
        2 -> "×1.3"
        3 -> "×1.4"
        else -> "×1.5"
    }
    val textPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = 108f
        style = NativePaint.Style.FILL
    }
    val path = NativePath()
    val glyphPath = NativePath()
    var x = 0f
    for (index in text.indices) {
        glyphPath.rewind()
        textPaint.getTextPath(text, index, index + 1, x, 156f, glyphPath)
        if (text[index] == '×') {
            // The multiplication sign is formed from two crossing bars; Path.op(A, A, UNION)
            // does not resolve self-overlapping contours, leaving interior edges that stroke
            // as a square in the center. Union each contour individually instead.
            val pm = PathMeasure(glyphPath, false)
            do {
                val contour = NativePath()
                if (pm.getSegment(0f, pm.length, contour, true)) {
                    contour.close()
                    val mergedPath = NativePath()
                    if (mergedPath.op(path, contour, NativePath.Op.UNION)) {
                        path.set(mergedPath)
                    } else {
                        path.addPath(contour)
                    }
                }
            } while (pm.nextContour())
        } else {
            val mergedPath = NativePath()
            if (mergedPath.op(path, glyphPath, NativePath.Op.UNION)) {
                path.set(mergedPath)
            } else {
                path.addPath(glyphPath)
            }
        }
        x += textPaint.measureText(text, index, index + 1) - 6f
    }
    val bounds = RectF()
    path.computeBounds(bounds, true)
    path.offset(170f - (bounds.left + bounds.right) * 0.5f, 0f)

    val colors = when (tier) {
        0 -> intArrayOf(0xFFFFD6EF.toInt(), 0xFFFF83C3.toInt(), 0xFFDB3689.toInt())
        1 -> intArrayOf(0xFFF1C8FF.toInt(), 0xFFB17AFF.toInt(), 0xFF7245E0.toInt())
        2 -> intArrayOf(0xFFFFF1A4.toInt(), 0xFFFFB23E.toInt(), 0xFFFF496E.toInt())
        3 -> intArrayOf(0xFFB8FFF6.toInt(), 0xFF3EF0E0.toInt(), 0xFF0099CC.toInt())
        else -> intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFD740.toInt(), 0xFFFF1744.toInt())
    }
    val liquidPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, 0f, VIEWBOX_HEIGHT,
            intArrayOf(colors[0], colors[1], colors[2]),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
        )
    }
    val outlinePaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
        color = colors[0]
        style = NativePaint.Style.STROKE
        strokeWidth = 2.4f
        strokeJoin = NativePaint.Join.ROUND
        strokeCap = NativePaint.Cap.ROUND
    }
    val glowPaint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
        color = colors[1]
        alpha = 0
        style = NativePaint.Style.STROKE
        strokeWidth = 8f
        strokeJoin = NativePaint.Join.ROUND
        strokeCap = NativePaint.Cap.ROUND
    }
    val glowFallbackPaints = GLOW_FALLBACK_WIDTHS.map { width ->
        NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
            color = colors[1]
            alpha = 0
            style = NativePaint.Style.STROKE
            strokeWidth = width
            strokeJoin = NativePaint.Join.ROUND
            strokeCap = NativePaint.Cap.ROUND
        }
    }.toTypedArray()
    GlyphStyle(path, liquidPaint, outlinePaint, glowPaint, glowFallbackPaints)
}

private fun buildWavePath(path: NativePath, energy: Float, phase: Float) {
    val percent = energy * 100f
    val surfaceY = 159f - 0.79f * percent
    val wavelength = 48f
    val amplitude = 5f
    val shift = -wavelength * phase
    val startX = -wavelength + shift
    var x = startX
    path.rewind()
    path.moveTo(x, surfaceY)
    while (x < 440f) {
        path.quadTo(x + 12f, surfaceY - amplitude, x + 24f, surfaceY)
        path.quadTo(x + 36f, surfaceY + amplitude, x + 48f, surfaceY)
        x += wavelength
    }
    path.lineTo(440f, VIEWBOX_HEIGHT)
    path.lineTo(startX, VIEWBOX_HEIGHT)
    path.close()
}

private fun drawSparks(
    canvas: android.graphics.Canvas,
    paint: NativePaint,
    star: NativePath,
    tinyStar: NativePath,
    energy: Float,
    phase: Float
) {
    val delays = SPARK_DELAYS
    for (i in SPARK_X.indices) {
        drawSpark(canvas, paint, energy, phase, delays[i], SPARK_X[i], SPARK_Y[i], SPARK_RADIUS[i], null)
    }
    drawSpark(canvas, paint, energy, phase, delays[4], 288f, 110f, 1f, star)
    drawSpark(canvas, paint, energy, phase, delays[5], 46f, 144f, 1f, tinyStar)
}

private fun drawSpark(
    canvas: android.graphics.Canvas,
    paint: NativePaint,
    energy: Float,
    phase: Float,
    delay: Float,
    x: Float,
    y: Float,
    radius: Float,
    path: NativePath?
) {
    val progress = (phase + delay).let { it - floor(it) }
    val opacity = if (progress < 0.25f) progress / 0.25f * 0.9f else (1f - progress) / 0.75f * 0.9f
    paint.alpha = (255f * opacity.coerceAtLeast(0f) * energy).toInt()
    val scale = 0.5f - 0.4f * progress
    canvas.save()
    canvas.translate(x, y + 12f - 54f * progress)
    canvas.scale(scale, scale)
    if (path == null) canvas.drawCircle(0f, 0f, radius, paint) else canvas.drawPath(path, paint)
    canvas.restore()
}

private fun makeStarPath() = NativePath().apply {
    moveTo(0f, -10f); lineTo(3f, -3f); lineTo(10f, 0f); lineTo(3f, 3f)
    lineTo(0f, 10f); lineTo(-3f, 3f); lineTo(-10f, 0f); lineTo(-3f, -3f); close()
}

private fun makeTinyStarPath() = NativePath().apply {
    moveTo(0f, -7f); lineTo(2f, -2f); lineTo(7f, 0f); lineTo(2f, 2f)
    lineTo(0f, 7f); lineTo(-2f, 2f); lineTo(-7f, 0f); lineTo(-2f, -2f); close()
}

private fun pulseFrame(phase: Float): PulseFrame = when {
    phase < 0.42f -> {
        val t = smoothSegment(phase / 0.42f)
        PulseFrame(1f + 0.045f * t, -0.5f + 0.8f * t, 0f)
    }
    phase < 0.5f -> {
        val t = smoothSegment((phase - 0.42f) / 0.08f)
        PulseFrame(1.045f + 0.015f * t, 0.3f * (1f - t), t)
    }
    phase < 0.57f -> {
        val t = smoothSegment((phase - 0.5f) / 0.07f)
        PulseFrame(1.06f - 0.03f * t, 0f, 1f - 2f * t)
    }
    else -> {
        val t = smoothSegment((phase - 0.57f) / 0.43f)
        PulseFrame(1.03f - 0.03f * t, -0.5f * t, -1f * (1f - t))
    }
}

private fun smoothSegment(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return EASE_IN_OUT.getInterpolation(t)
}

private const val VIEWBOX_WIDTH = 340f
private const val VIEWBOX_HEIGHT = 240f
private const val SPARK_COLOR = 0xFFFFC46F.toInt()
private val GLOW_FALLBACK_WIDTHS = floatArrayOf(8f, 18f, 30f, 44f, 60f)
private val GLOW_FALLBACK_OPACITY = floatArrayOf(0.54f, 0.24f, 0.12f, 0.06f, 0.03f)
private val EASE_IN_OUT = PathInterpolator(0.42f, 0f, 0.58f, 1f)
private val DARK_GLYPH_PAINT = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
    color = 0xFF261B30.toInt()
    style = NativePaint.Style.FILL
}
private val SPARK_X = floatArrayOf(70f, 112f, 210f, 265f)
private val SPARK_Y = floatArrayOf(106f, 85f, 94f, 135f)
private val SPARK_RADIUS = floatArrayOf(3f, 2f, 3f, 3f)
private val SPARK_DELAYS = floatArrayOf(0.2f / 1.5f, 0.7f / 1.5f, 0.9f / 1.5f, 0.4f / 1.5f, 0.1f / 1.5f, 0f)
