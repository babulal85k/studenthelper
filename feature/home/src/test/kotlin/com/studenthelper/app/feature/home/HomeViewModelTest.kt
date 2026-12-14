package com.studenthelper.app.feature.home

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.HomeDashboardFeed
import com.studenthelper.app.core.data.HomeRepository
import com.studenthelper.app.core.datastore.UserPreferences
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.network.NetworkMonitor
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
class HomeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val homeRepository = mockk<HomeRepository>()
    private val preferencesDataSource = mockk<UserPreferencesDataSource>()
    private val networkMonitor = mockk<NetworkMonitor>()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        every { preferencesDataSource.userPreferences } returns flowOf(
            UserPreferences(preferredStateCode = "CG")
        )
        every { networkMonitor.isOnline } returns flowOf(false)
        every { homeRepository.observeDashboard("CG") } returns flowOf(HomeDashboardFeed())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `init refresh sets offline and error message when backend unreachable`() = runTest {
        coEvery { homeRepository.refreshDashboard(any()) } returns AppResult.Error("Network unavailable")
        val viewModel = HomeViewModel(homeRepository, preferencesDataSource, networkMonitor)

        viewModel.uiState.test {
            advanceUntilIdle()
            val latest = expectMostRecentItem()
            assertThat(latest.preferredStateCode).isEqualTo("CG")
            assertThat(latest.isOnline).isFalse()
            assertThat(latest.syncErrorMessage).isEqualTo("Network unavailable")
            assertThat(latest.isRefreshing).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `search query updates uiState immediately`() = runTest {
        coEvery { homeRepository.refreshDashboard(any()) } returns AppResult.Success(Unit)
        val viewModel = HomeViewModel(homeRepository, preferencesDataSource, networkMonitor)

        viewModel.onSearchQueryChanged("SSC CGL")
        viewModel.uiState.test {
            advanceUntilIdle()
            val latest = expectMostRecentItem()
            assertThat(latest.searchQuery).isEqualTo("SSC CGL")
            assertThat(latest.syncErrorMessage).isNull()
            cancelAndIgnoreRemainingEvents()
        }
    }
}
