package com.studenthelper.app.feature.home

import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.data.RadarRepository
import com.studenthelper.app.core.model.LiveRadarFeed
import com.studenthelper.app.core.model.LiveRadarItem
import com.studenthelper.app.core.model.RadarStatusBadge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiveRadarViewModelTest {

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
    fun `loads radar feed preserving DISCOVERED unverified vs PUBLISHED verified distinction`() = runTest {
        val fakeRepo = object : RadarRepository {
            var lastRequestedState: String? = "UNSET"
            override suspend fun fetchLiveRadar(stateCode: String?): AppResult<LiveRadarFeed> {
                lastRequestedState = stateCode
                return AppResult.Success(
                    LiveRadarFeed(
                        stateFilter = stateCode,
                        latestDiscoveredNotices = listOf(
                            LiveRadarItem(
                                id = "raw-1",
                                title = "CGPSC Notice Discovered",
                                authorityCode = "CGPSC",
                                authorityName = "Chhattisgarh PSC",
                                statusBadge = RadarStatusBadge.DISCOVERED,
                                isOfficiallyVerified = false
                            )
                        ),
                        latestPublishedVacancies = listOf(
                            LiveRadarItem(
                                id = "pub-1",
                                title = "SSC CGL 2026",
                                authorityCode = "SSC",
                                authorityName = "Staff Selection Commission",
                                statusBadge = RadarStatusBadge.PUBLISHED,
                                isOfficiallyVerified = true,
                                vacancyCount = 14582
                            )
                        )
                    )
                )
            }
        }

        val vm = LiveRadarViewModel(fakeRepo)
        advanceUntilIdle()

        val initial = vm.uiState.value
        assertFalse(initial.isLoading)
        assertNotNull(initial.feed)
        assertEquals(RadarStatusBadge.DISCOVERED, initial.feed!!.latestDiscoveredNotices.first().statusBadge)
        assertFalse(initial.feed!!.latestDiscoveredNotices.first().isOfficiallyVerified)
        assertTrue(initial.feed!!.latestPublishedVacancies.first().isOfficiallyVerified)

        vm.selectState("CG")
        advanceUntilIdle()
        assertEquals("CG", fakeRepo.lastRequestedState)
        assertEquals("CG", vm.uiState.value.selectedState)
    }
}
