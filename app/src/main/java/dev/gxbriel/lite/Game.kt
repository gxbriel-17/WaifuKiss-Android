package dev.gxbriel.lite

data class Stage(val title: String, val goal: Int, val art: String? = null) {
    init { require(goal in 1..1_000_000) }
}
data class Character(val id: String, val name: String, val subtitle: String,
                     val color: Long, val stages: List<Stage>) {
    init { require(stages.isNotEmpty()); require(id.matches(Regex("[a-z0-9_-]+"))) }
}
data class Progress(
    val completed: Int = 0,
    val taps: Int = 0,
    val awaitingNext: Boolean = false,
    val fractionalMilliHp: Int = 0
) {
    val totalMilliHp: Long
        get() = taps.toLong() * 1000L + fractionalMilliHp.coerceIn(0, 999)

    fun normalized(stages: List<Stage>): Progress {
        val done = completed.coerceIn(0, stages.size)
        return if (done == stages.size) Progress(done, 0, false, 0)
        else if (awaitingNext) Progress(done, stages[done].goal, true, 0)
        else Progress(done, taps.coerceIn(0, stages[done].goal - 1), false, fractionalMilliHp.coerceIn(0, 999))
    }

    fun advance(stages: List<Stage>, amount: Int = 1): Progress =
        advanceMilli(stages, amount.toLong() * 1000L)

    fun advanceMilli(stages: List<Stage>, amountMilli: Long): Progress {
        val p = normalized(stages)
        if (amountMilli <= 0L || p.completed == stages.size || p.awaitingNext) return p
        val sumMilli = p.totalMilliHp + amountMilli
        val goalMilli = stages[p.completed].goal.toLong() * 1000L
        return if (sumMilli >= goalMilli) Progress(p.completed, stages[p.completed].goal, true, 0)
        else p.copy(taps = (sumMilli / 1000L).toInt(), fractionalMilliHp = (sumMilli % 1000L).toInt())
    }

    fun proceedToNextStage(stages: List<Stage>): Progress {
        val p = normalized(stages)
        return if (p.awaitingNext) Progress(p.completed + 1, 0, false, 0).normalized(stages) else p
    }
    fun visible(stage: Int, stages: List<Stage>): Boolean {
        val p = normalized(stages)
        return stage in stages.indices &&
            (stage <= p.completed || (p.awaitingNext && stage == p.completed))
    }
}

/** Flat catalog order, with wraparound for unfinished entries from older saves. */
fun nextUnfinished(characters: List<Character>, progress: Map<String, Progress>,
                   afterId: String? = null): Character? {
    val start = characters.indexOfFirst { it.id == afterId } + 1
    return characters.drop(start).plus(characters.take(start)).firstOrNull { c ->
        (progress[c.id] ?: Progress()).normalized(c.stages).completed < c.stages.size
    }
}
