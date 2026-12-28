package dev.gxbriel.lite

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

// Main-thread only. Persist milestones immediately and coalesce ordinary tap writes.
class GameStore(context: Context, private val catalog: Catalog) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("progress_v1", Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private var saveScheduled = false
    private val dirty = mutableSetOf<String>()
    private val saveTask = Runnable { flush() }

    private val state = androidx.compose.runtime.mutableStateMapOf<String, Progress>().apply {
        catalog.characters.forEach { c ->
            put(
                c.id,
                Progress(
                    completed = prefs.getInt(c.id + "_done", 0),
                    taps = prefs.getInt(c.id + "_taps", 0),
                    awaitingNext = prefs.getBoolean(c.id + "_awaiting_next", false),
                    fractionalMilliHp = prefs.getInt(c.id + "_milli", 0)
                ).normalized(c.stages)
            )
        }
    }
    val progress: Map<String, Progress> get() = state
    val pendingUnlockFromCharacterId: String?
        get() = pendingUnlockTransition?.fromCharacterId

    var haptics by mutableStateOf(prefs.getBoolean("haptics", true))
        private set
    var sounds by mutableStateOf(prefs.getBoolean("sounds", true))
        private set
    var musicEnabled by mutableStateOf(prefs.getBoolean("music_enabled", true))
        private set
    var musicVolume by mutableFloatStateOf(prefs.getFloat("music_volume", 0.5f).coerceIn(0f, 1f))
        private set
    var reducedEffects by mutableStateOf(prefs.getBoolean("reduced_effects", false))
        private set

    val monetization: MonetizationConfig = MonetizationConfig(
        freeCharacterIds = FREE_CHARACTER_IDS.filterTo(linkedSetOf()) { id -> catalog.characters.any { it.id == id } },
        characterIndexById = catalog.characters.mapIndexed { index, character -> character.id to index }.toMap()
    )
    private val secureSave = SecureSaveManager(appContext)
    val networkMonitor = NetworkMonitor(appContext)

    var isFullscreenAdShowing by mutableStateOf(false)
        private set

    var interstitialAdState by mutableStateOf(AdSlotState.AVAILABLE)
        private set

    var isGameplayPaused by mutableStateOf(false)
        private set

    var boostState by mutableStateOf(BoostStateSnapshot())
        private set

    var unlockStatusMessage by mutableStateOf<String?>(null)
        private set

    private val initialSecureData: JSONObject? = secureSave.readJson()
    private var unresolvedPendingTransition = false
    private var pendingTransitionNeedsMigration = false
    private var pendingUnlockTransition: PendingTransition? = loadPendingTransition(initialSecureData)
    private val handledTransitionKeys = loadHandledTransitionKeys(initialSecureData).toMutableSet()
    private val transitionEventKeys = loadTransitionEventKeys(initialSecureData).toMutableSet()
    var activeCharacterId by mutableStateOf(
        initialSecureData?.optString("active_character_id")?.takeIf { id -> catalog.characters.any { it.id == id } }
    )
        private set
    val pendingCharacterTransition: PendingTransition? get() = pendingUnlockTransition

    private val completedHeroineIds = mutableSetOf<String>()
    private val ticketUsedThrough = loadTicketUsedThrough(initialSecureData).toMutableMap()
    private var awardedTicketMilestones = 0
    var tickets by mutableStateOf(0)
        private set
    var completedHeroineCount by mutableStateOf(0)
        private set
    var masteryCount by mutableStateOf(0)
        private set
    var nextHeroCandidates by mutableStateOf<List<String>>(emptyList())
        private set
    var confirmedNextHeroId by mutableStateOf<String?>(null)
        private set
    private var previousNextHeroCandidates: List<String> = emptyList()

    val permanentPowerMilli: Int
        get() = permanentPowerMilliForViews(masteryCount)

    val permanentPower: Float
        get() = permanentPowerMilli / 1000f

    init {
        loadTicketState(initialSecureData)
        loadMasteryState(initialSecureData)
        loadNextHeroState(initialSecureData)
        if (unresolvedPendingTransition) {
            unlockStatusMessage = "Не удалось определить сохранённую героиню. Твой прогресс сохранён. Открой галерею и выбери продолжение вручную."
        }
    }

    private val transactionRepo = RewardTransactionRepository(
        initialAppliedIds = loadAppliedIds(initialSecureData),
        onPersistAppliedId = { persistSecureState() }
    )

    val frequencyController = AdFrequencyController(
        config = monetization,
        initialRemainingCooldownMs = initialSecureData?.optLong("cooldown_ms", 0L) ?: 0L,
        onPersistCooldown = { persistSecureState() },
        isNewGame = initialSecureData == null && catalog.characters.none { prefs.contains(it.id + "_done") },
        initialHandledTransitionKeys = handledTransitionKeys,
        onPersistHandledTransitionKey = { key ->
            handledTransitionKeys.add(key)
            persistSecureState()
        },
        initialNewGameGraceUntilEpochMs = initialSecureData?.optLong("new_game_grace_until_epoch_ms", 0L) ?: 0L
    )

    val boostManager = BoostManager(
        config = monetization,
        initialState = loadInitialBoostState(initialSecureData),
        onStateChanged = { updated ->
            boostState = updated
            scheduleSecureSave()
        }
    ).also {
        boostState = it.state
    }

    private val transitionEventTracker = TransitionEventTracker(transitionEventKeys) { key ->
        transitionEventKeys.add(key)
        persistSecureState()
    }

    val adManager = YandexAdManager(
        context = appContext,
        config = monetization,
        onFullscreenStateChanged = { showing ->
            isFullscreenAdShowing = showing
            syncBoostPauseState()
            updateComboVisualState(System.nanoTime())
        },
        onInterstitialStateChanged = { state ->
            interstitialAdState = state
        }
    )

    val rewardManager = RewardManager(
        repository = transactionRepo,
        boostManager = boostManager,
        frequencyController = frequencyController,
        onRewardApplied = { boostType ->
            if (boostType == BoostType.TAP_POWER || boostType == BoostType.TENDERNESS_WAVE) {
                masteryCount += 1
                persistSecureState()
            }
        }
    )

    private val comboEngine = ComboEngine()
    private val choreographer = Choreographer.getInstance()
    private var comboFrameScheduled = false
    private val comboFrameCallback = Choreographer.FrameCallback {
        comboFrameScheduled = false
        updateComboVisualState(System.nanoTime())
    }
    private val comboVisualBacking = mutableStateOf(ComboVisualState())
    val comboVisualState: State<ComboVisualState> get() = comboVisualBacking
    val comboMultiplier: Float get() = comboEngine.currentMultiplier()
    var isAppForeground by mutableStateOf(false)
        private set

    init {
        if (pendingTransitionNeedsMigration) persistSecureState()
    }

    val tapPower: Int
        get() = if (boostState.isTapPowerActive) {
            monetization.baseTapPower + (monetization.tapPowerMultiplier - 1).coerceAtLeast(1) * monetization.baseTapPower
        } else {
            monetization.baseTapPower
        }

    fun preloadAllAds() {
        if (!monetization.adsEnabled) return
        BoostType.entries.forEach { adManager.preloadRewarded(it) }
        adManager.preloadInterstitial()
    }

    fun onAdsInitialized() {
        if (networkMonitor.isOnline) preloadAllAds()
    }

    private fun loadAppliedIds(json: JSONObject?): Set<String> {
        val arr = json?.optJSONArray("applied_attempts") ?: return emptySet()
        return buildSet {
            for (i in 0 until arr.length()) {
                val id = arr.optString(i)
                if (id.isNotBlank()) add(id)
            }
        }
    }

    private fun loadPendingTransition(json: JSONObject?): PendingTransition? {
        val pending = json?.optJSONObject("pending_transition") ?: return null
        val decoded = PendingTransitionCodec.decode(
            values = mapOf(
                "id" to pending.optString("id"),
                "from" to pending.optString("from"),
                "target_character_id" to pending.optString("target_character_id", ""),
                "target" to pending.optInt("target", -1),
                "state" to pending.optString("state")
            ),
            catalogIds = catalog.characters.map { it.id }
        )
        pendingTransitionNeedsMigration = decoded.migratedLegacyIndex
        unresolvedPendingTransition = decoded.requiresRecovery
        return decoded.transition
    }

    private fun loadHandledTransitionKeys(json: JSONObject?): Set<String> {
        val values = json?.optJSONArray("handled_transition_ids") ?: return emptySet()
        return buildSet { for (index in 0 until values.length()) values.optString(index).takeIf { it.isNotBlank() }?.let(::add) }
    }

    private fun loadTransitionEventKeys(json: JSONObject?): Set<String> {
        val values = json?.optJSONArray("transition_event_keys") ?: return emptySet()
        return buildSet { for (index in 0 until values.length()) values.optString(index).takeIf { it.isNotBlank() }?.let(::add) }
    }

    private fun loadInitialBoostState(json: JSONObject?): BoostStateSnapshot {
        if (json != null) {
            return BoostStateSnapshot(
                tapPowerTapsLeft = json.optInt("tap_taps_left", 0).coerceIn(0, monetization.tapPowerMaxTaps),
                tapPowerBudgetLeftHp = json.optInt("tap_budget_left", 0).coerceIn(0, monetization.boostBudgetHp),
                tendernessWaveActiveMillisLeft = json.optLong("wave_ms_left", 0L).coerceIn(0L, BoostManager.TENDERNESS_WAVE_DURATION_SEC * 1000L),
                tendernessWaveBudgetLeftHp = json.optInt("wave_budget_left", 0).coerceIn(0, BoostManager.TENDERNESS_WAVE_BUDGET_HP),
                tendernessWaveAccumulatedMillis = json.optLong("wave_acc_ms", 0L).coerceIn(0L, 1000L)
            )
        }
        // Migrate legacy boost_taps_left without losing player's existing boost
        val legacyTaps = prefs.getInt("boost_taps_left", 0).coerceIn(0, monetization.tapPowerMaxTaps)
        val legacyBudget = (legacyTaps * (monetization.tapPowerMultiplier - 1)).coerceAtMost(monetization.boostBudgetHp)
        return BoostStateSnapshot(
            tapPowerTapsLeft = legacyTaps,
            tapPowerBudgetLeftHp = legacyBudget
        )
    }

    private var secureSaveScheduled = false
    private val secureSaveTask = Runnable {
        secureSaveScheduled = false
        persistSecureState(asynchronous = true)
    }

    private fun scheduleSecureSave() {
        if (!secureSaveScheduled) {
            secureSaveScheduled = true
            handler.postDelayed(secureSaveTask, 500L)
        }
    }

    fun persistSecureState(
        asynchronous: Boolean = false,
        pendingOverride: PendingTransition? = pendingUnlockTransition,
        activeOverride: String? = activeCharacterId,
        handledOverride: Set<String> = handledTransitionKeys,
        confirmedOverride: String? = confirmedNextHeroId,
        candidatesOverride: List<String> = nextHeroCandidates
    ): Boolean {
        handler.removeCallbacks(secureSaveTask)
        secureSaveScheduled = false
        val st = boostManager.state
        val obj = JSONObject().apply {
            put("tap_taps_left", st.tapPowerTapsLeft)
            put("tap_budget_left", st.tapPowerBudgetLeftHp)
            put("wave_ms_left", st.tendernessWaveActiveMillisLeft)
            put("wave_budget_left", st.tendernessWaveBudgetLeftHp)
            put("wave_acc_ms", st.tendernessWaveAccumulatedMillis)
            put("cooldown_ms", frequencyController.remainingCooldownMillis())
            put("applied_attempts", JSONArray(transactionRepo.snapshotAppliedIds().toList()))
            put("tickets", tickets)
            put("mastery_view_count", masteryCount)
            put("awarded_ticket_milestones", awardedTicketMilestones)
            put("completed_heroine_ids", JSONArray(completedHeroineIds.toList()))
            put("next_hero_candidates", JSONArray(candidatesOverride))
            put("prev_next_hero_candidates", JSONArray(previousNextHeroCandidates))
            put("confirmed_next_hero_id", confirmedOverride ?: JSONObject.NULL)
            put("active_character_id", activeOverride ?: JSONObject.NULL)
            put("handled_transition_ids", JSONArray(handledOverride.toList()))
            put("transition_event_keys", JSONArray(transitionEventTracker.snapshot()))
            put("ticket_used_through", JSONObject(ticketUsedThrough))
            put("new_game_grace_until_epoch_ms", frequencyController.newGameGraceUntilEpochMs)
            pendingOverride?.takeIf { it.state != TransitionState.UNLOCKED }?.let { pending ->
                put("pending_transition", JSONObject().apply {
                    put("id", pending.transitionId)
                    put("from", pending.fromCharacterId)
                    put("target_character_id", pending.targetCharacterId)
                    put("state", pending.state.name)
                })
            } ?: put("pending_transition", JSONObject.NULL)
        }
        val snapshot = obj.toString()
        return if (asynchronous) {
            secureSave.enqueue(snapshot)
            true
        } else secureSave.writeSnapshot(snapshot)
    }

    fun setHapticsEnabled(enabled: Boolean) {
        haptics = enabled
        prefs.edit().putBoolean("haptics", enabled).apply()
    }

    fun setSoundsEnabled(enabled: Boolean) {
        sounds = enabled
        prefs.edit().putBoolean("sounds", enabled).apply()
    }

    fun updateMusicEnabled(enabled: Boolean) {
        musicEnabled = enabled
        prefs.edit().putBoolean("music_enabled", enabled).apply()
    }

    fun updateMusicVolume(volume: Float) {
        musicVolume = volume.coerceIn(0f, 1f)
    }

    fun persistMusicVolume() {
        prefs.edit().putFloat("music_volume", musicVolume).apply()
    }

    fun setReducedEffectsEnabled(enabled: Boolean) {
        reducedEffects = enabled
        prefs.edit().putBoolean("reduced_effects", enabled).apply()
    }

    fun tap(character: Character): TapCalculationResult {
        if (!canChangeGameplay(character)) return TapCalculationResult(0, 0, 0)
        val old = progress.getValue(character.id)
        val canAdvance = !old.awaitingNext && old.completed < character.stages.size
        if (!canAdvance) {
            return TapCalculationResult(0, 0, 0)
        }
        if (BuildConfig.BENCHMARK_TRACE) {
            android.os.Trace.beginSection("WaifuTapAccepted")
            android.os.Trace.endSection()
        }
        val nowNs = System.nanoTime()
        comboEngine.registerTap(nowNs)
        updateComboVisualState(nowNs)
        val combo = comboMultiplier

        val tapCalc = boostManager.processTap(
            canAdvanceProgress = true,
            comboMultiplier = combo,
            baseTapPowerMilli = permanentPowerMilli
        )
        val next = if (tapCalc.totalMilliHp > 0) old.advanceMilli(character.stages, tapCalc.totalMilliHp.toLong()) else old
        if (old != next) {
            if (BuildConfig.BENCHMARK_TRACE) {
                android.os.Trace.beginSection("WaifuTapChanged")
                android.os.Trace.endSection()
            }
            state[character.id] = next
            dirty.add(character.id)
            if (old.completed != next.completed || old.awaitingNext != next.awaitingNext) {
                if (next.completed >= character.stages.size) {
                    val idx = catalog.characters.indexOfFirst { it.id == character.id }
                    if (idx >= 0) MonetizationAnalytics.characterCompleted(idx)
                    recordHeroineCompleted(character.id)
                }
                flush()
            } else if (!saveScheduled) {
                saveScheduled = true
                handler.postDelayed(saveTask, 350)
            }
        }
        return tapCalc
    }

    fun tickTendernessWave(character: Character): Int {
        if (!canChangeGameplay(character)) return 0
        val old = progress.getValue(character.id)
        val canAdvance = !old.awaitingNext && old.completed < character.stages.size
        val hp = boostManager.tickTendernessWave(canAdvance)
        if (hp > 0 && canAdvance) {
            val next = old.advance(character.stages, hp)
            if (old != next) {
                state[character.id] = next
                dirty.add(character.id)
                if (old.completed != next.completed || old.awaitingNext != next.awaitingNext) {
                    flush()
                } else if (!saveScheduled) {
                    saveScheduled = true
                    handler.postDelayed(saveTask, 350)
                }
            }
        }
        return hp
    }

    fun requestRewardedBoost(type: BoostType) {
        if (!networkMonitor.isOnline) return
        val attempt = rewardManager.startAttempt(type) ?: return
        adManager.showRewarded(
            type = type,
            attemptId = attempt.attemptId,
            onShown = { rewardManager.onAdShown(attempt.attemptId, type) },
            onRewarded = { id ->
                rewardManager.onRewardEarned(id)
                persistSecureState()
            },
            onDismissed = { id -> rewardManager.onAdDismissed(id, type) },
            onFailedToShow = { id, _ -> rewardManager.onAdDismissed(id, type) }
        )
    }

    fun createUnlockCoordinator(onUnlockExecuted: (String) -> Unit): CharacterUnlockCoordinator {
        return CharacterUnlockCoordinator(
            config = monetization,
            frequencyController = frequencyController,
            adProvider = adManager,
            initialPending = pendingUnlockTransition,
            eventTracker = transitionEventTracker,
            onPersistPending = { pending ->
                if (pending?.state == TransitionState.UNLOCKED) {
                    commitUnlockTransition(pending)
                } else {
                    val saved = persistSecureState(pendingOverride = pending)
                    if (saved) pendingUnlockTransition = pending
                    else unlockStatusMessage = "Не удалось надёжно сохранить переход. Выбор не потерян, повтори попытку."
                    saved
                }
            },
            onUnlockExecuted = { completed ->
                unlockStatusMessage = null
                onUnlockExecuted(completed.targetCharacterId)
            }
        )
    }

    private fun commitUnlockTransition(transition: PendingTransition): Boolean {
        if (transition.transitionId in handledTransitionKeys) {
            pendingUnlockTransition = null
            return activeCharacterId == transition.targetCharacterId
        }
        if (catalog.characters.none { it.id == transition.targetCharacterId }) return false
        val nextHandled = handledTransitionKeys + transition.transitionId
        if (!persistSecureState(
                pendingOverride = null,
                activeOverride = transition.targetCharacterId,
                handledOverride = nextHandled,
                confirmedOverride = null,
                candidatesOverride = emptyList()
            )) {
            unlockStatusMessage = "Не удалось надёжно завершить переход. Выбранная героиня сохранена, повтори попытку."
            return false
        }
        activeCharacterId = transition.targetCharacterId
        pendingUnlockTransition = null
        handledTransitionKeys.add(transition.transitionId)
        confirmedNextHeroId = null
        nextHeroCandidates = emptyList()
        frequencyController.markTransitionHandled(transition.transitionId)
        return true
    }

    /** Pending transition wins, followed by the saved active history, then legacy fallback. */
    fun resolveLaunchCharacterId(): String {
        pendingUnlockTransition?.let { pending ->
            if (catalog.characters.any { it.id == pending.fromCharacterId }) return pending.fromCharacterId
        }
        activeCharacterId?.let { return it }
        val fallback = nextUnfinished(catalog.characters, progress)?.id ?: catalog.characters.first().id
        activeCharacterId = fallback
        persistSecureState(activeOverride = fallback)
        return fallback
    }

    fun retryPendingUnlock(isOnline: Boolean): TransitionState {
        val pending = pendingUnlockTransition ?: return TransitionState.READY_TO_UNLOCK
        val from = catalog.characters.firstOrNull { it.id == pending.fromCharacterId }
            ?: return pending.state
        val complete = progress[from.id]?.completed?.let { it >= from.stages.size } == true
        val coordinator = createUnlockCoordinator {}
        return coordinator.requestUnlock(
            fromCharacterId = pending.fromCharacterId,
            targetCharacterId = pending.targetCharacterId,
            isCurrentCharacterCompleted = complete,
            isOnline = isOnline,
            transitionId = pending.transitionId
        )
    }

    fun needsInterstitialFor(targetCharacterId: String): Boolean =
        monetization.adsEnabled && targetCharacterId !in monetization.freeCharacterIds &&
            frequencyController.remainingCooldownMillis() == 0L

    fun setOfflineUnlockMessage() {
        unlockStatusMessage = "Подключись к интернету, чтобы открыть следующую героиню. Твой прогресс сохранён"
    }

    fun clearUnlockMessage() {
        unlockStatusMessage = null
    }

    fun advanceStage(character: Character) {
        if (!canChangeGameplay(character)) return
        val old = progress.getValue(character.id)
        val next = old.proceedToNextStage(character.stages)
        if (old == next) return
        state[character.id] = next
        dirty.add(character.id)
        if (old.completed < character.stages.size && next.completed >= character.stages.size) {
            val idx = catalog.characters.indexOfFirst { it.id == character.id }
            if (idx >= 0) MonetizationAnalytics.characterCompleted(idx)
            recordHeroineCompleted(character.id)
        }
        flush()
    }

    fun useTicket(character: Character): Boolean {
        // This is the explicit action confirmed by the ticket dialog. It may run
        // while ordinary gameplay is paused, but never while backgrounded or in an ad.
        if (isFullscreenAdShowing || !isAppForeground ||
            (activeCharacterId != null && activeCharacterId != character.id)) return false
        if (tickets <= 0) return false
        val old = progress.getValue(character.id)
        if (old.awaitingNext || old.completed >= character.stages.size) return false
        val stageGoal = character.stages[old.completed].goal
        val next = Progress(old.completed, stageGoal, awaitingNext = true, fractionalMilliHp = 0)
        val oldTicketCount = tickets
        val oldUsedThrough = ticketUsedThrough[character.id]
        tickets -= 1
        ticketUsedThrough[character.id] = maxOf(oldUsedThrough ?: 0, old.completed + 1)
        if (!persistSecureState()) {
            tickets = oldTicketCount
            if (oldUsedThrough == null) ticketUsedThrough.remove(character.id) else ticketUsedThrough[character.id] = oldUsedThrough
            return false
        }
        state[character.id] = next
        dirty.add(character.id)
        flush()
        return true
    }

    fun updateGameplayPause(paused: Boolean) {
        if (isGameplayPaused == paused) return
        isGameplayPaused = paused
        syncBoostPauseState()
    }

    private fun syncBoostPauseState() {
        boostManager.setPaused(isGameplayPaused || isFullscreenAdShowing || !isAppForeground)
    }

    private fun canChangeGameplay(character: Character): Boolean = canAdvanceGameplay(
        isPaused = isGameplayPaused,
        isFullscreenAdShowing = isFullscreenAdShowing,
        isAppForeground = isAppForeground,
        activeCharacterId = activeCharacterId,
        characterId = character.id
    )

    private fun loadTicketState(json: JSONObject?) {
        tickets = (json?.optInt("tickets", 0) ?: 0).coerceIn(0, MAX_TICKETS)
        awardedTicketMilestones = (json?.optInt("awarded_ticket_milestones", 0) ?: 0).coerceAtLeast(0)
        val arr = json?.optJSONArray("completed_heroine_ids")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val id = arr.optString(i)
                if (catalog.characters.any { it.id == id }) completedHeroineIds.add(id)
            }
        }
        catalog.characters.forEach { character ->
            val progressValue = progress.getValue(character.id)
            if (progressValue.completed >= character.stages.size) completedHeroineIds.add(character.id)
            val ticketStage = ticketUsedThrough[character.id] ?: 0
            if (ticketStage > progressValue.completed && ticketStage <= character.stages.size) {
                state[character.id] = Progress(
                    completed = ticketStage - 1,
                    taps = character.stages[ticketStage - 1].goal,
                    awaitingNext = true
                )
                dirty.add(character.id)
            }
        }
        completedHeroineCount = completedHeroineIds.size
        val recoveredMilestones = completedHeroineCount / HEROINES_PER_TICKET
        if (recoveredMilestones > awardedTicketMilestones) {
            tickets = (tickets + recoveredMilestones - awardedTicketMilestones).coerceAtMost(MAX_TICKETS)
            awardedTicketMilestones = recoveredMilestones
        }
    }

    private fun loadTicketUsedThrough(json: JSONObject?): Map<String, Int> {
        val values = json?.optJSONObject("ticket_used_through") ?: return emptyMap()
        return buildMap {
            catalog.characters.forEach { character ->
                val count = values.optInt(character.id, 0).coerceIn(0, character.stages.size)
                if (count > 0) put(character.id, count)
            }
        }
    }

    private fun loadMasteryState(json: JSONObject?) {
        masteryCount = (json?.optInt("mastery_view_count", 0) ?: 0).coerceAtLeast(0)
    }

    private fun loadNextHeroState(json: JSONObject?) {
        val arr = json?.optJSONArray("next_hero_candidates")
        if (arr != null) {
            nextHeroCandidates = buildList {
                for (i in 0 until arr.length()) {
                    val id = arr.optString(i)
                    if (id.isNotBlank() && catalog.characters.any { it.id == id }) add(id)
                }
            }
        }
        val prevArr = json?.optJSONArray("prev_next_hero_candidates")
        if (prevArr != null) {
            previousNextHeroCandidates = buildList {
                for (i in 0 until prevArr.length()) {
                    val id = prevArr.optString(i)
                    if (id.isNotBlank() && catalog.characters.any { it.id == id }) add(id)
                }
            }
        }
        val confirmed = json?.optString("confirmed_next_hero_id", "")?.takeIf { it.isNotBlank() && it != "null" }
        confirmedNextHeroId = confirmed?.takeIf { id -> catalog.characters.any { it.id == id } }
    }

    /** Returns 1-3 unfinished heroine candidates, fixed across restart/cancel until confirmed. */
    fun getOrCreateNextHeroCandidates(afterId: String? = null): List<Character> {
        val validExisting = nextHeroCandidates.distinct().mapNotNull { id ->
            catalog.characters.firstOrNull { c ->
                c.id == id && c.id != afterId && progress.getValue(c.id).completed < c.stages.size
            }
        }.take(3)
        if (validExisting.isNotEmpty()) {
            if (validExisting.size != nextHeroCandidates.size) {
                nextHeroCandidates = validExisting.map { it.id }
                persistSecureState()
            }
            return validExisting
        }
        val picked = selectNextHeroCandidates(
            characters = catalog.characters,
            progress = progress,
            afterId = afterId,
            priorIds = previousNextHeroCandidates
        )
        nextHeroCandidates = picked.map { it.id }
        persistSecureState()
        return picked
    }

    fun confirmNextHeroChoice(characterId: String): Boolean {
        if (characterId !in nextHeroCandidates) return false
        val oldPrevious = previousNextHeroCandidates
        val oldConfirmed = confirmedNextHeroId
        previousNextHeroCandidates = nextHeroCandidates.distinct().take(3)
        confirmedNextHeroId = characterId
        if (!persistSecureState()) {
            previousNextHeroCandidates = oldPrevious
            confirmedNextHeroId = oldConfirmed
            unlockStatusMessage = "Не удалось сохранить выбор. Попробуй подтвердить его ещё раз."
            return false
        }
        trackCandidateEvent("candidate_confirmed", activeCharacterId ?: "legacy", nextHeroCandidates, characterId)
        return true
    }

    fun clearConfirmedNextHeroChoice() {
        if (confirmedNextHeroId == null) return
        confirmedNextHeroId = null
        persistSecureState()
    }

    fun trackCandidateEvent(event: String, fromCharacterId: String, candidateIds: List<String>, selectedId: String? = null) {
        val selectionId = "candidate-selection:$fromCharacterId:${candidateIds.distinct().joinToString("_")}"
        transitionEventTracker.track(selectionId, event, selectedId ?: fromCharacterId)
    }

    private fun recordHeroineCompleted(characterId: String) {
        if (!completedHeroineIds.add(characterId)) return
        transitionEventTracker.track("story:$characterId", "story_completed", characterId)
        completedHeroineCount = completedHeroineIds.size
        val earnedMilestones = completedHeroineIds.size / HEROINES_PER_TICKET
        if (earnedMilestones > awardedTicketMilestones) {
            val delta = earnedMilestones - awardedTicketMilestones
            awardedTicketMilestones = earnedMilestones
            tickets = (tickets + delta).coerceAtMost(MAX_TICKETS)
        }
        persistSecureState()
    }

    fun onAppPaused() {
        isAppForeground = false
        cancelComboFrame()
        updateComboVisualState(System.nanoTime())
        syncBoostPauseState()
        flush()
        persistSecureState()
    }

    fun onAppResumed() {
        isAppForeground = true
        syncBoostPauseState()
        updateComboVisualState(System.nanoTime())
        if (networkMonitor.isOnline) {
            preloadAllAds()
        }
    }

    private fun updateComboVisualState(nowNs: Long) {
        val multiplier = comboEngine.currentMultiplier(nowNs)
        val energy = if (multiplier > 1f) comboEngine.energyFraction(nowNs) else 0f
        comboVisualBacking.value = ComboVisualState(
            multiplier = multiplier,
            energy = energy
        )
        if (energy > 0f && isAppForeground && !isFullscreenAdShowing) {
            scheduleComboFrame()
        } else {
            cancelComboFrame()
        }
    }

    private fun scheduleComboFrame() {
        if (!comboFrameScheduled) {
            comboFrameScheduled = true
            choreographer.postFrameCallback(comboFrameCallback)
        }
    }

    private fun cancelComboFrame() {
        if (comboFrameScheduled) {
            choreographer.removeFrameCallback(comboFrameCallback)
            comboFrameScheduled = false
        }
    }

    fun flush() {
        handler.removeCallbacks(saveTask)
        saveScheduled = false
        if (dirty.isEmpty()) return
        val editor = prefs.edit()
        dirty.forEach { id ->
            val value = state.getValue(id)
            editor.putInt(id + "_done", value.completed)
                .putInt(id + "_taps", value.taps)
                .putBoolean(id + "_awaiting_next", value.awaitingNext)
                .putInt(id + "_milli", value.fractionalMilliHp)
        }
        editor.apply()
        dirty.clear()
    }

    fun destroy() {
        flush()
        if (secureSaveScheduled) persistSecureState(asynchronous = true)
        cancelComboFrame()
        handler.removeCallbacksAndMessages(null)
        adManager.destroy()
        networkMonitor.unregister()
    }

    companion object {
        const val MAX_TICKETS = 3
        const val HEROINES_PER_TICKET = 10
        val FREE_CHARACTER_IDS = setOf("reika", "satomi", "mizuki")

        fun permanentPowerMilliForViews(views: Int): Int =
            MasteryConfig.permanentPowerMilliForViews(views)

        fun selectNextHeroCandidates(
            characters: List<Character>,
            progress: Map<String, Progress>,
            afterId: String? = null,
            priorIds: List<String> = emptyList(),
            random: kotlin.random.Random = kotlin.random.Random.Default
        ): List<Character> {
            val unfinished = characters.filter { c ->
                c.id != afterId &&
                    (progress[c.id] ?: Progress()).normalized(c.stages).completed < c.stages.size
            }
            if (unfinished.size <= 3) return unfinished.shuffled(random)

            val priorSet = priorIds.toSet()
            val freshPool = unfinished.filter { it.id !in priorSet }
            val fallbackPool = unfinished.filter { it.id in priorSet }

            val selected = mutableListOf<Character>()
            pickDiverseFromPool(freshPool, 3, selected, random)
            if (selected.size < 3) {
                pickDiverseFromPool(fallbackPool, 3 - selected.size, selected, random)
            }
            return selected
        }

        private fun pickDiverseFromPool(
            pool: List<Character>,
            limit: Int,
            out: MutableList<Character>,
            random: kotlin.random.Random
        ) {
            if (pool.isEmpty() || limit <= 0) return
            val buckets = pool.groupBy { it.stages.size }
                .values
                .map { it.shuffled(random).toMutableList() }
                .shuffled(random)
            var added = 0
            while (added < limit) {
                var progressed = false
                for (bucket in buckets) {
                    if (added >= limit) break
                    if (bucket.isNotEmpty()) {
                        out.add(bucket.removeAt(0))
                        added++
                        progressed = true
                    }
                }
                if (!progressed) break
            }
        }
    }
}
