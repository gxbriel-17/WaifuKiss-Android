package dev.gxbriel.lite.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gxbriel.lite.AdSlotState
import dev.gxbriel.lite.BoostType
import dev.gxbriel.lite.GameStore
import dev.gxbriel.lite.JellyButton
import dev.gxbriel.lite.JellyButtonPalette
import dev.gxbriel.lite.JellyButtonStyle
import dev.gxbriel.lite.Muted
import dev.gxbriel.lite.Paper
import dev.gxbriel.lite.TicketButton

@Composable
internal fun BoostPanelSlot(
    store: GameStore,
    accent: Color,
    finished: Boolean,
    stageReady: Boolean,
    singleArtCharacter: Boolean,
    modifier: Modifier = Modifier,
    onBoostClick: (BoostType) -> Unit,
    onTicketClick: () -> Unit
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Crossfade(
            targetState = finished,
            animationSpec = tween(200),
            modifier = Modifier.fillMaxSize(),
            label = "boost_panel_slot"
        ) { isFinished ->
            if (isFinished) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(15.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFF38243F), Color(0xFF292037), Color(0xFF38243F))
                            )
                        )
                        .border(1.dp, accent.copy(alpha = 0.34f), RoundedCornerShape(15.dp))
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Favorite,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Свободный просмотр",
                            color = Paper,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                        if (!singleArtCharacter) {
                            Text(
                                text = "Листай открытые арты. Усиления на паузе.",
                                color = Muted,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }
                    }
                }
            } else {
                BoostButtonsRow(
                    store = store,
                    accent = accent,
                    interactionAllowed = !stageReady,
                    ticketEnabled = !stageReady && !store.isFullscreenAdShowing,
                    modifier = Modifier.fillMaxSize(),
                    onBoostClick = onBoostClick,
                    onTicketClick = onTicketClick
                )
            }
        }
    }
}

@Composable
private fun BoostButtonsRow(
    store: GameStore,
    accent: Color,
    interactionAllowed: Boolean,
    ticketEnabled: Boolean,
    modifier: Modifier = Modifier,
    onBoostClick: (BoostType) -> Unit,
    onTicketClick: () -> Unit
) {
    val boostState = store.boostState
    val isOnline = store.networkMonitor.isOnline
    val isFullscreen = store.isFullscreenAdShowing

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(GameLayoutTokens.BoostButtonGap)
    ) {
        BoostSlotButton(
            title = "Сила +2",
            subtitle = if (boostState.isTapPowerActive) "${boostState.tapPowerTapsLeft} тап." else "До +${store.monetization.boostBudgetHp} HP",
            active = boostState.isTapPowerActive,
            interactionAllowed = interactionAllowed,
            adState = store.adManager.getRewardedState(BoostType.TAP_POWER),
            hasAdUnit = store.monetization.adUnits.resolveRewarded(BoostType.TAP_POWER, store.monetization.isDebugBuild).isNotBlank(),
            isOnline = isOnline,
            isFullscreenShowing = isFullscreen,
            accent = Color(0xFFFFB65D),
            palette = JellyButtonPalette.TapPower,
            hapticsEnabled = store.haptics,
            reducedEffects = store.reducedEffects,
            modifier = Modifier.weight(1f).fillMaxHeight(),
            onClick = { if (interactionAllowed) onBoostClick(BoostType.TAP_POWER) }
        )
        BoostSlotButton(
            title = "Волна +${store.monetization.tendernessWaveHpPerSec}/с",
            subtitle = if (boostState.isTendernessWaveActive) "${boostState.tendernessWaveSecondsLeft} сек." else "+${store.monetization.tendernessWaveHpPerSec} HP/с",
            active = boostState.isTendernessWaveActive,
            interactionAllowed = interactionAllowed,
            adState = store.adManager.getRewardedState(BoostType.TENDERNESS_WAVE),
            hasAdUnit = store.monetization.adUnits.resolveRewarded(BoostType.TENDERNESS_WAVE, store.monetization.isDebugBuild).isNotBlank(),
            isOnline = isOnline,
            isFullscreenShowing = isFullscreen,
            accent = Color(0xFFD58AFF),
            palette = JellyButtonPalette.TendernessWave,
            hapticsEnabled = store.haptics,
            reducedEffects = store.reducedEffects,
            modifier = Modifier.weight(1f).fillMaxHeight(),
            onClick = { if (interactionAllowed) onBoostClick(BoostType.TENDERNESS_WAVE) }
        )
        val milestoneProgress = store.completedHeroineCount % GameStore.HEROINES_PER_TICKET
        val remainingHeroines = if (store.tickets >= GameStore.MAX_TICKETS) 0 else
            GameStore.HEROINES_PER_TICKET - milestoneProgress
        TicketButton(
            tickets = store.tickets,
            remainingHeroines = remainingHeroines,
            onClick = { if (ticketEnabled) onTicketClick() },
            modifier = Modifier.weight(1f).fillMaxHeight(),
            enabled = ticketEnabled,
            hapticsEnabled = store.haptics,
            reducedEffects = store.reducedEffects
        )
    }
}

@Composable
private fun BoostSlotButton(
    title: String,
    subtitle: String,
    active: Boolean,
    interactionAllowed: Boolean = true,
    adState: AdSlotState,
    hasAdUnit: Boolean,
    isOnline: Boolean,
    isFullscreenShowing: Boolean,
    accent: Color,
    palette: JellyButtonPalette,
    hapticsEnabled: Boolean,
    reducedEffects: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val statusText = when {
        !interactionAllowed -> "На паузе"
        active -> subtitle
        !hasAdUnit -> "Недоступно"
        !isOnline -> "Нет сети"
        adState == AdSlotState.LOADING -> "Загрузка…"
        adState == AdSlotState.SHOWING -> "Показ…"
        adState == AdSlotState.UNAVAILABLE -> "Недоступно"
        else -> subtitle
    }
    val enabled = interactionAllowed && !active && hasAdUnit && isOnline && !isFullscreenShowing &&
        adState != AdSlotState.LOADING && adState != AdSlotState.SHOWING
    JellyButton(
        onClick = { if (enabled) onClick() },
        // 52dp keeps the visual hit area at about 48dp during JellyButton's press squash.
        modifier = modifier.heightIn(min = 52.dp),
        style = JellyButtonStyle.Boost,
        palette = palette,
        accent = if (active) accent else Color(0xFFB9A6FC),
        enabled = enabled,
        mutedWhenDisabled = !active || !interactionAllowed,
        hapticsEnabled = hapticsEnabled,
        reducedEffects = reducedEffects || isFullscreenShowing,
        shineDelayMillis = when {
            title == "Сила +2" -> 180
            title.startsWith("Волна ") -> 720
            else -> 1_260
        },
        accessibilityLabel = if (enabled) "Посмотреть рекламу: $title. Награда: $subtitle" else "$title. $statusText",
        shape = RoundedCornerShape(15.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = title,
                color = Paper,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
                softWrap = false
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (enabled) {
                    Text(
                        "▶",
                        color = accent,
                        fontSize = 9.sp,
                        modifier = Modifier.padding(end = 3.dp)
                    )
                }
                Text(
                    text = statusText,
                    color = if (active) accent else Paper.copy(alpha = 0.82f),
                    fontSize = 10.sp,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    lineHeight = 11.sp
                )
            }
        }
    }
}
