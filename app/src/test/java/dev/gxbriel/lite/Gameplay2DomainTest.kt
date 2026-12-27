package dev.gxbriel.lite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Gameplay2DomainTest {
    private class TestClock(var nowMs: Long = 10_000L) : MonotonicClock {
        override fun elapsedRealtimeMillis(): Long = nowMs
        fun advance(ms: Long) {
            nowMs += ms
        }
    }

    @Test
    fun milliHpAccumulatesWithoutRoundingAndCapsPhysicalTapAt6Hp() {
        val config = MonetizationConfig()
        val stages = listOf(Stage("S1", 10))
        val p1 = Progress().advanceMilli(stages, 1100L)
        assertEquals(1, p1.taps)
        assertEquals(100, p1.fractionalMilliHp)
        assertEquals(1100L, p1.totalMilliHp)

        // (1 + 2) * 1.3 = 3.9 HP = 3900 milli-HP
        val boostState = BoostStateSnapshot(tapPowerTapsLeft = 10, tapPowerBudgetLeftHp = 20)
        val (calc, nextBoost) = HpCalculator.calculateTap(
            baseTapPower = 1,
            state = boostState,
            config = config,
            comboMultiplier = 1.3f
        )
        assertEquals(3900, calc.totalMilliHp)
        assertEquals(9, nextBoost.tapPowerTapsLeft)

        // (5 + 2) * 1.3 = 9.1 HP -> capped at 6.0 HP (6000 milli-HP)
        val (cappedCalc, _) = HpCalculator.calculateTap(
            baseTapPower = 5,
            state = boostState,
            config = config,
            comboMultiplier = 1.3f
        )
        assertEquals(6000, cappedCalc.totalMilliHp)
    }

    @Test
    fun passiveWaveGrants5HpPerSecFor120SecAndRespectsPauseAndCompletedStage() {
        val clock = TestClock()
        val manager = BoostManager(MonetizationConfig(), clock)
        assertTrue(manager.activateBoost(BoostType.TENDERNESS_WAVE))

        // Paused: no drain, no HP
        manager.setPaused(true)
        clock.advance(5_000L)
        assertEquals(0, manager.tickTendernessWave(canAdvanceProgress = true))
        assertEquals(120_000L, manager.state.tendernessWaveActiveMillisLeft)

        // Completed stage: no drain, no HP
        manager.setPaused(false)
        clock.advance(5_000L)
        assertEquals(0, manager.tickTendernessWave(canAdvanceProgress = false))
        assertEquals(120_000L, manager.state.tendernessWaveActiveMillisLeft)

        // Active gameplay: 120s * 5 HP/s = 600 HP
        var total = 0
        repeat(120) {
            clock.advance(1_000L)
            total += manager.tickTendernessWave(canAdvanceProgress = true)
        }
        assertEquals(600, total)
        assertFalse(manager.state.isTendernessWaveActive)
    }

    @Test
    fun physicalTapsAloneConsume150TapBoostUses() {
        val config = MonetizationConfig()
        val manager = BoostManager(config, TestClock())
        manager.activateBoost(BoostType.TAP_POWER)

        repeat(150) {
            val res = manager.processTap(canAdvanceProgress = true, comboMultiplier = 1.0f)
            assertEquals(3000, res.totalMilliHp)
        }
        assertFalse(manager.state.isTapPowerActive)
        assertEquals(0, manager.state.tapPowerTapsLeft)
    }

    @Test
    fun masteryTiersAndPermanentPowerApplyBeforeComboWithMilliPrecision() {
        assertEquals(1000, GameStore.permanentPowerMilliForViews(0))
        assertEquals(1000, GameStore.permanentPowerMilliForViews(9))
        assertEquals(1250, GameStore.permanentPowerMilliForViews(10))
        assertEquals(1500, GameStore.permanentPowerMilliForViews(30))
        assertEquals(1750, GameStore.permanentPowerMilliForViews(60))
        assertEquals(2000, GameStore.permanentPowerMilliForViews(100))
        assertEquals(2000, GameStore.permanentPowerMilliForViews(150))

        val config = MonetizationConfig()
        val boostState = BoostStateSnapshot(tapPowerTapsLeft = 10, tapPowerBudgetLeftHp = 20)
        // (1.25 + 2.0) * 1.3 = 4.225 HP = 4225 milli-HP
        val (calc, _) = HpCalculator.calculateTap(
            baseTapPower = 1,
            state = boostState,
            config = config,
            comboMultiplier = 1.3f,
            baseTapPowerMilli = GameStore.permanentPowerMilliForViews(10)
        )
        assertEquals(4225, calc.totalMilliHp)
    }

    @Test
    fun nextHeroCandidateSelectionDiversifiesStagesAvoidsRepeatAndExcludesCompletedAndAfterId() {
        fun makeChar(id: String, stageCount: Int) = Character(
            id = id,
            name = id,
            subtitle = "",
            color = 0xFF000000L,
            stages = List(stageCount) { Stage("S$it", 10) }
        )

        val chars = listOf(
            makeChar("c1", 2),
            makeChar("c2", 2),
            makeChar("c3", 3),
            makeChar("c4", 4),
            makeChar("c5", 5),
            makeChar("done", 2)
        )
        val progress = mapOf("done" to Progress(completed = 2))

        val firstPick = GameStore.selectNextHeroCandidates(
            characters = chars,
            progress = progress,
            afterId = "c5",
            priorIds = emptyList(),
            random = kotlin.random.Random(42)
        )
        assertEquals(3, firstPick.size)
        assertTrue(firstPick.none { it.id == "done" || it.id == "c5" })
        assertEquals(3, firstPick.map { it.stages.size }.distinct().size)

        // With c1..c4 unfinished and 3 prior candidates, fresh alternatives are preferred
        val priorIds = firstPick.map { it.id }
        val secondPick = GameStore.selectNextHeroCandidates(
            characters = chars,
            progress = progress,
            afterId = null,
            priorIds = priorIds,
            random = kotlin.random.Random(7)
        )
        assertEquals(3, secondPick.size)
        assertTrue(secondPick.none { it.id == "done" })
        // Remaining 2 fresh (c5 + whichever of c1..c4 wasn't in firstPick) must both be included
        val freshExpected = listOf("c1", "c2", "c3", "c4", "c5").filter { it !in priorIds }
        assertTrue(secondPick.map { it.id }.containsAll(freshExpected))
    }
}
