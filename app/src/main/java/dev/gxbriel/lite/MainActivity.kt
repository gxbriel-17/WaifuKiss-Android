package dev.gxbriel.lite

import dev.gxbriel.lite.artwork.ArtPaletteObserver
import dev.gxbriel.lite.screens.GameScreen

import android.os.Bundle
import android.os.Build
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import androidx.metrics.performance.JankStats
import androidx.metrics.performance.PerformanceMetricsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import dev.gxbriel.lite.components.BoostPanelSlot
import dev.gxbriel.lite.components.GameHeader
import dev.gxbriel.lite.components.GameHeaderSlot
import dev.gxbriel.lite.components.GameLayoutTokens
import dev.gxbriel.lite.components.StageActionSlot
import dev.gxbriel.lite.screens.Gallery
import dev.gxbriel.lite.screens.GalleryPreview
import dev.gxbriel.lite.screens.GameSettingsDialog
import dev.gxbriel.lite.screens.Home

internal val Ink = Color(0xFF14101C)
internal val Panel = Color(0xFF21192D)
internal val Paper = Color(0xFFFFF4FB)
internal val Muted = Color(0xFFB5A0C2)
internal val HomePink = Color(0xFFF58ABC)
internal val ProgressTrack = Color(0xFF150E20)
internal val ProgressPercent = Color(0xFFECA2CE)
internal val HomeStoryLabel = Color(0xFFD7BDD5)
private val HomeBrandColor = Color(0xFFFFC2E2)
internal val Corners = RoundedCornerShape(24.dp)

