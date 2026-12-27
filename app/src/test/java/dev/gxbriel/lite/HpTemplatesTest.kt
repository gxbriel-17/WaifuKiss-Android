package dev.gxbriel.lite

import org.junit.Assert.assertEquals
import org.junit.Test

class HpTemplatesTest {
    @Test
    fun recommendedProfilesCoverOneToSixArtworks() {
        val expected = listOf(
            listOf(200),
            listOf(100, 200),
            listOf(100, 200, 300),
            listOf(75, 150, 275, 400),
            listOf(50, 125, 250, 400, 625),
            listOf(50, 125, 225, 350, 500, 750)
        )

        expected.forEachIndexed { index, goals ->
            assertEquals(goals, HpTemplates.resolve(HpTemplates.RECOMMENDED, List(index + 1) { null }))
        }
    }

    @Test
    fun explicitGoalsOverrideOnlyTheirOwnTemplateStages() {
        assertEquals(
            listOf(75, 999, 275, 400),
            HpTemplates.resolve(HpTemplates.RECOMMENDED, listOf(null, 999, null, null))
        )
    }

    @Test
    fun manualGoalsRemainUnboundedByTemplateStageCount() {
        val custom = (1..8).toList()
        assertEquals(custom, HpTemplates.resolve(null, custom.map { it }))
    }

    @Test(expected = IllegalArgumentException::class)
    fun templateRejectsMoreThanSixStages() {
        HpTemplates.resolve(HpTemplates.RECOMMENDED, List(7) { null })
    }
}
