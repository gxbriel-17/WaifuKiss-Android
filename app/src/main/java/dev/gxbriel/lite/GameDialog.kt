package dev.gxbriel.lite

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal enum class GameDialogIcon { Settings, Power, Wave, Heart, Critical, RewardVideo }

/** Shared, animated game-styled modal. Action buttons use the same measured size. */
@Composable
internal fun GameDialog(
    onDismissRequest: () -> Unit,
    title: String,
    accent: Color,
    icon: GameDialogIcon,
    confirmLabel: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    message: String? = null,
    value: String? = null,
    cancelLabel: String? = null,
    onCancel: (() -> Unit)? = null,
    hapticsEnabled: Boolean = true,
    reducedEffects: Boolean = false,
    videoDisclosure: Boolean = false,
    compactHeader: Boolean = false,
    showScrollHint: Boolean = false,
    body: @Composable ColumnScope.() -> Unit = {}
) {
    var visible by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { visible = true }

    fun closeThen(action: () -> Unit) {
        if (closing) return
        closing = true
        visible = false
        scope.launch {
            delay(if (reducedEffects) 90L else 170L)
            action()
        }
    }

    Dialog(
        onDismissRequest = { closeThen(onDismissRequest) },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .safeDrawingPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            val isCompact = maxHeight < 520.dp || maxWidth < 360.dp
            val cardShape = RoundedCornerShape(26.dp)
            val cardBrush = remember(accent) {
                Brush.verticalGradient(
                    listOf(Color(0xFF392B47), Color(0xFF271E34), Color(0xFF1A1424))
                )
            }
            val enterTransition = if (reducedEffects) {
                fadeIn(tween(90))
            } else {
                fadeIn(tween(170)) + scaleIn(
                    initialScale = 0.88f,
                    animationSpec = spring(dampingRatio = 0.74f, stiffness = 430f)
                )
            }
            val exitTransition = if (reducedEffects) {
                fadeOut(tween(90))
            } else {
                fadeOut(tween(140)) + scaleOut(
                    targetScale = 0.92f,
                    animationSpec = tween(140)
                )
            }
            val shadowMod = if (reducedEffects) {
                Modifier
            } else {
                Modifier.shadow(
                    elevation = 24.dp,
                    shape = cardShape,
                    ambientColor = accent.copy(alpha = 0.24f),
                    spotColor = accent.copy(alpha = 0.20f)
                )
            }
            AnimatedVisibility(
                visible = visible,
                enter = enterTransition,
                exit = exitTransition
            ) {
                Column(
                    modifier = modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .heightIn(max = maxHeight * 0.88f)
                        .then(shadowMod)
                        .clip(cardShape)
                        .background(cardBrush)
                        .border(1.dp, accent.copy(alpha = 0.50f), cardShape)
                        .padding(
                            horizontal = if (isCompact) 18.dp else 22.dp,
                            vertical = if (isCompact) 14.dp else 18.dp
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(if (isCompact) 10.dp else 12.dp)
                ) {
                    val badgeSize = if (compactHeader || isCompact) 40.dp else 48.dp
                    val glyphSize = if (compactHeader || isCompact) 20.dp else 24.dp
                    if (compactHeader) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                Modifier.size(badgeSize)
                                    .background(accent.copy(alpha = 0.16f), CircleShape)
                                    .border(1.dp, accent.copy(alpha = 0.52f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) { GameDialogGlyph(icon, accent, Modifier.size(glyphSize)) }
                            Text(title, style = UiTypographyTokens.dialogTitle, color = Color(0xFFFFF8FF),
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    } else {
                        Box(
                            Modifier
                                .size(badgeSize)
                                .background(accent.copy(alpha = 0.16f), CircleShape)
                                .border(1.dp, accent.copy(alpha = 0.52f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            GameDialogGlyph(icon, accent, Modifier.size(glyphSize))
                        }
                        Text(
                            text = title,
                            style = UiTypographyTokens.dialogTitle,
                            color = Color(0xFFFFF8FF),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val scrollState = rememberScrollState()
                    val scrollFadeBrush = remember {
                        Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF1A1424)))
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(scrollState),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                        if (value != null) {
                            Text(
                                text = value,
                                style = UiTypographyTokens.statisticValue,
                                color = accent,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (message != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(Color.White.copy(alpha = 0.055f), RoundedCornerShape(16.dp))
                                    .border(1.dp, accent.copy(alpha = 0.18f), RoundedCornerShape(16.dp))
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = message,
                                    style = UiTypographyTokens.body,
                                    color = Color(0xFFE6DDF0),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        body()
                        if (videoDisclosure) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                            ) {
                                GameDialogGlyph(GameDialogIcon.RewardVideo, accent, Modifier.size(16.dp))
                                Text(
                                    "За просмотр рекламы",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFFE0D7EB),
                                    textAlign = TextAlign.Center,
                                    maxLines = 2
                                )
                            }
                        }
                        }
                        if (scrollState.canScrollForward) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(18.dp)
                                    .background(scrollFadeBrush)
                            )
                        }
                    }
                    if (showScrollHint && scrollState.canScrollForward) {
                        Text(
                            "Ещё настройки ↓",
                            style = UiTypographyTokens.caption,
                            color = accent
                        )
                    }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val stacked = cancelLabel != null && onCancel != null &&
                            (maxWidth < 300.dp || LocalDensity.current.fontScale > 1.3f)
                        val actionModifier = if (stacked) Modifier.fillMaxWidth() else Modifier
                        val cancel: @Composable (Modifier) -> Unit = { buttonModifier ->
                            if (cancelLabel != null && onCancel != null) {
                                JellyButton(
                                    onClick = { closeThen(onCancel) },
                                    modifier = buttonModifier.heightIn(min = 48.dp),
                                    style = JellyButtonStyle.Secondary,
                                    accent = accent,
                                    hapticsEnabled = hapticsEnabled,
                                    reducedEffects = reducedEffects,
                                    shineDelayMillis = 0,
                                    shape = RoundedCornerShape(15.dp)
                                ) {
                                    Text(
                                        cancelLabel,
                                        style = UiTypographyTokens.secondaryButton.copy(fontSize = 14.sp),
                                        color = Color(0xFFFFF8FF),
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                        val confirm: @Composable (Modifier) -> Unit = { buttonModifier ->
                            JellyButton(
                                onClick = { closeThen(onConfirm) },
                                modifier = buttonModifier.heightIn(min = 48.dp),
                                style = JellyButtonStyle.Primary,
                                accent = accent,
                                hapticsEnabled = hapticsEnabled,
                                reducedEffects = reducedEffects,
                                shineDelayMillis = 0,
                                shape = RoundedCornerShape(15.dp)
                            ) {
                                Text(
                                    confirmLabel,
                                    style = UiTypographyTokens.secondaryButton.copy(fontSize = 14.sp),
                                    color = Color(0xFF1F1222),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                                )
                            }
                        }
                        if (stacked) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                cancel(actionModifier)
                                confirm(actionModifier)
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                cancel(Modifier.weight(1f))
                                confirm(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GameDialogGlyph(kind: GameDialogIcon, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val sx = size.width / 100f
        val sy = size.height / 100f
        fun p(x: Float, y: Float) = Offset(x * sx, y * sy)
        val stroke = 9f * sx
        when (kind) {
            GameDialogIcon.Power -> {
                val bolt = Path().apply {
                    moveTo(58 * sx, 4 * sy); lineTo(25 * sx, 53 * sy)
                    lineTo(46 * sx, 53 * sy); lineTo(39 * sx, 96 * sy)
                    lineTo(77 * sx, 42 * sy); lineTo(55 * sx, 42 * sy); close()
                }
                drawPath(bolt, tint)
            }
            GameDialogIcon.Wave -> repeat(3) { row ->
                val y = (28 + row * 22).toFloat() * sy
                val path = Path().apply {
                    moveTo(5 * sx, y)
                    cubicTo(22 * sx, y - 22 * sy, 30 * sx, y + 22 * sy, 47 * sx, y)
                    cubicTo(64 * sx, y - 22 * sy, 73 * sx, y + 22 * sy, 95 * sx, y)
                }
                drawPath(path, tint, style = Stroke(stroke, cap = StrokeCap.Round))
            }
            GameDialogIcon.Heart -> {
                val heart = Path().apply {
                    moveTo(50 * sx, 91 * sy)
                    cubicTo(42 * sx, 83 * sy, 5 * sx, 57 * sy, 5 * sx, 32 * sy)
                    cubicTo(5 * sx, 8 * sy, 31 * sx, 2 * sy, 50 * sx, 27 * sy)
                    cubicTo(69 * sx, 2 * sy, 95 * sx, 8 * sy, 95 * sx, 32 * sy)
                    cubicTo(95 * sx, 57 * sy, 58 * sx, 83 * sy, 50 * sx, 91 * sy)
                    close()
                }
                drawPath(heart, tint)
            }
            GameDialogIcon.Critical -> {
                drawCircle(tint, 39 * sx, p(50f, 50f), style = Stroke(stroke))
                drawCircle(tint, 9 * sx, p(50f, 50f))
                drawLine(tint, p(50f, 1f), p(50f, 20f), stroke, StrokeCap.Round)
                drawLine(tint, p(50f, 80f), p(50f, 99f), stroke, StrokeCap.Round)
                drawLine(tint, p(1f, 50f), p(20f, 50f), stroke, StrokeCap.Round)
                drawLine(tint, p(80f, 50f), p(99f, 50f), stroke, StrokeCap.Round)
            }
            GameDialogIcon.Settings -> {
                drawCircle(tint, 35 * sx, p(50f, 50f), style = Stroke(stroke))
                drawCircle(tint, 11 * sx, p(50f, 50f))
                repeat(8) { i ->
                    val angle = i * (Math.PI / 4.0)
                    val inner = p(50f + kotlin.math.cos(angle).toFloat() * 43f,
                        50f + kotlin.math.sin(angle).toFloat() * 43f)
                    val outer = p(50f + kotlin.math.cos(angle).toFloat() * 49f,
                        50f + kotlin.math.sin(angle).toFloat() * 49f)
                    drawLine(tint, inner, outer, stroke * 1.4f, StrokeCap.Round)
                }
            }
            GameDialogIcon.RewardVideo -> {
                val play = Path().apply {
                    moveTo(28 * sx, 12 * sy); lineTo(82 * sx, 50 * sy)
                    lineTo(28 * sx, 88 * sy); close()
                }
                drawPath(play, tint)
            }
        }
    }
}
