package dev.gxbriel.lite

data class ReviewState(
    val attempts: Int = 0,
    val lastAttemptTimestampMs: Long = 0L,
    val lastAttemptCompletedHeroines: Int = 0,
    val activeForegroundMs: Long = 0L,
    val alreadyRated: Boolean = false
)

interface ReviewProvider {
    fun launchReview(
        beforeRequest: () -> Boolean,
        onLaunched: () -> Unit,
        onFinished: () -> Unit,
        onUnavailable: (String) -> Unit,
        onError: (String) -> Unit
    )
}

class ReviewCoordinator(
    private val provider: ReviewProvider,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        const val MAX_ATTEMPTS = 3
        const val FIRST_MIN_HEROINES = 5
        const val FIRST_MIN_STAGES = 15
        const val FIRST_MIN_ACTIVE_MS = 10L * 60L * 1000L
        const val SECOND_COOLDOWN_MS = 14L * 24L * 60L * 60L * 1000L
        const val SECOND_ADDITIONAL_HEROINES = 10
        const val THIRD_COOLDOWN_MS = 30L * 24L * 60L * 60L * 1000L
        const val MIN_SDK_INTERVAL_MS = 24L * 60L * 60L * 1000L
    }

    fun isEligible(
        state: ReviewState,
        completedHeroines: Int,
        unlockedStages: Int,
        isSafeWindow: Boolean
    ): Boolean {
        if (!isSafeWindow || state.alreadyRated || state.attempts >= MAX_ATTEMPTS) return false
        val now = nowMs()
        if (state.lastAttemptTimestampMs > 0L && now - state.lastAttemptTimestampMs < MIN_SDK_INTERVAL_MS) {
            return false
        }
        return when (state.attempts) {
            0 -> completedHeroines >= FIRST_MIN_HEROINES &&
                unlockedStages >= FIRST_MIN_STAGES &&
                state.activeForegroundMs >= FIRST_MIN_ACTIVE_MS
            1 -> (now - state.lastAttemptTimestampMs) >= SECOND_COOLDOWN_MS &&
                (completedHeroines - state.lastAttemptCompletedHeroines) >= SECOND_ADDITIONAL_HEROINES
            2 -> (now - state.lastAttemptTimestampMs) >= THIRD_COOLDOWN_MS
            else -> false
        }
    }

    fun maybeRequestReview(
        state: ReviewState,
        completedHeroines: Int,
        unlockedStages: Int,
        isSafeWindow: Boolean,
        onFlowFinished: () -> Unit = {},
        onStateUpdated: (ReviewState) -> Boolean
    ): Boolean {
        if (!isEligible(state, completedHeroines, unlockedStages, isSafeWindow)) return false
        val attempt = state.attempts + 1
        var finished = false
        var committed = false
        var requesting = false
        var committedState: ReviewState? = null
        fun finish() {
            if (!finished) {
                finished = true
                onFlowFinished()
            }
        }
        try {
            provider.launchReview(
                beforeRequest = {
                    if (finished || requesting) false else {
                        requesting = true
                        val updated = state.copy(
                            attempts = attempt,
                            lastAttemptTimestampMs = nowMs(),
                            lastAttemptCompletedHeroines = completedHeroines
                        )
                        committed = onStateUpdated(updated)
                        if (committed) committedState = updated
                        if (committed) {
                            MonetizationAnalytics.reviewEligible("story_completed", attempt, completedHeroines)
                            MonetizationAnalytics.reviewRequest("story_completed", attempt, completedHeroines)
                        }
                        committed
                    }
                },
                onLaunched = {
                    if (!finished && committed) MonetizationAnalytics.reviewLaunch("story_completed", attempt, completedHeroines)
                },
                onFinished = {
                    if (!finished && committed) MonetizationAnalytics.reviewFlowFinished("completed", attempt, completedHeroines)
                    finish()
                },
                onUnavailable = { reason ->
                    if (!finished) {
                        if (reason == "already_rated" && committed) {
                            committedState?.let { onStateUpdated(it.copy(alreadyRated = true)) }
                        }
                        MonetizationAnalytics.reviewUnavailable(reason, if (committed) attempt else state.attempts, completedHeroines)
                    }
                    finish()
                },
                onError = { reason ->
                    if (!finished) MonetizationAnalytics.reviewError(reason, if (committed) attempt else state.attempts, completedHeroines)
                    finish()
                }
            )
        } catch (_: Exception) {
            finish()
        }
        return true
    }
}
