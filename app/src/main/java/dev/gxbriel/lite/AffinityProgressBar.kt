package dev.gxbriel.lite

import android.content.Context
import android.graphics.BitmapFactory
import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private data class AffinityParticle(
    val initialXRatio: Float,
    val yRatio: Float,
    val baseRadius: Float,
    val phaseOffset: Float,
    val speedMultiplier: Float,
    val isHeart: Boolean,
    val color: Color
)

private object AffinityParticleEngine {
    // The same fixed eight-particle sequence as the reference bar.
    val particles = listOf(
        AffinityParticle(0.05f, 0.24f, 3.2f, 0.00f, 1.0f, true, Color(0xFFFF78BA)),
        AffinityParticle(0.18f, 0.35f, 2.2f, 1.15f, 1.2f, false, Color(0xFFFFF0F8)),
        AffinityParticle(0.23f, 0.76f, 3.6f, 2.30f, 0.9f, true, Color(0xFFEF83F2)),
        AffinityParticle(0.44f, 0.40f, 2.5f, 3.45f, 1.1f, false, Color.White),
        AffinityParticle(0.77f, 0.24f, 3.0f, 4.60f, 1.3f, true, Color(0xFFFF9FCE)),
        AffinityParticle(0.70f, 0.30f, 2.0f, 0.70f, 1.0f, false, Color(0xFFFFE0F2)),
        AffinityParticle(0.94f, 0.76f, 3.4f, 1.85f, 0.8f, true, Color(0xFFFF65A8)),
        AffinityParticle(0.94f, 0.45f, 2.3f, 2.90f, 1.2f, false, Color.White)
    )

    fun drawHeart(
        drawScope: DrawScope,
        image: ImageBitmap,
        centerX: Float,
        centerY: Float,
        radius: Float,
        tint: Color,
        alpha: Float
    ) {
        if (alpha <= 0.01f || radius <= 0.1f) return
        drawScope.drawCircle(
            tint.copy(alpha = alpha.coerceIn(0f, 1f) * 0.28f),
            radius * 1.28f,
            Offset(centerX, centerY)
        )
        val diameter = (radius * 2.05f).roundToInt().coerceAtLeast(1)
        drawScope.drawImage(
            image = image,
            dstOffset = IntOffset(
                (centerX - diameter / 2f).roundToInt(),
                (centerY - diameter / 2f).roundToInt()
            ),
            dstSize = IntSize(diameter, diameter),
            colorFilter = ColorFilter.tint(tint),
            alpha = alpha.coerceIn(0f, 1f)
        )
    }

    fun drawSparkle(
        drawScope: DrawScope,
        centerX: Float,
        centerY: Float,
        radius: Float,
        color: Color,
        alpha: Float
    ) {
        if (alpha <= 0.01f || radius <= 0.1f) return
        val tint = color.copy(alpha = alpha.coerceIn(0f, 1f))
        drawScope.drawCircle(tint, radius * 0.6f, Offset(centerX, centerY))
        val arm = radius * 1.5f
        drawScope.drawLine(tint, Offset(centerX - arm, centerY), Offset(centerX + arm, centerY), 1f)
        drawScope.drawLine(tint, Offset(centerX, centerY - arm), Offset(centerX, centerY + arm), 1f)
    }
}

private fun isSystemReducedMotion(context: Context): Boolean = try {
    val resolver = context.contentResolver
    val animatorScale = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    val transitionScale = Settings.Global.getFloat(resolver, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f)
    animatorScale <= 0.05f || transitionScale <= 0.05f
} catch (_: Throwable) {
    false
}

/** Native Compose port of the reference game's animated affinity bar. */
@Composable
fun AffinityProgressBar(
    progress: Float,
    stageKey: String,
    particlesEnabled: Boolean,
    @Suppress("UNUSED_PARAMETER")
    accent: Color,
    modifier: Modifier = Modifier,
    barHeight: Dp = 18.dp,
    animateProgressChanges: Boolean = true
) {
    val context = LocalContext.current
    val reducedMotion = remember(context) { isSystemReducedMotion(context) }
    val showParticles = particlesEnabled && !reducedMotion
    val heartImage = remember(context, showParticles) {
        if (showParticles) {
            BitmapFactory.decodeResource(context.resources, R.drawable.ic_hud_heart).asImageBitmap()
        } else {
            null
        }
    }
    val target = progress.coerceIn(0f, 1f)
    val animatedProgress = remember { Animatable(target) }
    val lastStageKey = remember { mutableStateOf(stageKey) }

    LaunchedEffect(stageKey, target, showParticles, animateProgressChanges) {
        val stageChanged = lastStageKey.value != stageKey
        lastStageKey.value = stageKey
        if (stageChanged || !showParticles || !animateProgressChanges || target < animatedProgress.value) {
            animatedProgress.snapTo(target)
        } else {
            animatedProgress.animateTo(
                target,
                animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing)
            )
        }
    }

    val fillFraction = if (animateProgressChanges && showParticles) {
        animatedProgress.value.coerceIn(0f, 1f)
    } else {
        target
    }
    val phaseState = if (showParticles && fillFraction > 0.015f) {
        val infiniteTransition = rememberInfiniteTransition(label = "affinity_bar")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "affinity_phase"
        )
    } else {
        null
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF14071E))
            .border(1.dp, Color(0x99E066AA).copy(alpha = 0.6f), RoundedCornerShape(50)),
        contentAlignment = Alignment.Center
    ) {
        if (fillFraction > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth(fillFraction)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(
                        Brush.horizontalGradient(listOf(Color(0xFFD6388C), Color(0xFFFF6EC7)))
                    )
            )
        }

        if (showParticles && heartImage != null && fillFraction > 0.015f) {
            Canvas(Modifier.fillMaxSize()) {
                val totalWidth = size.width
                val totalHeight = size.height
                val filledWidth = totalWidth * fillFraction
                val list = AffinityParticleEngine.particles
                val visibleCount = ceil(fillFraction * list.size).toInt().coerceIn(1, list.size)

                val phase = phaseState?.value ?: 0f
                for (index in 0 until visibleCount) {
                    val particle = list[index]
                    val cycle = (phase + index * 0.125f) % 1f
                    val wavePhase = cycle * 6.2831855f
                    val angle = wavePhase * particle.speedMultiplier + particle.phaseOffset * 0.12f
                    val radius = totalHeight * if (particle.isHeart) 0.46f else particle.baseRadius * 0.035f
                    if (filledWidth < radius * 2.2f) continue

                    val travel = (filledWidth - radius * 2.2f).coerceAtLeast(0f)
                    val x = radius * 1.1f + cycle * travel
                    val y = totalHeight * 0.5f + sin(wavePhase) * totalHeight * 0.09f
                    val pulse = 0.62f + 0.38f * (0.5f + 0.5f * sin(angle * 1.4f))
                    val edgeFade = (minOf(cycle, 1f - cycle) * 8f).coerceIn(0f, 1f)
                    val alpha = pulse * 0.94f * edgeFade

                    if (particle.isHeart) {
                        AffinityParticleEngine.drawHeart(this, heartImage, x, y, radius, particle.color, alpha)
                    } else {
                        AffinityParticleEngine.drawSparkle(this, x, y, radius, particle.color, alpha)
                    }
                }
            }
        }

    }
}
