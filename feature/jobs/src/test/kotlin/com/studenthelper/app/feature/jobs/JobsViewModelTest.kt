package com.studenthelper.app.feature.jobs

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.RecruitmentFilter
import com.studenthelper.app.core.data.RecruitmentRepository
import com.studenthelper.app.core.datastore.UserPreferences
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.model.AuthorityCategory
import com.studenthelper.app.core.model.Recruitment
import com.studenthelper.app.core.model.VerificationStatus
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
class JobsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val repository = mockk<RecruitmentRepository>()
    private val preferencesDataSource = mockk<UserPreferencesDataSource>()
    private val networkMonitor = mockk<NetworkMonitor>()

    private val sampleRecruitment = Recruitment(
        id = "rec-1",
        referenceNumber = "SSC-CGL-2026",
        title = "Combined Graduate Level Examination",
        authorityId = "auth-ssc",
        authorityName = "Staff Selection Commission",
        authorityCode = "SSC",
        category = AuthorityCategory.SSC,
        stateCodes = listOf("IN"),
        vacancyCount = 1500,
        qualificationSummary = "Bachelor's Degree",
        ageLimitSummary = "18-32 years",
        categoryRelaxationsSummary = "SC/ST 5 yrs, OBC 3 yrs",
        applicationFeeSummary = "₹100 (Women/SC/ST exempt)",
        salarySummary = "Level 4 to Level 8",
        selectionProcedure = listOf("Tier-I CBT", "Tier-II CBT"),
        openingDateIso = "2026-12-01",
        closingDateIso = "2026-12-30",
        examDateIso = "2027-02-15",
        officialNotificationUrl = "https://ssc.gov.in/notice.pdf",
        officialApplicationUrl = "https://ssc.gov.in/apply",
        verificationStatus = VerificationStatus.PUBLISHED,
        lastVerifiedAtIso = "2026-12-10",
        revisionNumber = 1,
        revisionNotes = null,
        isMachineTranslated = false
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { preferencesDataSource.userPreferences } returns flowOf(UserPreferences())
        every { networkMonitor.isOnline } returns flowOf(true)
        every { repository.observeRecruitments(any()) } returns flowOf(listOf(sampleRecruitment))
        every { repository.observeSavedRecruitmentIds() } returns flowOf(setOf("rec-1"))
        coEvery { repository.refreshRecruitments(any(), any()) } returns AppResult.Success(1)
        coEvery { repository.toggleSavedRecruitment(any()) } returns false
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `filter mutations update uiState and clearFilters resets all facets`() = runTest {
        val viewModel = JobsViewModel(repository, preferencesDataSource, networkMonitor)

        viewModel.uiState.test {
            advanceUntilIdle()
            viewModel.applyInitialQuery("SSC")
            viewModel.onStateSelected("MH")
            viewModel.onAuthoritySelected("SSC")
            viewModel.onCategorySelected(AuthorityCategory.SSC)
            viewModel.onQualificationChanged("Graduate")
            viewModel.onAgeInputChanged("25abc")
            viewModel.onDeadlineInputChanged("2026-12-31")
            viewModel.onToggleSavedOnly()
            advanceUntilIdle()

            val filtered = expectMostRecentItem()
            assertThat(filtered.filter).isEqualTo(
                RecruitmentFilter(
                    query = "SSC",
                    stateCode = "MH",
                    authorityCode = "SSC",
                    qualification = "Graduate",
                    category = AuthorityCategory.SSC,
                    age = 25,
                    closingBeforeIso = "2026-12-31",
                    savedOnly = true
                )
            )
            assertThat(filtered.ageInput).isEqualTo("25")
            assertThat(filtered.filter.activeFilterCount).isEqualTo(7)

            viewModel.clearFilters()
            advanceUntilIdle()

            val cleared = expectMostRecentItem()
            assertThat(cleared.filter).isEqualTo(RecruitmentFilter())
            assertThat(cleared.ageInput).isEmpty()
            assertThat(cleared.deadlineInput).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `invalid deadline date does not set closingBeforeIso filter`() = runTest {
        val viewModel = JobsViewModel(repository, preferencesDataSource, networkMonitor)

        viewModel.uiState.test {
            advanceUntilIdle()
            viewModel.onDeadlineInputChanged("2026-12")
            advanceUntilIdle()

            val state = expectMostRecentItem()
            assertThat(state.deadlineInput).isEqualTo("2026-12")
            assertThat(state.filter.closingBeforeIso).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `sync error surfaces in uiState and toggleSaved delegates to repository`() = runTest {
        coEvery { repository.refreshRecruitments(any(), any()) } returns AppResult.Error("Server offline")
        val viewModel = JobsViewModel(repository, preferencesDataSource, networkMonitor)

        viewModel.uiState.test {
            advanceUntilIdle()
            val state = expectMostRecentItem()
            assertThat(state.syncError).isEqualTo("Server offline")
            assertThat(state.recruitments).hasSize(1)
            assertThat(state.savedIds).containsExactly("rec-1")

            viewModel.toggleSaved("rec-1")
            advanceUntilIdle()
            coVerify(exactly = 1) { repository.toggleSavedRecruitment("rec-1") }
            cancelAndIgnoreRemainingEvents()
        }
    }
}
