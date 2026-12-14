package com.studenthelper.app.core.ui.components

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class PhotoEnhancerTest {

    private fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun red(px: Int): Int = (px ushr 16) and 0xFF
    private fun blue(px: Int): Int = px and 0xFF

    @Test
    fun autoLevelsExpandsWashedOutDynamicRange() {
        // Low-contrast image spanning only 85..155
        val pixels = IntArray(200) { i ->
            val v = if (i < 100) 85 else 155
            rgb(v, v, v)
        }

        val enhanced = PhotoEnhanceAlgorithms.applyAutoLevelsAndWhiteBalance(
            pixels = pixels,
            levelStrength = 1.0f,
            whiteBalanceStrength = 0f,
            gamma = 1.0f
        )

        val darkOut = red(enhanced[0])
        val brightOut = red(enhanced[150])
        assertThat(darkOut).isLessThan(20)
        assertThat(brightOut).isGreaterThan(235)
    }

    @Test
    fun whiteBalanceReducesWarmYellowIndoorCast() {
        // Warm yellow cast: high R, low B
        val pixels = IntArray(100) { rgb(180, 150, 100) }
        val balanced = PhotoEnhanceAlgorithms.applyAutoLevelsAndWhiteBalance(
            pixels = pixels,
            levelStrength = 0f,
            whiteBalanceStrength = 1.0f,
            gamma = 1.0f
        )

        val beforeGap = 180 - 100
        val afterGap = red(balanced[0]) - blue(balanced[0])
        assertThat(afterGap).isLessThan(beforeGap)
    }

    @Test
    fun unsharpMaskIncreasesEdgeContrastWithoutAlteringFlatAreas() {
        val w = 7
        val h = 7
        // Flat image stays unchanged
        val flat = IntArray(w * h) { rgb(120, 120, 120) }
        val flatOut = PhotoEnhanceAlgorithms.applyUnsharpMask(flat, w, h, amount = 0.8f)
        assertThat(red(flatOut[3 * w + 3])).isEqualTo(120)

        // Step edge at x = 3 becomes crisper on both sides
        val edge = IntArray(w * h) { idx ->
            val x = idx % w
            val v = if (x < 3) 90 else 150
            rgb(v, v, v)
        }
        val sharpened = PhotoEnhanceAlgorithms.applyUnsharpMask(edge, w, h, amount = 0.8f)
        val leftOfEdge = red(sharpened[3 * w + 2])
        val rightOfEdge = red(sharpened[3 * w + 3])
        assertThat(leftOfEdge).isLessThan(90)
        assertThat(rightOfEdge).isGreaterThan(150)
    }
}
