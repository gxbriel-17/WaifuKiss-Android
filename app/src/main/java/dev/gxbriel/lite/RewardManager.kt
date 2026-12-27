package dev.gxbriel.lite

enum class AdSlotState {
    AVAILABLE,
    LOADING,
    READY,
    SHOWING,
    UNAVAILABLE
}

interface AdProvider {
    fun preloadRewarded(type: BoostType)
    fun showRewarded(
        type: BoostType,
        attemptId: String,
        onShown: () -> Unit,
        onRewarded: (attemptId: String) -> Unit,
        onDismissed: (attemptId: String) -> Unit,
        onFailedToShow: (attemptId: String, reason: String) -> Unit
    )
    fun preloadInterstitial()
    fun isInterstitialReady(): Boolean
    fun showInterstitial(
        characterIndex: Int,
        onShown: () -> Unit,
        onDismissed: () -> Unit,
        onFailedToShow: (reason: String) -> Unit
    )
    fun getRewardedState(type: BoostType): AdSlotState
}

class RewardManager(
    private val repository: RewardTransactionRepository,
    private val boostManager: BoostManager,
    private val frequencyController: AdFrequencyController,
    private val onRewardApplied: (BoostType) -> Unit = {}
) {
    @Synchronized
    fun startAttempt(type: BoostType): RewardAttempt? {
        val alreadyActive = when (type) {
            BoostType.TAP_POWER -> boostManager.state.isTapPowerActive
            BoostType.TENDERNESS_WAVE -> boostManager.state.isTendernessWaveActive
        }
        if (alreadyActive) return null
        return repository.createAttempt(type)
    }

    @Synchronized
    fun onAdShown(attemptId: String, type: BoostType) {
        repository.markShowing(attemptId)
        frequencyController.recordRewardedAdShown()
        MonetizationAnalytics.rewardedShown(type)
    }

    @Synchronized
    fun onRewardEarned(attemptId: String): Boolean {
        val attempt = repository.confirmReward(attemptId) ?: return false
        MonetizationAnalytics.rewardedCompleted(attempt.boostType)
        // Apply the benefit before persisting the receipt. The persistence callback writes the
        // active boost state and applied attempt ID together in the same secure snapshot.
        if (!boostManager.activateBoost(attempt.boostType)) return false
        val applied = repository.markApplied(attemptId)
        if (!applied) {
            MonetizationAnalytics.rewardDuplicatePrevented(attempt.boostType)
            return false
        }
        if (attempt.boostType == BoostType.TAP_POWER || attempt.boostType == BoostType.TENDERNESS_WAVE) {
            onRewardApplied(attempt.boostType)
        }
        MonetizationAnalytics.rewardGranted(attempt.boostType)
        return true
    }

    @Synchronized
    fun onAdDismissed(attemptId: String, type: BoostType) {
        repository.markDismissed(attemptId)
        MonetizationAnalytics.rewardedDismissed(type)
    }
}
