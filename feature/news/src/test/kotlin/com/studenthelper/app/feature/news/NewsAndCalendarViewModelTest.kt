package com.studenthelper.app.feature.news

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.ExamCalendarRepository
import com.studenthelper.app.core.data.NewsRepository
import com.studenthelper.app.core.datastore.UserPreferences
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.model.DeadlineReminder
import com.studenthelper.app.core.model.NoticeModuleType
import com.studenthelper.app.core.model.ReminderType
import com.studenthelper.app.core.network.NetworkMonitor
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
class NewsAndCalendarViewModelTest {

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
    fun `NewsViewModel switches notice module and surfaces sync errors`() = runTest {
        val repo = mockk<NewsRepository>()
        val prefs = mockk<UserPreferencesDataSource>()
        val network = mockk<NetworkMonitor>()
        every { prefs.userPreferences } returns flowOf(UserPreferences(preferredStateCode = "CG"))
        every { network.isOnline } returns flowOf(true)
        every { repo.observeNotices(any(), any(), any()) } returns flowOf(emptyList())
        coEvery { repo.refreshNotices(any(), any()) } returns AppResult.Error("Offline")

        val vm = NewsViewModel(repo, prefs, network)
        vm.uiState.test {
            advanceUntilIdle()
            vm.selectModule(NoticeModuleType.RESULT)
            vm.onQueryChanged("UPSC")
            advanceUntilIdle()

            val state = expectMostRecentItem()
            assertThat(state.selectedModule).isEqualTo(NoticeModuleType.RESULT)
            assertThat(state.query).isEqualTo("UPSC")
            assertThat(state.syncError).isEqualTo("Offline")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `ExamCalendarViewModel validates custom reminder date and schedules valid reminder`() = runTest {
        val repo = mockk<ExamCalendarRepository>()
        every { repo.observeDerivedCalendarEvents() } returns flowOf(emptyList())
        every { repo.observeActiveReminders() } returns flowOf(emptyList())
        coEvery { repo.fetchServerCalendarEvents() } returns AppResult.Success(emptyList())
        coEvery {
            repo.scheduleReminder(any(), any(), any(), any(), any(), any())
        } returns DeadlineReminder(
            id = "rem-1",
            title = "UPSC Prelims",
            message = "Exam reminder",
            reminderType = ReminderType.EXAM_DATE,
            triggerAtEpochMs = 1_800_000_000_000L
        )

        val vm = ExamCalendarViewModel(repo)
        vm.uiState.test {
            advanceUntilIdle()
            vm.scheduleCustomReminder("UPSC Prelims", "bad-date", ReminderType.EXAM_DATE)
            advanceUntilIdle()
            assertThat(expectMostRecentItem().errorMessage).contains("YYYY-MM-DD")

            vm.scheduleCustomReminder("UPSC Prelims", "2027-05-24", ReminderType.EXAM_DATE)
            advanceUntilIdle()
            coVerify(exactly = 1) {
                repo.scheduleReminder(null, "UPSC Prelims", any(), ReminderType.EXAM_DATE, any(), 1)
            }
            assertThat(expectMostRecentItem().statusMessage).contains("UPSC Prelims")
            cancelAndIgnoreRemainingEvents()
        }
    }
}
