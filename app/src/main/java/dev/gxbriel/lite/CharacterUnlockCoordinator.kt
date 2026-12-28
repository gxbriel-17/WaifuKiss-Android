package dev.gxbriel.lite

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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

/** IDs are stable across catalog reordering. */
data class PendingTransition(
    val transitionId: String,
    val fromCharacterId: String,
    val targetCharacterId: String,
    val state: TransitionState
)

data class PendingTransitionDecodeResult(
    val transition: PendingTransition?,
    val migratedLegacyIndex: Boolean,
    val requiresRecovery: Boolean
)

internal object PendingTransitionCodec {
    fun decode(values: Map<String, Any?>, catalogIds: List<String>): PendingTransitionDecodeResult {
        val id = values["id"] as? String
        val from = values["from"] as? String
        val state = (values["state"] as? String)?.let { runCatching { TransitionState.valueOf(it) }.getOrNull() }
        val storedTargetId = (values["target_character_id"] as? String)?.takeIf { it.isNotBlank() }
        val legacyIndex = (values["target"] as? Number)?.toInt() ?: -1
        val targetId = storedTargetId ?: catalogIds.getOrNull(legacyIndex)
        if (id.isNullOrBlank() || from == null || from !in catalogIds || targetId == null || targetId !in catalogIds || state == null) {
            return PendingTransitionDecodeResult(null, false, true)
        }
        return PendingTransitionDecodeResult(
            PendingTransition(id, from, targetId, state),
            migratedLegacyIndex = storedTargetId == null,
            requiresRecovery = false
        )
    }
}

class CharacterUnlockCoordinator(
    private val config: MonetizationConfig,
    private val frequencyController: AdFrequencyController,
    private val adProvider: AdProvider,
    initialPending: PendingTransition? = null,
    private val onPersistPending: (PendingTransition?) -> Boolean = { true },
    private val eventTracker: TransitionEventTracker = TransitionEventTracker(),
    private val onUnlockExecuted: (PendingTransition) -> Unit
) {
    var pendingTransition by mutableStateOf(initialPending)
        private set

    @Synchronized
    fun restorePendingIfNeeded(isCurrentCharacterCompleted: Boolean = true, currentCharacterId: String? = null): Boolean {
        val pending = pendingTransition ?: return false
        // A pending transition is authoritative. A cold-start UI may still hold an
        // unrelated default character, so never gate restoration on that transient value.
        if (pending.state == TransitionState.AD_SHOWING) {
            return persist(pending.copy(state = TransitionState.AD_REQUIRED))
        }
        if (pending.state == TransitionState.AD_SHOWN_OR_SKIPPED) {
            completeTransition(pending)
            return true
        }
        return true
    }

    @Synchronized
    fun requestUnlock(
        fromCharacterId: String,
        targetCharacterId: String,
        isCurrentCharacterCompleted: Boolean,
        isOnline: Boolean,
        transitionId: String? = null
    ): TransitionState {
        if (!isCurrentCharacterCompleted) return TransitionState.READY_TO_UNLOCK

        val existing = pendingTransition
        if (existing != null && (existing.fromCharacterId != fromCharacterId || existing.targetCharacterId != targetCharacterId)) {
            return existing.state
        }
        if (existing?.state == TransitionState.AD_SHOWING) return TransitionState.AD_SHOWING
        val recoveringInterruptedAd = existing?.state == TransitionState.AD_REQUIRED
        val transition = existing ?: PendingTransition(
            transitionId = transitionId ?: UUID.randomUUID().toString(),
            fromCharacterId = fromCharacterId,
            targetCharacterId = targetCharacterId,
            state = TransitionState.READY_TO_UNLOCK
        )
        if (existing == null && !persist(transition)) return TransitionState.READY_TO_UNLOCK

        eventTracker.track(transition.transitionId, "character_unlock_requested", targetCharacterId)

        if (targetCharacterId in config.freeCharacterIds) {
            eventTracker.track(transition.transitionId, "interstitial_skipped_free_characters", targetCharacterId, "free_character")
            completeTransition(transition)
            return TransitionState.UNLOCKED
        }
        if (!config.adsEnabled) {
            completeTransition(transition)
            return TransitionState.UNLOCKED
        }
        if (!recoveringInterruptedAd && frequencyController.remainingCooldownMillis() > 0L) {
            eventTracker.track(transition.transitionId, "interstitial_skipped_cooldown", targetCharacterId, "cooldown")
            completeTransition(transition)
            return TransitionState.UNLOCKED
        }
        if (!isOnline) {
            val waiting = transition.copy(
                state = if (recoveringInterruptedAd) TransitionState.AD_REQUIRED else TransitionState.WAITING_FOR_NETWORK
            )
            persist(waiting)
            eventTracker.track(transition.transitionId, "interstitial_skipped_offline", targetCharacterId, "offline")
            return waiting.state
        }
        return showRequiredInterstitial(transition)
    }

    private fun showRequiredInterstitial(transition: PendingTransition): TransitionState {
        if (!adProvider.isInterstitialReady()) {
            val required = transition.copy(state = TransitionState.AD_REQUIRED)
            persist(required)
            eventTracker.track(transition.transitionId, "interstitial_skipped_no_fill", transition.targetCharacterId, "no_fill")
            adProvider.preloadInterstitial()
            return required.state
        }

        val showing = transition.copy(state = TransitionState.AD_SHOWING)
        if (!persist(showing)) return TransitionState.AD_REQUIRED
        eventTracker.track(transition.transitionId, "interstitial_requested", transition.targetCharacterId)
        adProvider.showInterstitial(
            characterIndex = config.characterIndexById[transition.targetCharacterId] ?: -1,
            onShown = {
                synchronized(this) {
                    if (pendingTransition?.transitionId != transition.transitionId || pendingTransition?.state != TransitionState.AD_SHOWING) return@synchronized
                    if (eventTracker.track(transition.transitionId, "interstitial_shown", transition.targetCharacterId)) {
                        frequencyController.recordFullscreenAdShown()
                    }
                }
            },
            onDismissed = {
                synchronized(this) {
                    if (pendingTransition?.transitionId != transition.transitionId || pendingTransition?.state != TransitionState.AD_SHOWING) return@synchronized
                    eventTracker.track(transition.transitionId, "interstitial_dismissed", transition.targetCharacterId)
                    completeTransition(transition.copy(state = TransitionState.AD_SHOWN_OR_SKIPPED))
                }
            },
            onFailedToShow = { reason ->
                synchronized(this) {
                    if (pendingTransition?.transitionId != transition.transitionId || pendingTransition?.state != TransitionState.AD_SHOWING) return@synchronized
                    eventTracker.track(transition.transitionId, "interstitial_show_failed", transition.targetCharacterId, reason)
                    persist(transition.copy(state = TransitionState.AD_REQUIRED))
                    adProvider.preloadInterstitial()
                }
            }
        )
        return TransitionState.AD_SHOWING
    }

    @Synchronized
    private fun completeTransition(transition: PendingTransition) {
        if (pendingTransition?.transitionId != transition.transitionId) return
        val completed = transition.copy(state = TransitionState.UNLOCKED)
        if (onPersistPending(completed)) {
            pendingTransition = null
            onUnlockExecuted(completed)
            eventTracker.track(completed.transitionId, "character_unlock_completed", completed.targetCharacterId)
        } else {
            val retry = transition.copy(state = TransitionState.AD_REQUIRED)
            if (!persist(retry)) pendingTransition = retry
        }
    }

    private fun persist(value: PendingTransition): Boolean = onPersistPending(value).also {
        if (it) pendingTransition = value
    }
}
