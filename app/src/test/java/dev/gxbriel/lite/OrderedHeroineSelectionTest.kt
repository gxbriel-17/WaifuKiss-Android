package dev.gxbriel.lite

import org.junit.Assert.assertEquals
import org.junit.Test

class OrderedHeroineSelectionTest {
    private fun char(id: String): Character = Character(
        id = id,
        name = "Heroine $id",
        subtitle = "Subtitle $id",
        color = 0xFFFF65A8,
        stages = listOf(Stage(title = "S1", goal = 100, art = "art/$id.webp"))
    )

    @Test
    fun selectsFirstThreeUnfinishedInCatalogOrder() {
        val catalog = (1..7).map { char(it.toString()) }
        val progress = mutableMapOf("1" to Progress(completed = 1))

        assertEquals(listOf("2", "3", "4"),
            GameStore.selectNextHeroCandidates(catalog, progress, afterId = "1").map { it.id })

        progress["4"] = Progress(completed = 1)
        assertEquals(listOf("2", "3", "5"),
            GameStore.selectNextHeroCandidates(catalog, progress, afterId = "4").map { it.id })

        progress["3"] = Progress(completed = 1)
        assertEquals(listOf("2", "5", "6"),
            GameStore.selectNextHeroCandidates(catalog, progress, afterId = "3").map { it.id })

        progress["5"] = Progress(completed = 1)
        assertEquals(listOf("2", "6", "7"),
            GameStore.selectNextHeroCandidates(catalog, progress, afterId = "5").map { it.id })
    }

    @Test
    fun handlesRemainingLessThanThreeAndZero() {
        val catalog = (1..3).map { char(it.toString()) }
        val progress = mapOf("1" to Progress(completed = 1))
        assertEquals(listOf("2", "3"),
            GameStore.selectNextHeroCandidates(catalog, progress, afterId = "1").map { it.id })

        val allDone = catalog.associate { it.id to Progress(completed = 1) }
        assertEquals(emptyList<String>(),
            GameStore.selectNextHeroCandidates(catalog, allDone, afterId = "3").map { it.id })
    }

    @Test
    fun reorderedCatalogControlsSelectionWithoutDroppingUnselected() {
        val catalog = listOf("4", "2", "1", "3", "5").map(::char)
        val progress = mapOf("4" to Progress(completed = 1))
        assertEquals(listOf("2", "1", "3"), GameStore.selectNextHeroCandidates(catalog, progress, "4").map { it.id })
        assertEquals(listOf("2", "1", "5"), GameStore.selectNextHeroCandidates(catalog,
            progress + ("3" to Progress(completed = 1)), "3").map { it.id })
    }
}
