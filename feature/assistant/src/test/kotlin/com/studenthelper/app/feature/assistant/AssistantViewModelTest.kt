package com.studenthelper.app.feature.assistant

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.AssistantReply
import com.studenthelper.app.core.data.AssistantRepository
import com.studenthelper.app.core.data.RecruitmentRepository
import com.studenthelper.app.core.datastore.UserPreferences
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.model.SupportedLanguage
import com.studenthelper.app.core.network.AssistantCitationDto
import io.mockk.coEvery
import io.mockk.coVerify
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
class AssistantViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `sendMessage appends user and cited assistant turn and clearHistory resets session`() = runTest {
        val repo = mockk<AssistantRepository>(relaxed = true)
        val prefs = mockk<UserPreferencesDataSource>()
        val recRepo = mockk<RecruitmentRepository>()

        every { prefs.userPreferences } returns flowOf(
            UserPreferences(selectedLanguage = SupportedLanguage.HINDI)
        )
        every { recRepo.observeRecruitments(any()) } returns flowOf(emptyList())
        coEvery { repo.ask(any(), any(), any(), any()) } returns AppResult.Success(
            AssistantReply(
                conversationId = "conv-99",
                answer = "Verified SSC closing date is 2026-12-30.",
                verifiedFactsNote = "Grounded in 1 official record.",
                citations = listOf(
                    AssistantCitationDto("SSC CGL 2026", "SSC", "https://ssc.gov.in/notice.pdf")
                )
            )
        )

        val vm = AssistantViewModel(repo, prefs, recRepo)
        vm.uiState.test {
            advanceUntilIdle()
            vm.sendMessage("What is SSC CGL closing date?")
            advanceUntilIdle()

            val state = expectMostRecentItem()
            assertThat(state.conversationId).isEqualTo("conv-99")
            assertThat(state.turns).hasSize(2)
            assertThat(state.turns[1].citations).hasSize(1)
            assertThat(state.turns[1].citations[0].url).isEqualTo("https://ssc.gov.in/notice.pdf")

            vm.clearHistory()
            advanceUntilIdle()
            coVerify(exactly = 1) { repo.clearConversation("conv-99") }
            assertThat(expectMostRecentItem().turns).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }
}
