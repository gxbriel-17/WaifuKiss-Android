package dev.gxbriel.lite

import dev.gxbriel.lite.screens.formatCollectionProgressPercent

import org.junit.Assert.*
import org.junit.Test

class GameTest {
    private val stages = listOf(2, 3, 4, 5, 6).map { Stage("stage", it) }
    @Test fun unlocksNextStageAtGoal() {
        val p = Progress().advance(stages).advance(stages)
        assertEquals(Progress(0, 2, awaitingNext = true), p)
        assertTrue(p.visible(0, stages))
        assertFalse(p.visible(1, stages))
        assertEquals(p, p.advance(stages))
        val next = p.proceedToNextStage(stages)
        assertEquals(Progress(1, 0), next)
        assertTrue(next.visible(1, stages))
        assertFalse(next.visible(2, stages))
    }
    @Test fun bonusCannotSkipMultipleStages() {
        assertEquals(Progress(0, 2, awaitingNext = true), Progress().advance(stages, Int.MAX_VALUE))
    }
    @Test fun completionIsStable() {
        val p = Progress(4, 5).advance(stages)
        assertEquals(Progress(4, 6, awaitingNext = true), p)
        assertEquals(p, p.advance(stages))
        assertEquals(Progress(5, 0), p.proceedToNextStage(stages))
    }
    @Test fun invalidSavedValuesAreClamped() {
        assertEquals(Progress(0, 1), Progress(-3, 100).normalized(stages))
        assertEquals(Progress(5, 0), Progress(200, 50).normalized(stages))
    }
    @Test fun singleArtworkCompletesAtItsOwnGoal() {
        val single = listOf(Stage("one", 100))
        val character = Character("one", "One", "", 0L, single)
        assertEquals(1, character.stages.size)
        assertTrue(Progress().visible(0, single))
        assertEquals(Progress(0, 99), Progress().advance(single, 99))
        val ready = Progress(0, 99).advance(single)
        assertEquals(Progress(0, 100, awaitingNext = true), ready)
        assertTrue(ready.visible(0, single))
        assertEquals(Progress(1, 0), ready.proceedToNextStage(single))
        assertEquals(Progress(1, 0), Progress(1, 0).advance(single))
    }
    @Test fun twoStagesHaveIndependentGoals() {
        val pair = listOf(Stage("first", 50), Stage("second", 150))
        assertFalse(Progress().visible(1, pair))
        val p = Progress().advance(pair, 50)
        assertEquals(Progress(0, 50, awaitingNext = true), p)
        assertTrue(p.visible(0, pair))
        assertFalse(p.visible(1, pair))
        val next = p.proceedToNextStage(pair)
        assertEquals(Progress(1, 0), next)
        assertTrue(next.visible(1, pair))
        assertEquals(Progress(1, 149), next.advance(pair, 149))
        val finalReady = next.advance(pair, 150)
        assertEquals(Progress(1, 150, awaitingNext = true), finalReady)
        assertEquals(Progress(2, 0), finalReady.proceedToNextStage(pair))
    }
    @Test fun manyStagesAndNonMonotonicGoals() {
        val many = List(12) { Stage("stage", 12 - it) }
        val c = Character("many", "Many", "", 0L, many)
        var p = Progress()
        for (stage in c.stages) p = p.advance(many, stage.goal).proceedToNextStage(many)
        assertEquals(Progress(12, 0), p)
        assertTrue(p.visible(11, many))
    }
    @Test(expected = IllegalArgumentException::class)
    fun emptyCharacterRejected() {
        Character("empty", "Empty", "", 0L, emptyList())
    }
    @Test fun invalidAmountDoesNotChangeProgress() {
        assertEquals(Progress(1, 1), Progress(1, 1).advance(stages, -1))
    }
    @Test fun flatCatalogResumesFirstUnfinishedAndSkipsCompleted() {
        val chars = listOf("a", "b", "c").map {
            Character(it, it, "", 0L, listOf(Stage("one", 100)))
        }
        val progress = mapOf("a" to Progress(1, 0), "b" to Progress(0, 12),
            "c" to Progress(1, 0))
        assertEquals("b", nextUnfinished(chars, progress)?.id)
        assertEquals("b", nextUnfinished(chars, progress, "c")?.id)
        assertNull(nextUnfinished(chars, chars.associate { it.id to Progress(1, 0) }))
    }
    @Test fun collectionProgressPercentFormatsWithRussianDecimalComma() {
        assertEquals("0%", formatCollectionProgressPercent(0, 349))
        assertEquals("0%", formatCollectionProgressPercent(0, 0))
        assertEquals("2,9%", formatCollectionProgressPercent(10, 349))
        assertEquals("50%", formatCollectionProgressPercent(175, 350))
        assertEquals("100%", formatCollectionProgressPercent(349, 349))
    }
}
