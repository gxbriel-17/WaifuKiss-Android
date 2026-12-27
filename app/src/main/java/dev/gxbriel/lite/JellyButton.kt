package dev.gxbriel.lite

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

enum class JellyButtonStyle { Primary, Secondary, Boost, Icon, Disabled }

internal enum class JellyButtonPalette { Default, TapPower, TendernessWave, Ticket }

private class JellyShineClock {
    val elapsedSeconds = mutableFloatStateOf(-1f)
}

private val LocalJellyShineClock = staticCompositionLocalOf<JellyShineClock?> { null }

/** One low-duty-cycle ticker is shared by all buttons. It stops outside the foreground. */
@Composable
internal fun JellyShineHost(
    enabled: Boolean,
    reducedEffects: Boolean,
    content: @Composable () -> Unit
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var foreground by remember(lifecycle) {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> foreground = true
                Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_PAUSE -> foreground = false
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val clock = remember { JellyShineClock() }
    val runShine = enabled && foreground && !reducedEffects
    LaunchedEffect(clock, runShine) {
        clock.elapsedSeconds.floatValue = -1f
        if (runShine) {
            while (isActive) {
                delay(5_300)
                val pulse = Animatable(0f)
                pulse.animateTo(
                    targetValue = 2.1f,
                    animationSpec = tween(durationMillis = 2_100, easing = LinearEasing)
                ) {
                    clock.elapsedSeconds.floatValue = value
                }
                clock.elapsedSeconds.floatValue = -1f
            }
        }
    }

    CompositionLocalProvider(LocalJellyShineClock provides if (runShine) clock else null) {
        content()
    }
}

@Composable
internal fun JellyButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: JellyButtonStyle = JellyButtonStyle.Primary,
    palette: JellyButtonPalette = JellyButtonPalette.Default,
    accent: Color = Color.Unspecified,
    enabled: Boolean = true,
    mutedWhenDisabled: Boolean = true,
    hapticsEnabled: Boolean = true,
    reducedEffects: Boolean = false,
    shineDelayMillis: Int = 0,
    accessibilityLabel: String? = null,
    shape: Shape = RoundedCornerShape(18.dp),
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(
        targetValue = if (pressed && enabled && !reducedEffects) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessMedium),
        label = "jelly-press"
    )
    val haptic = LocalHapticFeedback.current
    val semanticPalette = when (palette) {
        JellyButtonPalette.Default -> null
        JellyButtonPalette.TapPower -> Palette(
            top = Color(0xFFFFD88A),
            middle = Color(0xFFFF8A7A),
            bottom = Color(0xFFC94B63),
            lip = Color(0xFF82243B),
            glow = Color(0xFFFFA97A)
        )
        JellyButtonPalette.TendernessWave -> Palette(
            top = Color(0xFFE79CFF),
            middle = Color(0xFFB54DFF),
            bottom = Color(0xFF7522B8),
            lip = Color(0xFF471078),
            glow = Color(0xFFD06BFF)
        )
        JellyButtonPalette.Ticket -> Palette(
            top = Color(0xFFFFE599),
            middle = Color(0xFFF5B642),
            bottom = Color(0xFFB87414),
            lip = Color(0xFF734206),
            glow = Color(0xFFFFCE5C)
        )
    }
    val baseAccent = when {
        accent != Color.Unspecified -> accent
        semanticPalette != null -> semanticPalette.glow
        else -> Color(0xFFFF5CA8)
    }
    val muted = !enabled && mutedWhenDisabled || style == JellyButtonStyle.Disabled
    val colors = when (style) {
        JellyButtonStyle.Primary -> semanticPalette ?: Palette(
            top = mix(baseAccent, Color.White, 0.25f),
            middle = baseAccent,
            bottom = mix(baseAccent, Color.Black, 0.26f),
            lip = mix(baseAccent, Color.Black, 0.48f),
            glow = baseAccent
        )
        JellyButtonStyle.Secondary -> Palette(
            top = Color(0xFF5C456F), middle = Color(0xFF3A2A50),
            bottom = Color(0xFF251A36), lip = Color(0xFF160E23), glow = baseAccent
        )
        JellyButtonStyle.Boost -> semanticPalette ?: Palette(
            top = mix(baseAccent, Color.White, 0.16f),
            middle = mix(baseAccent, Color(0xFF3D174F), 0.38f),
            bottom = Color(0xFF281A3D), lip = Color(0xFF171022), glow = baseAccent
        )
        JellyButtonStyle.Icon -> Palette(
            top = Color(0xFF483652), middle = Color(0xFF292237),
            bottom = Color(0xFF1C1727), lip = Color(0xFF100C17), glow = baseAccent
        )
        JellyButtonStyle.Disabled -> Palette(
            top = Color(0xFF5A5261), middle = Color(0xFF403946),
            bottom = Color(0xFF2A2530), lip = Color(0xFF1A1720), glow = Color(0xFF62596A)
        )
    }
    val opacity = if (muted) 0.57f else 1f
    val shineClock = LocalJellyShineClock.current?.elapsedSeconds
    val translationPx = with(androidx.compose.ui.platform.LocalDensity.current) { 2.2.dp.toPx() }
    val shadowColor = colors.glow.copy(alpha = if (enabled && !reducedEffects && !muted) 0.30f else 0.10f)

    Box(
        modifier = modifier
            .shadow(
                elevation = if (enabled && !reducedEffects) 9.dp else 3.dp,
                shape = shape,
                clip = false,
                ambientColor = shadowColor,
                spotColor = shadowColor
            )
            .graphicsLayer {
                scaleX = 1f + press * 0.035f
                scaleY = 1f - press * 0.075f
                translationY = press * translationPx
            }
            .clip(shape)
            .drawWithCache {
                val faceBrush = Brush.verticalGradient(
                    listOf(colors.top.copy(alpha = opacity), colors.middle.copy(alpha = opacity), colors.bottom.copy(alpha = opacity)),
                    startY = 0f,
                    endY = size.height
                )
                val glossBrush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.34f * opacity), Color.White.copy(alpha = 0.08f * opacity), Color.Transparent),
                    startY = 0f,
                    endY = size.height * 0.66f
                )
                val lowerShade = Brush.verticalGradient(
                    listOf(Color.Transparent, colors.lip.copy(alpha = 0.08f * opacity), colors.lip.copy(alpha = 0.46f * opacity)),
                    startY = size.height * 0.52f,
                    endY = size.height
                )
                val lipBrush = Brush.verticalGradient(
                    listOf(colors.lip.copy(alpha = 0.95f * opacity), colors.lip.copy(alpha = opacity))
                )
                val highlightBrush = Brush.radialGradient(
                    listOf(Color.White.copy(alpha = 0.19f * opacity), Color.Transparent),
                    center = androidx.compose.ui.geometry.Offset(size.width * 0.5f, size.height * 0.02f),
                    radius = size.width * 0.58f
                )
                val edgeBrush = Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.48f * opacity), Color.Transparent)
                )
                val shineWidth = size.width * 0.46f
                val shineBrush = Brush.linearGradient(
                    listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.04f),
                        Color.White.copy(alpha = 0.25f),
                        Color.White.copy(alpha = 0.07f),
                        Color.Transparent
                    ),
                    start = androidx.compose.ui.geometry.Offset.Zero,
                    end = androidx.compose.ui.geometry.Offset(shineWidth, size.height * 1.2f)
                )
                val outline = shape.createOutline(size, layoutDirection, this)
                val clip = Path().apply {
                    when (outline) {
                        is Outline.Rectangle -> addRect(outline.rect)
                        is Outline.Rounded -> addRoundRect(outline.roundRect)
                        is Outline.Generic -> addPath(outline.path)
                    }
                }
                val corner = when (outline) {
                    is Outline.Rounded -> outline.roundRect.topLeftCornerRadius.x
                    else -> size.minDimension / 2f
                }
                onDrawWithContent {
                    drawRoundRect(
                        brush = lipBrush,
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner)
                    )
                    drawRoundRect(
                        brush = faceBrush,
                        topLeft = androidx.compose.ui.geometry.Offset(0f, 0f),
                        size = androidx.compose.ui.geometry.Size(size.width, size.height - 3.dp.toPx()),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner)
                    )
                    clipPath(clip) {
                        drawRoundRect(brush = glossBrush, cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner))
                        drawRoundRect(brush = lowerShade, cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner))
                        // A soft oval reflection gives the upper edge a rounded, wet-glass highlight.
                        drawOval(
                            brush = highlightBrush,
                            topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.13f, -size.height * 0.23f),
                            size = androidx.compose.ui.geometry.Size(size.width * 0.74f, size.height * 0.54f)
                        )
                        val elapsed = shineClock?.floatValue ?: -1f
                        val localProgress = (elapsed - shineDelayMillis / 1_000f) / 0.9f
                        if (enabled && !muted && !reducedEffects && localProgress in 0f..1f) {
                            val bandLeft = -shineWidth + localProgress * (size.width + shineWidth * 2f)
                            rotate(-17f, pivot = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)) {
                                drawRoundRect(
                                    brush = shineBrush,
                                    topLeft = androidx.compose.ui.geometry.Offset(bandLeft, -size.height * 0.1f),
                                    size = androidx.compose.ui.geometry.Size(shineWidth, size.height * 1.2f),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(shineWidth * 0.5f)
                                )
                            }
                        }
                        drawRoundRect(
                            brush = edgeBrush,
                            topLeft = androidx.compose.ui.geometry.Offset(0.8.dp.toPx(), 0.8.dp.toPx()),
                            size = androidx.compose.ui.geometry.Size(size.width - 1.6.dp.toPx(), size.height - 1.6.dp.toPx()),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                    drawContent()
                }
            }
            .semantics {
                if (accessibilityLabel != null) contentDescription = accessibilityLabel
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button
            ) {
                if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = contentAlignment,
        content = content
    )
}

@Composable
internal fun JellyIconButton(
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    accent: Color = Color.Unspecified,
    hapticsEnabled: Boolean = true,
    reducedEffects: Boolean = false,
    shineDelayMillis: Int = 0,
    content: @Composable BoxScope.() -> Unit
) {
    JellyButton(
        onClick = onClick,
        modifier = modifier.size(48.dp),
        style = JellyButtonStyle.Icon,
        accent = accent,
        hapticsEnabled = hapticsEnabled,
        reducedEffects = reducedEffects,
        shineDelayMillis = shineDelayMillis,
        accessibilityLabel = label,
        shape = CircleShape,
        contentAlignment = Alignment.Center,
        content = content
    )
}

private data class Palette(val top: Color, val middle: Color, val bottom: Color, val lip: Color, val glow: Color)

private fun mix(first: Color, second: Color, amount: Float): Color =
    androidx.compose.ui.graphics.lerp(first, second, amount.coerceIn(0f, 1f))
