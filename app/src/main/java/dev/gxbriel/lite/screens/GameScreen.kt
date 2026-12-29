package dev.gxbriel.lite.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.imageLoader
import coil.request.ImageRequest
import com.yandex.mobile.ads.banner.BannerAdSize
import com.yandex.mobile.ads.banner.BannerAdView
import com.yandex.mobile.ads.common.AdRequest
import dev.gxbriel.lite.BannerLayoutConfig
import dev.gxbriel.lite.BoostType
import dev.gxbriel.lite.Character
import dev.gxbriel.lite.GameStore
import dev.gxbriel.lite.HapticEngine
import dev.gxbriel.lite.LiquidComboIndicator
import dev.gxbriel.lite.Paper
import dev.gxbriel.lite.Progress
import dev.gxbriel.lite.SoundEffects
import dev.gxbriel.lite.artwork.TapArtwork
import dev.gxbriel.lite.components.BoostPanelSlot
import dev.gxbriel.lite.components.GameLayoutTokens
import dev.gxbriel.lite.components.StageActionSlot
import kotlinx.coroutines.delay

@Composable
internal fun GameScreen(
    character: Character,
    p: Progress,
    accent: Color,
    store: GameStore,
    sfx: SoundEffects,
    onNext: () -> Unit,
    onBoostClick: (BoostType) -> Unit,
    onTicketClick: () -> Unit
) {
    val finished = p.completed == character.stages.size
    val completedIndex = p.completed.coerceAtMost(character.stages.lastIndex)
    var freeViewIndex by remember(character.id, finished) { mutableIntStateOf(completedIndex) }
    val index = if (finished) freeViewIndex.coerceIn(0, character.stages.lastIndex) else completedIndex
    val stage = character.stages[index]
    val stageReady = p.awaitingNext
    val initiallyAwaiting = remember(character.id, index) { stageReady }
    var revealCelebrationFinished by remember(character.id, index) { mutableStateOf(stageReady) }
    LaunchedEffect(character.id, index, stageReady) {
        if (stageReady && !initiallyAwaiting) {
            revealCelebrationFinished = false
            delay(1_050)
            revealCelebrationFinished = true
        } else {
            revealCelebrationFinished = stageReady
        }
    }
    val fraction = if (finished) 1f else p.taps.toFloat() / stage.goal
    val animatedFraction = key(character.id, index) {
        animateFloatAsState(fraction, animationSpec = tween(170), label = "progress")
    }
    val bannerAdUnitId = store.monetization.adUnits.resolveBanner(store.monetization.isDebugBuild)
    val showBanner = store.monetization.adsEnabled && bannerAdUnitId.isNotBlank()
    val density = LocalDensity.current
    val isLargeFont = density.fontScale > GameLayoutTokens.LargeFontScaleThreshold
    val slotGap = GameLayoutTokens.SlotGap
    val actionSlotHeight = if (isLargeFont) GameLayoutTokens.ActionSlotHeightLargeFont else GameLayoutTokens.ActionSlotHeight
    val boostPanelHeight = if (isLargeFont) GameLayoutTokens.BoostPanelHeightLargeFont else GameLayoutTokens.BoostPanelHeight
    val bannerHeight = if (showBanner) BannerLayoutConfig.FIXED_HEIGHT_DP.dp else 0.dp
    val bannerGap = if (showBanner) BannerLayoutConfig.SAFE_GAME_CONTENT_GAP_DP.dp else GameLayoutTokens.BannerGapNoAd
    val context = LocalContext.current
    val hapticEngine = remember(context) { HapticEngine(context) }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val swipeThresholdPx = with(density) { 48.dp.toPx() }
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .then(
                    if (finished && character.stages.size > 1) {
                        Modifier.pointerInput(character.id, finished, character.stages.size) {
                            var dragDistance = 0f
                            var handled = false
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    dragDistance = 0f
                                    handled = false
                                },
                                onHorizontalDrag = { change, dragAmount ->
                                    if (!handled) {
                                        dragDistance += dragAmount
                                        if (dragDistance <= -swipeThresholdPx) {
                                            freeViewIndex = (freeViewIndex + 1) % character.stages.size
                                            handled = true
                                            change.consume()
                                        } else if (dragDistance >= swipeThresholdPx) {
                                            freeViewIndex = (freeViewIndex - 1 + character.stages.size) % character.stages.size
                                            handled = true
                                            change.consume()
                                        }
                                    }
                                }
                            )
                        }
                    } else {
                        Modifier
                    }
                )
                .testTag("artwork_slot")
        ) {
            val artWidthPx = with(density) { maxWidth.roundToPx().coerceAtLeast(1) }
            val artHeightPx = with(density) { maxHeight.roundToPx().coerceAtLeast(1) }
            LaunchedEffect(character.id, index, artWidthPx, artHeightPx) {
                // Decode only the next stage, at display size, into Coil's memory cache.
                val next = character.stages.getOrNull(index + 1)?.art
                if (next != null) {
                    val request = ImageRequest.Builder(context)
                        .data("file:///android_asset/" + next)
                        .size(artWidthPx, artHeightPx)
                        .build()
                    context.imageLoader.execute(request)
                }
            }
            TapArtwork(
                character,
                index,
                accent,
                !finished && !stageReady,
                animatedFraction,
                fraction,
                store.reducedEffects,
                stageReady && !initiallyAwaiting,
                Modifier.fillMaxSize()
            ) {
                val result = store.tap(character)
                if (result.totalMilliHp > 0) {
                    if (store.haptics) hapticEngine.tap(store.comboMultiplier)
                    if (store.sounds) {
                        sfx.playTap()
                        sfx.playVoice(
                            store.voiceEnabled &&
                                store.isAppForeground &&
                                !store.isGameplayPaused &&
                                !store.isFullscreenAdShowing
                        )
                    }
                }
                result
            }
            LiquidComboIndicator(
                visualState = store.comboVisualState,
                reducedEffects = store.reducedEffects,
                isForeground = store.isAppForeground && !store.isFullscreenAdShowing,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 6.dp)
                    .fillMaxWidth(0.45f)
                    .aspectRatio(340f / 240f)
            )
            if (!finished && store.boostState.isOverdriveActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xCCFF4D94), Color(0xCCA855F7), Color(0xCCFF4D94))
                            )
                        )
                        .border(1.dp, accent.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
                        .padding(vertical = 4.dp, horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Овердрайв активен · все 3 усиления",
                        color = Paper,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }
        Spacer(Modifier.height(slotGap))
        StageActionSlot(
            finished = finished,
            stageReady = stageReady,
            revealCelebrationFinished = revealCelebrationFinished,
            lastStage = index == character.stages.lastIndex,
            taps = p.taps,
            goal = stage.goal,
            fraction = fraction,
            stageKey = "${character.id}:$index",
            accent = accent,
            hapticsEnabled = store.haptics,
            reducedEffects = store.reducedEffects,
            modifier = Modifier
                .fillMaxWidth()
                .height(actionSlotHeight)
                .testTag("stage_action_slot"),
            onAdvanceStage = { store.advanceStage(character) },
            onNextHeroine = onNext
        )
        val waveActive = store.boostState.isTendernessWaveActive &&
            !finished &&
            !store.isGameplayPaused &&
            store.isAppForeground &&
            !store.isFullscreenAdShowing
        if (waveActive) {
            LaunchedEffect(character.id, waveActive) {
                while (waveActive) {
                    delay(250L)
                    store.tickTendernessWave(character)
                }
            }
        }
        Spacer(Modifier.height(slotGap))
        BoostPanelSlot(
            store = store,
            accent = accent,
            finished = finished,
            stageReady = stageReady,
            singleArtCharacter = character.stages.size <= 1,
            modifier = Modifier
                .fillMaxWidth()
                .height(boostPanelHeight)
                .testTag("boost_panel_slot"),
            onBoostClick = onBoostClick,
            onTicketClick = onTicketClick
        )
        Spacer(Modifier.height(bannerGap))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(bannerHeight)
                .testTag("banner_slot")
        ) {
            if (showBanner) {
                YandexBannerSlot(
                    adUnitId = bannerAdUnitId,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun YandexBannerSlot(
    adUnitId: String,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.height(BannerLayoutConfig.FIXED_HEIGHT_DP.dp)) {
        val bannerWidthDp = maxWidth.value.toInt().coerceAtLeast(1)
        key(bannerWidthDp, adUnitId) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    BannerAdView(context).apply {
                        setAdSize(
                            BannerAdSize.fixed(
                                context,
                                bannerWidthDp,
                                BannerLayoutConfig.FIXED_HEIGHT_DP
                            )
                        )
                        loadAd(AdRequest.Builder(adUnitId).build())
                    }
                },
                onRelease = { banner ->
                    banner.setBannerAdEventListener(null)
                    banner.destroy()
                }
            )
        }
    }
}
