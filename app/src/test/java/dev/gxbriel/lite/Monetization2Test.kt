package dev.gxbriel.lite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeAdProvider(
    var interstitialReady: Boolean = true,
    var shouldFailShow: Boolean = false
) : AdProvider {
    var interstitialShowCount = 0
    override fun preloadRewarded(type: BoostType) {}
    override fun showRewarded(
        type: BoostType,
        attemptId: String,
        onShown: () -> Unit,
        onRewarded: (String) -> Unit,
        onDismissed: (String) -> Unit,
        onFailedToShow: (String, String) -> Unit
    ) {}
    override fun preloadInterstitial() {}
    override fun isInterstitialReady(): Boolean = interstitialReady
    override fun showInterstitial(
        characterIndex: Int,
        onShown: () -> Unit,
        onDismissed: () -> Unit,
        onFailedToShow: (String) -> Unit
    ) {
        interstitialShowCount++
        if (shouldFailShow) {
            onFailedToShow("error")
        } else {
            onShown()
            onDismissed()
        }
    }
    override fun getRewardedState(type: BoostType): AdSlotState = AdSlotState.READY
}

class Monetization2Test {
    private val config = MonetizationConfig(isDebugBuild = true, freeCharacterCount = 3)

    @Test
    fun tapPowerGrantsExactly300BonusHpOver150Taps() {
        val manager = BoostManager(config, clock = { 0L })
        assertTrue(manager.activateBoost(BoostType.TAP_POWER))
        var totalBonus = 0
        repeat(200) {
            val res = manager.processTap(canAdvanceProgress = true)
            totalBonus += res.tapPowerBonusHp
        }
        assertEquals(300, totalBonus)
        assertFalse(manager.state.isTapPowerActive)
    }

    @Test
    fun tendernessWaveGrantsMax600HpAndPausesInBackground() {
        var nowMs = 1000L
        val manager = BoostManager(config, clock = { nowMs })
        assertTrue(manager.activateBoost(BoostType.TENDERNESS_WAVE))

        var first = 0
        repeat(5) {
            nowMs += 2_000L
            first += manager.tickTendernessWave(canAdvanceProgress = true)
        }
        assertEquals(50, first)

        manager.setPaused(true)
        nowMs += 100_000L
        val whilePaused = manager.tickTendernessWave(canAdvanceProgress = true)
        assertEquals(0, whilePaused)

        manager.setPaused(false)
        var total = first
        repeat(120) {
            nowMs += 1000L
            total += manager.tickTendernessWave(canAdvanceProgress = true)
        }
        assertEquals(600, total)
        assertFalse(manager.state.isTendernessWaveActive)
    }

    @Test
    fun overdriveCombinesWithoutMultiplyingAndEndsWhenAnyBoostEnds() {
        var nowMs = 0L
        val manager = BoostManager(config, clock = { nowMs })
        manager.activateBoost(BoostType.TAP_POWER)
        manager.activateBoost(BoostType.TENDERNESS_WAVE)
        assertTrue(manager.state.isOverdriveActive)

        var tapBonus = 0
        repeat(150) {
            val res = manager.processTap(canAdvanceProgress = true)
            tapBonus += res.tapPowerBonusHp
        }
        assertEquals(300, tapBonus)
        assertFalse(manager.state.isOverdriveActive)
    }

    @Test
    fun rewardTransactionPreventsDuplicateAndDismissedWithoutReward() {
        val repo = RewardTransactionRepository()
        val freq = AdFrequencyController(config, clock = { 0L })
        val boost = BoostManager(config, clock = { 0L })
        val rewardManager = RewardManager(repo, boost, freq)

        val attempt1 = rewardManager.startAttempt(BoostType.TAP_POWER)!!
        rewardManager.onAdDismissed(attempt1.attemptId, BoostType.TAP_POWER)
        assertFalse(boost.state.isTapPowerActive)

        val attempt2 = rewardManager.startAttempt(BoostType.TAP_POWER)!!
        rewardManager.onAdShown(attempt2.attemptId, BoostType.TAP_POWER)
        assertTrue(rewardManager.onRewardEarned(attempt2.attemptId))
        assertFalse(rewardManager.onRewardEarned(attempt2.attemptId))
        assertTrue(boost.state.isTapPowerActive)
    }

