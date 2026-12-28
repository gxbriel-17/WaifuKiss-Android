package dev.gxbriel.lite

import android.os.SystemClock

fun interface MonotonicClock {
    fun elapsedRealtimeMillis(): Long
}

class BoostManager(
    private val config: MonetizationConfig = MonetizationConfig(),
    private val clock: MonotonicClock = MonotonicClock { SystemClock.elapsedRealtime() },
    initialState: BoostStateSnapshot = BoostStateSnapshot(),
    private val onStateChanged: (BoostStateSnapshot) -> Unit = {}
) {
    var state: BoostStateSnapshot = initialState
        private set

    private var isPaused: Boolean = false
    private var lastTickRealtimeMs: Long = clock.elapsedRealtimeMillis()

    @Synchronized
    fun activateBoost(type: BoostType): Boolean {
        val wasOverdrive = state.isOverdriveActive
        val updated = when (type) {
            BoostType.TAP_POWER -> {
                if (state.isTapPowerActive) return false
                state.copy(
                    tapPowerTapsLeft = config.tapPowerMaxTaps,
                    tapPowerBudgetLeftHp = config.boostBudgetHp
                )
            }
            BoostType.TENDERNESS_WAVE -> {
                if (state.isTendernessWaveActive) return false
                lastTickRealtimeMs = clock.elapsedRealtimeMillis()
                state.copy(
                    tendernessWaveActiveMillisLeft = TENDERNESS_WAVE_DURATION_SEC * 1000L,
                    tendernessWaveBudgetLeftHp = TENDERNESS_WAVE_BUDGET_HP,
                    tendernessWaveAccumulatedMillis = 0L
                )
            }
            else -> return false
        }
        state = updated
        MonetizationAnalytics.boostActivated(type)
        if (!wasOverdrive && state.isOverdriveActive) {
            MonetizationAnalytics.overdriveActivated()
        }
        onStateChanged(state)
        return true
    }

    @Synchronized
    fun processTap(
        canAdvanceProgress: Boolean,
        comboMultiplier: Float = 1.0f,
        baseTapPowerMilli: Int = config.baseTapPower.coerceAtLeast(1) * HpCalculator.MILLI_HP_PER_HP
    ): TapCalculationResult {
        if (isPaused || !canAdvanceProgress) {
            return TapCalculationResult(0, 0, 0)
        }
        val previousState = state
        val wasTapPower = state.isTapPowerActive
        val wasOverdrive = state.isOverdriveActive

        val (result, next) = HpCalculator.calculateTap(
            baseTapPower = config.baseTapPower,
            state = state,
            config = config,
            comboMultiplier = comboMultiplier,
            baseTapPowerMilli = baseTapPowerMilli
        )
        state = next

        if (wasTapPower && !state.isTapPowerActive) {
            MonetizationAnalytics.boostCompleted(BoostType.TAP_POWER)
        }
        if (wasOverdrive && !state.isOverdriveActive) {
            MonetizationAnalytics.overdriveCompleted()
        }
        if (next != previousState) onStateChanged(next)
        return result
    }

    @Synchronized
    fun setPaused(paused: Boolean) {
        if (isPaused == paused) return
        if (paused) {
            // Discard elapsed wall time at the boundary. No wave progress is granted
            // after the owning GameStore has entered a paused state.
            lastTickRealtimeMs = clock.elapsedRealtimeMillis()
            isPaused = true
        } else {
            isPaused = false
            lastTickRealtimeMs = clock.elapsedRealtimeMillis()
        }
    }

    @Synchronized
    fun tickTendernessWave(canAdvanceProgress: Boolean): Int {
        val now = clock.elapsedRealtimeMillis()
        if (isPaused || !state.isTendernessWaveActive || !canAdvanceProgress) {
            lastTickRealtimeMs = now
            return 0
        }

        val deltaMs = (now - lastTickRealtimeMs).coerceIn(0L, 2000L)
        lastTickRealtimeMs = now
        if (deltaMs <= 0L) return 0

        val wasActive = state.isTendernessWaveActive
        val wasOverdrive = state.isOverdriveActive

        val usableMs = deltaMs.coerceAtMost(state.tendernessWaveActiveMillisLeft)
        val totalAccMs = state.tendernessWaveAccumulatedMillis + usableMs
        val wholeSeconds = (totalAccMs / 1000L).toInt()
        val remAccMs = totalAccMs % 1000L

        val hpToGrant = (wholeSeconds * TENDERNESS_WAVE_HP_PER_SEC)
            .coerceAtMost(state.tendernessWaveBudgetLeftHp)
            .coerceAtLeast(0)

        val newMillisLeft = (state.tendernessWaveActiveMillisLeft - usableMs).coerceAtLeast(0L)
        val newBudgetLeft = (state.tendernessWaveBudgetLeftHp - hpToGrant).coerceAtLeast(0)

        state = state.copy(
            tendernessWaveActiveMillisLeft = if (newBudgetLeft > 0) newMillisLeft else 0L,
            tendernessWaveBudgetLeftHp = if (newMillisLeft > 0L) newBudgetLeft else 0,
            tendernessWaveAccumulatedMillis = if (newMillisLeft > 0L && newBudgetLeft > 0) remAccMs else 0L
        )

        if (wasActive && !state.isTendernessWaveActive) {
            MonetizationAnalytics.boostCompleted(BoostType.TENDERNESS_WAVE)
        }
        if (wasOverdrive && !state.isOverdriveActive) {
            MonetizationAnalytics.overdriveCompleted()
        }
        if (hpToGrant > 0 || !state.isTendernessWaveActive) {
            onStateChanged(state)
        }
        return hpToGrant
    }

    companion object {
        const val TENDERNESS_WAVE_HP_PER_SEC = 5
        const val TENDERNESS_WAVE_DURATION_SEC = 120
        const val TENDERNESS_WAVE_BUDGET_HP = TENDERNESS_WAVE_HP_PER_SEC * TENDERNESS_WAVE_DURATION_SEC
    }
}
