package dev.gxbriel.lite

/** Optional starting curves for content authors; explicit stage goals always win. */
internal object HpTemplates {
    const val RECOMMENDED = "recommended"

    val curve = listOf(100, 160, 210, 250, 285, 315, 340)
    private val recommendedByStageCount = (1..curve.size).associateWith { curve.take(it) }

    /**
     * Resolve a character's stage goals. With no template every stage must provide a goal,
     * so characters with any number of stages can continue to use fully custom values.
     */
    fun resolve(template: String?, explicitGoals: List<Int?>): List<Int> {
        require(explicitGoals.isNotEmpty()) { "At least one stage is required" }
        val defaults = if (template == null) null else {
            require(template == RECOMMENDED) { "Unknown HP template: $template" }
            recommendedByStageCount[explicitGoals.size]
                ?: throw IllegalArgumentException("The recommended HP template supports 1–7 stages")
        }

        return explicitGoals.mapIndexed { index, explicitGoal ->
            val goal = explicitGoal ?: defaults?.get(index)
                ?: throw IllegalArgumentException("Stage ${index + 1} needs an explicit HP goal")
            require(goal in 1..1_000_000) { "Stage ${index + 1} HP must be between 1 and 1000000" }
            goal
        }
    }
}
