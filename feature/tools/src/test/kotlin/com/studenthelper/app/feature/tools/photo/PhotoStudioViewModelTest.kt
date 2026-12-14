package com.studenthelper.app.feature.tools.photo

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.RecruitmentSpecRepository
import com.studenthelper.app.core.model.DocumentCategory
import com.studenthelper.app.core.model.RecruitmentDocumentSpec
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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
    private val specRepository = mockk<RecruitmentSpecRepository>()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { specRepository.observeVerifiedRecruitments() } returns flowOf(emptyList())
        every { specRepository.observeSpecsForRecruitment(any()) } returns flowOf(emptyList())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `selecting recruitment loads official preset spec from repository`() = runTest {
        val officialSpec = RecruitmentDocumentSpec(
            id = "spec-1",
            recruitmentId = "rec-1",
            documentType = DocumentCategory.PHOTOGRAPH,
            label = "Passport Photo (20-50 KB)",
            widthPx = 200,
            heightPx = 230,
            minSizeKb = 20,
            maxSizeKb = 50,
            allowedFormats = listOf("JPG"),
            backgroundRequirement = "White background"
        )
        coEvery { specRepository.refreshSpecsForRecruitment("rec-1") } returns AppResult.Success(listOf(officialSpec))

        val vm = PhotoStudioViewModel(imageEngine, batchProcessor, fileExporter, specRepository)

        vm.uiState.test {
            vm.setOperatingMode(StudioOperatingMode.RECRUITMENT_PRESET)
            vm.selectRecruitment("rec-1")
            advanceUntilIdle()

            val state = expectMostRecentItem()
            assertThat(state.mode).isEqualTo(StudioOperatingMode.RECRUITMENT_PRESET)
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
