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

    val monetization: MonetizationConfig = MonetizationConfig()
    private val secureSave = SecureSaveManager(appContext)
    val networkMonitor = NetworkMonitor(appContext)

    var isFullscreenAdShowing by mutableStateOf(false)
        private set

    var isGameplayPaused by mutableStateOf(false)
        private set

    var boostState by mutableStateOf(BoostStateSnapshot())
        private set

    var unlockStatusMessage by mutableStateOf<String?>(null)
        private set

    private val initialSecureData: JSONObject? = secureSave.readJson()
    private var pendingUnlockTransition: PendingTransition? = loadPendingTransition(initialSecureData)

    private val completedHeroineIds = mutableSetOf<String>()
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
    }

    private val transactionRepo = RewardTransactionRepository(
        initialAppliedIds = loadAppliedIds(initialSecureData),
        onPersistAppliedId = { persistSecureState() }
    )

    val frequencyController = AdFrequencyController(
        config = monetization,
        initialRemainingCooldownMs = initialSecureData?.optLong("cooldown_ms", 0L) ?: 0L,
        onPersistCooldown = { persistSecureState() }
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

    val adManager = YandexAdManager(
        context = appContext,
        config = monetization,
        onFullscreenStateChanged = { showing ->
            isFullscreenAdShowing = showing
            syncBoostPauseState()
            updateComboVisualState(System.nanoTime())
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
        val stateName = pending.optString("state")
        val transitionState = runCatching { TransitionState.valueOf(stateName) }.getOrNull() ?: return null
        val id = pending.optString("id")
        val from = pending.optString("from")
        val target = pending.optInt("target", -1)
        if (id.isBlank() || from.isBlank() || target < 0) return null
        return PendingTransition(id, from, target, transitionState)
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

    fun persistSecureState(asynchronous: Boolean = false) {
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
            put("next_hero_candidates", JSONArray(nextHeroCandidates))
            put("prev_next_hero_candidates", JSONArray(previousNextHeroCandidates))
            put("confirmed_next_hero_id", confirmedNextHeroId ?: JSONObject.NULL)
            pendingUnlockTransition?.let { pending ->
                put("pending_transition", JSONObject().apply {
                    put("id", pending.transitionId)
                    put("from", pending.fromCharacterId)
                    put("target", pending.targetCharacterIndex)
                    put("state", pending.state.name)
                })
            } ?: put("pending_transition", JSONObject.NULL)
        }
        val snapshot = obj.toString()
        if (asynchronous) secureSave.enqueue(snapshot) else secureSave.writeSnapshot(snapshot)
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

    fun createUnlockCoordinator(onUnlockExecuted: (Int) -> Unit): CharacterUnlockCoordinator {
        return CharacterUnlockCoordinator(
            config = monetization,
            frequencyController = frequencyController,
            adProvider = adManager,
            initialPending = pendingUnlockTransition,
            onPersistPending = { pending ->
                pendingUnlockTransition = pending
                persistSecureState()
            },
            onUnlockExecuted = { targetIdx ->
                unlockStatusMessage = null
                onUnlockExecuted(targetIdx)
            }
        )
    }

    fun setOfflineUnlockMessage() {
        unlockStatusMessage = "Подключись к интернету, чтобы открыть следующую героиню. Твой прогресс сохранён"
    }

    fun clearUnlockMessage() {
        unlockStatusMessage = null
    }

    fun advanceStage(character: Character) {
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
        if (tickets <= 0) return false
        val old = progress.getValue(character.id)
        if (old.awaitingNext || old.completed >= character.stages.size) return false
        tickets -= 1
        val stageGoal = character.stages[old.completed].goal
        state[character.id] = Progress(old.completed, stageGoal, awaitingNext = true, fractionalMilliHp = 0)
        dirty.add(character.id)
        flush()
        persistSecureState()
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
        completedHeroineCount = completedHeroineIds.size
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
        val validExisting = nextHeroCandidates.mapNotNull { id ->
            catalog.characters.firstOrNull { c ->
                c.id == id && c.id != afterId && progress.getValue(c.id).completed < c.stages.size
            }
        }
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
        previousNextHeroCandidates = nextHeroCandidates
        confirmedNextHeroId = characterId
        nextHeroCandidates = emptyList()
        persistSecureState()
        return true
    }

    fun clearConfirmedNextHeroChoice() {
        if (confirmedNextHeroId == null) return
        confirmedNextHeroId = null
        persistSecureState()
    }

    private fun recordHeroineCompleted(characterId: String) {
        if (!completedHeroineIds.add(characterId)) return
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