class MainActivity : ComponentActivity() {
    private var store: GameStore? = null
    private var sfx: SoundEffects? = null
    private var music: BackgroundMusic? = null
    private var jankStats: JankStats? = null
    private var sessionFrames = 0L
    private var sessionJankFrames = 0L
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FogNoiseCache.prewarm()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        if (BuildConfig.BENCHMARK_JANK_STATS) {
            jankStats = JankStats.createAndTrack(window) { frame ->
                sessionFrames += 1
                if (frame.isJank) sessionJankFrames += 1
            }
        }
        setContent {
            var startupCatalog by remember { mutableStateOf<Catalog?>(null) }
            var startupStore by remember { mutableStateOf<GameStore?>(null) }
            var startupSfx by remember { mutableStateOf<SoundEffects?>(null) }
            var startupMusic by remember { mutableStateOf<BackgroundMusic?>(null) }
            var startupError by remember { mutableStateOf(false) }
            var readinessProgress by remember { mutableFloatStateOf(0.05f) }
            var timeProgress by remember { mutableFloatStateOf(0f) }
            var isReady by remember { mutableStateOf(false) }

            LaunchedEffect(Unit) {
                val minDurationMs = 2500L
                val startMs = android.os.SystemClock.elapsedRealtime()
                launch {
                    while (true) {
                        val elapsed = android.os.SystemClock.elapsedRealtime() - startMs
                        val frac = (elapsed.toFloat() / minDurationMs.toFloat()).coerceIn(0f, 1f)
                        timeProgress = frac
                        if (frac >= 1f) break
                        delay(16L)
                    }
                }

                val loadedCatalog = withContext(Dispatchers.IO) {
                    runCatching { Catalog.load(this@MainActivity) }.getOrNull()
                }
                if (loadedCatalog == null) {
                    startupError = true
                    return@LaunchedEffect
                }
                startupCatalog = loadedCatalog
                readinessProgress = 0.45f

                val local = GameStore(this@MainActivity, loadedCatalog)
                val localSfx = withContext(Dispatchers.IO) { SoundEffects(this@MainActivity) }
                val localMusic = BackgroundMusic(this@MainActivity, local.musicEnabled, local.musicVolume)
                store = local
                sfx = localSfx
                music = localMusic
                // Startup loads asynchronously, often after onStart has already run.
                if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                    local.onAppResumed()
                    localMusic.resume()
                }
                local.adManager.attachActivity(this@MainActivity)
                SdkBridge.init(this@MainActivity, local.monetization, local::onAdsInitialized)
                startupStore = local
                startupSfx = localSfx
                startupMusic = localMusic
                readinessProgress = 0.75f

                val initialArt = local.pendingUnlockFromCharacterId
                    ?.let { id -> loadedCatalog.characters.firstOrNull { it.id == id } }
                    ?.stages?.firstOrNull()?.art
                    ?: loadedCatalog.characters.firstOrNull()?.stages?.firstOrNull()?.art
                if (initialArt != null) {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            imageLoader.execute(
                                ImageRequest.Builder(this@MainActivity)
                                    .data("file:///android_asset/$initialArt")
                                    .build()
                            )
                        }
                    }
                }
                readinessProgress = 1f
                val elapsed = android.os.SystemClock.elapsedRealtime() - startMs
                val remaining = (minDurationMs - elapsed).coerceAtLeast(0L)
                if (remaining > 0L) delay(remaining)
                isReady = true
            }

            if (startupError) {
                MaterialTheme(colorScheme = darkColorScheme(), typography = RubikTypography) {
                    Box(
                        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Не удалось загрузить коллекцию. Проверьте файлы каталога.")
                    }
                }
            } else {
                val readyCatalog = startupCatalog
                val readyStore = startupStore
                val readySfx = startupSfx
                val readyMusic = startupMusic
                Crossfade(
                    targetState = isReady && readyCatalog != null && readyStore != null && readySfx != null && readyMusic != null,
                    animationSpec = tween(durationMillis = 260),
                    label = "startup_crossfade"
                ) { ready ->
                    if (ready && readyCatalog != null && readyStore != null && readySfx != null && readyMusic != null) {
                        LiteGame(readyCatalog, readyStore, readySfx, readyMusic)
                    } else {
                        MaterialTheme(
                            colorScheme = darkColorScheme(
                                primary = Color(readyCatalog?.accent ?: 0xFFFF6EC7L),
                                onPrimary = Ink,
                                background = Ink,
                                onBackground = Paper,
                                surface = Panel,
                                onSurface = Paper,
                                onSurfaceVariant = Muted
                            ),
                            typography = RubikTypography
                        ) {
                            StartupLoadingScreen(
                                progress = minOf(readinessProgress, timeProgress),
                                reducedEffects = readyStore?.reducedEffects ?: false
                            )
                        }
                    }
                }
            }
        }
    }
    override fun onStart() {
        super.onStart()
        jankStats?.isTrackingEnabled = true
        store?.onAppResumed()
        music?.resume()
    }
    override fun onStop() {
        jankStats?.isTrackingEnabled = false
        if (sessionFrames > 0) {
            Log.i("HCL_JankStats", "frames=$sessionFrames jankHeuristicFrames=$sessionJankFrames")
            sessionFrames = 0
            sessionJankFrames = 0
        }
        store?.flush()
        store?.onAppPaused()
        music?.pause()
        super.onStop()
    }
    override fun onDestroy() {
        jankStats?.isTrackingEnabled = false
        jankStats = null
        store?.adManager?.detachActivity(this)
        store?.destroy()
        store = null
        sfx?.release()
        music?.release()
        super.onDestroy()
    }
}

