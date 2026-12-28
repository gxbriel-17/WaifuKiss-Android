package dev.gxbriel.lite

import android.content.Context

/** Migrates only the in-flight stage. All other save namespaces remain untouched. */
internal object HpProgressMigration {
    private val legacyGoals = mapOf(
        1 to listOf(200), 2 to listOf(100, 200), 3 to listOf(100, 200, 300),
        4 to listOf(75, 150, 275, 400), 5 to listOf(50, 125, 250, 400, 625),
        6 to listOf(50, 125, 225, 350, 500, 750),
        7 to listOf(50, 175, 325, 525, 725, 975, 1250)
    )

    internal data class Decision(val grandfatherGoal: Int? = null, val awaitNext: Boolean = false)

    internal fun decide(oldGoal: Int, newGoal: Int, taps: Int, milli: Int, awaiting: Boolean): Decision {
        if (taps <= 0 && milli <= 0 && !awaiting) return Decision()
        if (newGoal > oldGoal) return Decision(grandfatherGoal = oldGoal)
        return Decision(awaitNext = awaiting || taps >= newGoal)
    }

    fun apply(context: Context, catalog: Catalog): Catalog {
        val prefs = context.getSharedPreferences("progress_v1", Context.MODE_PRIVATE)
        if (prefs.getInt("hp_migration_version", 0) < 2) {
            val edit = prefs.edit()
            for (character in catalog.characters) {
                val done = prefs.getInt("${character.id}_done", 0)
                val stage = character.stages.getOrNull(done) ?: continue
                val oldGoal = legacyGoals[character.stages.size]?.getOrNull(done) ?: continue
                val taps = prefs.getInt("${character.id}_taps", 0)
                val decision = decide(oldGoal, stage.goal, taps,
                    prefs.getInt("${character.id}_milli", 0),
                    prefs.getBoolean("${character.id}_awaiting_next", false))
                decision.grandfatherGoal?.let { edit.putInt("${character.id}_hp_goal_$done", it) }
                if (decision.awaitNext) {
                    // The normal explicit proceed action completes the stage and awards milestones.
                    edit.putInt("${character.id}_taps", stage.goal)
                        .putInt("${character.id}_milli", 0)
                        .putBoolean("${character.id}_awaiting_next", true)
                }
            }
            check(edit.putInt("hp_migration_version", 2).commit()) { "Cannot persist HP migration" }
        }
        return catalog.copy(characters = catalog.characters.map { character ->
            character.copy(stages = character.stages.mapIndexed { index, stage ->
                val goal = prefs.getInt("${character.id}_hp_goal_$index", stage.goal)
                stage.copy(goal = goal.coerceIn(1, 1_000_000))
            })
        })
    }
}
