package dev.gxbriel.lite

import org.junit.Assert.assertEquals
import org.junit.Test

class HpTemplatesTest {
    @Test
    fun recommendedProfilesCoverOneToSevenArtworks() {
        val curve = listOf(100, 160, 210, 250, 285, 315, 340)
        for (count in 1..7) {
            assertEquals(curve.take(count), HpTemplates.resolve(HpTemplates.RECOMMENDED, List(count) { null }))
        }
    }

    @Test
    fun explicitGoalsOverrideOnlyTheirOwnTemplateStages() {
        assertEquals(
            listOf(100, 999, 210, 250),
            HpTemplates.resolve(HpTemplates.RECOMMENDED, listOf(null, 999, null, null))
        )
    }

    @Test
    fun manualGoalsRemainUnboundedByTemplateStageCount() {
        val custom = (1..8).toList()
        assertEquals(custom, HpTemplates.resolve(null, custom.map { it }))
    }

    @Test(expected = IllegalArgumentException::class)
    fun templateRejectsMoreThanSevenStages() {
        HpTemplates.resolve(HpTemplates.RECOMMENDED, List(8) { null })
    }
}
