package com.studenthelper.app.core.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SmartImageDetectorTest {

    @Test
    fun `detectFromArgbPixels finds rectangular paper document on dark desk`() {
        val w = 160
        val h = 200
        val pixels = IntArray(w * h)
        // Dark wooden desk background RGB(55, 42, 32)
        val desk = (0xFF shl 24) or (55 shl 16) or (42 shl 8) or 32
        // Bright white certificate sheet RGB(242, 244, 240)
        val paper = (0xFF shl 24) or (242 shl 16) or (244 shl 8) or 240
        val ink = (0xFF shl 24) or (25 shl 16) or (25 shl 8) or 30

        pixels.fill(desk)
        val left = 24
        val right = 136
        val top = 30
        val bottom = 170
        for (y in top..bottom) {
            for (x in left..right) {
                pixels[y * w + x] = paper
            }
        }
        // Add horizontal text lines inside the paper
        for (row in listOf(55, 75, 95, 115, 135)) {
            for (x in (left + 12)..(right - 12)) {
                pixels[row * w + x] = ink
            }
        }

        val result = DocumentBoundaryDetector.detectFromArgbPixels(pixels, w, h)
        assertNotNull(result.quad)
        assertTrue(result.hasStrongBoundary)
        val q = result.quad!!
        assertEquals(left.toFloat() / (w - 1), q.topLeft.x, 0.04f)
        assertEquals(top.toFloat() / (h - 1), q.topLeft.y, 0.04f)
        assertEquals(right.toFloat() / (w - 1), q.bottomRight.x, 0.04f)
        assertEquals(bottom.toFloat() / (h - 1), q.bottomRight.y, 0.04f)
    }

    @Test
    fun `classify identifies prominent face as PERSON_PHOTO with passport framing`() {
        val face = NormalizedFaceBox(left = 0.34f, top = 0.22f, right = 0.66f, bottom = 0.56f)
        val noDoc = DocumentBoundaryResult(
            quad = null,
            confidence = 0f,
            paperPixelFraction = 0.10f,
            hasStrongBoundary = false
        )

        val analysis = SmartImageClassifier.classify(
            faces = listOf(face),
            docResult = noDoc,
            imageAspect = 0.75f
        )

        assertEquals(DetectedImageType.PERSON_PHOTO, analysis.detectedType)
        assertTrue(analysis.suggestedPersonBounds.left < face.left)
        assertTrue(analysis.suggestedPersonBounds.right > face.right)
        assertTrue(analysis.suggestedPersonBounds.top < face.top)
        assertTrue(analysis.suggestedPersonBounds.bottom > face.bottom)
        val pixelRatio = (analysis.suggestedPersonBounds.width * 0.75f) / analysis.suggestedPersonBounds.height
        assertTrue(abs(pixelRatio - (35f / 45f)) < 0.08f)
    }

    @Test
    fun `classify keeps ID or Admit card with tiny passport photo as DOCUMENT`() {
        // Small 2% face box in the corner of an Aadhaar / Admit card
        val tinyCardFace = NormalizedFaceBox(left = 0.14f, top = 0.28f, right = 0.26f, bottom = 0.44f)
        val cardQuad = CropQuad(
            topLeft = CropPoint(0.08f, 0.18f),
            topRight = CropPoint(0.92f, 0.20f),
            bottomRight = CropPoint(0.90f, 0.80f),
            bottomLeft = CropPoint(0.10f, 0.78f)
        )
        val docResult = DocumentBoundaryResult(
            quad = cardQuad,
            confidence = 0.86f,
            paperPixelFraction = 0.55f,
            hasStrongBoundary = true
        )

        val analysis = SmartImageClassifier.classify(
            faces = listOf(tinyCardFace),
            docResult = docResult,
            imageAspect = 1.33f
        )

        assertEquals(DetectedImageType.DOCUMENT, analysis.detectedType)
        assertEquals(cardQuad, analysis.suggestedQuad)
        assertTrue(analysis.documentBoundaryFound)
    }

    @Test
    fun `detectQuadHandle and updateQuadForDrag allow independent free corner dragging`() {
        val imageRect = Rect(0f, 0f, 1000f, 1000f)
        val quad = CropQuad(
            topLeft = CropPoint(0.1f, 0.1f),
            topRight = CropPoint(0.9f, 0.1f),
            bottomRight = CropPoint(0.9f, 0.9f),
            bottomLeft = CropPoint(0.1f, 0.9f)
        )

        val handle = ImageCropGeometry.detectQuadHandle(
            touch = Offset(104f, 96f),
            quad = quad,
            imageRect = imageRect,
            touchRadiusPx = 36f
        )
        assertEquals(CropDragHandle.TOP_LEFT, handle)

        val moved = ImageCropGeometry.updateQuadForDrag(
            quad = quad,
            handle = handle,
            dxNorm = 0.12f,
            dyNorm = 0.08f
        )
        assertEquals(0.22f, moved.topLeft.x, 0.001f)
        assertEquals(0.18f, moved.topLeft.y, 0.001f)
        // Other 3 corners remain unchanged
        assertEquals(0.9f, moved.topRight.x, 0.001f)
        assertEquals(0.1f, moved.topRight.y, 0.001f)
        assertEquals(0.1f, moved.bottomLeft.x, 0.001f)
        assertEquals(0.9f, moved.bottomLeft.y, 0.001f)
    }
}
