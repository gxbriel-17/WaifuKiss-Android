package dev.gxbriel.lite

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest

private val HeroPink = Color(0xFFFF6EB4)
private val HeroGold = Color(0xFFFFD166)
private val HeroCardBg = Color(0xFF231D2E)
private val HeroCardBorderMuted = Color(0x44FFFFFF)
private val HeroTextPrimary = Color(0xFFFDF8FF)
private val HeroTextSecondary = Color(0xFFCBBFD6)

/**
 * Full-dialog composition for choosing the next heroine using [GameDialog] and [JellyButton].
 * Drop-in replacement for the inline `nextHeroCandidates` dialog in `MainActivity`.
 */
@Composable
internal fun NextHeroSelectionDialog(
    candidates: List<Character>,
    accent: Color,
    onDismissRequest: () -> Unit,
    onConfirm: (Character) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "Выбор следующей героини",
    message: String = "Выбери, с кем продолжить историю:",
    confirmLabel: String = "Продолжить",
    cancelLabel: String = "Отмена",
    hapticsEnabled: Boolean = true,
    reducedEffects: Boolean = false
) {
    if (candidates.isEmpty()) return
    val bounded = remember(candidates) { candidates.take(3) }
    var pickedId by remember(bounded) { mutableStateOf(bounded.first().id) }

    GameDialog(
        onDismissRequest = onDismissRequest,
        title = title,
        message = message,
        accent = accent,
        icon = GameDialogIcon.Wave,
        confirmLabel = confirmLabel,
        cancelLabel = cancelLabel,
        onConfirm = {
            val chosen = bounded.firstOrNull { it.id == pickedId } ?: bounded.first()
            onConfirm(chosen)
        },
        onCancel = onCancel,
        modifier = modifier.safeDrawingPadding(),
        hapticsEnabled = hapticsEnabled,
        reducedEffects = reducedEffects,
        body = {
            NextHeroSelectionBody(
                candidates = bounded,
                selectedId = pickedId,
                onSelect = { pickedId = it.id },
                hapticsEnabled = hapticsEnabled,
                reducedEffects = reducedEffects
            )
        }
    )
}

/**
 * Parameterized 3-card horizontal collectible selection body.
 * Bounded to at most 3 candidates; supports vertical scrolling on compact screens.
 */
