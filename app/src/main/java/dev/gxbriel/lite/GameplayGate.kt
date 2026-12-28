package dev.gxbriel.lite

internal fun canAdvanceGameplay(
    isPaused: Boolean,
    isFullscreenAdShowing: Boolean,
    isAppForeground: Boolean,
    activeCharacterId: String?,
    characterId: String
): Boolean = !isPaused && !isFullscreenAdShowing && isAppForeground &&
    (activeCharacterId == null || activeCharacterId == characterId)
