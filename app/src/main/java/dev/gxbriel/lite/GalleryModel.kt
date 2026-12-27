package dev.gxbriel.lite

enum class GalleryHeroineStatus(val label: String) {
    COMPLETED("Завершена"),
    IN_PROGRESS("В процессе"),
    NOT_STARTED("Не начата")
}

enum class GallerySortMode(val key: String, val label: String) {
    CATALOG_ORDER("order", "По порядку"),
    COMPLETED_FIRST("completed", "Сначала завершённые"),
    IN_PROGRESS_FIRST("in_progress", "Сначала в процессе"),
    NOT_STARTED_FIRST("not_started", "Сначала не начатые");

    companion object {
        fun fromKey(key: String?): GallerySortMode =
            entries.firstOrNull { it.key == key } ?: CATALOG_ORDER
    }
}

data class GalleryStats(
    val total: Int,
    val completed: Int,
    val inProgress: Int,
    val notStarted: Int
) {
    val overallProgress: Float
        get() = if (total <= 0) 0f else completed.toFloat() / total.toFloat()
}

fun galleryColumnCount(widthDp: Int): Int = when {
    widthDp < 360 -> 2
    widthDp < 600 -> 3
    else -> 4
}

fun classifyHeroineStatus(character: Character, rawProgress: Progress): GalleryHeroineStatus {
    val stageCount = character.stages.size
    if (stageCount <= 0) return GalleryHeroineStatus.NOT_STARTED
    val progress = rawProgress.normalized(character.stages)
    return when {
        progress.completed >= stageCount -> GalleryHeroineStatus.COMPLETED
        progress.completed > 0 ||
            progress.taps > 0 ||
            progress.fractionalMilliHp > 0 ||
            progress.awaitingNext -> GalleryHeroineStatus.IN_PROGRESS
        else -> GalleryHeroineStatus.NOT_STARTED
    }
}

fun computeGalleryStats(
    characters: List<Character>,
    progressMap: Map<String, Progress>
): GalleryStats {
    var completed = 0
    var inProgress = 0
    var notStarted = 0
    for (character in characters) {
        val raw = progressMap[character.id] ?: Progress()
        when (classifyHeroineStatus(character, raw)) {
            GalleryHeroineStatus.COMPLETED -> completed++
            GalleryHeroineStatus.IN_PROGRESS -> inProgress++
            GalleryHeroineStatus.NOT_STARTED -> notStarted++
        }
    }
    return GalleryStats(
        total = characters.size,
        completed = completed,
        inProgress = inProgress,
        notStarted = notStarted
    )
}

fun sortGalleryCharacters(
    characters: List<Character>,
    progressMap: Map<String, Progress>,
    sortMode: GallerySortMode
): List<Character> {
    if (sortMode == GallerySortMode.CATALOG_ORDER || characters.size <= 1) {
        return characters.toList()
    }
    val groupPriority: (GalleryHeroineStatus) -> Int = when (sortMode) {
        GallerySortMode.CATALOG_ORDER -> { _ -> 0 }
        GallerySortMode.COMPLETED_FIRST -> { status ->
            when (status) {
                GalleryHeroineStatus.COMPLETED -> 0
                GalleryHeroineStatus.IN_PROGRESS -> 1
                GalleryHeroineStatus.NOT_STARTED -> 2
            }
        }
        GallerySortMode.IN_PROGRESS_FIRST -> { status ->
            when (status) {
                GalleryHeroineStatus.IN_PROGRESS -> 0
                GalleryHeroineStatus.COMPLETED -> 1
                GalleryHeroineStatus.NOT_STARTED -> 2
            }
        }
        GallerySortMode.NOT_STARTED_FIRST -> { status ->
            when (status) {
                GalleryHeroineStatus.NOT_STARTED -> 0
                GalleryHeroineStatus.IN_PROGRESS -> 1
                GalleryHeroineStatus.COMPLETED -> 2
            }
        }
    }
    return characters.withIndex()
        .sortedWith(
            compareBy<IndexedValue<Character>>(
                { indexed ->
                    val raw = progressMap[indexed.value.id] ?: Progress()
                    groupPriority(classifyHeroineStatus(indexed.value, raw))
                },
                { indexed -> indexed.index }
            )
        )
        .map { it.value }
}