@Composable
private fun LiteGame(catalog: Catalog, store: GameStore, sfx: SoundEffects, music: BackgroundMusic) {
    val accent = Color(catalog.accent)
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = accent, onPrimary = Ink, background = Ink, onBackground = Paper,
            surface = Panel, onSurface = Paper, onSurfaceVariant = Muted,
            secondary = Color(0xFFB9A6FC)
        ),
        typography = RubikTypography
    ) {
        var settings by rememberSaveable { mutableStateOf(false) }
        var pendingBoost by remember { mutableStateOf<BoostType?>(null) }
        var showTicketDialog by remember { mutableStateOf(false) }
        var nextHeroCandidates by remember { mutableStateOf<List<Character>?>(null) }
        var pendingHeroConfirmation by remember { mutableStateOf<Character?>(null) }
        var showCollectionCelebration by remember { mutableStateOf(false) }
        var dismissedPendingTransitionId by remember { mutableStateOf<String?>(null) }
        val isAnyModalOpen = settings || pendingBoost != null || showTicketDialog ||
            nextHeroCandidates != null || pendingHeroConfirmation != null || showCollectionCelebration ||
            store.unlockStatusMessage != null
        JellyShineHost(
            enabled = !store.isFullscreenAdShowing && !isAnyModalOpen && store.pendingCharacterTransition == null,
            reducedEffects = store.reducedEffects
        ) {
        var page by rememberSaveable { mutableStateOf("home") }
        var selected by rememberSaveable { mutableStateOf(store.resolveLaunchCharacterId()) }
        var preview by rememberSaveable { mutableIntStateOf(0) }
        var pendingReviewId by remember { mutableStateOf<String?>(null) }
        val character = catalog.characters.firstOrNull { it.id == selected } ?: catalog.characters.first()
        val unlockCoordinator = remember(store) {
            store.createUnlockCoordinator { targetId ->
                selected = targetId
                page = "game"
            }
        }
        LaunchedEffect(store.activeCharacterId, unlockCoordinator.pendingTransition?.transitionId) {
            selected = store.resolveLaunchCharacterId()
        }
        SideEffect {
            val screen = when {
                !store.isAppForeground || store.isFullscreenAdShowing -> null
                settings -> "settings"
                isAnyModalOpen -> "modal"
                page == "preview" -> "gallery_preview"
                else -> page
            }
            store.gameplayAnalytics.screen(screen)
        }
        val shouldPauseGameplay = page != "game" || !store.isAppForeground ||
            store.isFullscreenAdShowing || isAnyModalOpen || unlockCoordinator.pendingTransition != null
        SideEffect {
            store.updateGameplayPause(shouldPauseGameplay)
        }
        LaunchedEffect(unlockCoordinator) {
            unlockCoordinator.restorePendingIfNeeded()
        }
        val launchUnlockFor: (Character) -> Unit = { target ->
            if (catalog.characters.any { it.id == target.id }) {
                store.clearUnlockMessage()
                unlockCoordinator.requestUnlock(
                    fromCharacterId = character.id,
                    targetCharacterId = target.id,
                    isCurrentCharacterCompleted = store.progress.getValue(character.id).completed >= character.stages.size,
                    isOnline = store.networkMonitor.isOnline
                )
            }
        }
        val continueToSelection: () -> Unit = {
            val confirmedId = store.confirmedNextHeroId
            val confirmedTarget = confirmedId?.let { id ->
                catalog.characters.firstOrNull { c ->
                    c.id == id && store.progress.getValue(c.id).completed < c.stages.size
                }
            }
            if (confirmedTarget != null) {
                launchUnlockFor(confirmedTarget)
            } else {
                val candidates = store.getOrCreateNextHeroCandidates(afterId = character.id)
                if (candidates.isEmpty()) {
                    showCollectionCelebration = true
                } else {
                    nextHeroCandidates = candidates
                }
            }
        }
        val activity = androidx.activity.compose.LocalActivity.current as? androidx.activity.ComponentActivity
        val onNextCharacter: () -> Unit = {
            if (!store.reviewInFlight && pendingReviewId == null) {
                if (page == "game" && !isAnyModalOpen && unlockCoordinator.pendingTransition == null &&
                    store.isReviewCandidate(character.id, activity)) {
                    pendingReviewId = character.id
                    page = "home"
                } else continueToSelection()
            }
        }
        LaunchedEffect(pendingReviewId) {
            val id = pendingReviewId ?: return@LaunchedEffect
            withFrameNanos { }
            pendingReviewId = null
            if (page != "home" || selected != id) return@LaunchedEffect
            val safe = store.isAppForeground && !store.isFullscreenAdShowing &&
                !settings && pendingBoost == null && !showTicketDialog && nextHeroCandidates == null &&
                pendingHeroConfirmation == null && !showCollectionCelebration && store.unlockStatusMessage == null &&
                unlockCoordinator.pendingTransition == null && store.confirmedNextHeroId == null
            val requested = store.requestReviewAfterStory(id, activity, safe, stillSafe = {
                page == "home" && selected == id && store.isAppForeground && !store.isFullscreenAdShowing &&
                    !settings && pendingBoost == null && !showTicketDialog && nextHeroCandidates == null &&
                    pendingHeroConfirmation == null && !showCollectionCelebration && store.unlockStatusMessage == null &&
                    store.confirmedNextHeroId == null && unlockCoordinator.pendingTransition == null
            }) {
                if (page == "home" && selected == id) continueToSelection()
            }
            if (!requested && page == "home" && selected == id) continueToSelection()
        }
        val goBack = {
            page = when (page) {
                "game", "gallery" -> "home"
                "preview" -> "gallery"
                else -> "home"
            }
        }
        BackHandler(page != "home" && !settings) { goBack() }
        Surface(color = Ink, modifier = Modifier.fillMaxSize()) {
            val view = LocalView.current
            LaunchedEffect(page, view) {
                PerformanceMetricsState.getHolderForHierarchy(view).state?.putState("screen", page)
            }
            val defaultPalette = listOf(Color(character.color), accent, Color(character.color), Paper, accent)
            val homePalette = listOf(Panel, Ink, Color(0xFF2A1D38), Ink, Ink)
            var artPalette by remember(character.id) { mutableStateOf(defaultPalette) }
            if (page == "game" || page == "preview") {
                ArtPaletteObserver(character, store, defaultPalette) { artPalette = it }
            }
            val targetPalette = when (page) {
                "home" -> homePalette
                "game", "preview" -> artPalette
                else -> defaultPalette
            }
            Box(Modifier.fillMaxSize()) {
                AmbientGlowBackground(palette = targetPalette)
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                Column(Modifier.widthIn(max = 600.dp).fillMaxSize().align(Alignment.TopCenter)
                    .padding(horizontal = 18.dp)) {
                    GameHeaderSlot(modifier = Modifier.fillMaxWidth()) {
                        if (page != "home") {
                            JellyIconButton(
                                onClick = goBack,
                                label = "Назад",
                                modifier = Modifier.align(Alignment.CenterStart),
                                accent = accent,
                                hapticsEnabled = store.haptics,
                                reducedEffects = store.reducedEffects,
                                shineDelayMillis = 0
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, tint = Paper)
                            }
                        } else {
                            Text(
                                catalog.title,
                                color = HomeBrandColor,
                                fontFamily = FontFamily.Cursive,
                                fontSize = 27.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.align(Alignment.CenterStart).padding(end = 56.dp)
                            )
                        }
                        if (page == "game") {
                            GameHeader(
                                character,
                                store,
                                accent,
                                Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 56.dp)
                            )
                        }
                        JellyIconButton(
                            onClick = { settings = true },
                            label = "Настройки",
                            modifier = Modifier.align(Alignment.CenterEnd),
                            accent = accent,
                            hapticsEnabled = store.haptics,
                            reducedEffects = store.reducedEffects,
                            shineDelayMillis = 0
                        ) {
                            Icon(Icons.Rounded.Settings, contentDescription = null, tint = Paper)
                        }
                    }
                    val galleryGridState = rememberLazyGridState()
                    when (page) {
                        "home" -> Home(catalog, store, accent,
                            onPlay = {
                                dismissedPendingTransitionId = null
                                selected = store.resolveLaunchCharacterId()
                                page = "game"
                                unlockCoordinator.restorePendingIfNeeded()
                                if (store.confirmedNextHeroId != null && unlockCoordinator.pendingTransition == null) {
                                    onNextCharacter()
                                }
                            }, onGallery = { page = "gallery" })
                        "game" -> key(character.id) {
                            GameRoute(
                                character = character,
                                store = store,
                                accent = accent,
                                sfx = sfx,
                                onNext = onNextCharacter,
                                onBoostClick = { pendingBoost = it },
                                onTicketClick = { showTicketDialog = true }
                            )
                        }
                        "gallery" -> Gallery(catalog, store, accent, galleryGridState,
                            onPreview = { c, i -> selected = c.id; preview = i; page = "preview" })
                        "preview" -> GalleryPreviewRoute(character, store, preview, accent)
                    }
                }
                }
            }
        }
        if (settings) GameSettingsDialog(
            store = store,
            music = music,
            accent = accent,
            onDismiss = { settings = false }
        )
        pendingBoost?.let { type ->
            val title = when (type) {
                BoostType.TAP_POWER -> "Сила касания"
                BoostType.TENDERNESS_WAVE -> "Волна нежности"
                else -> "Усиление"
            }
            val value = when (type) {
                BoostType.TAP_POWER -> "×3"
                BoostType.TENDERNESS_WAVE -> "+${store.monetization.tendernessWaveHpPerSec} HP/с"
                else -> ""
            }
            val details = when (type) {
                BoostType.TAP_POWER -> "${store.monetization.tapPowerMaxTaps} тапов · до ${store.monetization.boostBudgetHp} HP"
                BoostType.TENDERNESS_WAVE -> "${store.monetization.tendernessWaveDurationSec} сек · до ${store.monetization.boostBudgetHp} HP"
                else -> ""
            }
            val boostAccent = when (type) {
                BoostType.TAP_POWER -> Color(0xFFFF69A9)
                BoostType.TENDERNESS_WAVE -> Color(0xFFAA8BFF)
                else -> accent
            }
            val glyph = when (type) {
                BoostType.TAP_POWER -> GameDialogIcon.Power
                BoostType.TENDERNESS_WAVE -> GameDialogIcon.Wave
                else -> GameDialogIcon.Power
            }
            GameDialog(
                onDismissRequest = { pendingBoost = null },
                title = title,
                value = value,
                message = details,
                accent = boostAccent,
                icon = glyph,
                confirmLabel = "Смотреть",
                cancelLabel = "Отмена",
                onConfirm = {
                    pendingBoost = null
                    store.requestRewardedBoost(type)
                },
                onCancel = { pendingBoost = null },
                hapticsEnabled = store.haptics,
                reducedEffects = store.reducedEffects,
                videoDisclosure = true
            )
        }
        if (showTicketDialog) {
            val charProgress = store.progress.getValue(character.id)
            val stageIdx = charProgress.completed.coerceAtMost(character.stages.lastIndex)
            val milestoneProgress = store.completedHeroineCount % GameStore.HEROINES_PER_TICKET
            if (store.tickets <= 0) {
                GameDialog(
                    onDismissRequest = { showTicketDialog = false },
                    title = "Билет близости",
                    accent = accent,
                    icon = GameDialogIcon.Heart,
                    confirmLabel = "Понятно",
                    onConfirm = { showTicketDialog = false },
                    hapticsEnabled = store.haptics,
                    reducedEffects = store.reducedEffects,
                    videoDisclosure = false,
                    body = {
                        TicketPopupContent(
                            tickets = store.tickets,
                            completedInMilestone = milestoneProgress
                        )
                    }
                )
            } else {
                GameDialog(
                    onDismissRequest = { showTicketDialog = false },
                    title = "Билет близости",
                    accent = accent,
                    icon = GameDialogIcon.Heart,
                    confirmLabel = "Использовать",
                    cancelLabel = "Отмена",
                    onConfirm = {
                        showTicketDialog = false
                        store.useTicket(character)
                    },
                    onCancel = { showTicketDialog = false },
                    hapticsEnabled = store.haptics,
                    reducedEffects = store.reducedEffects,
                    videoDisclosure = false,
                    body = {
                        TicketPopupContent(
                            tickets = store.tickets,
                            completedInMilestone = milestoneProgress,
                            characterName = character.name,
                            stageNumber = stageIdx + 1,
                            totalStages = character.stages.size,
                            useMode = true
                        )
                    }
                )
            }
        }
        nextHeroCandidates?.let { candidates ->
            NextHeroSelectionDialog(
                candidates = candidates,
                accent = accent,
                onDismissRequest = {
                    nextHeroCandidates = null
                },
                onConfirm = { chosen ->
                    nextHeroCandidates = null
                    MonetizationAnalytics.track("heroine_selected", mapOf("character_id" to chosen.id))
                    pendingHeroConfirmation = chosen
                },
                onCancel = {
                    nextHeroCandidates = null
                },
                hapticsEnabled = store.haptics,
                reducedEffects = store.reducedEffects
            )
        }
        pendingHeroConfirmation?.let { chosen ->
            val stageWord = when (chosen.stages.size) {
                1 -> "этап"
                in 2..4 -> "этапа"
                else -> "этапов"
            }
            GameDialog(
                onDismissRequest = {
                    store.clearConfirmedNextHeroChoice()
                    pendingHeroConfirmation = null
                    nextHeroCandidates = store.getOrCreateNextHeroCandidates(afterId = character.id)
                },
                title = "Её история ждёт тебя",
                message = buildString {
                    append("Начать историю ${chosen.name}? В ней ${chosen.stages.size} $stageWord.")
                    if (store.needsInterstitialFor(chosen.id)) append(" Для открытия потребуется межстраничная реклама после подтверждения.")
                    else append(" Межстраничная реклама для открытия не потребуется.")
                },
                accent = Color(0xFFFF78B8),
                icon = GameDialogIcon.Heart,
                confirmLabel = "Начать историю",
                cancelLabel = "Назад",
                onConfirm = {
                    if (store.confirmNextHeroChoice(chosen.id)) {
                        MonetizationAnalytics.track("heroine_confirmed", mapOf("character_id" to chosen.id))
                        pendingHeroConfirmation = null
                        launchUnlockFor(chosen)
                    }
                },
                onCancel = {
                    store.clearConfirmedNextHeroChoice()
                    pendingHeroConfirmation = null
                    nextHeroCandidates = store.getOrCreateNextHeroCandidates(afterId = character.id)
                },
                hapticsEnabled = store.haptics,
                reducedEffects = store.reducedEffects,
                videoDisclosure = false
            )
        }
        unlockCoordinator.pendingTransition?.takeIf { it.transitionId != dismissedPendingTransitionId }?.let { pending ->
            if (pending.state != TransitionState.AD_SHOWING) {
                val online = store.networkMonitor.isOnline
                val isWaitingForNetwork = pending.state == TransitionState.WAITING_FOR_NETWORK
                val isAdLoading = store.interstitialAdState == AdSlotState.LOADING
                val isAdReady = store.interstitialAdState == AdSlotState.READY
                val status = when {
                    isWaitingForNetwork -> "Выбор сохранён. Подключись к интернету, затем нажми «Повторить», чтобы продолжить открытие той же героини."
                    online && isAdLoading -> "Выбор сохранён. Реклама загружается. Показ не начнётся автоматически. Вернись позже и продолжи тот же переход."
                    online && isAdReady -> "Выбор сохранён. Реклама готова. Нажми кнопку ниже, чтобы продолжить этот переход."
                    pending.state == TransitionState.AD_REQUIRED -> "Выбор сохранён. Реклама пока недоступна или её показ завершился ошибкой. Проверь подключение и повтори попытку."
                    else -> "Выбор сохранён. Можно безопасно продолжить этот переход."
                }
                val retryNow = online && !isAdLoading
                GameDialog(
                    onDismissRequest = { dismissedPendingTransitionId = pending.transitionId },
                    title = if (isWaitingForNetwork) "Ожидается интернет" else "Открытие героини",
                    message = status,
                    accent = Color(0xFFFF78B8),
                    icon = GameDialogIcon.Heart,
                    confirmLabel = when {
                        !online -> "Позже"
                        isAdLoading -> "Вернуться позже"
                        isAdReady -> "Показать рекламу"
                        else -> "Повторить"
                    },
                    cancelLabel = if (online) "Позже" else null,
                    onConfirm = {
                        if (retryNow) {
                            val from = catalog.characters.firstOrNull { it.id == pending.fromCharacterId }
                            if (from != null) unlockCoordinator.requestUnlock(
                                fromCharacterId = pending.fromCharacterId,
                                targetCharacterId = pending.targetCharacterId,
                                isCurrentCharacterCompleted = store.progress.getValue(from.id).completed >= from.stages.size,
                                isOnline = true,
                                transitionId = pending.transitionId
                            )
                        } else dismissedPendingTransitionId = pending.transitionId
                    },
                    onCancel = { dismissedPendingTransitionId = pending.transitionId },
                    hapticsEnabled = store.haptics,
                    reducedEffects = store.reducedEffects,
                    videoDisclosure = false
                )
            }
        }
        if (store.unlockStatusMessage != null && unlockCoordinator.pendingTransition == null) {
            GameDialog(
                onDismissRequest = { store.clearUnlockMessage() },
                title = "Нужно выбрать продолжение",
                message = store.unlockStatusMessage,
                accent = accent,
                icon = GameDialogIcon.Heart,
                confirmLabel = "Открыть галерею",
                onConfirm = {
                    store.clearUnlockMessage()
                    page = "gallery"
                },
                hapticsEnabled = store.haptics,
                reducedEffects = store.reducedEffects,
                videoDisclosure = false
            )
        }
        if (showCollectionCelebration) {
            val completedHeroines = catalog.characters.count { c ->
                store.progress.getValue(c.id).completed >= c.stages.size
            }
            GameDialog(
                onDismissRequest = { showCollectionCelebration = false },
                title = "Коллекция завершена!",
                value = "$completedHeroines / ${catalog.characters.size}",
                message = "Все героини открыты. Спасибо за игру!",
                accent = accent,
                icon = GameDialogIcon.Power,
                confirmLabel = "В галерею",
                onConfirm = {
                    showCollectionCelebration = false
                    page = "gallery"
                },
                hapticsEnabled = store.haptics,
                reducedEffects = store.reducedEffects
            )
        }
        }
    }
}

