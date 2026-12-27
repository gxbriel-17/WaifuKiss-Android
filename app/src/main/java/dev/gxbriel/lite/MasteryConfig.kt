package dev.gxbriel.lite

internal data class MasteryTier(
    val viewsRequired: Int,
    val multiplierMilli: Int,
    val label: String
)

internal object MasteryConfig {
    val tiers: List<MasteryTier> = listOf(
        MasteryTier(viewsRequired = 10, multiplierMilli = 1250, label = "×1.25"),
        MasteryTier(viewsRequired = 30, multiplierMilli = 1500, label = "×1.50"),
        MasteryTier(viewsRequired = 60, multiplierMilli = 1750, label = "×1.75"),
        MasteryTier(viewsRequired = 100, multiplierMilli = 2000, label = "×2.00")
    )

    fun permanentPowerMilliForViews(views: Int): Int {
        return tiers.lastOrNull { views >= it.viewsRequired }?.multiplierMilli ?: 1000
    }

    fun multiplierLabelForViews(views: Int): String {
        return tiers.lastOrNull { views >= it.viewsRequired }?.label ?: "×1.00"
    }

    fun previousThreshold(views: Int): Int {
        return tiers.lastOrNull { views >= it.viewsRequired }?.viewsRequired ?: 0
    }

    fun nextTier(views: Int): MasteryTier? {
        return tiers.firstOrNull { views < it.viewsRequired }
    }

    fun progressFraction(views: Int): Float {
        val next = nextTier(views) ?: return 1f
        val prev = previousThreshold(views)
        val span = (next.viewsRequired - prev).coerceAtLeast(1)
        return ((views - prev).toFloat() / span.toFloat()).coerceIn(0f, 1f)
    }
}
