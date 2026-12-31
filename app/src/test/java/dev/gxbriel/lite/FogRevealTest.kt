package dev.gxbriel.lite

import dev.gxbriel.lite.artwork.artworkBlurFraction
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FogRevealTest {

    @Test
    fun staticFog_opensSpatiallyAndKeepsEndpoints() {
        val checkpoints = listOf(0f, 0.10f, 0.25f, 0.40f, 0.54f, 0.55f, 0.75f, 1f)
        for (cloud in listOf(0.1f, 0.35f, 0.5f, 0.7f, 0.9f)) {
            var previous = 0f
            for (progress in checkpoints) {
                val opening = staticFogOpening(progress, cloud)
                assertTrue(opening in 0f..1f)
                assertTrue(opening >= previous)
                previous = opening
                if (progress == 0f) assertTrue(opening == 0f)
                if (progress >= 0.55f) assertTrue(opening == 1f)
                assertTrue(artworkBlurFraction(progress) == 1f || progress > 0.55f)
            }
        }
        assertTrue(staticFogOpening(0.40f, 0.2f) > staticFogOpening(0.40f, 0.8f))
        assertTrue(artworkBlurFraction(0.75f) in 0f..1f)
        assertTrue(artworkBlurFraction(1f) == 0f)
    }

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
