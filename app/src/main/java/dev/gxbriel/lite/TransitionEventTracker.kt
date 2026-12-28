package dev.gxbriel.lite

/** At-most-once event emission across callbacks and process restoration. */
class TransitionEventTracker(
    initialKeys: Set<String> = emptySet(),
    private val persistKey: (String) -> Unit = {}
) {
    private val emitted = initialKeys.toMutableSet()

    @Synchronized
    fun track(transitionId: String, event: String, characterId: String, reason: String? = null): Boolean {
        val key = "$transitionId:$event"
        if (!emitted.add(key)) return false
        persistKey(key)
        val params = buildMap<String, Any> {
            put("transition_id", transitionId)
            put("character_id", characterId)
            if (reason != null) put("reason", reason)
            if (event.startsWith("interstitial")) put("ad_format", "interstitial")
        }
        MonetizationAnalytics.track(event, params)
        return true
    }

    @Synchronized
    fun snapshot(): Set<String> = emitted.toSet()
}
