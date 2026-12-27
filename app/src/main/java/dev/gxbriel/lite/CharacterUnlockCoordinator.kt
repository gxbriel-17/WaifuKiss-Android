package dev.gxbriel.lite

import java.util.UUID

enum class TransitionState {
    READY_TO_UNLOCK,
    WAITING_FOR_NETWORK,
    PENDING_AD_DECISION,
    AD_REQUIRED,
    AD_SHOWING,
    AD_SHOWN_OR_SKIPPED,
    UNLOCKED
}

data class PendingTransition(
    val transitionId: String,
    val fromCharacterId: String,
    val targetCharacterIndex: Int,
    val state: TransitionState
)

class CharacterUnlockCoordinator(
    private val config: MonetizationConfig,
    private val frequencyController: AdFrequencyController,
    private val adProvider: AdProvider,
    initialPending: PendingTransition? = null,
    private val onPersistPending: (PendingTransition?) -> Unit = {},
    private val onUnlockExecuted: (targetCharacterIndex: Int) -> Unit
) {
    var pendingTransition: PendingTransition? = initialPending
        private set

    private val completedTransitionIds = LinkedHashSet<String>()

    @Synchronized
    fun restorePendingIfNeeded(isCurrentCharacterCompleted: Boolean, currentCharacterId: String): Boolean {
        val pending = pendingTransition ?: return false
        // A cold launch may initially select the first character while a valid pending
        // transition belongs to a different completed character. Never erase it here.
        if (pending.fromCharacterId != currentCharacterId || !isCurrentCharacterCompleted) {
            return false
        }
        if (pending.state == TransitionState.AD_SHOWING) {
            // The ad may have been interrupted before dismissal. Require a completed show
            // after restart instead of granting the transition from the saved in-flight state.
            val recovered = pending.copy(state = TransitionState.AD_REQUIRED)
            pendingTransition = recovered
            onPersistPending(recovered)
            return true
        }
        if (pending.state == TransitionState.AD_SHOWN_OR_SKIPPED) {
            completeTransition(pending)
            return true
        }
        return false
    }

    @Synchronized
    fun requestUnlock(
        fromCharacterId: String,
        targetCharacterIndex: Int,
        isCurrentCharacterCompleted: Boolean,
        isOnline: Boolean
    ): TransitionState {
        if (!isCurrentCharacterCompleted) {
            return TransitionState.READY_TO_UNLOCK
        }

        val current = pendingTransition
        if (current != null && current.state == TransitionState.AD_SHOWING) {
            return TransitionState.AD_SHOWING
        }

        val recoveringInterruptedAd = current?.let {
            it.fromCharacterId == fromCharacterId &&
                it.targetCharacterIndex == targetCharacterIndex &&
                it.state == TransitionState.AD_REQUIRED
        } == true

        val transition = if (current != null &&
            current.fromCharacterId == fromCharacterId &&
            current.targetCharacterIndex == targetCharacterIndex &&
            !completedTransitionIds.contains(current.transitionId)
        ) {
            current
        } else {
            PendingTransition(
                transitionId = UUID.randomUUID().toString(),
                fromCharacterId = fromCharacterId,
                targetCharacterIndex = targetCharacterIndex,
                state = TransitionState.READY_TO_UNLOCK
            )
        }

        MonetizationAnalytics.characterUnlockRequested(targetCharacterIndex)

        if (targetCharacterIndex < config.freeCharacterCount) {
            MonetizationAnalytics.interstitialSkippedFreeCharacters(targetCharacterIndex)
            completeTransition(transition)
            return TransitionState.UNLOCKED
        }

        if (!recoveringInterruptedAd && !frequencyController.canShowInterstitial(targetCharacterIndex)) {
            MonetizationAnalytics.interstitialSkippedCooldown(targetCharacterIndex)
            completeTransition(transition)
            return TransitionState.UNLOCKED
        }

        if (!isOnline) {
            val waiting = transition.copy(
                state = if (recoveringInterruptedAd) TransitionState.AD_REQUIRED else TransitionState.WAITING_FOR_NETWORK
            )
            pendingTransition = waiting
            onPersistPending(waiting)
            MonetizationAnalytics.interstitialSkippedOffline(targetCharacterIndex)
            return waiting.state
        }

        return showRequiredInterstitial(transition)
    }

    private fun showRequiredInterstitial(transition: PendingTransition): TransitionState {
        if (!config.adsEnabled) {
            completeTransition(transition)
            return TransitionState.UNLOCKED
        }
        if (!adProvider.isInterstitialReady()) {
            val required = transition.copy(state = TransitionState.AD_REQUIRED)
            pendingTransition = required
            onPersistPending(required)
            MonetizationAnalytics.interstitialSkippedNoFill(transition.targetCharacterIndex)
            adProvider.preloadInterstitial()
            return TransitionState.AD_REQUIRED
        }

        val showing = transition.copy(state = TransitionState.AD_SHOWING)
        pendingTransition = showing
        onPersistPending(showing)
        adProvider.showInterstitial(
            characterIndex = transition.targetCharacterIndex,
            onShown = {
                frequencyController.recordFullscreenAdShown()
                MonetizationAnalytics.interstitialShown(transition.targetCharacterIndex)
            },
            onDismissed = {
                MonetizationAnalytics.interstitialDismissed(transition.targetCharacterIndex)
                completeTransition(showing)
            },
            onFailedToShow = { reason ->
                MonetizationAnalytics.interstitialShowFailed(transition.targetCharacterIndex, reason)
                val retry = transition.copy(state = TransitionState.AD_REQUIRED)
                pendingTransition = retry
                onPersistPending(retry)
                adProvider.preloadInterstitial()
            }
        )
        return TransitionState.AD_SHOWING
    }

    @Synchronized
    private fun completeTransition(transition: PendingTransition) {
        if (completedTransitionIds.contains(transition.transitionId)) return
        completedTransitionIds.add(transition.transitionId)
        pendingTransition = null
        onPersistPending(null)
        onUnlockExecuted(transition.targetCharacterIndex)
        MonetizationAnalytics.characterUnlockCompleted(transition.targetCharacterIndex)
    }
}