@Composable
internal fun NextHeroSelectionBody(
    candidates: List<Character>,
    selectedId: String,
    onSelect: (Character) -> Unit,
    modifier: Modifier = Modifier,
    hapticsEnabled: Boolean = true,
    reducedEffects: Boolean = false,
    helperText: String = "Нажми на карточку, чтобы выбрать"
) {
    val bounded = remember(candidates) { candidates.take(3) }
    Column(
        modifier = modifier
            .fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            val spacing = 10.dp
            val cardWidth = ((maxWidth - spacing * 2) / 3f).coerceIn(76.dp, 108.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                bounded.forEach { candidate ->
                    val isSelected = candidate.id == selectedId
                    NextHeroCollectibleCard(
                        character = candidate,
                        isSelected = isSelected,
                        onClick = { onSelect(candidate) },
                        hapticsEnabled = hapticsEnabled,
                        reducedEffects = reducedEffects,
                        modifier = Modifier
                            .width(cardWidth)
                            .zIndex(if (isSelected) 1f else 0f)
                    )
                }
            }
        }
        if (helperText.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = helperText,
                style = MaterialTheme.typography.labelSmall,
                color = HeroTextSecondary,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun NextHeroCollectibleCard(
    character: Character,
    isSelected: Boolean,
    onClick: () -> Unit,
    hapticsEnabled: Boolean,
    reducedEffects: Boolean,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val cardShape = RoundedCornerShape(18.dp)

    val scale by animateFloatAsState(
        targetValue = if (isSelected && !reducedEffects) 1.03f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "nextHeroCardScale"
    )

    val selectedBorderBrush = remember {
        Brush.linearGradient(listOf(HeroPink, HeroGold, HeroPink))
    }

    val firstArt = character.stages.firstOrNull()?.art
    val imageRequest = remember(firstArt, context) {
        firstArt?.let { artPath ->
            ImageRequest.Builder(context)
                .data("file:///android_asset/$artPath")
                .size(320, 480)
                .crossfade(!reducedEffects)
                .build()
        }
    }

    val glowModifier = if (isSelected) {
        Modifier.shadow(
            elevation = 16.dp,
            shape = cardShape,
            ambientColor = HeroPink.copy(alpha = 0.55f),
            spotColor = HeroGold.copy(alpha = 0.45f)
        )
    } else {
        Modifier
    }

    val borderModifier = if (isSelected) {
        Modifier.border(width = 2.dp, brush = selectedBorderBrush, shape = cardShape)
    } else {
        Modifier.border(width = 1.dp, color = HeroCardBorderMuted, shape = cardShape)
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(glowModifier)
            .clip(cardShape)
            .background(HeroCardBg)
            .then(borderModifier)
            .semantics { selected = isSelected }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.RadioButton
            ) {
                if (hapticsEnabled) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                onClick()
            }
            .aspectRatio(2f / 3f)
    ) {
        var imageFailed by remember(firstArt) { mutableStateOf(false) }

        if (imageRequest != null && !imageFailed) {
            AsyncImage(
                model = imageRequest,
                contentDescription = character.name,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                onError = { imageFailed = true },
                modifier = Modifier
                    .fillMaxSize()
                    .blur(18.dp)
            )
        } else {
            val baseColor = Color(character.color)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                baseColor.copy(alpha = 0.55f),
                                HeroCardBg
                            )
                        )
                    )
            )
        }

        // Frosted mystery scrim so portrait stays strongly obscured on all API levels
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0x66181222),
                            Color(0x99181222),
                            Color(0xE6140F1C)
                        )
                    )
                )
        )

        // Decorative sparkle + "?" mystery overlay
        MysterySparkleOverlay(
            isSelected = isSelected,
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 44.dp)
        )

        // Selected check badge
        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(7.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(HeroPink, HeroGold)))
                    .border(1.dp, Color.White.copy(alpha = 0.85f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(11.dp)) {
                    val checkPath = Path().apply {
                        moveTo(size.width * 0.18f, size.height * 0.52f)
                        lineTo(size.width * 0.42f, size.height * 0.76f)
                        lineTo(size.width * 0.84f, size.height * 0.26f)
                    }
                    drawPath(
                        path = checkPath,
                        color = Color(0xFF1A1024),
                        style = Stroke(
                            width = 2.2f,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
        }

        // Bottom info: name + stage count + heart
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = character.name,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 13.sp
                ),
                color = HeroTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Canvas(modifier = Modifier.size(10.dp)) {
                    val w = size.width
                    val h = size.height
                    val heartPath = Path().apply {
                        moveTo(w * 0.5f, h * 0.88f)
                        cubicTo(w * 0.1f, h * 0.62f, 0f, h * 0.34f, w * 0.24f, h * 0.18f)
                        cubicTo(w * 0.38f, h * 0.08f, w * 0.5f, h * 0.22f, w * 0.5f, h * 0.32f)
                        cubicTo(w * 0.5f, h * 0.22f, w * 0.62f, h * 0.08f, w * 0.76f, h * 0.18f)
                        cubicTo(w, h * 0.34f, w * 0.9f, h * 0.62f, w * 0.5f, h * 0.88f)
                        close()
                    }
                    drawPath(
                        path = heartPath,
                        color = if (isSelected) HeroPink else HeroTextSecondary
                    )
                }
                Text(
                    text = "${character.stages.size} эт.",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = if (isSelected) HeroGold else HeroTextSecondary,
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun MysterySparkleOverlay(
    isSelected: Boolean,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val starColor = if (isSelected) HeroGold else Color.White.copy(alpha = 0.55f)
            val accentStarColor = if (isSelected) HeroPink else Color.White.copy(alpha = 0.35f)
            drawFourPointSparkle(
                center = Offset(size.width * 0.24f, size.height * 0.26f),
                radius = size.minDimension * 0.065f,
                color = starColor
            )
            drawFourPointSparkle(
                center = Offset(size.width * 0.78f, size.height * 0.22f),
                radius = size.minDimension * 0.05f,
                color = accentStarColor
            )
            drawFourPointSparkle(
                center = Offset(size.width * 0.74f, size.height * 0.72f),
                radius = size.minDimension * 0.045f,
                color = starColor.copy(alpha = 0.7f)
            )
        }

        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                    if (isSelected) HeroPink.copy(alpha = 0.26f)
                    else Color.White.copy(alpha = 0.12f)
                )
                .border(
                    width = 1.dp,
                    color = if (isSelected) HeroGold.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.28f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "?",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp
                ),
                color = if (isSelected) HeroGold else HeroTextPrimary.copy(alpha = 0.88f)
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFourPointSparkle(
    center: Offset,
    radius: Float,
    color: Color
) {
    val inner = radius * 0.28f
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
    }
    drawPath(path = path, color = color)
}
