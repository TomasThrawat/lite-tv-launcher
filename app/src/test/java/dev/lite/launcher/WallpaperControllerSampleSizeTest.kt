package dev.lite.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression tests for [WallpaperController.computeSampleSize]. */
class WallpaperControllerSampleSizeTest {

    @Test
    fun sourceSmallerThanScreen_returnsOne() {
        assertEquals(1, WallpaperController.computeSampleSize(800, 600, 1920, 1080))
    }

    @Test
    fun sourceEqualToScreen_returnsOne() {
        assertEquals(1, WallpaperController.computeSampleSize(1920, 1080, 1920, 1080))
    }

    @Test
    fun zeroSizedSource_returnsOne() {
        // Defensive: the helper must handle a rejected source.
        assertEquals(1, WallpaperController.computeSampleSize(0, 0, 1920, 1080))
    }

    @Test
    fun doubleScreenSquare_halvesOnce() {
        assertEquals(2, WallpaperController.computeSampleSize(3840, 2160, 1920, 1080))
    }

    @Test
    fun quadrupleScreenSquare_halvesTwice() {
        assertEquals(4, WallpaperController.computeSampleSize(7680, 4320, 1920, 1080))
    }

    @Test
    fun slightlyOverScreen_halvesOnceToFit() {
        // Halving 2000 × 1100 fits a 1920 × 1080 panel.
        assertEquals(2, WallpaperController.computeSampleSize(2000, 1100, 1920, 1080))
    }

    @Test
    fun panorama_4000x500_on1080p_subsamplesUntilBothAxesFit() {
        // The corrected loop halves while either axis exceeds the screen.
        assertEquals(4, WallpaperController.computeSampleSize(4000, 500, 1920, 1080))
    }

    @Test
    fun extremePanorama_8000x400_on1080p_subsamplesEnoughForWidth() {
        // Three halvings bring the width within 1920.
        assertEquals(8, WallpaperController.computeSampleSize(8000, 400, 1920, 1080))
    }

    @Test
    fun tallPortrait_500x4000_on1080p_subsamplesForHeight() {
        // Two halvings bring the height within 1080.
        assertEquals(4, WallpaperController.computeSampleSize(500, 4000, 1920, 1080))
    }

    @Test
    fun panorama_8000x500_on4kPanel_halvesEnough() {
        // Two halvings bring the width within 3840.
        assertEquals(4, WallpaperController.computeSampleSize(8000, 500, 3840, 2160))
    }

    @Test
    fun hugeSource_on4kPanel_halvesEnough() {
        // Three halvings reduce 16 384 to 2048.
        assertEquals(8, WallpaperController.computeSampleSize(16_384, 16_384, 3840, 2160))
    }

    @Test
    fun resultIsAlwaysAPowerOfTwo() {
        val sizes = intArrayOf(1000, 1500, 2048, 3001, 5555, 8192, 12345, 19999)
        for (srcW in sizes) {
            val s = WallpaperController.computeSampleSize(srcW, 1080, 1920, 1080)
            assertTrue(
                "not power of two: src=" + srcW + " ss=" + s,
                s > 0 && (s and (s - 1)) == 0
            )
        }
    }

    @Test
    fun zeroScreen_capsAtSafetyLimit() {
        // The call must terminate at or below the cap.
        val s = WallpaperController.computeSampleSize(4000, 4000, 0, 0)
        assertTrue("must terminate at or below 0x8000, was " + s, s <= 0x8000)
        assertTrue("must be a positive power of two", s > 0 && (s and (s - 1)) == 0)
    }

    @Test
    fun tinyScreen_capsAtSafetyLimit() {
        // A 1 × 1 screen must also terminate.
        val s = WallpaperController.computeSampleSize(4000, 4000, 1, 1)
        assertTrue("must terminate at or below 0x8000, was " + s, s <= 0x8000)
        assertTrue("must be a positive power of two", s > 0 && (s and (s - 1)) == 0)
    }
}
