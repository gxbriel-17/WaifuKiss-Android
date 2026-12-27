package dev.gxbriel.lite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MonetizationCoreTest {
    @Test
    fun releaseUsesConfiguredProductionUnitsAndDebugUsesDemo() {
        val units = AdUnitIds()

        assertEquals("R-M-20503458-2", units.resolveRewarded(BoostType.TAP_POWER, isDebug = false))
        assertEquals("R-M-20503458-3", units.resolveRewarded(BoostType.TENDERNESS_WAVE, isDebug = false))
        assertEquals("R-M-20503458-5", units.resolveInterstitial(isDebug = false))
        assertEquals("R-M-20503458-1", units.resolveBanner(isDebug = false))
        assertEquals(AdUnitIds.DEMO_REWARDED, units.resolveRewarded(BoostType.TAP_POWER, isDebug = true))
        assertEquals(AdUnitIds.DEMO_INTERSTITIAL, units.resolveInterstitial(isDebug = true))
        assertEquals(AdUnitIds.DEMO_BANNER, units.resolveBanner(isDebug = true))

        val configuredUnits = AdUnitIds(
            mainBanner = "R-M-example-banner",
            rewardedTapPower = "R-M-example-tap",
            rewardedTendernessWave = "R-M-example-wave",
            interstitialCharacterUnlock = "R-M-example-interstitial"
        )
        assertEquals("R-M-example-tap", configuredUnits.resolveRewarded(BoostType.TAP_POWER, isDebug = false))
        assertEquals("R-M-example-wave", configuredUnits.resolveRewarded(BoostType.TENDERNESS_WAVE, isDebug = false))
        assertEquals("R-M-example-interstitial", configuredUnits.resolveInterstitial(isDebug = false))
        assertEquals("R-M-example-banner", configuredUnits.resolveBanner(isDebug = false))
    }

    @Test
    fun tapPowerGrantsAtMostIts300HpBudgetAcross150Taps() {
        val config = MonetizationConfig()
        val manager = BoostManager(config, FakeClock())

        assertTrue(manager.activateBoost(BoostType.TAP_POWER))
        var bonus = 0
        repeat(config.tapPowerMaxTaps) {
            bonus += manager.processTap(canAdvanceProgress = true).tapPowerBonusHp
        }

        assertEquals(config.boostBudgetHp, bonus)
        assertFalse(manager.state.isTapPowerActive)
        assertEquals(0, manager.processTap(true).tapPowerBonusHp)
    }

    @Test
    fun tendernessWaveStopsWhilePausedAndNeverExceedsBudget() {
        val config = MonetizationConfig()
        val clock = FakeClock()
        val manager = BoostManager(config, clock)
        manager.activateBoost(BoostType.TENDERNESS_WAVE)

        var bonusHp = 0
        repeat(BoostManager.TENDERNESS_WAVE_DURATION_SEC) {
            clock.advance(1_000L)
            bonusHp += manager.tickTendernessWave(canAdvanceProgress = true)
        }

        assertEquals(BoostManager.TENDERNESS_WAVE_BUDGET_HP, bonusHp)
        assertFalse(manager.state.isTendernessWaveActive)

        val pausedManager = BoostManager(config, clock)
        pausedManager.activateBoost(BoostType.TENDERNESS_WAVE)
        pausedManager.setPaused(true)
        clock.advance(10_000L)
        assertEquals(0, pausedManager.tickTendernessWave(canAdvanceProgress = true))
        assertEquals(BoostManager.TENDERNESS_WAVE_DURATION_SEC * 1_000L,
            pausedManager.state.tendernessWaveActiveMillisLeft)
        pausedManager.setPaused(false)
        clock.advance(1_000L)
        assertEquals(BoostManager.TENDERNESS_WAVE_HP_PER_SEC,
            pausedManager.tickTendernessWave(canAdvanceProgress = true))
    }

    @Test
    fun boostDoesNotConsumeTapsWhenGameCannotAdvance() {
        val manager = BoostManager(MonetizationConfig(), FakeClock())
        manager.activateBoost(BoostType.TAP_POWER)
        val before = manager.state

        assertEquals(0, manager.processTap(canAdvanceProgress = false).totalHp)
        assertEquals(before, manager.state)
    }

    @Test
    fun rewardedCallbackIsIdempotentAndDismissalDoesNotApplyReward() {
        val config = MonetizationConfig()
        val boostManager = BoostManager(config, FakeClock())
        val repository = RewardTransactionRepository()
        val frequency = AdFrequencyController(config, FakeClock())
        val rewardManager = RewardManager(repository, boostManager, frequency)

        val dismissedAttempt = rewardManager.startAttempt(BoostType.TAP_POWER)
        assertNotNull(dismissedAttempt)
        rewardManager.onAdDismissed(dismissedAttempt!!.attemptId, dismissedAttempt.boostType)
        assertFalse(boostManager.state.isTapPowerActive)

        val rewardedAttempt = rewardManager.startAttempt(BoostType.TAP_POWER)
        assertNotNull(rewardedAttempt)
        rewardManager.onAdShown(rewardedAttempt!!.attemptId, rewardedAttempt.boostType)
        assertTrue(rewardManager.onRewardEarned(rewardedAttempt!!.attemptId))
        assertFalse(rewardManager.onRewardEarned(rewardedAttempt.attemptId))
        assertTrue(boostManager.state.isTapPowerActive)
        assertEquals(1, repository.snapshotAppliedIds().size)
    }

    @Test
    fun repeatedActivationCannotResetAnActiveBoostBudget() {
        val manager = BoostManager(MonetizationConfig(), FakeClock())
        assertTrue(manager.activateBoost(BoostType.TAP_POWER))
        manager.processTap(canAdvanceProgress = true)
        val tapsLeft = manager.state.tapPowerTapsLeft
        val budgetLeft = manager.state.tapPowerBudgetLeftHp

        assertFalse(manager.activateBoost(BoostType.TAP_POWER))
        assertEquals(tapsLeft, manager.state.tapPowerTapsLeft)
        assertEquals(budgetLeft, manager.state.tapPowerBudgetLeftHp)
    }

    @Test
    fun unconfirmedOrUnknownRewardAttemptCannotGrantBoost() {
        val config = MonetizationConfig()
        val manager = BoostManager(config, FakeClock())
        val repository = RewardTransactionRepository()
        val rewards = RewardManager(repository, manager, AdFrequencyController(config, FakeClock()))
        val attempt = rewards.startAttempt(BoostType.TAP_POWER)
        assertNotNull(attempt)

        assertFalse(rewards.onRewardEarned("unknown-attempt"))
        assertFalse(rewards.onRewardEarned(attempt!!.attemptId))
        rewards.onAdShown(attempt.attemptId, attempt.boostType)
        rewards.onAdDismissed(attempt!!.attemptId, attempt.boostType)
        assertFalse(manager.state.isTapPowerActive)
    }

    @Test
    fun appliedReceiptIsPersistedOnlyAfterBoostStateChanges() {
        val config = MonetizationConfig()
        val manager = BoostManager(config, FakeClock())
        var boostWasActiveWhenReceiptPersisted = false
        val repository = RewardTransactionRepository(
            onPersistAppliedId = { boostWasActiveWhenReceiptPersisted = manager.state.isTapPowerActive }
        )
        val rewards = RewardManager(repository, manager, AdFrequencyController(config, FakeClock()))
        val attempt = rewards.startAttempt(BoostType.TAP_POWER)!!
        rewards.onAdShown(attempt.attemptId, attempt.boostType)

        assertTrue(rewards.onRewardEarned(attempt.attemptId))
        assertTrue(boostWasActiveWhenReceiptPersisted)
    }

    private class FakeClock(var now: Long = 0L) : MonotonicClock {
        override fun elapsedRealtimeMillis(): Long = now
        fun advance(ms: Long) { now += ms }
    }
}
