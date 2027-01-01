package com.studenthelper.app.core.ui.components

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class LiveSceneObjectDetectorTest {

    @Test
    fun fuseIdentifiesProminentPersonAndTargetsFaceCenter() {
        val face = NormalizedFaceBox(left = 0.30f, top = 0.20f, right = 0.70f, bottom = 0.65f)
        val result = LiveSceneFusionEngine.fuse(
            labels = listOf(
                IdentifiedObjectLabel("Person", 0.94f),
                IdentifiedObjectLabel("Glasses", 0.81f)
            ),
            rawObjects = emptyList(),
            faceBoxes = listOf(face),
            uprightWidth = 480,
            uprightHeight = 640
        )

        assertThat(result.category).isEqualTo(LiveSceneCategory.PERSON)
        assertThat(result.headline).contains("Person")
        assertThat(result.detectedObjects).hasSize(1)
        assertThat(result.detectedObjects.first().isPersonFace).isTrue()
        assertThat(result.primarySubjectCenter?.x).isWithin(0.01f).of(0.50f)
        assertThat(result.primarySubjectCenter?.y).isWithin(0.01f).of(0.425f)
    }

    @Test
    fun fuseIdentifiesDocumentOrIdCardEvenWithTinyFace() {
        val tinyFace = NormalizedFaceBox(left = 0.12f, top = 0.25f, right = 0.24f, bottom = 0.40f)
        val result = LiveSceneFusionEngine.fuse(
            labels = listOf(
                IdentifiedObjectLabel("Paper", 0.92f),
                IdentifiedObjectLabel("Document", 0.87f),
                IdentifiedObjectLabel("Text", 0.83f)
            ),
            rawObjects = listOf(
                DetectedCameraObject(0.08f, 0.15f, 0.92f, 0.85f, "Object", 0.70f)
            ),
            faceBoxes = listOf(tinyFace),
            uprightWidth = 480,
            uprightHeight = 640
        )

        assertThat(result.category).isEqualTo(LiveSceneCategory.DOCUMENT)
        assertThat(result.headline).contains("Document")
        assertThat(result.topLabels.map { it.name }).contains("Paper")
    }

    @Test
    fun fuseIdentifiesEverydayObjectsAndEnrichesGenericBoxLabel() {
        val result = LiveSceneFusionEngine.fuse(
            labels = listOf(
                IdentifiedObjectLabel("Laptop", 0.91f),
                IdentifiedObjectLabel("Keyboard", 0.78f),
                IdentifiedObjectLabel("Room", 0.95f) // generic noise filtered out
            ),
            rawObjects = listOf(
                DetectedCameraObject(0.15f, 0.25f, 0.85f, 0.75f, "Home good", 0.62f)
            ),
            faceBoxes = emptyList(),
            uprightWidth = 480,
            uprightHeight = 640
        )

        assertThat(result.category).isEqualTo(LiveSceneCategory.OBJECT)
        assertThat(result.headline).isEqualTo("Seeing: Laptop")
        assertThat(result.detectedObjects).hasSize(1)
        assertThat(result.detectedObjects.first().label).isEqualTo("Laptop")
        assertThat(result.topLabels.map { it.name }).doesNotContain("Room")
    }

    @Test
    fun mapUprightBoxToPreviewFillCenterHandlesCenterCropAndFrontMirror() {
        val box = DetectedCameraObject(
            left = 0.25f,
            top = 0.25f,
            right = 0.75f,
            bottom = 0.75f,
            label = "Person",
            confidence = 0.95f
        )

        // Square camera 1000x1000 rendered into tall phone 500x1000 (scale = 1.0, offsetX = -250)
        val rearRect = LiveSceneFusionEngine.mapUprightBoxToPreviewFillCenter(
            box = box,
            uprightWidth = 1000,
            uprightHeight = 1000,
            previewWidth = 500f,
            previewHeight = 1000f,
            isFrontCamera = false
        )
        assertThat(rearRect.left).isWithin(0.1f).of(0f)
        assertThat(rearRect.right).isWithin(0.1f).of(500f)
        assertThat(rearRect.top).isWithin(0.1f).of(250f)
        assertThat(rearRect.bottom).isWithin(0.1f).of(750f)

        // Asymmetric box mirrored horizontally on front camera
        val leftBox = box.copy(left = 0.1f, right = 0.3f)
        val frontRect = LiveSceneFusionEngine.mapUprightBoxToPreviewFillCenter(
            box = leftBox,
            uprightWidth = 1000,
            uprightHeight = 1000,
            previewWidth = 1000f,
            previewHeight = 1000f,
            isFrontCamera = true
        )
        assertThat(frontRect.left).isWithin(0.1f).of(700f)
        assertThat(frontRect.right).isWithin(0.1f).of(900f)
    }

    @Test
    fun fuseReportsPreparingModelWhileUnbundledModuleDownloads() {
        val result = LiveSceneFusionEngine.fuse(
            labels = emptyList(),
            rawObjects = emptyList(),
            faceBoxes = emptyList(),
            uprightWidth = 480,
            uprightHeight = 640,
            isModelDownloading = true
        )

        assertThat(result.category).isEqualTo(LiveSceneCategory.SCANNING)
        assertThat(result.headline).contains("Preparing on-device AI model")
    }
}
