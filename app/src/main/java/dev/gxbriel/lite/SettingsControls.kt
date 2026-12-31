package dev.gxbriel.lite

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * A dimensional toggle row with a spring-animated [JellySwitch] that respects
 * [reducedEffects], [hapticsEnabled], [enabled] semantics, and minimum touch target size.
 */
@Composable
internal fun SettingToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    accent: Color,
    paper: Color,
    muted: Color,
    ink: Color,
    panel: Color,
    hapticsEnabled: Boolean,
    reducedEffects: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    labelStyle: TextStyle = UiTypographyTokens.settingLabel,
    labelEndPadding: Dp = 12.dp
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(CircleShape)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interactionSource,
                indication = null,
                onValueChange = { next ->
                    if (hapticsEnabled) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onCheckedChange(next)
                }
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            modifier = Modifier
                .weight(1f)
                .padding(end = labelEndPadding)
                .alpha(if (enabled) 1f else 0.5f),
            style = labelStyle,
            color = paper
        )
        JellySwitch(
            checked = checked,
            accent = accent,
            paper = paper,
            muted = muted,
            ink = ink,
            panel = panel,
            reducedEffects = reducedEffects,
            enabled = enabled
        )
    }
}

/**
 * Pill-shaped switch with layered software gradients, subtle inner highlight,
 * and a short spring/bounce microanimation on state change.
 */
@Composable
internal fun JellySwitch(
    checked: Boolean,
    accent: Color,
    paper: Color,
    muted: Color,
    ink: Color,
    panel: Color,
    reducedEffects: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val thumbProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (reducedEffects) {
            snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        },
        label = "jellySwitchProgress"
    )
    val trackTopColor by animateColorAsState(
        targetValue = if (checked) accent.copy(alpha = 0.95f) else ink.copy(alpha = 0.88f),
        animationSpec = if (reducedEffects) snap() else tween(durationMillis = 160),
        label = "jellySwitchTrackTop"
    )
    val trackBottomColor by animateColorAsState(
        targetValue = if (checked) accent.copy(alpha = 0.68f) else panel.copy(alpha = 0.92f),
        animationSpec = if (reducedEffects) snap() else tween(durationMillis = 160),
        label = "jellySwitchTrackBottom"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) paper.copy(alpha = 0.30f) else paper.copy(alpha = 0.12f),
        animationSpec = if (reducedEffects) snap() else tween(durationMillis = 160),
        label = "jellySwitchBorder"
    )
    val thumbScale by animateFloatAsState(
        targetValue = if (checked && !reducedEffects) 1.04f else 1f,
        animationSpec = if (reducedEffects) {
            snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            )
        },
        label = "jellySwitchThumbScale"
    )

    val trackWidth = 48.dp
    val trackHeight = 28.dp
    val thumbSize = 22.dp
    val thumbPadding = 3.dp

    BoxWithConstraints(
        modifier = modifier
            .width(trackWidth)
            .height(trackHeight)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(CircleShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(trackTopColor, trackBottomColor)
                )
            )
            .border(1.dp, borderColor, CircleShape)
            .padding(thumbPadding),
        contentAlignment = Alignment.CenterStart
    ) {
        if (!reducedEffects) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(0.45f)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                paper.copy(alpha = if (checked) 0.24f else 0.10f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
        val travelPx = with(androidx.compose.ui.platform.LocalDensity.current) {
            (maxWidth - thumbSize).toPx()
        }
        val thumbBrush = if (checked) {
            Brush.verticalGradient(
                colors = listOf(Color.White, paper, paper.copy(alpha = 0.86f))
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(muted, muted.copy(alpha = 0.78f))
            )
        }
        Box(
            modifier = Modifier
                .offset { IntOffset((travelPx * thumbProgress).roundToInt(), 0) }
                .scale(thumbScale)
                .size(thumbSize)
                .clip(CircleShape)
                .background(thumbBrush)
                .border(
                    width = 1.dp,
                    color = if (checked) paper.copy(alpha = 0.55f) else paper.copy(alpha = 0.16f),
                    shape = CircleShape
                )
        )
    }
}

/**
 * Dimensional music volume slider preserving Material3 [Slider] semantics and value
 * while replacing the default track and thumb with layered gradients.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MusicVolumeSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    accent: Color,
    paper: Color,
    ink: Color,
    reducedEffects: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isDragged by interactionSource.collectIsDraggedAsState()
    val active = (isPressed || isDragged) && enabled && !reducedEffects

    val thumbScale by animateFloatAsState(
        targetValue = if (active) 1.14f else 1f,
        animationSpec = if (reducedEffects) {
            snap()
        } else {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            )
        },
        label = "volumeThumbScale"
    )

    Slider(
        value = value,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        enabled = enabled,
        interactionSource = interactionSource,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 36.dp)
            .alpha(if (enabled) 1f else 0.45f),
        thumb = {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .scale(thumbScale)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.White, paper, paper.copy(alpha = 0.86f))
                        )
                    )
                    .border(
                        width = 2.dp,
                        color = if (enabled) accent else accent.copy(alpha = 0.45f),
                        shape = CircleShape
                    )
            )
        },
        track = { sliderState ->
            val fraction = ((sliderState.value - sliderState.valueRange.start) /
                (sliderState.valueRange.endInclusive - sliderState.valueRange.start))
                .coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(ink.copy(alpha = 0.78f))
                    .border(1.dp, paper.copy(alpha = 0.10f), CircleShape),
                contentAlignment = Alignment.CenterStart
            ) {
                if (fraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction)
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        accent.copy(alpha = 0.78f),
                                        accent
                                    )
                                )
                            )
                    )
                }
            }
        }
    )
}
