package dev.gxbriel.lite

import dev.gxbriel.lite.artwork.artworkBlurFraction

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FogRevealTest {

    @Test
    fun artworkBlur_staysConstantUntilFogEndsAndClearsAtCompletion() {
        org.junit.Assert.assertEquals(1f, artworkBlurFraction(0f), 0f)
        org.junit.Assert.assertEquals(1f, artworkBlurFraction(0.55f), 0f)
        org.junit.Assert.assertEquals(0.5f, artworkBlurFraction(0.775f), 0.0001f)
        org.junit.Assert.assertEquals(0f, artworkBlurFraction(1f), 0f)
    }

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
