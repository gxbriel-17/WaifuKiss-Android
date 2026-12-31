package dev.gxbriel.lite.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gxbriel.lite.AffinityProgressBar
import dev.gxbriel.lite.Corners
import dev.gxbriel.lite.Muted
import dev.gxbriel.lite.Panel
import dev.gxbriel.lite.PrimaryButton

private enum class StageActionSlotState {
    ACTIVE,
    REVEALING,
    STAGE_COMPLETED,
    HEROINE_COMPLETED,
    POST_STORY_NEXT
}

@Composable
internal fun StageActionSlot(
    finished: Boolean,
    stageReady: Boolean,
    revealCelebrationFinished: Boolean,
    lastStage: Boolean,
    taps: Int,
    goal: Int,
    fraction: Float,
    stageKey: String,
    accent: Color,
    hapticsEnabled: Boolean,
    reducedEffects: Boolean,
    modifier: Modifier = Modifier,
    onAdvanceStage: () -> Unit,
    onNextHeroine: () -> Unit
) {
    val slotState = when {
        finished -> StageActionSlotState.POST_STORY_NEXT
        stageReady && revealCelebrationFinished && lastStage -> StageActionSlotState.HEROINE_COMPLETED
        stageReady && revealCelebrationFinished -> StageActionSlotState.STAGE_COMPLETED
        stageReady -> StageActionSlotState.REVEALING
        else -> StageActionSlotState.ACTIVE
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Crossfade(
            targetState = slotState,
            animationSpec = tween(200),
            modifier = Modifier.fillMaxSize(),
            label = "stage_action_slot"
        ) { state ->
            when (state) {
                StageActionSlotState.ACTIVE -> {
                    Card(
                        modifier = Modifier.fillMaxSize(),
                        colors = CardDefaults.cardColors(containerColor = Panel),
                        shape = Corners
                    ) {
                        Column(
                            Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "$taps / $goal",
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${(fraction * 100).toInt()}%",
                                    color = accent,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            AffinityProgressBar(
                                progress = fraction,
                                stageKey = stageKey,
                                particlesEnabled = !reducedEffects,
                                accent = accent
                            )
                            Text(
                                text = "Касайся изображения, чтобы продолжить",
                                color = Muted,
                                fontSize = 12.sp,
                                lineHeight = 14.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                StageActionSlotState.REVEALING -> {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Героиня полностью проявляется…",
                            color = Muted,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                StageActionSlotState.STAGE_COMPLETED,
                StageActionSlotState.HEROINE_COMPLETED,
                StageActionSlotState.POST_STORY_NEXT -> {
                    PrimaryButton(
                        text = when (state) {
                            StageActionSlotState.POST_STORY_NEXT -> "Следующая героиня"
                            StageActionSlotState.HEROINE_COMPLETED -> "Завершить историю"
                            StageActionSlotState.STAGE_COMPLETED -> "Следующий этап"
                            else -> ""
                        },
                        onClick = {
                            if (state == StageActionSlotState.POST_STORY_NEXT) {
                                onNextHeroine()
                            } else {
                                onAdvanceStage()
                            }
                        },
                        fontSize = 14.sp,
                        accent = accent,
                        hapticsEnabled = hapticsEnabled,
                        reducedEffects = reducedEffects,
                        shineDelayMillis = 600,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}
