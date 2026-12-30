package dev.gxbriel.lite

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

private val Ink = Color(0xFF14101C)
private val Panel = Color(0xFF21192D)
private val Paper = Color(0xFFFFF4FB)
private val Muted = Color(0xFFB5A0C2)
private val HomePink = Color(0xFFF58ABC)
private val ProgressTrack = Color(0xFF150E20)
private val ProgressPercent = Color(0xFFECA2CE)
private val HomeStoryLabel = Color(0xFFD7BDD5)
private val HomeBrandColor = Color(0xFFFFC2E2)
private val Corners = RoundedCornerShape(24.dp)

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
        if (settings) GameDialog(
            onDismissRequest = { settings = false },
            title = "Настройки",
            accent = accent,
            icon = GameDialogIcon.Settings,
            confirmLabel = "Готово",
            onConfirm = { settings = false },
            hapticsEnabled = store.haptics,
            reducedEffects = store.reducedEffects,
            body = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Panel.copy(alpha = 0.70f),
                                        Ink.copy(alpha = 0.52f)
                                    )
                                )
                            )
                            .border(1.dp, Paper.copy(alpha = 0.09f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "Звук и эффекты",
                            style = UiTypographyTokens.sectionTitle,
                            color = accent,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                        SettingToggleRow(
                            label = "Вибрация при касании",
                            checked = store.haptics,
                            onCheckedChange = store::setHapticsEnabled,
                            accent = accent,
                            paper = Paper,
                            muted = Muted,
                            ink = Ink,
                            panel = Panel,
                            hapticsEnabled = store.haptics,
                            reducedEffects = store.reducedEffects
                        )
                        SettingToggleRow(
                            label = "Звуки при касании",
                            checked = store.sounds,
                            onCheckedChange = store::setSoundsEnabled,
                            accent = accent,
                            paper = Paper,
                            muted = Muted,
                            ink = Ink,
                            panel = Panel,
                            hapticsEnabled = store.haptics,
                            reducedEffects = store.reducedEffects
                        )
                        SettingToggleRow(
                            label = "Фоновая музыка",
                            checked = store.musicEnabled,
                            onCheckedChange = {
                                store.updateMusicEnabled(it)
                                music.setEnabled(it)
                            },
                            accent = accent,
                            paper = Paper,
                            muted = Muted,
                            ink = Ink,
                            panel = Panel,
                            hapticsEnabled = store.haptics,
                            reducedEffects = store.reducedEffects
                        )
                        Column(
                            modifier = Modifier.padding(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Громкость музыки", style = UiTypographyTokens.caption, color = Muted)
                                Text("${(store.musicVolume * 100).toInt()}%", style = UiTypographyTokens.caption, color = Paper)
                            }
                            val sliderCtx = LocalContext.current
                            val sliderHaptic = remember(sliderCtx) { HapticEngine(sliderCtx) }
                            var lastStep by remember { mutableIntStateOf((store.musicVolume * 20).toInt()) }
                            MusicVolumeSlider(
                                value = store.musicVolume,
                                onValueChange = {
                                    val step = (it * 20).toInt()
                                    if (step != lastStep) {
                                        lastStep = step
                                        if (store.haptics) sliderHaptic.sliderTick()
                                    }
                                    store.updateMusicVolume(it)
                                    music.setVolume(it)
                                },
                                onValueChangeFinished = store::persistMusicVolume,
                                accent = accent,
                                paper = Paper,
                                ink = Ink,
                                reducedEffects = store.reducedEffects
                            )
                        }
                        SettingToggleRow(
                            label = "Снизить интенсивность эффектов",
                            checked = store.reducedEffects,
                            onCheckedChange = store::setReducedEffectsEnabled,
                            accent = accent,
                            paper = Paper,
                            muted = Muted,
                            ink = Ink,
                            panel = Panel,
                            hapticsEnabled = store.haptics,
                            reducedEffects = store.reducedEffects,
                            labelStyle = UiTypographyTokens.settingLabel.copy(
                                fontSize = 12.5.sp,
                                letterSpacing = (-0.2).sp
                            ),
                            labelEndPadding = 8.dp
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        accent.copy(alpha = 0.12f),
                                        Ink.copy(alpha = 0.55f)
                                    )
                                )
                            )
                            .border(1.dp, accent.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = accent
                        )
                        Text(
                            "Спасибо за поддержку! Вы помогаете нам выпускать обновления и новые истории.",
                            style = UiTypographyTokens.caption,
                            color = Paper.copy(alpha = 0.90f)
                        )
                    }

                    val rewardedViews = store.masteryCount
                    val currentMultiplier = MasteryConfig.multiplierLabelForViews(rewardedViews)
                    val nextTier = MasteryConfig.nextTier(rewardedViews)
                    val tierProgress = MasteryConfig.progressFraction(rewardedViews)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        Panel.copy(alpha = 0.60f),
                                        Ink.copy(alpha = 0.52f)
                                    )
                                )
                            )
                            .border(1.dp, Paper.copy(alpha = 0.09f), RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Мастерство касания",
                                style = UiTypographyTokens.sectionTitle,
                                color = accent
                            )
                            Text(
                                currentMultiplier,
                                style = UiTypographyTokens.statisticValue,
                                color = Color(0xFFFFC66D)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                if (nextTier != null) {
                                    "Просмотров: $rewardedViews · до ${nextTier.label} осталось ${nextTier.viewsRequired - rewardedViews}"
                                } else {
                                    "Просмотров: $rewardedViews · Максимум достигнут"
                                },
                                color = Muted,
                                style = UiTypographyTokens.caption
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(CircleShape)
                                    .background(Ink.copy(alpha = 0.82f))
                                    .border(1.dp, Paper.copy(alpha = 0.08f), CircleShape)
                            ) {
                                val clamped = tierProgress.coerceIn(0f, 1f)
                                if (clamped > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(clamped)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.horizontalGradient(
                                                    colors = listOf(accent.copy(alpha = 0.80f), accent)
                                                )
                                            )
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            MasteryConfig.tiers.forEach { tier ->
                                val unlocked = rewardedViews >= tier.viewsRequired
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            Brush.verticalGradient(
                                                colors = if (unlocked) {
                                                    listOf(accent.copy(alpha = 0.22f), accent.copy(alpha = 0.08f))
                                                } else {
                                                    listOf(Panel.copy(alpha = 0.55f), Ink.copy(alpha = 0.65f))
                                                }
                                            )
                                        )
                                        .border(
                                            1.dp,
                                            if (unlocked) accent.copy(alpha = 0.55f) else Paper.copy(alpha = 0.08f),
                                            RoundedCornerShape(10.dp)
                                        )
                                        .padding(vertical = 6.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Icon(
                                        imageVector = if (unlocked) Icons.Rounded.Check else Icons.Rounded.Lock,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = if (unlocked) accent else Muted
                                    )
                                    Text(
                                        text = tier.label,
                                        color = if (unlocked) Paper else Muted,
                                        style = UiTypographyTokens.caption
                                    )
                                    Text(
                                        text = "${tier.viewsRequired}",
                                        color = Muted,
                                        style = UiTypographyTokens.caption.copy(fontSize = 10.sp)
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Сохранение",
                            style = UiTypographyTokens.sectionTitle,
                            color = accent
                        )
                        Text(
                            "Прогресс на устройстве",
                            color = Muted,
                            style = UiTypographyTokens.caption
                        )
                    }
                }
            }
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
private fun ArtPaletteObserver(
    character: Character,
    store: GameStore,
    fallback: List<Color>,
    onPalette: (List<Color>) -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(character.id) {
        snapshotFlow {
            val stageIndex = store.progress.getValue(character.id).completed
                .coerceAtMost(character.stages.lastIndex)
            character.stages.getOrNull(stageIndex)?.art
        }.distinctUntilChanged().collectLatest { art ->
            if (art == null) {
                onPalette(fallback)
                return@collectLatest
            }
            val request = ImageRequest.Builder(context)
                .data("file:///android_asset/$art")
                .size(32, 32)
                .allowHardware(false)
                .build()
            val bitmap = (context.imageLoader.execute(request).drawable
                as? android.graphics.drawable.BitmapDrawable)?.bitmap ?: return@collectLatest
            val buckets = HashMap<Int, LongArray>()
            for (y in 0 until bitmap.height) {
                for (x in 0 until bitmap.width) {
                    val pixel = bitmap.getPixel(x, y)
                    if ((pixel ushr 24) > 128) {
                        val red = (pixel shr 16) and 0xFF
                        val green = (pixel shr 8) and 0xFF
                        val blue = pixel and 0xFF
                        val key = ((red shr 5) shl 6) or ((green shr 5) shl 3) or (blue shr 5)
                        val bucket = buckets.getOrPut(key) { LongArray(4) }
                        bucket[0] += red; bucket[1] += green; bucket[2] += blue; bucket[3]++
                    }
                }
            }
            val topColors = buckets.values.sortedByDescending { it[3] }.take(5).map { bucket ->
                val count = bucket[3].coerceAtLeast(1)
                Color((bucket[0] / count).toInt(), (bucket[1] / count).toInt(), (bucket[2] / count).toInt())
            }
            if (topColors.isNotEmpty()) onPalette(List(5) { topColors[it % topColors.size] })
        }
    }
}

