package com.minimalcounter.app

import kotlin.math.abs
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MinimalCounterUnitTest {

    @Test
    fun optimalCountFontSizeSp_matchesExactFluidClamps() {
        // len <= 2: (width * 0.34).coerceIn(108.8, 168)
        assertEquals(108.8f, optimalCountFontSizeSp(0, 320f).value, 0.001f)
        assertEquals(132.6f, optimalCountFontSizeSp(42, 390f).value, 0.001f)
        assertEquals(168.0f, optimalCountFontSizeSp(99, 600f).value, 0.001f)

        // len == 3: (width * 0.26).coerceIn(86.4, 131.2)
        assertEquals(86.4f, optimalCountFontSizeSp(100, 320f).value, 0.001f)
        assertEquals(101.4f, optimalCountFontSizeSp(256, 390f).value, 0.001f)
        assertEquals(131.2f, optimalCountFontSizeSp(999, 600f).value, 0.001f)

        // len == 4: (width * 0.20).coerceIn(67.2, 102.4)
        assertEquals(67.2f, optimalCountFontSizeSp(1000, 320f).value, 0.001f)
        assertEquals(78.0f, optimalCountFontSizeSp(2027, 390f).value, 0.001f)
        assertEquals(102.4f, optimalCountFontSizeSp(9999, 600f).value, 0.001f)

        // len >= 5: (width * 0.15).coerceIn(51.2, 76.8)
        assertEquals(51.2f, optimalCountFontSizeSp(10000, 320f).value, 0.001f)
        assertEquals(58.5f, optimalCountFontSizeSp(123456, 390f).value, 0.001f)
        assertEquals(76.8f, optimalCountFontSizeSp(999999, 600f).value, 0.001f)
    }

    @Test
    fun computeEmergeState_matchesExactCubicEaseOutAndOpacityRamp() {
        val atStart = computeEmergeState(0f)
        assertEquals(28f, atStart.translationYDp, 0.001f)
        assertEquals(0.92f, atStart.scale, 0.001f)
        assertEquals(0f, atStart.alpha, 0.001f)

        val atEmergeStart = computeEmergeState(0.12f)
        assertEquals(28f, atEmergeStart.translationYDp, 0.001f)
        assertEquals(0.92f, atEmergeStart.scale, 0.001f)
        assertEquals(0f, atEmergeStart.alpha, 0.001f)

        val atAlphaStart = computeEmergeState(0.18f)
        val expectedEmerge18 = 1f - (1f - ((0.18f - 0.12f) / 0.72f)).pow(3)
        assertEquals((1f - expectedEmerge18) * 28f, atAlphaStart.translationYDp, 0.001f)
        assertEquals(0.92f + expectedEmerge18 * 0.08f, atAlphaStart.scale, 0.001f)
        assertEquals(0f, atAlphaStart.alpha, 0.001f)

        val atMid = computeEmergeState(0.48f)
        val expectedEmerge48 = 1f - (1f - 0.5f).pow(3)
        assertEquals((1f - expectedEmerge48) * 28f, atMid.translationYDp, 0.001f)
        assertEquals(0.92f + expectedEmerge48 * 0.08f, atMid.scale, 0.001f)
        assertEquals((0.48f - 0.18f) / 0.42f, atMid.alpha, 0.001f)

        val atAlphaFull = computeEmergeState(0.60f)
        assertEquals(1f, atAlphaFull.alpha, 0.001f)
        assertTrue(atAlphaFull.translationYDp in 0f..28f)
        assertTrue(atAlphaFull.scale in 0.92f..1f)

        val atEmergeComplete = computeEmergeState(0.84f)
        assertEquals(0f, atEmergeComplete.translationYDp, 0.001f)
        assertEquals(1f, atEmergeComplete.scale, 0.001f)
        assertEquals(1f, atEmergeComplete.alpha, 0.001f)

        val atEnd = computeEmergeState(1f)
        assertEquals(0f, atEnd.translationYDp, 0.001f)
        assertEquals(1f, atEnd.scale, 0.001f)
        assertEquals(1f, atEnd.alpha, 0.001f)
    }

    @Test
    fun synthesizeSineTonePcm_matchesCueTableLengthsEnvelopeAndNoClipping() {
        val sampleRate = 44100
        val cues = listOf(
            Triple(260f, 40, 0.025f),  // hold start
            Triple(362f, 40, 0.028f),  // hold second 1
            Triple(572f, 40, 0.028f),  // hold second 6
            Triple(660f, 70, 0.038f),  // hold complete note 1
            Triple(880f, 100, 0.035f), // hold complete note 2
            Triple(740f, 90, 0.040f),  // confirm tap
            Triple(240f, 45, 0.025f),  // cancel tap / scrim
            Triple(280f, 40, 0.025f),  // back button tap
        )

        for ((freq, durationMs, gainPeak) in cues) {
            val pcm = synthesizeSineTonePcm(
                frequencyHz = freq,
                durationMs = durationMs,
                gainPeak = gainPeak,
                sampleRate = sampleRate,
            )
            val toneSamples = (sampleRate * durationMs) / 1000
            val silenceSamples = sampleRate / 100
            assertEquals(toneSamples + silenceSamples, pcm.size)

            val maxAbs = pcm.maxOf { abs(it.toInt()) }
            assertTrue("Expected audible signal for ($freq, $durationMs, $gainPeak)", maxAbs > 0)
            assertTrue("Expected no clipping for ($freq, $durationMs, $gainPeak)", maxAbs < Short.MAX_VALUE)

            // Trailing 10ms silence must be zero.
            for (i in toneSamples until pcm.size) {
                assertEquals(0, pcm[i].toInt())
            }

            // Envelope must rise from near-zero at start, peak around 6ms, and decay near-zero at end.
            val attackPeakIndex = (sampleRate * 0.006).toInt()
            val startWindowPeak = (0 until 20).maxOf { abs(pcm[it].toInt()) }
            val attackWindowPeak = ((attackPeakIndex - 80).coerceAtLeast(0)..(attackPeakIndex + 80).coerceAtMost(toneSamples - 1))
                .maxOf { abs(pcm[it].toInt()) }
            val endWindowPeak = ((toneSamples - 80).coerceAtLeast(0) until toneSamples)
                .maxOf { abs(pcm[it].toInt()) }

            assertTrue("Attack peak should exceed start window", attackWindowPeak > startWindowPeak * 5)
            assertTrue("Attack peak should exceed tail window", attackWindowPeak > endWindowPeak * 5)
        }
    }
}
