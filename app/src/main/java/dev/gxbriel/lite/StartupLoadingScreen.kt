package dev.gxbriel.lite

import android.content.Context
import android.graphics.BitmapFactory
import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

private fun isReducedMotionEnabled(context: Context): Boolean = try {
    val resolver = context.contentResolver
    val animatorScale = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    val transitionScale = Settings.Global.getFloat(resolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f)
    animatorScale <= 0.05f || transitionScale <= 0.05f
} catch (_: Throwable) {
    false
}

private val ReducedStartupHeartColors = listOf(
    Color(0xFFFF78BA),
    Color(0xFFEF83F2),
    Color(0xFFFF9FCE),
    Color(0xFFFF65A8)
)

@Composable
fun StartupLoadingScreen(
    progress: Float,
    reducedEffects: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isForeground by remember { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> isForeground = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val systemReducedMotion = remember(context) { isReducedMotionEnabled(context) }
    val canAnimate = isForeground && !systemReducedMotion
    val fullParticles = canAnimate && !reducedEffects
    val reducedParticles = canAnimate && reducedEffects

    val reducedHeartImage = remember(context, reducedParticles) {
        if (reducedParticles) {
            BitmapFactory.decodeResource(context.resources, R.drawable.ic_hud_heart).asImageBitmap()
        } else {
            null
        }
    }

    val phase = if (canAnimate) {
        val infiniteTransition = rememberInfiniteTransition(label = "startup_motion")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = if (reducedEffects) 6400 else 1800,
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "startup_phase"
        ).value
    } else {
        0f
    }

    val pulseAmplitude = if (reducedEffects) 0.03f else 0.07f
    val pulse = if (canAnimate) 1f + pulseAmplitude * sin(phase * 2f * PI.toFloat()) else 1f
    val fillFraction = progress.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF14051A))
    ) {
        Image(
            painter = painterResource(id = R.drawable.loading_bg),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize()
        )

        BoxWithConstraints(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 40.dp)
                .padding(bottom = 4.dp)
                .widthIn(max = 480.dp)
                .fillMaxWidth(),
            contentAlignment = Alignment.CenterStart
        ) {
            val markerSize = (maxWidth * 0.22f).coerceIn(72.dp, 80.dp)
            val trackWidthPx = constraints.maxWidth.toFloat()
            val markerSizePx = with(LocalDensity.current) { markerSize.toPx() }
            val barHeight = 32.dp

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(markerSize),
                contentAlignment = Alignment.CenterStart
            ) {
                AffinityProgressBar(
                    progress = fillFraction,
                    stageKey = "startup_loading",
                    particlesEnabled = fullParticles,
                    accent = Color(0xFFFF6EC7),
                    barHeight = barHeight,
                    animateProgressChanges = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(
                            elevation = 10.dp,
                            shape = RoundedCornerShape(50),
                            ambientColor = Color(0xFFFF6EC7),
                            spotColor = Color(0xFFFF6EC7)
                        )
                )

                if (reducedParticles && reducedHeartImage != null && fillFraction > 0.02f) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(barHeight)
                            .clip(RoundedCornerShape(50))
                    ) {
                        val filledWidth = size.width * fillFraction
                        val radius = size.height * 0.36f
                        if (filledWidth >= radius * 2.2f) {
                            val travel = (filledWidth - radius * 2.2f).coerceAtLeast(0f)
                            val count = ReducedStartupHeartColors.size
                            for (index in 0 until count) {
                                val cycle = (phase + index * 0.25f) % 1f
                                val wavePhase = cycle * 6.2831855f
                                val x = radius * 1.1f + cycle * travel
                                val y = size.height * 0.5f + sin(wavePhase) * size.height * 0.10f
                                val edgeFade = (minOf(cycle, 1f - cycle) * 7f).coerceIn(0f, 1f)
                                val alpha = 0.62f * edgeFade
                                if (alpha > 0.01f) {
                                    val tint = ReducedStartupHeartColors[index]
                                    drawCircle(
                                        color = tint.copy(alpha = alpha * 0.24f),
                                        radius = radius * 1.2f,
                                        center = Offset(x, y)
                                    )
                                    val diameter = (radius * 2f).roundToInt().coerceAtLeast(1)
                                    drawImage(
                                        image = reducedHeartImage,
                                        dstOffset = IntOffset(
                                            (x - diameter / 2f).roundToInt(),
                                            (y - diameter / 2f).roundToInt()
                                        ),
                                        dstSize = IntSize(diameter, diameter),
                                        colorFilter = ColorFilter.tint(tint),
                                        alpha = alpha
                                    )
                                }
                            }
                        }
                    }
                }

                val maxOffsetPx = (trackWidthPx - markerSizePx).coerceAtLeast(0f)
                val markerOffsetX = (maxOffsetPx * fillFraction).roundToInt()

                Image(
                    painter = painterResource(id = R.drawable.loading_heart_marker),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .offset { IntOffset(markerOffsetX, 0) }
                        .size(markerSize)
                        .graphicsLayer {
                            scaleX = pulse
                            scaleY = pulse
                        }
                )
            }
        }
    }
}