    @Test
    fun interstitialRulesRespectFreeCharactersOfflineCooldownAndNoFill() {
        var nowMs = 0L
        val freq = AdFrequencyController(config, clock = { nowMs })
        val adProvider = FakeAdProvider(interstitialReady = true)
        var unlockedIndex = -1
        val coordinator = CharacterUnlockCoordinator(
            config = config,
            frequencyController = freq,
            adProvider = adProvider,
            onUnlockExecuted = { unlockedIndex = it }
        )

        // Character 1 -> 2 (index 1, free)
        assertEquals(TransitionState.UNLOCKED, coordinator.requestUnlock("c0", 1, true, isOnline = true))
        assertEquals(0, adProvider.interstitialShowCount)

        // Character 3 -> 4 (index 3, offline -> pending until online)
        assertEquals(TransitionState.WAITING_FOR_NETWORK, coordinator.requestUnlock("c2", 3, true, isOnline = false))
        assertEquals(1, unlockedIndex)

        // Online -> shows interstitial
        assertEquals(TransitionState.AD_SHOWING, coordinator.requestUnlock("c2", 3, true, isOnline = true))
        assertEquals(1, adProvider.interstitialShowCount)
        assertEquals(3, unlockedIndex)

        // Cooldown 180s -> skipped
        nowMs += 30_000L
        assertEquals(TransitionState.UNLOCKED, coordinator.requestUnlock("c3", 4, true, isOnline = true))
        assertEquals(1, adProvider.interstitialShowCount)
    }

    @Test
    fun interruptedPaidUnlockCannotBeClearedByColdLaunchOfflineOrCooldown() {
        var pending: PendingTransition? = PendingTransition(
            transitionId = "interrupted",
            fromCharacterId = "c2",
            targetCharacterIndex = 3,
            state = TransitionState.AD_SHOWING
        )
        var unlockedIndex = -1
        val adProvider = FakeAdProvider(interstitialReady = false)
        val coordinator = CharacterUnlockCoordinator(
            config = config,
            frequencyController = AdFrequencyController(
                config = config,
                clock = { 1_000L },
                initialRemainingCooldownMs = 180_000L
            ),
            adProvider = adProvider,
            initialPending = pending,
            onPersistPending = { pending = it },
            onUnlockExecuted = { unlockedIndex = it }
        )

        // A cold launch initially showing another character must not discard the transition.
        assertFalse(coordinator.restorePendingIfNeeded(false, "c0"))
        assertEquals(TransitionState.AD_SHOWING, pending?.state)
        assertTrue(coordinator.restorePendingIfNeeded(true, "c2"))
        assertEquals(TransitionState.AD_REQUIRED, pending?.state)
        assertEquals(-1, unlockedIndex)

        assertEquals(
            TransitionState.AD_REQUIRED,
            coordinator.requestUnlock("c2", 3, true, isOnline = false)
        )
        assertEquals(-1, unlockedIndex)

        // Cooldown was already persisted by onShown before the process was killed.
        // Recovery still requires a ready ad and its dismissal callback.
        assertEquals(
            TransitionState.AD_REQUIRED,
            coordinator.requestUnlock("c2", 3, true, isOnline = true)
        )
        assertEquals(-1, unlockedIndex)
        adProvider.interstitialReady = true
        assertEquals(
            TransitionState.AD_SHOWING,
            coordinator.requestUnlock("c2", 3, true, isOnline = true)
        )
        assertEquals(3, unlockedIndex)
    }

    @Test
    fun paidUnlockWaitsForAdAfterNoFillAndShowFailure() {
        var pending: PendingTransition? = null
        var unlockedIndex = -1
        val adProvider = FakeAdProvider(interstitialReady = false)
        val coordinator = CharacterUnlockCoordinator(
            config = config,
            frequencyController = AdFrequencyController(config, clock = { 0L }),
            adProvider = adProvider,
            onPersistPending = { pending = it },
            onUnlockExecuted = { unlockedIndex = it }
        )

        assertEquals(
            TransitionState.AD_REQUIRED,
            coordinator.requestUnlock("c2", 3, true, isOnline = true)
        )
        assertEquals(TransitionState.AD_REQUIRED, pending?.state)
        assertEquals(-1, unlockedIndex)

        adProvider.interstitialReady = true
        adProvider.shouldFailShow = true
        assertEquals(
            TransitionState.AD_SHOWING,
            coordinator.requestUnlock("c2", 3, true, isOnline = true)
        )
        assertEquals(TransitionState.AD_REQUIRED, pending?.state)
        assertEquals(-1, unlockedIndex)
    }

