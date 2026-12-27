package dev.gxbriel.lite

import org.junit.Assert.assertEquals
import org.junit.Test

class GalleryModelTest {
    private fun char(id: String, stageCount: Int = 3): Character = Character(
        id = id,
        name = "Heroine $id",
        subtitle = "Subtitle $id",
        color = 0xFFFF65A8,
        stages = List(stageCount) { idx ->
            Stage(
                title = "Stage $idx",
                goal = 100,
                art = "art/${id}_$idx.webp"
            )
        }
    )

    @Test
    fun classifyHeroineStatus_handlesAllProgressStates() {
        val c = char("a", stageCount = 3)
        assertEquals(GalleryHeroineStatus.NOT_STARTED, classifyHeroineStatus(c, Progress()))
        assertEquals(GalleryHeroineStatus.IN_PROGRESS, classifyHeroineStatus(c, Progress(taps = 1)))
        assertEquals(GalleryHeroineStatus.IN_PROGRESS, classifyHeroineStatus(c, Progress(fractionalMilliHp = 250)))
        assertEquals(GalleryHeroineStatus.IN_PROGRESS, classifyHeroineStatus(c, Progress(awaitingNext = true)))
        assertEquals(GalleryHeroineStatus.IN_PROGRESS, classifyHeroineStatus(c, Progress(completed = 2)))
        assertEquals(GalleryHeroineStatus.COMPLETED, classifyHeroineStatus(c, Progress(completed = 3)))
        assertEquals(GalleryHeroineStatus.COMPLETED, classifyHeroineStatus(c, Progress(completed = 99)))
        assertEquals(GalleryHeroineStatus.NOT_STARTED, classifyHeroineStatus(c, Progress(completed = -2, taps = -5)))
    }

    @Test
    fun computeGalleryStats_sumsMatchTotal() {
        val chars = listOf(char("1"), char("2"), char("3"), char("4"))
        val progress = mapOf(
            "1" to Progress(completed = 3),
            "2" to Progress(taps = 10),
            "3" to Progress(awaitingNext = true)
        )
        val stats = computeGalleryStats(chars, progress)
        assertEquals(4, stats.total)
        assertEquals(1, stats.completed)
        assertEquals(2, stats.inProgress)
        assertEquals(1, stats.notStarted)
        assertEquals(stats.total, stats.completed + stats.inProgress + stats.notStarted)
    }

    @Test
    fun sortGalleryCharacters_preservesOrderWithinGroupsAndNeverMutatesInput() {
        val c1 = char("1")
        val c2 = char("2")
        val c3 = char("3")
        val c4 = char("4")
        val original = listOf(c1, c2, c3, c4)
        val progress = mapOf(
            "1" to Progress(),
            "2" to Progress(completed = 3),
            "3" to Progress(taps = 5),
            "4" to Progress()
        )

        assertEquals(listOf("1", "2", "3", "4"),
            sortGalleryCharacters(original, progress, GallerySortMode.CATALOG_ORDER).map { it.id })
        assertEquals(listOf("2", "3", "1", "4"),
            sortGalleryCharacters(original, progress, GallerySortMode.COMPLETED_FIRST).map { it.id })
        assertEquals(listOf("3", "2", "1", "4"),
            sortGalleryCharacters(original, progress, GallerySortMode.IN_PROGRESS_FIRST).map { it.id })
        assertEquals(listOf("1", "4", "3", "2"),
            sortGalleryCharacters(original, progress, GallerySortMode.NOT_STARTED_FIRST).map { it.id })
        assertEquals(listOf("1", "2", "3", "4"), original.map { it.id })
    }

    @Test
    fun sortGalleryCharacters_handlesEmptyAndSingleElement() {
        assertEquals(emptyList<Character>(),
            sortGalleryCharacters(emptyList(), emptyMap(), GallerySortMode.COMPLETED_FIRST))
        val single = listOf(char("only"))
        assertEquals(listOf("only"),
            sortGalleryCharacters(single, emptyMap(), GallerySortMode.IN_PROGRESS_FIRST).map { it.id })
    }

    @Test
    fun galleryColumnCount_matchesScreenWidth() {
        assertEquals(2, galleryColumnCount(320))
        assertEquals(3, galleryColumnCount(360))
        assertEquals(3, galleryColumnCount(412))
        assertEquals(4, galleryColumnCount(600))
        assertEquals(4, galleryColumnCount(840))
    }
}