@Composable
internal fun GameHeaderSlot(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .heightIn(min = 52.dp)
            .testTag("game_header"),
        content = content
    )
}

@Composable
internal fun GameHeader(character: Character, store: GameStore, accent: Color, modifier: Modifier) {
    var completed by remember(character.id) { mutableIntStateOf(0) }
    LaunchedEffect(character.id, store) {
        snapshotFlow { store.progress.getValue(character.id).completed }
            .distinctUntilChanged()
            .collectLatest { completed = it }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            character.name,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        StageProgressDots(stageCount = character.stages.size, completed = completed, accent = accent)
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
private fun Home(catalog: Catalog, store: GameStore, accent: Color,
                 onPlay: () -> Unit, onGallery: () -> Unit) {
    val total = catalog.characters.sumOf { it.stages.size }
    val done = store.progress.values.sumOf { it.completed }
    val activeId = store.resolveLaunchCharacterId()
    val character = catalog.characters.firstOrNull { it.id == activeId } ?: catalog.characters.first()
    val stage = store.progress.getValue(character.id).completed.coerceAtMost(character.stages.lastIndex)
    fun quantity(value: Int, one: String, few: String, many: String): String = when {
        value % 100 in 11..14 -> many
        value % 10 == 1 -> one
        value % 10 in 2..4 -> few
        else -> many
    }
    Column(Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.fillMaxWidth().weight(1f).clip(Corners)) {
            Artwork(
                character = character,
                index = stage,
                modifier = Modifier.matchParentSize().let {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S && !store.reducedEffects) {
                        it.blur(10.dp)
                    } else it
                }
            )
            Box(Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    0.45f to Color.Transparent,
                    0.72f to Ink.copy(alpha = 0.55f),
                    1.0f to Ink.copy(alpha = 0.94f)
                )
            ))
            Column(
                Modifier.align(Alignment.BottomStart).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Текущая история",
                    color = HomeStoryLabel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    character.name,
                    color = Paper,
                    fontSize = 26.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                PrimaryButton(
                    text = when {
                        done == 0 && store.progress.values.all { it.taps == 0 } -> "Играть"
                        done == total -> "Открыть галерею"
                        else -> "Продолжить"
                    },
                    onClick = onPlay,
                    fontSize = 18.sp,
                    accent = accent,
                    hapticsEnabled = store.haptics,
                    reducedEffects = store.reducedEffects,
                    shineDelayMillis = 0
                )
            }
        }
        if (done < total) {
            JellyButton(
                onClick = onGallery,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                style = JellyButtonStyle.Secondary,
                accent = accent,
                hapticsEnabled = store.haptics,
                reducedEffects = store.reducedEffects,
                shineDelayMillis = 900
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    androidx.compose.foundation.Canvas(modifier = Modifier.size(18.dp)) {
                        val w = size.width
                        val h = size.height
                        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.8.dp.toPx())
                        drawRoundRect(
                            color = Paper,
                            topLeft = androidx.compose.ui.geometry.Offset(w * 0.08f, h * 0.14f),
                            size = androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.72f),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
                            style = stroke
                        )
                        drawCircle(
                            color = Paper,
                            radius = w * 0.09f,
                            center = androidx.compose.ui.geometry.Offset(w * 0.32f, h * 0.36f)
                        )
                        val path = androidx.compose.ui.graphics.Path().apply {
                            moveTo(w * 0.18f, h * 0.74f)
                            lineTo(w * 0.42f, h * 0.50f)
                            lineTo(w * 0.58f, h * 0.64f)
                            lineTo(w * 0.70f, h * 0.52f)
                            lineTo(w * 0.84f, h * 0.74f)
                        }
                        drawPath(
                            path = path,
                            color = Paper,
                            style = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = 1.6.dp.toPx(),
                                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                                join = androidx.compose.ui.graphics.StrokeJoin.Round
                            )
                        )
                    }
                    Text(
                        "Коллекция",
                        color = Paper,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = Corners) {
            val fraction = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
            val percentText = formatCollectionProgressPercent(done, total)
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Твоя коллекция",
                        color = Paper,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "$done из $total",
                        color = HomePink,
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(9.dp)
                        .clip(CircleShape)
                        .background(ProgressTrack)
                ) {
                    if (fraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(fraction)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(HomePink)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "${catalog.characters.size} ${quantity(catalog.characters.size, "героиня", "героини", "героинь")}",
                        color = Muted,
                        fontSize = 12.sp
                    )
                    Text(
                        percentText,
                        color = ProgressPercent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

internal fun formatCollectionProgressPercent(done: Int, total: Int): String = when {
    total <= 0 || done <= 0 -> "0%"
    done >= total -> "100%"
    else -> {
        val tenths = kotlin.math.round((done.toDouble() / total.toDouble()) * 1000.0).toInt().coerceIn(0, 1000)
        if (tenths % 10 == 0) "${tenths / 10}%" else "${tenths / 10},${tenths % 10}%"
    }
}

private object GameLayoutTokens {
    val SlotGap = 6.dp
    val BoostButtonGap = 8.dp
    val ActionSlotHeight = 96.dp
    val ActionSlotHeightLargeFont = 106.dp
    val BoostPanelHeight = 88.dp
    val BoostPanelHeightLargeFont = 96.dp
    val BannerGapNoAd = 16.dp
    const val LargeFontScaleThreshold = 1.1f
}

@Composable
internal fun GameScreen(character: Character, p: Progress, accent: Color, store: GameStore, sfx: SoundEffects,
                        onNext: () -> Unit, onBoostClick: (BoostType) -> Unit, onTicketClick: () -> Unit) {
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
    val haptic = LocalHapticFeedback.current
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
                    if (store.sounds) sfx.playTap()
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
                    kotlinx.coroutines.delay(250L)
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
private fun StageProgressDots(stageCount: Int, completed: Int, accent: Color) {
    val listState = rememberLazyListState()
    LaunchedEffect(completed, stageCount) {
        if (stageCount > 16) {
            listState.animateScrollToItem(completed.coerceIn(0, stageCount - 1))
        }
    }
    val current = completed.coerceAtMost(stageCount - 1)
    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth().height(14.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(stageCount, key = { it }, contentType = { "stage_chip" }) { index ->
            val target = when {
                index < completed -> accent
                index == current && completed < stageCount -> Paper
                else -> Panel
            }
            val color by animateColorAsState(target, label = "stage_dot")
            Box(
                Modifier
                    .size(if (index == current && completed < stageCount) 8.dp else 6.dp)
                    .background(color, CircleShape)
            )
        }
    }
}

@OptIn(FlowPreview::class)
@Composable
private fun Gallery(catalog: Catalog, store: GameStore, accent: Color,
                    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
                    onPreview: (Character, Int) -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val columnCount = galleryColumnCount(screenWidthDp)

    val galleryPrefs = remember(context) {
        context.getSharedPreferences("gallery_ux_prefs", android.content.Context.MODE_PRIVATE)
    }
    var sortMode by remember(galleryPrefs) {
        mutableStateOf(GallerySortMode.fromKey(galleryPrefs.getString("gallery_sort_mode", null)))
    }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    val progressSnapshot = store.progress
    val stats by remember(catalog.characters, store) {
        derivedStateOf { computeGalleryStats(catalog.characters, store.progress) }
    }
    val sortedCharacters by remember(catalog.characters, store, sortMode) {
        derivedStateOf { sortGalleryCharacters(catalog.characters, store.progress, sortMode) }
    }

    val cardRequestSize = with(density) {
        val horizontalPadding = 32.dp
        val spacing = (12 * (columnCount - 1)).dp
        val cardWidth = ((screenWidthDp.dp - horizontalPadding - spacing) / columnCount)
            .coerceAtLeast(80.dp)
            .roundToPx()
        IntSize(cardWidth, (cardWidth * 1.5f).toInt())
    }

    LaunchedEffect(sortedCharacters, progressSnapshot, gridState, columnCount, cardRequestSize) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
            .distinctUntilChanged()
            .debounce(140)
            .collectLatest { lastVisibleIndex ->
                if (sortedCharacters.isEmpty()) return@collectLatest
                val startIndex = ((lastVisibleIndex ?: 0)).coerceIn(0, sortedCharacters.lastIndex)
                val endIndex = (startIndex + columnCount - 1).coerceAtMost(sortedCharacters.lastIndex)
                val requests = (startIndex..endIndex).mapNotNull { idx ->
                    val ch = sortedCharacters[idx]
                    val progress = (progressSnapshot[ch.id] ?: Progress()).normalized(ch.stages)
                    val stageIndex = progress.completed.coerceAtMost(ch.stages.lastIndex)
                    val art = ch.stages.getOrNull(stageIndex)?.art ?: return@mapNotNull null
                    context.imageLoader.enqueue(
                        ImageRequest.Builder(context)
                            .data("file:///android_asset/$art")
                            .size(cardRequestSize.width, cardRequestSize.height)
                            .build()
                    )
                }
                try {
                    awaitCancellation()
                } finally {
                    requests.forEach { it.dispose() }
                }
            }
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(columnCount),
        state = gridState,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 28.dp),
        modifier = if (BuildConfig.BENCHMARK_TRACE) {
            Modifier.fillMaxSize().drawWithContent {
                if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.beginSection("Gallery.draw")
                try {
                    drawContent()
                } finally {
                    if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.endSection()
                }
            }
        } else Modifier.fillMaxSize()
    ) {
        item(
            span = { GridItemSpan(maxLineSpan) },
            key = "gallery_header",
            contentType = "gallery_header"
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "Галерея героинь",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Panel,
                    border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                "Всего" to stats.total.toString(),
                                "Готово" to stats.completed.toString(),
                                "В игре" to stats.inProgress.toString(),
                                "Новые" to stats.notStarted.toString()
                            ).forEach { (label, value) ->
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(Ink.copy(alpha = 0.38f), RoundedCornerShape(12.dp))
                                        .padding(vertical = 8.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        value,
                                        color = Paper,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                    Text(
                                        label,
                                        color = Muted,
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        LinearProgressIndicator(
                            progress = { stats.overallProgress },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                            color = accent,
                            trackColor = Ink.copy(alpha = 0.45f),
                            drawStopIndicator = {}
                        )
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Surface(
                                onClick = { sortMenuExpanded = true },
                                shape = RoundedCornerShape(12.dp),
                                color = Ink.copy(alpha = 0.55f),
                                border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.38f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    "Сортировка: ${sortMode.label}",
                                    color = Paper,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false }
                            ) {
                                GallerySortMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = { Text(mode.label) },
                                        onClick = {
                                            sortMode = mode
                                            sortMenuExpanded = false
                                            galleryPrefs.edit().putString("gallery_sort_mode", mode.key).apply()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        gridItems(sortedCharacters, key = { it.id }, contentType = { "character_card" }) { character ->
            val progress = (progressSnapshot[character.id] ?: Progress()).normalized(character.stages)
            val stageCount = character.stages.size
            val status = classifyHeroineStatus(character, progress)
            val finished = status == GalleryHeroineStatus.COMPLETED
            val currentStage = progress.completed.coerceAtMost((stageCount - 1).coerceAtLeast(0))
            val currentFraction = if (finished || stageCount <= 0) 0f else
                (progress.taps.toFloat() / character.stages[currentStage].goal.coerceAtLeast(1)).coerceIn(0f, 1f)
            val totalFraction = if (finished) 1f else if (stageCount <= 0) 0f else
                ((progress.completed + currentFraction) / stageCount).coerceIn(0f, 1f)
            val characterAccent = Color(character.color)
            val coverStage = currentStage
            val previewStage = (progress.completed - 1).coerceAtLeast(0)

            Card(
                onClick = { onPreview(character, previewStage) },
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .border(1.dp, characterAccent.copy(alpha = 0.46f), RoundedCornerShape(18.dp)),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Panel),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Artwork(
                        character,
                        coverStage,
                        Modifier.fillMaxSize().then(
                            if (finished) Modifier else Modifier.blur(18.dp)
                        ),
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        requestSize = cardRequestSize
                    )
                    Box(
                        Modifier.fillMaxWidth().height(92.dp).align(Alignment.BottomCenter)
                            .background(Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xEC100F19))
                            ))
                    )
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(6.dp)
                            .background(Ink.copy(alpha = 0.72f), CircleShape)
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            "${progress.completed.coerceAtMost(stageCount)}/$stageCount",
                            color = Paper,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            character.name,
                            color = Paper,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            status.label,
                            color = when (status) {
                                GalleryHeroineStatus.COMPLETED -> characterAccent
                                GalleryHeroineStatus.IN_PROGRESS -> Paper.copy(alpha = 0.85f)
                                GalleryHeroineStatus.NOT_STARTED -> Muted
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        LinearProgressIndicator(
                            progress = { totalFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape),
                            color = characterAccent,
                            trackColor = Ink.copy(alpha = 0.5f),
                            drawStopIndicator = {}
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryLockIcon(modifier: Modifier = Modifier) {
    Canvas(modifier.size(25.dp)) {
        val strokeWidth = 2.dp.toPx()
        val lockWidth = size.width * 0.66f
        val lockLeft = (size.width - lockWidth) / 2f
        drawArc(
            color = Paper.copy(alpha = 0.9f),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(size.width * 0.29f, size.height * 0.12f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.42f, size.height * 0.48f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                width = strokeWidth, cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        )
        drawRoundRect(
            color = Paper.copy(alpha = 0.95f),
            topLeft = Offset(lockLeft, size.height * 0.42f),
            size = androidx.compose.ui.geometry.Size(lockWidth, size.height * 0.48f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width * 0.08f)
        )
        drawCircle(
            color = Ink, radius = size.width * 0.055f,
            center = Offset(size.width * 0.5f, size.height * 0.59f)
        )
        drawLine(
            color = Ink, start = Offset(size.width * 0.5f, size.height * 0.62f),
            end = Offset(size.width * 0.5f, size.height * 0.77f),
            strokeWidth = strokeWidth * 0.65f
        )
    }
}


@Composable
private fun GalleryPreview(character: Character, progress: Progress, initialIndex: Int, accent: Color) {
    val unlocked = remember(character.id, progress.completed) {
        character.stages.indices.filter { it < progress.completed }
    }
    if (unlocked.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Panel,
                border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GalleryLockIcon(modifier = Modifier.size(36.dp))
                    Text(
                        "Этот этап ещё не открыт",
                        style = MaterialTheme.typography.titleMedium,
                        color = Paper,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        "Откройте хотя бы один этап героини в игре, чтобы просматривать арты.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Muted,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        return
    }
    val n = unlocked.size
    val isCarousel = n > 1
    val initialIdx = unlocked.indexOf(initialIndex).coerceAtLeast(0)
    val startPage = if (isCarousel) (Int.MAX_VALUE / 2) - ((Int.MAX_VALUE / 2) % n) + initialIdx else 0
    val pagerState = androidx.compose.foundation.pager.rememberPagerState(
        initialPage = startPage,
        pageCount = { if (isCarousel) Int.MAX_VALUE else 1 }
    )
    val currentPos = pagerState.currentPage % n
    val currentStageIdx = unlocked[currentPos]
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(character.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(character.stages[currentStageIdx].title, color = accent, fontSize = 14.sp)
            }
            Text(
                "${currentPos + 1} / $n",
                color = Muted,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }
        androidx.compose.foundation.pager.HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth().weight(1f),
            pageSpacing = 12.dp
        ) { page ->
            val stageIdx = unlocked[page % n]
            var targetScale by remember(stageIdx) { mutableFloatStateOf(1f) }
            var targetOffset by remember(stageIdx) { mutableStateOf(Offset.Zero) }
            var imageSize by remember(stageIdx) { mutableStateOf(IntSize.Zero) }
            val smoothScale by animateFloatAsState(
                targetValue = targetScale,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                label = "preview_scale"
            )
            val smoothOffset by androidx.compose.animation.core.animateOffsetAsState(
                targetValue = targetOffset,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                label = "preview_offset"
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(Corners)
                    .pointerInput(stageIdx) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (targetScale > 1.05f) {
                                    targetScale = 1f
                                    targetOffset = Offset.Zero
                                } else {
                                    targetScale = 2.2f
                                }
                            }
                        )
                    }
                    .pointerInput(stageIdx) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2 || targetScale > 1.02f) {
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    if (zoom != 1f || targetScale > 1.02f) {
                                        val nextScale = (targetScale * zoom).coerceIn(1f, 3f)
                                        targetScale = nextScale
                                        if (nextScale <= 1.02f) {
                                            targetOffset = Offset.Zero
                                        } else {
                                            val imageRatio = if (imageSize.width > 0 && imageSize.height > 0) {
                                                imageSize.width.toFloat() / imageSize.height
                                            } else size.width.toFloat() / size.height.coerceAtLeast(1)
                                            val boundsRatio = size.width.toFloat() / size.height.coerceAtLeast(1)
                                            val fittedWidth = if (imageRatio > boundsRatio) {
                                                size.width.toFloat()
                                            } else size.height * imageRatio
                                            val fittedHeight = if (imageRatio > boundsRatio) {
                                                size.width / imageRatio
                                            } else size.height.toFloat()
                                            val maxX = ((fittedWidth * nextScale - size.width) * 0.5f).coerceAtLeast(0f)
                                            val maxY = ((fittedHeight * nextScale - size.height) * 0.5f).coerceAtLeast(0f)
                                            targetOffset = Offset(
                                                (targetOffset.x + pan.x).coerceIn(-maxX, maxX),
                                                (targetOffset.y + pan.y).coerceIn(-maxY, maxY)
                                            )
                                        }
                                        if (pressedCount >= 2 || pan != Offset.Zero) {
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
            ) {
                val stage = character.stages[stageIdx]
                if (stage.art != null) {
                    AsyncImage(
                        model = "file:///android_asset/" + stage.art,
                        contentDescription = character.name + " · " + stage.title,
                        contentScale = ContentScale.Fit,
                        onSuccess = { result ->
                            imageSize = IntSize(
                                result.result.drawable.intrinsicWidth.coerceAtLeast(1),
                                result.result.drawable.intrinsicHeight.coerceAtLeast(1)
                            )
                        },
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = smoothScale
                            scaleY = smoothScale
                            translationX = smoothOffset.x
                            translationY = smoothOffset.y
                        }
                    )
                } else {
                    Artwork(
                        character = character,
                        index = stageIdx,
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            scaleX = smoothScale
                            scaleY = smoothScale
                            translationX = smoothOffset.x
                            translationY = smoothOffset.y
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun BoostPanelSlot(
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
                    Text("▶", color = accent, fontSize = 9.sp,
                        modifier = Modifier.padding(end = 3.dp))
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

@Composable
private fun YandexBannerSlot(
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

private enum class StageActionSlotState {
    ACTIVE,
    REVEALING,
    STAGE_COMPLETED,
    HEROINE_COMPLETED,
    POST_STORY_NEXT
}

@Composable
private fun StageActionSlot(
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
                                maxLines = 1
                            )
                        }
                    }
                }
                StageActionSlotState.REVEALING -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Героиня полностью проявляется…", color = Muted, fontSize = 12.sp)
                    }
                }
                StageActionSlotState.STAGE_COMPLETED,
                StageActionSlotState.HEROINE_COMPLETED,
                StageActionSlotState.POST_STORY_NEXT -> {
                    PrimaryButton(
                        text = when (state) {
                            StageActionSlotState.POST_STORY_NEXT -> "Перейти к следующей героине"
                            StageActionSlotState.HEROINE_COMPLETED -> "Завершить историю"
                            StageActionSlotState.STAGE_COMPLETED -> "Перейти на следующий уровень близости"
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

@Composable
private fun PrimaryButton(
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

internal fun artworkBlurFraction(progress: Float): Float {
    val t = ((progress.coerceIn(0f, 1f) - 0.55f) / 0.45f).coerceIn(0f, 1f)
    return 1f - t * t * (3f - 2f * t)
}

@Composable
private fun Artwork(character: Character, index: Int, modifier: Modifier = Modifier,
                    saturation: Float = 1f, revealProgress: State<Float>? = null,
                    contentScale: ContentScale = ContentScale.Crop,
                    alignment: Alignment = Alignment.TopCenter,
                    requestSize: IntSize? = null) {
    val stage = character.stages[index]
    val context = LocalContext.current
    val model = remember(context, stage.art, requestSize) {
        val assetUri = "file:///android_asset/" + stage.art
        requestSize?.let { size ->
            ImageRequest.Builder(context)
                .data(assetUri)
                .size(size.width, size.height)
                .build()
        } ?: assetUri
    }
    val colorFilter = remember(saturation) {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(saturation.coerceIn(0f, 1f)) })
    }
    val artworkModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && revealProgress != null) {
        val density = LocalDensity.current
        val initialRadius = with(density) { 5.dp.toPx() }
        val blurSteps = remember(initialRadius) {
            Array(9) { step ->
                if (step == 0) null else {
                    val radius = initialRadius * step / 8f
                    BlurEffect(radius, radius, TileMode.Decal)
                }
            }
        }
        // Reuse effects while the reveal moves through visually similar radii.
        val blurFraction = remember(revealProgress) {
            androidx.compose.runtime.derivedStateOf {
                (artworkBlurFraction(revealProgress.value) * 8f).roundToInt().coerceIn(0, 8)
            }
        }
        modifier.graphicsLayer {
            renderEffect = blurSteps[blurFraction.value]
        }
    } else {
        modifier
    }
    val tracedArtworkModifier = if (BuildConfig.BENCHMARK_TRACE) {
        artworkModifier.drawWithContent {
            if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.beginSection("Artwork.draw")
            try {
                drawContent()
            } finally {
                if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.endSection()
            }
        }
    } else artworkModifier
    Box(tracedArtworkModifier.clip(Corners).background(Panel), contentAlignment = Alignment.Center) {
        if (stage.art != null) {
            var failed by remember(stage.art) { mutableStateOf(false) }
            AsyncImage(model = model,
                contentDescription = character.name + " · " + stage.title,
                contentScale = contentScale, alignment = alignment,
                modifier = Modifier.fillMaxSize(),
                colorFilter = colorFilter,
                onError = { failed = true }, onSuccess = { failed = false })
            if (failed) Text("Изображение недоступно", color = Muted)
        } else {
            val color = Color(character.color)
            Canvas(Modifier.fillMaxSize()) {
                drawRect(brush = Brush.verticalGradient(listOf(color.copy(alpha = 0.7f), Ink)))
                val center = Offset(size.width * 0.5f, size.height * 0.40f)
                val radius = size.minDimension * (0.22f + (index % 6) * 0.035f)
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.8f), Color.Transparent),
                    center = center, radius = radius * 2f), radius * 2f, center)
                repeat(5) { n ->
                    val x = size.width * (0.15f + n * 0.18f)
                    val y = size.height * (0.18f + ((n * 7 + index * 3) % 9) * 0.075f)
                    drawCircle(Paper.copy(alpha = 0.5f), size.minDimension * 0.008f, Offset(x, y))
                }
                drawCircle(Paper.copy(alpha = 0.83f), radius * 0.38f, center)
                drawCircle(color.copy(alpha = 0.95f), radius * 0.35f,
                    center + Offset(radius * 0.15f, -radius * 0.10f))
            }
            Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                Text("DEMO  /  0${index + 1}", color = Paper, fontSize = 10.sp, letterSpacing = 2.sp)
                Text(stage.title, color = Paper, fontWeight = FontWeight.Medium)
            }
        }
    }
}

private data class Burst(val point: Offset, val born: Long, val isCelebration: Boolean = false, val damageMilli: Int = 0) {
    val damageLabel: String? = when {
        damageMilli <= 0 -> null
        damageMilli % 1000 == 0 -> "+${damageMilli / 1000}"
        else -> "+%.1f".format(java.util.Locale.ROOT, damageMilli / 1000f)
    }
}

/** One draw layer, bounded particles, and no independent animation coroutine per tap. */
@Composable
private fun TapArtwork(character: Character, index: Int, accent: Color,
                       enabled: Boolean, progress: State<Float>, targetProgress: Float,
                       reducedEffects: Boolean, completionPulse: Boolean,
                       modifier: Modifier, onTap: () -> TapCalculationResult) {
    val motionReduced = reducedEffects || !android.animation.ValueAnimator.areAnimatorsEnabled()
    val normalizedProgress = targetProgress.coerceIn(0f, 1f)
    val blurT = ((normalizedProgress - 0.55f) / 0.45f).coerceIn(0f, 1f)
    val smoothReveal = blurT * blurT * (3f - 2f * blurT)
    val artSaturation = 0.35f + 0.65f * smoothReveal
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val tapScale = remember { Animatable(1f) }
    val artworkBaseScale = 1.05f
    var artSize by remember { mutableStateOf(IntSize.Zero) }
    val pointerPosition = remember { mutableStateOf<Offset?>(null) }
    // Keep the latest position for the click callback without invalidating composition.
    val touch = remember { arrayOfNulls<Offset>(1) }
    LaunchedEffect(pressed, enabled, motionReduced) {
        if (!enabled || motionReduced) {
            tapScale.snapTo(1f)
        } else if (pressed) {
            tapScale.snapTo(0.985f)
        } else {
            tapScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.58f, stiffness = 700f)
            )
        }
    }
    val bursts = remember(character.id, index) { mutableListOf<Burst>() }
    var hasActiveBursts by remember(character.id, index) { mutableStateOf(false) }
    val now = remember(character.id, index) { mutableLongStateOf(0L) }
    var lastTouchNorm by remember(character.id) { mutableStateOf(Offset(0.5f, 0.5f)) }
    val touchWave = remember(character.id, index) {
        { bursts.lastOrNull()?.let { burst ->
            ((now.longValue - burst.born) / 380_000_000f).coerceIn(0f, 1f)
        } ?: 1f }
    }
    val heart = remember { Path() }
    LaunchedEffect(hasActiveBursts, character.id, index) {
        if (hasActiveBursts) {
            while (bursts.isNotEmpty()) {
                withFrameNanos {
                    val time = System.nanoTime()
                    now.longValue = time
                    bursts.removeAll {
                        time - it.born >= if (it.isCelebration) 1_050_000_000L else 380_000_000L
                    }
                    if (bursts.isEmpty()) hasActiveBursts = false
                }
            }
        }
    }
    val labelDensity = LocalDensity.current
    val damageLabels = remember(labelDensity) {
        android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(8)
    }
    var celebrationPlayed by remember(character.id, index) { mutableStateOf(false) }
    LaunchedEffect(completionPulse, artSize) {
        if (completionPulse && !motionReduced && !celebrationPlayed && artSize.width > 0 && artSize.height > 0) {
            celebrationPlayed = true
            val time = System.nanoTime()
            bursts.add(Burst(Offset(artSize.width / 2f, artSize.height / 2f), time, isCelebration = true))
            hasActiveBursts = true
            now.longValue = time
        }
    }
    Box(modifier.clip(Corners).background(Panel)
        .border(1.dp, accent.copy(alpha = 0.26f), Corners)
        .onSizeChanged { artSize = it }
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(
                    requireUnconsumed = false,
                    pass = PointerEventPass.Initial
                )
                var released = false
                pointerPosition.value = down.position
                touch[0] = down.position
                try {
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial)
                            .changes.firstOrNull { it.id == down.id } ?: break
                        pointerPosition.value = change.position
                        touch[0] = change.position
                        if (!change.pressed) {
                            released = true
                            break
                        }
                    }
                } finally {
                    pointerPosition.value = null
                    if (!released) touch[0] = null
                }
            }
        }
        .clickable(interactionSource = interaction, indication = null, enabled = enabled,
            role = Role.Button, onClickLabel = "Коснуться изображения") {
            val result = onTap()
            if (result.totalMilliHp <= 0) return@clickable
            val origin = touch[0] ?: Offset(artSize.width / 2f, artSize.height / 2f)
            if (artSize.width > 0 && artSize.height > 0) {
                lastTouchNorm = Offset(
                    (origin.x / artSize.width).coerceIn(0f, 1f),
                    (origin.y / artSize.height).coerceIn(0f, 1f)
                )
            }
            touch[0] = null
            if (!motionReduced) {
                val time = System.nanoTime()
                if (bursts.size >= 5) bursts.removeAt(0)
                bursts.add(Burst(origin, time, damageMilli = result.totalMilliHp))
                hasActiveBursts = true
                now.longValue = time
            }
        }) {
        FogRevealBox(
            progress = progress,
            accent = accent,
            lastTouchNormalized = lastTouchNorm,
            touchPulse = touchWave,
            reducedEffects = motionReduced,
            modifier = Modifier.fillMaxSize()
        ) {
            Crossfade(targetState = index, animationSpec = tween(180), label = "art transition",
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    val point = pointerPosition.value
                    val canTilt = point != null && enabled && !motionReduced &&
                        artSize.width > 0 && artSize.height > 0
                    val nx = if (canTilt) {
                        ((point!!.x / artSize.width).coerceIn(0f, 1f) - 0.5f) * 2f
                    } else 0f
                    val ny = if (canTilt) {
                        ((point!!.y / artSize.height).coerceIn(0f, 1f) - 0.5f) * 2f
                    } else 0f
                    scaleX = artworkBaseScale * tapScale.value
                    scaleY = artworkBaseScale * tapScale.value
                    transformOrigin = TransformOrigin.Center
                    rotationX = -ny * 1.75f
                    rotationY = nx * 1.75f
                    cameraDistance = 14f * density
                }) {
                stage -> Artwork(
                    character = character,
                    index = stage,
                    modifier = Modifier.fillMaxSize(),
                    saturation = artSaturation,
                    revealProgress = progress,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter
                )
            }
        }
    val heartBitmap = remember { lazy {
                val sizePx = 48
                val bmp = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888)
                val c = android.graphics.Canvas(bmp)
                val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.WHITE
                    style = android.graphics.Paint.Style.FILL
                }
                val cx = sizePx / 2f
                val cy = sizePx / 2f
                val s = sizePx * 0.26f
                val path = android.graphics.Path().apply {
                    moveTo(cx, cy + s)
                    cubicTo(cx - s * 2f, cy - s * 0.5f, cx - s * 0.8f, cy - s * 1.7f, cx, cy - s * 0.35f)
                    cubicTo(cx + s * 0.8f, cy - s * 1.7f, cx + s * 2f, cy - s * 0.5f, cx, cy + s)
                    close()
                }
                c.drawPath(path, p)
                bmp.asImageBitmap()
            } }
    val accentFilter = remember(accent) { androidx.compose.ui.graphics.ColorFilter.tint(accent) }
    val paperFilter = remember { androidx.compose.ui.graphics.ColorFilter.tint(Paper) }
        if (hasActiveBursts) {
            Canvas(Modifier.matchParentSize()) {
                if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.beginSection("Particles.draw")
                try {
                val time = now.longValue
                for (burst in bursts) {
                    val duration = if (burst.isCelebration) 1_050_000_000f else 380_000_000f
                    val t = ((time - burst.born) / duration).coerceIn(0f, 1f)
                    val alpha = (1f - t) * 0.85f
                    drawCircle(
                        color = accent.copy(alpha = alpha * 0.22f),
                        radius = (26f + 32f * t).dp.toPx(),
                        center = burst.point
                    )
                    drawCircle(accent.copy(alpha = alpha * 0.7f),
                        radius = (12f + 64f * t).dp.toPx(), center = burst.point,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.4.dp.toPx()))
                    val count = if (burst.isCelebration) 8 else 3
                    val step = if (burst.isCelebration) 36f else 40f
                    val startAngle = if (burst.isCelebration) 0f else -150f
                    if (burst.damageMilli > 0) {
                        val x = burst.point.x.coerceIn(22.dp.toPx(), (size.width - 22.dp.toPx()).coerceAtLeast(22.dp.toPx()))
                        val y = (burst.point.y - (18f + 38f * t).dp.toPx()).coerceAtLeast(20.dp.toPx())
                        val label = burst.damageLabel ?: continue
                        val bitmap = damageLabels.get(label) ?: run {
                            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
                                textAlign = android.graphics.Paint.Align.CENTER
                                textSize = 17.sp.toPx()
                            }
                            val padding = 4.dp.toPx()
                            val image = android.graphics.Bitmap.createBitmap(
                                (paint.measureText(label) + padding * 2).toInt().coerceAtLeast(1),
                                (paint.textSize * 1.5f + padding * 2).toInt().coerceAtLeast(1),
                                android.graphics.Bitmap.Config.ARGB_8888
                            )
                            val canvas = android.graphics.Canvas(image)
                            val baseline = image.height / 2f - (paint.ascent() + paint.descent()) / 2f
                            paint.style = android.graphics.Paint.Style.STROKE
                            paint.strokeWidth = 3.dp.toPx()
                            paint.color = android.graphics.Color.rgb(35, 15, 37)
                            canvas.drawText(label, image.width / 2f, baseline, paint)
                            paint.style = android.graphics.Paint.Style.FILL
                            paint.color = android.graphics.Color.rgb(255, 224, 238)
                            canvas.drawText(label, image.width / 2f, baseline, paint)
                            image.asImageBitmap().also { damageLabels.put(label, it) }
                        }
                        val w = (bitmap.width * (1f - 0.1f * t)).toInt().coerceAtLeast(1)
                        val h = (bitmap.height * (1f - 0.1f * t)).toInt().coerceAtLeast(1)
                        drawImage(bitmap, dstOffset = androidx.compose.ui.unit.IntOffset((x - w / 2f).toInt(), (y - h / 2f).toInt()),
                            dstSize = androidx.compose.ui.unit.IntSize(w, h), alpha = alpha)
                    }
                    repeat(count) { i ->
                        val angle = (startAngle + i * step) * Math.PI.toFloat() / 180f
                        val maxDist = if (burst.isCelebration) 96f else 54f
                        val distance = (12f + maxDist * t).dp.toPx()
                        val x = burst.point.x + cos(angle) * distance
                        val y = burst.point.y + sin(angle) * distance - 15.dp.toPx() * t
                        val s = (5f + 2f * (1f - t)).dp.toPx()
                        val drawSize = (s * 4f).toInt().coerceAtLeast(1)
                        val half = drawSize / 2
                        drawImage(
                            image = heartBitmap.value,
                            dstOffset = androidx.compose.ui.unit.IntOffset(x.toInt() - half, y.toInt() - half),
                            dstSize = androidx.compose.ui.unit.IntSize(drawSize, drawSize),
                            alpha = alpha,
                            colorFilter = if (i % 2 == 0) accentFilter else paperFilter
                        )
                    }
                }
                } finally {
                    if (BuildConfig.BENCHMARK_TRACE) android.os.Trace.endSection()
                }
            }
        }
    }
}

