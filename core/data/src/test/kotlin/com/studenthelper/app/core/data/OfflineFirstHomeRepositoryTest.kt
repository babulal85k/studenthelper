package com.studenthelper.app.core.data

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.database.NewsNoticeDao
import com.studenthelper.app.core.database.NewsNoticeEntity
import com.studenthelper.app.core.database.RecruitmentDao
import com.studenthelper.app.core.database.RecruitmentEntity
import com.studenthelper.app.core.model.AuthorityCategory
import com.studenthelper.app.core.model.NoticeModuleType
import com.studenthelper.app.core.model.PagedResponse
import com.studenthelper.app.core.model.VerificationStatus
import com.studenthelper.app.core.network.ExamSaathiApiService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class OfflineFirstHomeRepositoryTest {

    private val recruitmentDao = mockk<RecruitmentDao>(relaxed = true)
    private val newsNoticeDao = mockk<NewsNoticeDao>(relaxed = true)
    private val apiService = mockk<ExamSaathiApiService>()
    private val dispatcher = UnconfinedTestDispatcher()

    @Test
    fun `observeDashboard filters out unverified recruitments and separates sections`() = runTest {
        every { recruitmentDao.observeAll() } returns flowOf(
            listOf(
                sampleRecruitmentEntity("1", VerificationStatus.PUBLISHED, listOf("IN")),
                sampleRecruitmentEntity("2", VerificationStatus.PENDING_REVIEW, listOf("IN")),
                sampleRecruitmentEntity("3", VerificationStatus.VERIFIED, listOf("MH"))
            )
        )
        every { newsNoticeDao.observeAll() } returns flowOf(
            listOf(
                sampleNoticeEntity("n1", NoticeModuleType.ADMIT_CARD, VerificationStatus.PUBLISHED),
                sampleNoticeEntity("n2", NoticeModuleType.RESULT, VerificationStatus.PUBLISHED),
                sampleNoticeEntity("n3", NoticeModuleType.CURRENT_AFFAIRS, VerificationStatus.DRAFT)
            )
        )

        val repo = OfflineFirstHomeRepository(recruitmentDao, newsNoticeDao, apiService, dispatcher)

        repo.observeDashboard(preferredStateCode = "CG").test {
            val feed = awaitItem()
            assertThat(feed.latestVacancies.map { it.id }).containsExactly("1")
            assertThat(feed.admitCards.map { it.id }).containsExactly("n1")
            assertThat(feed.results.map { it.id }).containsExactly("n2")
            assertThat(feed.currentAffairs).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `refreshDashboard returns AppResult Error when network fails without crashing`() = runTest {
        coEvery { apiService.getRecruitments(any(), any(), any(), any(), any(), any(), any(), any(), any()) } throws IOException("Offline")
        val repo = OfflineFirstHomeRepository(recruitmentDao, newsNoticeDao, apiService, dispatcher)

        val result = repo.refreshDashboard("IN")

        assertThat(result).isInstanceOf(AppResult.Error::class.java)
        coVerify(exactly = 0) { recruitmentDao.upsertAll(any()) }
    }

    @Test
    fun `refreshDashboard persists only verified and published items`() = runTest {
        val unverified = sampleRecruitmentEntity("u1", VerificationStatus.PENDING_REVIEW, listOf("IN")).toDomain()
        val published = sampleRecruitmentEntity("p1", VerificationStatus.PUBLISHED, listOf("IN")).toDomain()
        coEvery {
            apiService.getRecruitments(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns PagedResponse(listOf(unverified, published), page = 1, pageSize = 20, totalCount = 2)
        coEvery {
            apiService.getNews(any(), any(), any(), any())
        } returns PagedResponse(emptyList(), page = 1, pageSize = 30, totalCount = 0)

        val repo = OfflineFirstHomeRepository(recruitmentDao, newsNoticeDao, apiService, dispatcher)
        val result = repo.refreshDashboard("IN")

        assertThat(result).isInstanceOf(AppResult.Success::class.java)
        coVerify(exactly = 1) {
            recruitmentDao.upsertAll(match { it.size == 1 && it.first().id == "p1" })
        }
    }

    private fun sampleRecruitmentEntity(
        id: String,
        status: VerificationStatus,
        states: List<String>
    ) = RecruitmentEntity(
        id = id,
        referenceNumber = "REF-$id",
        title = "Recruitment $id",
        authorityId = "auth-1",
        authorityName = "SSC",
        authorityCode = "SSC",
        category = AuthorityCategory.SSC.name,
        stateCodesJson = "[\"${states.joinToString("\",\"")}\"]",
        vacancyCount = 100,
        qualificationSummary = "Graduate",
        ageLimitSummary = "18-30",
        categoryRelaxationsSummary = null,
        applicationFeeSummary = null,
        salarySummary = null,
        selectionProcedureJson = "[]",
        openingDateIso = "2026-12-01",
        closingDateIso = "2026-12-30",
        examDateIso = null,
        officialNotificationUrl = "https://ssc.gov.in",
        officialApplicationUrl = "https://ssc.gov.in",
        verificationStatus = status.name,
        lastVerifiedAtIso = "2026-12-10",
        revisionNumber = 1,
        revisionNotes = null,
        isMachineTranslated = false,
        cachedAtEpochMs = 0L
    )

    private fun sampleNoticeEntity(
        id: String,
        type: NoticeModuleType,
        status: VerificationStatus
    ) = NewsNoticeEntity(
        id = id,
        type = type.name,
        title = "Notice $id",
        summary = "Summary $id",
        authorityName = "SSC",
        stateCode = "IN",
        sourceUrl = "https://ssc.gov.in",
        publishedAtIso = "2026-12-10",
        retrievedAtIso = "2026-12-10",
        verificationStatus = status.name,
        revisionNumber = 1,
        relatedRecruitmentId = null,
        isMachineTranslated = false
    )
}
