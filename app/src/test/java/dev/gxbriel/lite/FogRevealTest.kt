package dev.gxbriel.lite

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FogRevealTest {

    @Test
    fun isValidRadialGradientRadius_rejectsZeroNegativeAndNonFinite() {
        assertFalse(isValidRadialGradientRadius(0f))
        assertFalse(isValidRadialGradientRadius(-0f))
        assertFalse(isValidRadialGradientRadius(-1f))
        assertFalse(isValidRadialGradientRadius(Float.NaN))
        assertFalse(isValidRadialGradientRadius(Float.POSITIVE_INFINITY))
        assertFalse(isValidRadialGradientRadius(Float.NEGATIVE_INFINITY))
    }

    @Test
    fun isValidRadialGradientRadius_acceptsPositiveFinite() {
        assertTrue(isValidRadialGradientRadius(0.01f))
        assertTrue(isValidRadialGradientRadius(1f))
        assertTrue(isValidRadialGradientRadius(250f))
    }
}
