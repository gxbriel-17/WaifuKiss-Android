package dev.gxbriel.lite

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingTransitionCodecTest {
    @Test
    fun migratesLegacyIndexAndWritesStableTargetId() {
        val result = PendingTransitionCodec.decode(
            mapOf("id" to "t-legacy", "from" to "reika", "target" to 2, "state" to "AD_REQUIRED"),
            listOf("reika", "satomi", "mizuki", "hina")
        )
        assertEquals("mizuki", result.transition?.targetCharacterId)
        assertTrue(result.migratedLegacyIndex)
        assertFalse(result.requiresRecovery)
    }

    @Test
    fun stableTargetIdSurvivesCatalogReorderingAndUnknownLegacyIndexIsPreservedForRecovery() {
        val reordered = PendingTransitionCodec.decode(
            mapOf("id" to "t-id", "from" to "reika", "target_character_id" to "mizuki", "target" to 0, "state" to "WAITING_FOR_NETWORK"),
            listOf("mizuki", "reika", "satomi")
        )
        assertEquals("mizuki", reordered.transition?.targetCharacterId)
        assertFalse(reordered.migratedLegacyIndex)

        val unknown = PendingTransitionCodec.decode(
            mapOf("id" to "t-unknown", "from" to "reika", "target" to 99, "state" to "AD_REQUIRED"),
            listOf("reika", "satomi")
        )
        assertTrue(unknown.requiresRecovery)
        assertEquals(null, unknown.transition)
    }
}