    @Test
    fun rewardAppliedCallbackFiresExactlyOnceOnlyAfterOnRewarded() {
        val repo = RewardTransactionRepository()
        val freq = AdFrequencyController(config, clock = { 0L })
        val boost = BoostManager(config, clock = { 0L })
        val appliedTypes = mutableListOf<BoostType>()
        val rewardManager = RewardManager(repo, boost, freq) { appliedTypes.add(it) }

        // Dismissed without reward -> callback never fires, and late onRewardEarned is rejected
        val dismissed = rewardManager.startAttempt(BoostType.TAP_POWER)!!
        rewardManager.onAdShown(dismissed.attemptId, BoostType.TAP_POWER)
        rewardManager.onAdDismissed(dismissed.attemptId, BoostType.TAP_POWER)
        assertFalse(rewardManager.onRewardEarned(dismissed.attemptId))
        assertTrue(appliedTypes.isEmpty())

        // Earned before onAdShown -> rejected, callback never fires
        val notShown = rewardManager.startAttempt(BoostType.TAP_POWER)!!
        assertFalse(rewardManager.onRewardEarned(notShown.attemptId))
        assertTrue(appliedTypes.isEmpty())

        // Valid reward -> fires exactly once even if onRewardEarned is called twice
        val validTap = rewardManager.startAttempt(BoostType.TAP_POWER)!!
        rewardManager.onAdShown(validTap.attemptId, BoostType.TAP_POWER)
        assertTrue(rewardManager.onRewardEarned(validTap.attemptId))
        assertFalse(rewardManager.onRewardEarned(validTap.attemptId))
        assertEquals(listOf(BoostType.TAP_POWER), appliedTypes)

        // Second boost type -> fires once
        val validWave = rewardManager.startAttempt(BoostType.TENDERNESS_WAVE)!!
        rewardManager.onAdShown(validWave.attemptId, BoostType.TENDERNESS_WAVE)
        assertTrue(rewardManager.onRewardEarned(validWave.attemptId))
        assertEquals(listOf(BoostType.TAP_POWER, BoostType.TENDERNESS_WAVE), appliedTypes)
    }

    @Test
    fun interstitialEnforcesNewGameGracePostRewardedCooldownAndTransitionDedupe() {
        var nowMs = 0L
        val newGameFreq = AdFrequencyController(config, clock = { nowMs }, isNewGame = true)
        assertFalse(newGameFreq.canShowInterstitial(3, isStoryCompleted = true, isNextCharacterConfirmed = true))
        nowMs += 179_000L
        assertFalse(newGameFreq.canShowInterstitial(3, isStoryCompleted = true, isNextCharacterConfirmed = true))
        nowMs += 1_000L
        assertTrue(newGameFreq.canShowInterstitial(3, isStoryCompleted = true, isNextCharacterConfirmed = true))

        // Story completion, confirmation, and network checks
        assertFalse(newGameFreq.canShowInterstitial(3, isStoryCompleted = false, isNextCharacterConfirmed = true))
        assertFalse(newGameFreq.canShowInterstitial(3, isStoryCompleted = true, isNextCharacterConfirmed = false))
        assertFalse(newGameFreq.canShowInterstitial(3, isStoryCompleted = true, isNextCharacterConfirmed = true, isNetworkAvailable = false))

        // Post-rewarded >= 120s cooldown
        newGameFreq.recordRewardedAdShown()
        nowMs += 119_000L
        assertFalse(newGameFreq.canShowInterstitial(3))
        nowMs += 1_000L
        assertTrue(newGameFreq.canShowInterstitial(3))

        // Interstitial-to-interstitial 180s spacing
        newGameFreq.recordFullscreenAdShown()
        nowMs += 179_000L
        assertFalse(newGameFreq.canShowInterstitial(3))
        nowMs += 1_000L
        assertTrue(newGameFreq.canShowInterstitial(3))

        // Transition dedupe across restart
        val persistedKeys = mutableSetOf<String>()
        val freq1 = AdFrequencyController(
            config = config,
            clock = { nowMs },
            onPersistHandledTransitionKey = { persistedKeys.add(it) }
        )
        assertTrue(freq1.canShowInterstitial(3, transitionKey = "c2->c3"))
        freq1.markTransitionHandled("c2->c3")
        assertFalse(freq1.canShowInterstitial(3, transitionKey = "c2->c3"))

        val freq2 = AdFrequencyController(
            config = config,
            clock = { nowMs },
            initialHandledTransitionKeys = persistedKeys
        )
        assertFalse(freq2.canShowInterstitial(3, transitionKey = "c2->c3"))
        assertTrue(freq2.canShowInterstitial(4, transitionKey = "c3->c4"))
    }

    @Test
    fun tendernessWaveConfigIs5HpPerSecFor120SecondsAndTapPowerIs150Uses() {
        val defaultConfig = MonetizationConfig()
        assertEquals(150, defaultConfig.tapPowerMaxTaps)
        assertEquals(5, defaultConfig.tendernessWaveHpPerSec)
        assertEquals(120, defaultConfig.tendernessWaveDurationSec)
        assertEquals(180, defaultConfig.interstitialCooldownSeconds)
        assertEquals(180, defaultConfig.newGameGracePeriodSeconds)
        assertEquals(120, defaultConfig.postRewardedInterstitialCooldownSeconds)
    }
}
