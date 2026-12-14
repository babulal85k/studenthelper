package com.studenthelper.app.feature.tools.photo

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PhotoStudioViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val imageEngine = mockk<ImageProcessingEngine>()
    private val batchProcessor = mockk<BatchImageProcessor>()
    private val fileExporter = mockk<StudioFileExporter>(relaxed = true)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `applying offline quick preset configures dimensions, KB limits, format and background`() = runTest {
        val vm = PhotoStudioViewModel(imageEngine, batchProcessor, fileExporter)
        val passportPreset = LocalStudioPresets.all.first()

        vm.uiState.test {
            vm.setOperatingMode(StudioOperatingMode.LOCAL_PRESET)
            vm.applyLocalPreset(passportPreset)

            val state = expectMostRecentItem()
            assertThat(state.mode).isEqualTo(StudioOperatingMode.LOCAL_PRESET)
            assertThat(state.widthInput).isEqualTo("200")
            assertThat(state.heightInput).isEqualTo("230")
            assertThat(state.minKbInput).isEqualTo("20")
            assertThat(state.maxKbInput).isEqualTo("50")
            assertThat(state.spec.lockExactDimensions).isTrue()
            assertThat(state.spec.format).isEqualTo(ImageOutputFormat.JPEG)
            assertThat(state.spec.backgroundMode).isEqualTo(BackgroundMode.SOLID_WHITE)
            cancelAndIgnoreRemainingEvents()
        }
    }
}