@Composable
private fun GameRoute(
    character: Character,
    store: GameStore,
    accent: Color,
    sfx: SoundEffects,
    onNext: () -> Unit,
    onBoostClick: (BoostType) -> Unit,
    onTicketClick: () -> Unit
) {
    val progress = store.progress.getValue(character.id)
    GameScreen(character, progress, accent, store, sfx, onNext, onBoostClick, onTicketClick)
}

@Composable
private fun GalleryPreviewRoute(character: Character, store: GameStore, preview: Int, accent: Color) {
    val progress = store.progress.getValue(character.id)
    GalleryPreview(character, progress, preview, accent)
}

@Composable
internal fun YandexBannerSlot(
    adUnitId: String,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.height(BannerLayoutConfig.FIXED_HEIGHT_DP.dp)) {
        val bannerWidthDp = maxWidth.value.toInt().coerceAtLeast(1)
        key(bannerWidthDp, adUnitId) {
            androidx.compose.ui.viewinterop.AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    com.yandex.mobile.ads.banner.BannerAdView(context).apply {
                        setAdSize(
                            com.yandex.mobile.ads.banner.BannerAdSize.fixed(
                                context,
                                bannerWidthDp,
                                BannerLayoutConfig.FIXED_HEIGHT_DP
                            )
                        )
                        loadAd(com.yandex.mobile.ads.common.AdRequest.Builder(adUnitId).build())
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

@Composable
private fun AmbientGlowBackground(palette: List<Color>) {
    val c0 by animateColorAsState(palette.getOrElse(0) { Ink }, tween(600), label = "glow0")
    val c1 by animateColorAsState(palette.getOrElse(1) { Ink }, tween(600), label = "glow1")
    val c2 by animateColorAsState(palette.getOrElse(2) { Ink }, tween(600), label = "glow2")
    val c3 by animateColorAsState(palette.getOrElse(3) { Ink }, tween(600), label = "glow3")
    val c4 by animateColorAsState(palette.getOrElse(4) { Ink }, tween(600), label = "glow4")
    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val a = 0f
        val rx = w * 0.08f
        val ry = h * 0.04f
        val blobs = arrayOf(
            Triple(Offset(w * 0.22f + cos(a) * rx, h * 0.08f + sin(a) * ry), w * 0.72f, c0.copy(alpha = 0.38f)),
            Triple(Offset(w * 0.82f + cos(a + 1.3f) * rx, h * 0.14f + sin(a + 1.3f) * ry), w * 0.68f, c1.copy(alpha = 0.34f)),
            Triple(Offset(w * 0.52f + cos(a + 2.6f) * rx, h * 0.22f + sin(a + 2.6f) * ry), w * 0.62f, c2.copy(alpha = 0.26f)),
            Triple(Offset(w * 0.74f + cos(a + 3.9f) * rx, h * 0.04f + sin(a + 3.9f) * ry), w * 0.45f, c3.copy(alpha = 0.20f)),
            Triple(Offset(w * 0.14f + cos(a + 5.1f) * rx, h * 0.26f + sin(a + 5.1f) * ry), w * 0.50f, c4.copy(alpha = 0.22f))
        )
        for ((center, radius, color) in blobs) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color, Color.Transparent),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )
        }
    }
}

@Composable
internal fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = 17.sp,
    accent: Color = MaterialTheme.colorScheme.primary,
    hapticsEnabled: Boolean = true,
    reducedEffects: Boolean = false,
    shineDelayMillis: Int = 0,
    modifier: Modifier = Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(bottom = 4.dp)
) {
    JellyButton(
        onClick = onClick,
        modifier = modifier,
        style = JellyButtonStyle.Primary,
        accent = accent,
        hapticsEnabled = hapticsEnabled,
        reducedEffects = reducedEffects,
        shineDelayMillis = shineDelayMillis,
        shape = RoundedCornerShape(18.dp)
    ) {
        if (subtitle != null) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = text,
                    color = Ink,
                    fontWeight = FontWeight.Bold,
                    fontSize = fontSize,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = subtitle,
                    color = Ink.copy(alpha = 0.78f),
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        } else {
            Text(
                text = text,
                color = Ink,
                fontWeight = FontWeight.Bold,
                fontSize = fontSize,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 12.dp)
            )
        }
    }
}

