package dev.gxbriel.lite

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private const val FOG_DRIFT_SPEED = 1.5f

private const val CLOUD_AGSL = """
uniform shader iNoise;
uniform float2 iResolution;
uniform float iTime;
uniform float iReveal;
uniform float2 iTouch;
uniform float iTouchPulse;
uniform float4 iAccentColor;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(iResolution, float2(1.0));
    float aspect = iResolution.x / max(iResolution.y, 1.0);
    float2 p = float2(uv.x * aspect, uv.y);
    // Visible, counter-drifting cloud billows with balanced spatial frequency
    // so there is no monotonous left-to-right gradient across the card.
    float2 d1 = float2(iTime * 0.045, -iTime * 0.028);
    float2 d2 = float2(-iTime * 0.036, iTime * 0.032);

    half4 broad = iNoise.eval((p * 1.45 + d1) * 256.0);
    float2 warp = (float2(broad.r, broad.g) - 0.5) * 0.22;
    half4 detail = iNoise.eval((p * 1.75 + float2(0.43, 0.27) + warp * 0.24 + d2) * 256.0);
    float cloud = clamp(broad.r * 0.34 + broad.g * 0.20 + detail.g * 0.28 + detail.b * 0.18,
        0.0, 1.0);

    // Continuous spatial dissolve: progress moves the coverage threshold across
    // the cloud field instead of fading the whole fog layer uniformly.
    float dist = distance(uv, iTouch);
    // All cloud coverage is gone by 55% HP. The remaining progress is reserved
    // for the image blur to dissipate in the Compose artwork layer.
    float normalizedFogProgress = clamp(iReveal / 0.55, 0.0, 1.0);
    float revealCurve = pow(normalizedFogProgress, 2.0);
    float densityCurve = pow(max(1.0 - revealCurve, 0.0), 0.72);
    // Each cloud region has its own dissolve point. This keeps the reveal
    // moving across the full 0–55% interval instead of clearing almost all
    // pixels together when a single global noise threshold crosses the field.
    float dissolveField = smoothstep(0.16, 0.84, cloud);
    float localThreshold = mix(0.08, 0.96, dissolveField);
    float edgeSoftness = mix(0.06, 0.12, 1.0 - densityCurve);
    float localReveal = smoothstep(localThreshold - edgeSoftness,
        localThreshold + edgeSoftness, revealCurve);
    float alpha = 1.0 - localReveal;
    float localRadius = mix(0.045, 0.30, iTouchPulse);
    float localClear = (1.0 - smoothstep(localRadius * 0.35, localRadius, dist))
        * (1.0 - iTouchPulse) * revealCurve * 0.72;
    alpha *= 1.0 - localClear;

    // Volumetric white-pink-violet cloud palette
    float3 deepViolet = float3(0.30, 0.23, 0.42);
    float3 softPink = iAccentColor.rgb;
    float3 cloudWhite = float3(0.99, 0.95, 0.98);
    float3 col = mix(deepViolet, softPink, smoothstep(0.22, 0.78, cloud));
    float broadLight = broad.r * 0.68 + detail.g * 0.32;
    float cloudLight = smoothstep(0.38, 0.68, broadLight);
    col = mix(col, cloudWhite, cloudLight * 0.28);

    return half4(col * alpha, alpha);
}
"""

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun hash2(ix: Int, iy: Int): Float {
    val n = sin(ix * 127.1f + iy * 311.7f) * 43758.5453f
    return n - floor(n)
}

private fun tileableNoise(x: Float, y: Float, period: Int): Float {
    val xi = floor(x).toInt()
    val yi = floor(y).toInt()
    val xf = x - xi
    val yf = y - yi
    val u = xf * xf * (3f - 2f * xf)
    val v = yf * yf * (3f - 2f * yf)

    val x0 = ((xi % period) + period) % period
    val x1 = (x0 + 1) % period
    val y0 = ((yi % period) + period) % period
    val y1 = (y0 + 1) % period

    val a = hash2(x0, y0)
    val b = hash2(x1, y0)
    val c = hash2(x0, y1)
    val d = hash2(x1, y1)
    return (a * (1f - u) + b * u) * (1f - v) + (c * (1f - u) + d * u) * v
}

