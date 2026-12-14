package com.studenthelper.app.core.ui.components

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class LiveCameraQualityAnalyzerTest {

    @Test
    fun tooDarkFrameTriggersTorchAssist() {
        val engine = CameraFrameQualityEngine()
        val state = engine.analyzeLumaGrid(width = 240, height = 240) { _, _ -> 28 }

        assertThat(state.hasAnalyzedFrame).isTrue()
        assertThat(state.lightingStatus).isEqualTo(LightingStatus.TOO_DARK)
        assertThat(state.needsTorchAssist).isTrue()
        assertThat(state.isReadyToCapture).isFalse()
    }

    @Test
    fun overexposedFrameReportsGlare() {
        val engine = CameraFrameQualityEngine()
        val state = engine.analyzeLumaGrid(width = 240, height = 240) { _, _ -> 246 }

        assertThat(state.lightingStatus).isEqualTo(LightingStatus.TOO_BRIGHT)
        assertThat(state.isReadyToCapture).isFalse()
    }

    @Test
    fun halfShadowFrameReportsUnevenShadow() {
        val engine = CameraFrameQualityEngine()
        val state = engine.analyzeLumaGrid(width = 240, height = 240) { x, _ ->
            if (x < 120) 70 else 195
        }

        assertThat(state.lightingStatus).isEqualTo(LightingStatus.UNEVEN_SHADOW)
        assertThat(state.quadrantImbalance).isGreaterThan(58f)
    }

    @Test
    fun uniformLowDetailCenterTriggersFocusAssist() {
        val engine = CameraFrameQualityEngine()
        val state = engine.analyzeLumaGrid(width = 240, height = 240) { _, _ -> 145 }

        assertThat(state.lightingStatus).isEqualTo(LightingStatus.GOOD)
        assertThat(state.focusStatus).isEqualTo(FocusStatus.BLURRY)
        assertThat(state.needsFocusAssist).isTrue()
        assertThat(state.isReadyToCapture).isFalse()
    }

    @Test
    fun wellLitSharpSubjectMarksReadyToCapture() {
        val engine = CameraFrameQualityEngine()
        // Crisp high-contrast text/edges on a well-lit ~165-luma background
        val state = engine.analyzeLumaGrid(width = 240, height = 240) { x, y ->
            if (x in 60..180 && y in 60..180 && ((x / 3 + y / 3) % 2 == 0)) 65 else 190
        }

        assertThat(state.lightingStatus).isEqualTo(LightingStatus.GOOD)
        assertThat(state.focusStatus).isEqualTo(FocusStatus.SHARP)
        assertThat(state.isReadyToCapture).isTrue()
        assertThat(state.needsFocusAssist).isFalse()
        assertThat(state.needsTorchAssist).isFalse()
    }

    @Test
    fun largeFrameChangeReportsMoving() {
        val engine = CameraFrameQualityEngine()
        engine.analyzeLumaGrid(width = 240, height = 240) { _, _ -> 110 }
        val second = engine.analyzeLumaGrid(width = 240, height = 240) { _, _ -> 175 }

        assertThat(second.focusStatus).isEqualTo(FocusStatus.MOVING)
        assertThat(second.motionScore).isGreaterThan(16f)
    }

    @Test
    fun mapSensorPointToDisplayRotatesAndMirrorsFrontCamera() {
        val engine = CameraFrameQualityEngine()
        val rear90 = engine.mapSensorPointToDisplay(CropPoint(0.2f, 0.3f), 90, isFrontCamera = false)
        assertThat(rear90.x).isWithin(0.001f).of(0.7f)
        assertThat(rear90.y).isWithin(0.001f).of(0.2f)

        val front90 = engine.mapSensorPointToDisplay(CropPoint(0.2f, 0.3f), 90, isFrontCamera = true)
        assertThat(front90.x).isWithin(0.001f).of(0.3f)
        assertThat(front90.y).isWithin(0.001f).of(0.2f)
    }
}
