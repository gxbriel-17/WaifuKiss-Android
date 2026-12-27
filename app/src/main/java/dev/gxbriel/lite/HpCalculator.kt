package dev.gxbriel.lite

import kotlin.math.roundToInt

data class TapCalculationResult(
    val baseHp: Int,
    val tapPowerBonusHp: Int,
    val totalMilliHp: Int = (baseHp + tapPowerBonusHp) * HpCalculator.MILLI_HP_PER_HP
) {
    val totalHp: Int
        get() = baseHp + tapPowerBonusHp
}

data class BoostStateSnapshot(
    val tapPowerTapsLeft: Int = 0,
    val tapPowerBudgetLeftHp: Int = 0,
    val tendernessWaveActiveMillisLeft: Long = 0L,
    val tendernessWaveBudgetLeftHp: Int = 0,
    val tendernessWaveAccumulatedMillis: Long = 0L
) {
    val isTapPowerActive: Boolean
        get() = tapPowerTapsLeft > 0 && tapPowerBudgetLeftHp > 0

    val isTendernessWaveActive: Boolean
        get() = tendernessWaveActiveMillisLeft > 0L && tendernessWaveBudgetLeftHp > 0

    val isOverdriveActive: Boolean
        get() = isTapPowerActive && isTendernessWaveActive

    val tendernessWaveSecondsLeft: Int
        get() = ((tendernessWaveActiveMillisLeft + 999L) / 1000L).toInt().coerceAtLeast(0)
}

object HpCalculator {
    const val MILLI_HP_PER_HP = 1000
    const val MAX_PHYSICAL_TAP_MILLI_HP = 6 * MILLI_HP_PER_HP
    const val TAP_BOOST_BONUS_HP = 2

    fun calculateTap(
        baseTapPower: Int,
        state: BoostStateSnapshot,
        config: MonetizationConfig,
        comboMultiplier: Float = 1.0f,
        baseTapPowerMilli: Int = baseTapPower.coerceAtLeast(1) * MILLI_HP_PER_HP
    ): Pair<TapCalculationResult, BoostStateSnapshot> {
        val safeBase = baseTapPower.coerceAtLeast(1)
        val safeBaseMilli = baseTapPowerMilli.coerceAtLeast(MILLI_HP_PER_HP)
        var next = state

        var tapPowerBonus = 0
        if (next.isTapPowerActive) {
            val perTap = TAP_BOOST_BONUS_HP
            val cappedPerTap = perTap.coerceAtMost(next.tapPowerBudgetLeftHp).coerceAtMost(config.boostBudgetHp)
            tapPowerBonus = cappedPerTap.coerceAtLeast(0)
            val newTaps = (next.tapPowerTapsLeft - 1).coerceAtLeast(0)
            val newBudget = (next.tapPowerBudgetLeftHp - tapPowerBonus).coerceAtLeast(0)
            next = next.copy(
                tapPowerTapsLeft = if (newBudget > 0) newTaps else 0,
                tapPowerBudgetLeftHp = if (newTaps > 0) newBudget else 0
            )
        }

        val comboMilli = (comboMultiplier.coerceAtLeast(1.0f) * MILLI_HP_PER_HP).roundToInt()
        val preComboMilli = safeBaseMilli + tapPowerBonus * MILLI_HP_PER_HP
        val physicalTapMilli = ((preComboMilli.toLong() * comboMilli) / MILLI_HP_PER_HP)
            .toInt()
            .coerceAtMost(MAX_PHYSICAL_TAP_MILLI_HP)

        return TapCalculationResult(
            baseHp = safeBase,
            tapPowerBonusHp = tapPowerBonus,
            totalMilliHp = physicalTapMilli
        ) to next
    }
}
