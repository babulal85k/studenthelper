package com.studenthelper.app.core.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ImageCropGeometryTest {

    @Test
    fun `fitImageRect centers wide image inside square container`() {
        val rect = ImageCropGeometry.fitImageRect(
            containerWidth = 1000f,
            containerHeight = 1000f,
            imageWidth = 2000,
            imageHeight = 1000
        )
        assertEquals(0f, rect.left, 0.01f)
        assertEquals(250f, rect.top, 0.01f)
        assertEquals(1000f, rect.right, 0.01f)
        assertEquals(750f, rect.bottom, 0.01f)
    }

    @Test
    fun `applyAspectRatio produces exact target pixel ratio within bounds`() {
        val imageAspect = 4f / 3f
        val targetAspect = 35f / 45f // Passport
        val fitted = ImageCropGeometry.applyAspectRatio(
            current = CropBounds.FULL,
            targetAspect = targetAspect,
            imageAspect = imageAspect
        )
        assertTrue(fitted.left >= 0f && fitted.right <= 1f)
        assertTrue(fitted.top >= 0f && fitted.bottom <= 1f)
        val actualPixelRatio = (fitted.width * imageAspect) / fitted.height
        assertTrue(abs(actualPixelRatio - targetAspect) < 0.01f)
    }

    @Test
    fun `detectHandle identifies corners, edges, interior move, and outside`() {
        val box = Rect(100f, 100f, 500f, 500f)
        assertEquals(
            CropDragHandle.TOP_LEFT,
            ImageCropGeometry.detectHandle(Offset(105f, 108f), box, 30f)
        )
        assertEquals(
            CropDragHandle.BOTTOM_RIGHT,
            ImageCropGeometry.detectHandle(Offset(495f, 498f), box, 30f)
        )
        assertEquals(
            CropDragHandle.LEFT,
            ImageCropGeometry.detectHandle(Offset(102f, 300f), box, 30f)
        )
        assertEquals(
            CropDragHandle.MOVE,
            ImageCropGeometry.detectHandle(Offset(300f, 300f), box, 30f)
        )
        assertEquals(
            CropDragHandle.NONE,
            ImageCropGeometry.detectHandle(Offset(20f, 20f), box, 30f)
        )
    }

    @Test
    fun `updateBoundsForDrag moves box without exceeding image edges`() {
        val start = CropBounds(0.2f, 0.2f, 0.6f, 0.6f)
        val moved = ImageCropGeometry.updateBoundsForDrag(
            bounds = start,
            handle = CropDragHandle.MOVE,
            dxNorm = 0.8f,
            dyNorm = -0.5f,
            lockedAspect = null,
            imageAspect = 1f
        )
        assertEquals(0.6f, moved.left, 0.001f)
        assertEquals(1.0f, moved.right, 0.001f)
        assertEquals(0.0f, moved.top, 0.001f)
        assertEquals(0.4f, moved.bottom, 0.001f)
    }

    @Test
    fun `updateBoundsForDrag respects locked aspect ratio when resizing corner`() {
        val imageAspect = 1.5f
        val lockedAspect = 1f // Square
        val initial = ImageCropGeometry.applyAspectRatio(CropBounds.FULL, lockedAspect, imageAspect)
        val resized = ImageCropGeometry.updateBoundsForDrag(
            bounds = initial,
            handle = CropDragHandle.BOTTOM_RIGHT,
            dxNorm = -0.15f,
            dyNorm = -0.10f,
            lockedAspect = lockedAspect,
            imageAspect = imageAspect
        )
        val actualPixelRatio = (resized.width * imageAspect) / resized.height
        assertTrue(abs(actualPixelRatio - lockedAspect) < 0.02f)
        assertTrue(resized.width >= ImageCropGeometry.MIN_FRACTION)
        assertTrue(resized.height >= ImageCropGeometry.MIN_FRACTION)
    }
}
