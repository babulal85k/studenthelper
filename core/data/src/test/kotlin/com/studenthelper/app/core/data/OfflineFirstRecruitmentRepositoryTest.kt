package com.studenthelper.app.core.data

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.database.RecruitmentDao
import com.studenthelper.app.core.database.RecruitmentEntity
import com.studenthelper.app.core.database.SavedRecruitmentDao
import com.studenthelper.app.core.database.SavedRecruitmentEntity
import com.studenthelper.app.core.model.AuthorityCategory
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
class OfflineFirstRecruitmentRepositoryTest {

    private val recruitmentDao = mockk<RecruitmentDao>(relaxed = true)
    private val savedDao = mockk<SavedRecruitmentDao>(relaxed = true)
    private val apiService = mockk<ExamSaathiApiService>()
    private val dispatcher = UnconfinedTestDispatcher()

    private fun createRepo() = OfflineFirstRecruitmentRepository(
        recruitmentDao = recruitmentDao,
        savedDao = savedDao,
        apiService = apiService,
        ioDispatcher = dispatcher
    )

    @Test
    fun `observeRecruitments enforces verified gate and applies multi-facet filters`() = runTest {
        every { recruitmentDao.observeAll() } returns flowOf(
            listOf(
                sampleEntity(
                    id = "ssc-1",
                    authorityCode = "SSC",
                    category = AuthorityCategory.SSC,
                    states = listOf("IN"),
                    qualification = "Bachelor Degree",
                    ageLimit = "18-30 years",
                    closingDate = "2026-12-20",
                    status = VerificationStatus.PUBLISHED
                ),
                sampleEntity(
                    id = "cgpsc-1",
                    authorityCode = "CGPSC",
                    category = AuthorityCategory.STATE_PSC,
                    states = listOf("CG"),
                    qualification = "Graduate",
                    ageLimit = "21 to 35",
                    closingDate = "2026-12-25",
                    status = VerificationStatus.VERIFIED
                ),
                sampleEntity(
                    id = "draft-1",
                    authorityCode = "SSC",
                    category = AuthorityCategory.SSC,
                    states = listOf("IN"),
                    qualification = "Bachelor Degree",
                    ageLimit = "18-30 years",
                    closingDate = "2026-12-20",
                    status = VerificationStatus.PENDING_REVIEW
                )
            )
        )
        every { savedDao.observeAll() } returns flowOf(
            listOf(
                SavedRecruitmentEntity(
                    recruitmentId = "cgpsc-1",
                    savedAtEpochMs = 100L,
                    applicationStatus = "SAVED",
                    notes = null
                )
            )
        )

        val repo = createRepo()

        // State CG matches both All-India (IN) and CG, excludes draft-1
        repo.observeRecruitments(RecruitmentFilter(stateCode = "CG")).test {
            assertThat(awaitItem().map { it.id }).containsExactly("ssc-1", "cgpsc-1")
            cancelAndIgnoreRemainingEvents()
        }

        // Age 33 excludes ssc-1 (18-30) and matches cgpsc-1 (21-35)
        repo.observeRecruitments(RecruitmentFilter(age = 33)).test {
            assertThat(awaitItem().map { it.id }).containsExactly("cgpsc-1")
            cancelAndIgnoreRemainingEvents()
        }

        // Deadline before 2026-12-22 matches only ssc-1
        repo.observeRecruitments(RecruitmentFilter(closingBeforeIso = "2026-12-22")).test {
            assertThat(awaitItem().map { it.id }).containsExactly("ssc-1")
            cancelAndIgnoreRemainingEvents()
        }

        // Saved only matches only cgpsc-1
        repo.observeRecruitments(RecruitmentFilter(savedOnly = true)).test {
            assertThat(awaitItem().map { it.id }).containsExactly("cgpsc-1")
            cancelAndIgnoreRemainingEvents()
        }

        // Qualification + authority filter
        repo.observeRecruitments(
            RecruitmentFilter(authorityCode = "SSC", qualification = "bachelor")
        ).test {
            assertThat(awaitItem().map { it.id }).containsExactly("ssc-1")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `parseAgeBounds parses hyphen, en-dash, and word formats safely`() {
        val repo = createRepo()
        assertThat(repo.parseAgeBounds("18-30 years")).isEqualTo(18 to 30)
        assertThat(repo.parseAgeBounds("21–35")).isEqualTo(21 to 35)
        assertThat(repo.parseAgeBounds("20 to 28 yrs")).isEqualTo(20 to 28)
        assertThat(repo.parseAgeBounds("35-20")).isNull()
        assertThat(repo.parseAgeBounds("As per notification")).isNull()
        assertThat(repo.parseAgeBounds(null)).isNull()
    }

    @Test
    fun `refreshRecruitments persists only verified items and handles errors gracefully`() = runTest {
        val published = sampleEntity(
            id = "pub-1",
            authorityCode = "RRB",
            category = AuthorityCategory.RRB,
            states = listOf("IN"),
            qualification = "12th Pass",
            ageLimit = "18-33",
            closingDate = "2026-12-30",
            status = VerificationStatus.PUBLISHED
        ).toDomain()
        val unverified = published.copy(id = "raw-1", verificationStatus = VerificationStatus.EXTRACTED)

        coEvery {
            apiService.getRecruitments(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } returns PagedResponse(listOf(published, unverified), page = 1, pageSize = 30, totalCount = 2)

        val repo = createRepo()
        val ok = repo.refreshRecruitments(RecruitmentFilter(query = "RRB"))
        assertThat(ok).isEqualTo(AppResult.Success(1))
        coVerify(exactly = 1) {
            recruitmentDao.upsertAll(match { it.size == 1 && it.first().id == "pub-1" })
        }

        coEvery {
            apiService.getRecruitments(any(), any(), any(), any(), any(), any(), any(), any(), any())
        } throws IOException("Timeout")
        val err = repo.refreshRecruitments(RecruitmentFilter())
        assertThat(err).isInstanceOf(AppResult.Error::class.java)
    }

    @Test
    fun `toggleSavedRecruitment inserts when absent and deletes when present`() = runTest {
        every { savedDao.observeAll() } returns flowOf(emptyList())
        val repo = createRepo()

        val savedNow = repo.toggleSavedRecruitment("rec-1")
        assertThat(savedNow).isTrue()
        coVerify(exactly = 1) { savedDao.upsert(match { it.recruitmentId == "rec-1" }) }

        every { savedDao.observeAll() } returns flowOf(
            listOf(SavedRecruitmentEntity("rec-1", 100L, "SAVED", null))
        )
        val unsavedNow = repo.toggleSavedRecruitment("rec-1")
        assertThat(unsavedNow).isFalse()
        coVerify(exactly = 1) { savedDao.deleteById("rec-1") }
    }

    private fun sampleEntity(
        id: String,
        authorityCode: String,
        category: AuthorityCategory,
        states: List<String>,
        qualification: String,
        ageLimit: String,
        closingDate: String,
        status: VerificationStatus
    ) = RecruitmentEntity(
        id = id,
        referenceNumber = "ADVT-$id",
        title = "$authorityCode Recruitment $id",
        authorityId = "auth-$authorityCode",
        authorityName = "$authorityCode Authority",
        authorityCode = authorityCode,
        category = category.name,
        stateCodesJson = "[\"${states.joinToString("\",\"")}\"]",
        vacancyCount = 250,
        qualificationSummary = qualification,
        ageLimitSummary = ageLimit,
        categoryRelaxationsSummary = "SC/ST 5 yrs, OBC 3 yrs",
        applicationFeeSummary = "₹100",
        salarySummary = "Level 6",
        selectionProcedureJson = "[\"CBT\",\"DV\"]",
        openingDateIso = "2026-12-01",
        closingDateIso = closingDate,
        examDateIso = null,
        officialNotificationUrl = "https://example.gov.in/notice.pdf",
        officialApplicationUrl = "https://example.gov.in/apply",
        verificationStatus = status.name,
        lastVerifiedAtIso = "2026-12-10",
        revisionNumber = 1,
        revisionNotes = null,
        isMachineTranslated = false,
        cachedAtEpochMs = 0L
    )
}