internal object FogNoiseCache {
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
    val bitmap = scope.async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
        val size = 256
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                val broadX = tileableNoise(x / (size / 4f), y / (size / 4f), 4)
                val broadY = tileableNoise(x / (size / 8f), y / (size / 8f), 8)
                val detailX = tileableNoise(x / (size / 16f), y / (size / 16f), 16)
                val r = (broadX * 255f).roundToInt().coerceIn(0, 255)
                val g = (broadY * 255f).roundToInt().coerceIn(0, 255)
                val b = (detailX * 255f).roundToInt().coerceIn(0, 255)
                pixels[y * size + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }
    fun prewarm() { bitmap.start() }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslCloudLayer(
    bitmap: Bitmap,
    progress: State<Float>,
    timeState: State<Float>?,
    accent: Color,
    lastTouchNormalized: Offset,
    touchPulse: () -> Float,
) {
    val shader = remember {
        RuntimeShader(CLOUD_AGSL).apply {
            val noise = BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            noise.setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
            setInputBuffer("iNoise", noise)
        }
    }
    val brush = remember(shader) { ShaderBrush(shader) }
    Canvas(modifier = Modifier.fillMaxSize()) {
        if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.beginSection("FogReveal.draw")
        try {
        val reveal = progress.value.coerceIn(0f, 1f)
        shader.setFloatUniform("iResolution", size.width, size.height)
        shader.setFloatUniform("iTime", (timeState?.value ?: 0f) * FOG_DRIFT_SPEED)
        shader.setFloatUniform("iReveal", reveal)
        shader.setFloatUniform("iTouch", lastTouchNormalized.x, lastTouchNormalized.y)
        shader.setFloatUniform("iTouchPulse", touchPulse())
        shader.setFloatUniform("iAccentColor", accent.red, accent.green, accent.blue, 1f)
        drawRect(brush = brush)
        } finally {
            if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.endSection()
        }
    }
}

/**
 * Volumetric white-pink-violet cloud reveal overlay:
 * - Image stays at alpha = 1f; clouds dissolve via spatial mask.
 * - 0% HP -> 100% opaque clouds; 100% HP -> completely clear.
 * - Zero Compose recompositions per frame (time read inside Canvas only).
 */
@Composable
fun FogRevealBox(
    progress: State<Float>, accent: Color, lastTouchNormalized: Offset,
    touchPulse: () -> Float, reducedEffects: Boolean,
    modifier: Modifier = Modifier, content: @Composable () -> Unit
) {
    // Read the threshold synchronously so a restored stage cannot briefly
    // render without its cover while a flow collector starts.
    val visible = remember(progress) { derivedStateOf { progress.value < 0.55f } }
    if (reducedEffects) {
        Box(modifier) {
            Box(Modifier.fillMaxSize()) { content() }
            if (visible.value) {
                SimplifiedFogLayer(progress = progress, modifier = Modifier.fillMaxSize())
            }
        }
        return
    }
    val bitmap = produceState<Bitmap?>(null) { value = FogNoiseCache.bitmap.await() }
    Box(modifier) {
        Box(Modifier.fillMaxSize()) { content() }
        val ready = bitmap.value
        if (visible.value) {
            if (ready != null) {
                FogLayer(ready, progress, accent, lastTouchNormalized, touchPulse, reducedEffects, Modifier.fillMaxSize()) {}
            } else {
                SimplifiedFogLayer(progress, Modifier.fillMaxSize())
            }
        }
    }
}

internal fun staticFogOpening(progress: Float, cloud: Float): Float {
    val normalized = (progress / 0.55f).coerceIn(0f, 1f)
    if (normalized <= 0f) return 0f
    if (normalized >= 1f) return 1f
    val curve = normalized * normalized
    val threshold = 0.08f + 0.88f * smoothstep(0.16f, 0.84f, cloud)
    val softness = 0.06f + (0.12f - 0.06f) * (1f - (1f - curve).pow(0.72f))
    return smoothstep(threshold - softness, threshold + softness, curve)
}

// Small, static cloud masks are prepared off the UI thread. Each step keeps
// unrevealed pixels opaque and only opens spatial regions. Until ready, cover
// the artwork completely. No shader or animation loop is needed in this mode.
private object StaticFogMasks {
    private val scope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default
    )
    val frames = scope.async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
        val width = 96
        val height = 144
        val field = FloatArray(width * height) { i ->
            val x = (i % width).toFloat() / width
            val y = (i / width).toFloat() / height
            (tileableNoise(x * 5f, y * 7f, 35) * 0.65f +
                tileableNoise(x * 13f, y * 19f, 247) * 0.35f)
        }
        Array(55) { step ->
            val progress = step / 100f
            val pixels = IntArray(width * height) { i ->
                val opening = staticFogOpening(progress, field[i])
                val alpha = ((1f - opening) * 255f).roundToInt().coerceIn(0, 255)
                val light = (field[i] * 24f).roundToInt()
                (alpha shl 24) or ((67 + light) shl 16) or
                    ((46 + light) shl 8) or (85 + light)
            }
            Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
    }
}

@Composable
private fun SimplifiedFogLayer(
    progress: State<Float>,
    modifier: Modifier = Modifier
) {
    val frames = produceState<Array<ImageBitmap>?>(null) {
        value = StaticFogMasks.frames.await()
    }
    Canvas(modifier = modifier) {
        val p = progress.value.coerceIn(0f, 1f)
        if (p >= 0.55f) return@Canvas
        val masks = frames.value
        if (masks == null) {
            drawRect(Color(0xFF47345F))
        } else {
            val step = (p * 100f).toInt().coerceIn(0, 54)
            drawImage(
                image = masks[step],
                dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
            )
        }
    }
}

