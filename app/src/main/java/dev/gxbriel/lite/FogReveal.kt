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

    // Keep the reveal field stationary while the visible clouds drift.
    // Remapping progress this way is monotonic at every pixel and reaches
    // both endpoints everywhere, without a preferred screen direction.
    half4 maskNoise = iNoise.eval((p * 1.45 + float2(0.21, 0.57)) * 256.0);
    float field = maskNoise.r * 0.65 + maskNoise.g * 0.35;
    float progress = clamp(iReveal / 0.55, 0.0, 1.0);
    float localProgress = clamp(progress + (field - 0.5) * 0.65 * progress * (1.0 - progress), 0.0, 1.0);
    float alpha = 1.0 - smoothstep(0.0, 1.0, localProgress);
    float2 delta = (uv - iTouch) * float2(aspect, 1.0);
    float pulse = 1.0 - clamp(iTouchPulse, 0.0, 1.0);
    float radius = mix(0.025, 0.18, 1.0 - pulse);
    float localClear = (1.0 - smoothstep(radius * 0.25, radius, length(delta))) * pulse * 0.85;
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
    val bitmap = produceState<Bitmap?>(null) { value = FogNoiseCache.bitmap.await() }
    val visible = produceState(true, progress) {
        snapshotFlow { progress.value < 0.55f }.distinctUntilChanged().collect { value = it }
    }
    Box(modifier) {
        Box(Modifier.fillMaxSize()) { content() }
        val ready = bitmap.value
        if (visible.value && ready != null) {
            FogLayer(ready, progress, accent, lastTouchNormalized, touchPulse, reducedEffects, Modifier.fillMaxSize()) {}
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
                    val dx = (sin(t * 0.85f) * w * 0.18f).roundToInt()
                    val dy = (kotlin.math.cos(t * 0.67f) * h * 0.14f).roundToInt()
                    for (x in -1..1) for (y in -1..1) {
                        drawImage(noise, IntOffset(dx + x * w, dy + y * h),
                            dstSize = IntSize(w, h), alpha = 0.20f)
                    }
                    drawRect(Color.White.copy(alpha = reveal), blendMode = BlendMode.DstOut)
                    val pulse = 1f - touchPulse().coerceIn(0f, 1f)
                    if (pulse > 0f) {
                        val center = Offset(lastTouchNormalized.x * size.width, lastTouchNormalized.y * size.height)
                        val radius = size.minDimension * (0.04f + 0.23f * (1f - pulse))
                        drawCircle(brush = androidx.compose.ui.graphics.Brush.radialGradient(
                            listOf(Color.White.copy(alpha = 0.85f * pulse * (1f - reveal)), Color.Transparent),
                            center, radius
                        ), radius = radius, center = center, blendMode = BlendMode.DstOut)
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
