package dev.gxbriel.lite

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameplayGateTest {
    @Test
    fun gameplayMutationsRequireForegroundUnpausedActiveHistory() {
        assertTrue(canAdvanceGameplay(false, false, true, "reika", "reika"))
        assertFalse(canAdvanceGameplay(true, false, true, "reika", "reika"))
        assertFalse(canAdvanceGameplay(false, true, true, "reika", "reika"))
        assertFalse(canAdvanceGameplay(false, false, false, "reika", "reika"))
        assertFalse(canAdvanceGameplay(false, false, true, "satomi", "reika"))
    }
}
