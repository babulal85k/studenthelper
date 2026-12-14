package com.studenthelper.app.core.data

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.studenthelper.app.core.database.NewsNoticeDao
import com.studenthelper.app.core.database.NewsNoticeEntity
import com.studenthelper.app.core.database.RecruitmentDao
import com.studenthelper.app.core.database.ReminderDao
import com.studenthelper.app.core.database.ReminderEntity
import com.studenthelper.app.core.model.AuthorityCategory
import com.studenthelper.app.core.model.DeadlineReminder
import com.studenthelper.app.core.model.NoticeModuleType
import com.studenthelper.app.core.model.Recruitment
import com.studenthelper.app.core.model.ReminderType
import com.studenthelper.app.core.model.VerificationStatus
import com.studenthelper.app.core.network.ExamSaathiApiService
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.util.TimeZone

@OptIn(ExperimentalCoroutinesApi::class)
class NewsAndReminderRepositoryTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @Test
    fun `news repository filters out unverified notices and matches state and query`() = runTest {
        val dao = mockk<NewsNoticeDao>(relaxed = true)
        val api = mockk<ExamSaathiApiService>()
        every { dao.observeByType(NoticeModuleType.ADMIT_CARD.name) } returns flowOf(
            listOf(
                NewsNoticeEntity(
                    id = "1",
                    type = NoticeModuleType.ADMIT_CARD.name,
                    title = "SSC CGL Admit Card",
                    summary = "Download from official SSC portal",
                    authorityName = "SSC",
                    stateCode = "IN",
                    sourceUrl = "https://ssc.gov.in",
                    publishedAtIso = "2026-12-10",
                    retrievedAtIso = "2026-12-10",
                    verificationStatus = VerificationStatus.PUBLISHED.name,
                    revisionNumber = 1,
                    relatedRecruitmentId = null,
                    isMachineTranslated = false
                ),
                NewsNoticeEntity(
                    id = "2",
                    type = NoticeModuleType.ADMIT_CARD.name,
                    title = "Unverified Admit Card Rumor",
                    summary = "Pending",
                    authorityName = "SSC",
                    stateCode = "IN",
                    sourceUrl = "https://example.com",
                    publishedAtIso = "2026-12-10",
                    retrievedAtIso = "2026-12-10",
                    verificationStatus = VerificationStatus.PENDING_REVIEW.name,
                    revisionNumber = 1,
                    relatedRecruitmentId = null,
                    isMachineTranslated = false
                )
            )
        )

        val repo = OfflineFirstNewsRepository(dao, api, dispatcher)
        repo.observeNotices(NoticeModuleType.ADMIT_CARD, stateCode = "CG", query = "CGL").test {
            val items = awaitItem()
            assertThat(items.map { it.id }).containsExactly("1")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `scheduleReminder generates deterministic deduplicated id per recruitment and type`() = runTest {
        val reminderDao = mockk<ReminderDao>(relaxed = true)
        val recruitmentDao = mockk<RecruitmentDao>(relaxed = true)
        val api = mockk<ExamSaathiApiService>()
        val scheduler = mockk<ReminderScheduler>()
        every { scheduler.scheduleUniqueReminder(any()) } returns "work-uuid-1"

        val repo = OfflineFirstExamCalendarRepository(reminderDao, recruitmentDao, api, scheduler, dispatcher)
        val first = repo.scheduleReminder(
            recruitmentId = "rec-42",
            title = "SSC Closing Soon",
            message = "Apply before deadline",
            reminderType = ReminderType.APPLICATION_CLOSING,
            triggerAtEpochMs = 1_800_000_000_000L,
            revisionNumber = 1
        )
        val second = repo.scheduleReminder(
            recruitmentId = "rec-42",
            title = "SSC Closing Extended",
            message = "Extended deadline",
            reminderType = ReminderType.APPLICATION_CLOSING,
            triggerAtEpochMs = 1_800_500_000_000L,
            revisionNumber = 2
        )

        assertThat(first.id).isEqualTo("rec-42_APPLICATION_CLOSING")
        assertThat(second.id).isEqualTo(first.id)
        verify(exactly = 2) { scheduler.scheduleUniqueReminder(any()) }
    }

    @Test
    fun `reconcile cancels withdrawn recruitment reminders and reschedules extended deadlines`() = runTest {
        val reminderDao = mockk<ReminderDao>(relaxed = true)
        val recruitmentDao = mockk<RecruitmentDao>(relaxed = true)
        val api = mockk<ExamSaathiApiService>()
        val scheduler = mockk<ReminderScheduler>(relaxed = true)
        every { scheduler.scheduleUniqueReminder(any()) } returns "work-uuid-2"

        every { reminderDao.observeActive() } returns flowOf(
            listOf(
                ReminderEntity(
                    id = "rec-cancel_EXAM_DATE",
                    recruitmentId = "rec-cancel",
                    title = "Cancelled Exam",
                    message = "Exam alert",
                    reminderType = ReminderType.EXAM_DATE.name,
                    triggerAtEpochMs = 1_790_000_000_000L,
                    revisionNumber = 1,
                    isCancelled = false,
                    workRequestId = "w1"
                ),
                ReminderEntity(
                    id = "rec-ext_APPLICATION_CLOSING",
                    recruitmentId = "rec-ext",
                    title = "Extended Deadline",
                    message = "Closing alert",
                    reminderType = ReminderType.APPLICATION_CLOSING.name,
                    triggerAtEpochMs = 1_790_000_000_000L,
                    revisionNumber = 1,
                    isCancelled = false,
                    workRequestId = "w2"
                )
            )
        )

        val cancelledRec = Recruitment(
            id = "rec-cancel",
            referenceNumber = "C-1",
            title = "Cancelled Exam",
            authorityId = "a1",
            authorityName = "Board",
            authorityCode = "BRD",
            category = AuthorityCategory.STATE_BOARD,
            stateCodes = listOf("CG"),
            vacancyCount = null,
            qualificationSummary = null,
            ageLimitSummary = null,
            categoryRelaxationsSummary = null,
            applicationFeeSummary = null,
            salarySummary = null,
            selectionProcedure = emptyList(),
            openingDateIso = null,
            closingDateIso = null,
            examDateIso = null,
            officialNotificationUrl = null,
            officialApplicationUrl = null,
            verificationStatus = VerificationStatus.WITHDRAWN,
            lastVerifiedAtIso = null,
            revisionNumber = 2
        )
        val extendedRec = cancelledRec.copy(
            id = "rec-ext",
            referenceNumber = "E-1",
            title = "Extended Exam",
            category = AuthorityCategory.SSC,
            stateCodes = listOf("IN"),
            closingDateIso = "2027-01-15",
            verificationStatus = VerificationStatus.PUBLISHED,
            revisionNumber = 2
        )

        val repo = OfflineFirstExamCalendarRepository(reminderDao, recruitmentDao, api, scheduler, dispatcher)
        val modified = repo.reconcileRemindersWithLatestRevisions(
            listOf(cancelledRec, extendedRec),
            TimeZone.getTimeZone("Asia/Kolkata")
        )

        assertThat(modified).isEqualTo(2)
        verify(exactly = 1) { scheduler.cancelUniqueReminder("rec-cancel_EXAM_DATE") }
        coVerify(exactly = 1) { reminderDao.cancelForRecruitment("rec-cancel") }
        verify(exactly = 1) {
            scheduler.scheduleUniqueReminder(match<DeadlineReminder> {
                it.id == "rec-ext_APPLICATION_CLOSING" && it.revisionNumber == 2
            })
        }
    }
}
