package com.studenthelper.app.core.ui.components

import androidx.compose.ui.geometry.Offset
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class CropCornerMagnifierTest {

    @Test
    fun loupeFloatsAboveCornerWhenRoomAvailable() {
        val center = CropMagnifierMath.computeLoupeCenter(
            focusCanvasPos = Offset(400f, 700f),
            canvasWidth = 1000f,
            canvasHeight = 1200f,
            radiusPx = 120f,
            fingerClearancePx = 100f,
            marginPx = 24f
        )

        assertThat(center.x).isWithin(0.1f).of(400f)
        assertThat(center.y).isWithin(0.1f).of(480f) // 700 - 100 - 120
    }

    @Test
    fun loupeFlipsToTopRightWhenDraggingTopLeftNearTopEdge() {
        val center = CropMagnifierMath.computeLoupeCenter(
            focusCanvasPos = Offset(120f, 90f),
            canvasWidth = 1000f,
            canvasHeight = 1200f,
            radiusPx = 120f,
            fingerClearancePx = 100f,
            marginPx = 24f
        )

        // Opposite top-right corner so thumb/finger on top-left never covers the loupe
        assertThat(center.x).isWithin(0.1f).of(856f) // 1000 - 120 - 24
        assertThat(center.y).isWithin(0.1f).of(144f) // 120 + 24
    }

    @Test
    fun loupeFlipsToTopLeftWhenDraggingTopRightNearTopEdge() {
        val center = CropMagnifierMath.computeLoupeCenter(
            focusCanvasPos = Offset(880f, 80f),
            canvasWidth = 1000f,
            canvasHeight = 1200f,
            radiusPx = 120f,
            fingerClearancePx = 100f,
            marginPx = 24f
        )

        // Opposite top-left corner so thumb/finger on top-right never covers the loupe
        assertThat(center.x).isWithin(0.1f).of(144f) // 120 + 24
        assertThat(center.y).isWithin(0.1f).of(144f) // 120 + 24
    }

    @Test
    fun loupeClampsHorizontallyNearLeftAndRightEdges() {
        val leftCenter = CropMagnifierMath.computeLoupeCenter(
            focusCanvasPos = Offset(30f, 800f),
            canvasWidth = 1000f,
            canvasHeight = 1200f,
            radiusPx = 120f,
            fingerClearancePx = 100f,
            marginPx = 24f
        )
        assertThat(leftCenter.x).isWithin(0.1f).of(144f)

        val rightCenter = CropMagnifierMath.computeLoupeCenter(
            focusCanvasPos = Offset(970f, 800f),
            canvasWidth = 1000f,
            canvasHeight = 1200f,
            radiusPx = 120f,
            fingerClearancePx = 100f,
            marginPx = 24f
        )
        assertThat(rightCenter.x).isWithin(0.1f).of(856f)
    }
}