@Composable
private fun FogLayer(
    bitmap: Bitmap,
    progress: State<Float>,
    accent: Color,
    lastTouchNormalized: Offset,
    touchPulse: () -> Float,
    reducedEffects: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    // Slow cloud drift needs fewer updates than the touch and reveal effects.
    val timeState = if (!reducedEffects) produceState(0f) {
        val start = android.os.SystemClock.elapsedRealtime()
        while (true) {
            value = benchmarkTraceSection("FogReveal.update") {
                ((android.os.SystemClock.elapsedRealtime() - start) % 1_000_000L) / 1000f
            }
            delay(80)
        }
    } else null

    Box(modifier = modifier) {
        Box(Modifier.fillMaxSize()) {
            content()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !reducedEffects) {
            AgslCloudLayer(bitmap, progress, timeState, accent, lastTouchNormalized, touchPulse)
        } else {
            val noise = remember(bitmap) { bitmap.asImageBitmap() }
            val layerPaint = remember { Paint() }
            val noiseCenters = remember {
                listOf(Offset(0.50f, 0.36f), Offset(0.28f, 0.64f), Offset(0.72f, 0.64f))
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.beginSection("FogReveal.draw")
                try {
                if (!size.width.isFinite() || !size.height.isFinite() || size.width <= 0f || size.height <= 0f) {
                    return@Canvas
                }
                val p = progress.value.coerceIn(0f, 1f)
                val reveal = smoothstep(0f, 0.55f, p)
                val w = size.width.roundToInt().coerceAtLeast(1)
                val h = size.height.roundToInt().coerceAtLeast(1)
                if (reveal < 1f) {
                    val bounds = Rect(0f, 0f, size.width, size.height)
                    drawContext.canvas.saveLayer(bounds, layerPaint)
                    // Keep the fog opaque; reveal progress clears spatial regions
                    // from this layer instead of lowering a global overlay alpha.
                    drawRect(Color(0xFF47345F))
                    val t = (timeState?.value ?: 0f) * FOG_DRIFT_SPEED
                    val ox1 = ((t * 28f) % w).roundToInt()
                    val ox2 = ((t * 20f) % w).roundToInt()
                    val white = ColorFilter.tint(Color(0xFFFFF8FD), BlendMode.SrcIn)
                    val pink = ColorFilter.tint(Color(0xFFFF9DCB), BlendMode.SrcIn)
                    drawImage(noise, IntOffset(ox1 - w, 0), dstSize = IntSize(w, h), alpha = 0.24f, colorFilter = white)
                    drawImage(noise, IntOffset(ox1, 0), dstSize = IntSize(w, h), alpha = 0.24f, colorFilter = white)
                    drawImage(noise, IntOffset(-ox2, 0), dstSize = IntSize(w, h), alpha = 0.16f, colorFilter = pink)
                    drawImage(noise, IntOffset(w - ox2, 0), dstSize = IntSize(w, h), alpha = 0.16f, colorFilter = pink)

                    val fogProgress = (p / 0.55f).coerceIn(0f, 1f).pow(2f)
                    val progressCurve = 1f - (1f - fogProgress).pow(1.35f)
                    val diagonal = kotlin.math.hypot(size.width, size.height)
                    val cutColor = Color.White.copy(alpha = 0.98f)
                    noiseCenters.forEachIndexed { index, ratio ->
                        val center = Offset(size.width * ratio.x, size.height * ratio.y)
                        val exponent = if (index == 0) 0.85f else 1.10f
                        val localProgress = progressCurve.pow(exponent)
                        val radius = diagonal * (0.22f + (if (index == 0) 0.04f else 0.02f)) * localProgress
                        if (isValidRadialGradientRadius(radius) && radius > 1f) {
                            drawCircle(
                                brush = androidx.compose.ui.graphics.Brush.radialGradient(
                                    listOf(cutColor, Color.Transparent), center, radius
                                ),
                                radius = radius,
                                center = center,
                                blendMode = BlendMode.DstOut
                            )
                        }
                    }
                    // A broad final opening guarantees total clearance at 100%.
                    val finalRadius = diagonal * progressCurve
                    if (isValidRadialGradientRadius(finalRadius)) {
                        drawCircle(
                            brush = androidx.compose.ui.graphics.Brush.radialGradient(
                                listOf(cutColor, Color.Transparent),
                                Offset(size.width * 0.5f, size.height * 0.5f), finalRadius
                            ),
                            radius = finalRadius,
                            center = Offset(size.width * 0.5f, size.height * 0.5f),
                            blendMode = BlendMode.DstOut
                        )
                    }

                    val pulse = touchPulse()
                    if (pulse > 0.01f && reveal > 0f) {
                        val center = Offset(lastTouchNormalized.x * size.width, lastTouchNormalized.y * size.height)
                        val radius = size.width * 0.22f * pulse
                        if (isValidRadialGradientRadius(radius)) {
                            drawCircle(
                                brush = androidx.compose.ui.graphics.Brush.radialGradient(
                                    listOf(cutColor.copy(alpha = 0.6f * reveal), Color.Transparent),
                                    center, radius
                                ), radius = radius, center = center,
                                blendMode = BlendMode.DstOut
                            )
                        }
                    }
                    drawContext.canvas.restore()
                }
                } finally {
                    if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.endSection()
                }
            }
        }
    }
}

internal fun isValidRadialGradientRadius(radius: Float): Boolean =
    radius.isFinite() && radius > 0f
