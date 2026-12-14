package com.studenthelper.app.core.data

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.core.database.RecruitmentDao
import com.studenthelper.app.core.database.ReminderDao
import com.studenthelper.app.core.database.ReminderEntity
import com.studenthelper.app.core.model.DeadlineReminder
import com.studenthelper.app.core.model.ExamCalendarEvent
import com.studenthelper.app.core.model.Recruitment
import com.studenthelper.app.core.model.ReminderType
import com.studenthelper.app.core.model.VerificationStatus
import com.studenthelper.app.core.network.ExamSaathiApiService
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

interface ReminderScheduler {
    fun scheduleUniqueReminder(reminder: DeadlineReminder): String
    fun cancelUniqueReminder(reminderId: String)
}

@Singleton
class WorkManagerReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context
) : ReminderScheduler {

    override fun scheduleUniqueReminder(reminder: DeadlineReminder): String {
        val delayMs = (reminder.triggerAtEpochMs - System.currentTimeMillis()).coerceAtLeast(0L)
        val inputData = Data.Builder()
            .putString(ReminderNotificationWorker.KEY_REMINDER_ID, reminder.id)
            .putString(ReminderNotificationWorker.KEY_TITLE, reminder.title)
            .putString(ReminderNotificationWorker.KEY_MESSAGE, reminder.message)
            .putInt(ReminderNotificationWorker.KEY_REVISION, reminder.revisionNumber)
            .build()

        val request = OneTimeWorkRequestBuilder<ReminderNotificationWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(inputData)
            .addTag(WORK_TAG)
            .build()

        // ExistingWorkPolicy.REPLACE prevents duplicate reminders and handles deadline extensions cleanly
        WorkManager.getInstance(context).enqueueUniqueWork(
            uniqueWorkName(reminder.id),
            ExistingWorkPolicy.REPLACE,
            request
        )
        return request.id.toString()
    }

    override fun cancelUniqueReminder(reminderId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(uniqueWorkName(reminderId))
    }

    private fun uniqueWorkName(reminderId: String): String = "examsaathi_reminder_$reminderId"

    companion object {
        const val WORK_TAG = "examsaathi_deadline_reminders"
    }
}

interface ExamCalendarRepository {
    fun observeActiveReminders(): Flow<List<DeadlineReminder>>
    fun observeDerivedCalendarEvents(): Flow<List<ExamCalendarEvent>>
    suspend fun fetchServerCalendarEvents(): AppResult<List<ExamCalendarEvent>>
    suspend fun scheduleReminder(
        recruitmentId: String?,
        title: String,
        message: String,
        reminderType: ReminderType,
        triggerAtEpochMs: Long,
        revisionNumber: Int = 1
    ): DeadlineReminder

    suspend fun cancelReminder(reminderId: String)
    suspend fun reconcileRemindersWithLatestRevisions(
        latestRecruitments: List<Recruitment>,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Int
}

@Singleton
class OfflineFirstExamCalendarRepository @Inject constructor(
    private val reminderDao: ReminderDao,
    private val recruitmentDao: RecruitmentDao,
    private val apiService: ExamSaathiApiService,
    private val scheduler: ReminderScheduler,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val cloudServer: CloudServerDataSource
) : ExamCalendarRepository {

    constructor(
        reminderDao: ReminderDao,
        recruitmentDao: RecruitmentDao,
        apiService: ExamSaathiApiService,
        scheduler: ReminderScheduler,
        ioDispatcher: CoroutineDispatcher
    ) : this(reminderDao, recruitmentDao, apiService, scheduler, ioDispatcher, NoOpCloudServerDataSource)

    override fun observeActiveReminders(): Flow<List<DeadlineReminder>> =
        reminderDao.observeActive().map { list ->
            list.map {
                DeadlineReminder(
                    id = it.id,
                    recruitmentId = it.recruitmentId,
                    title = it.title,
                    message = it.message,
                    reminderType = ReminderType.fromRaw(it.reminderType),
                    triggerAtEpochMs = it.triggerAtEpochMs,
                    revisionNumber = it.revisionNumber,
                    isCancelled = it.isCancelled,
                    workRequestId = it.workRequestId
                )
            }
        }

    override fun observeDerivedCalendarEvents(): Flow<List<ExamCalendarEvent>> =
        recruitmentDao.observeAll().map { entities ->
            entities.asSequence()
                .map { it.toDomain() }
                .filter {
                    it.verificationStatus == VerificationStatus.VERIFIED ||
                        it.verificationStatus == VerificationStatus.PUBLISHED
                }
                .flatMap { rec ->
                    buildList {
                        rec.openingDateIso?.let { date ->
                            add(
                                ExamCalendarEvent(
                                    id = "${rec.id}:open",
                                    recruitmentId = rec.id,
                                    recruitmentTitle = rec.title,
                                    authorityCode = rec.authorityCode,
                                    authorityName = rec.authorityName,
                                    eventType = ReminderType.APPLICATION_OPENING.name,
                                    title = "Application Opens: ${rec.title}",
                                    startsAtIso = date,
                                    revisionNumber = rec.revisionNumber,
                                    officialUrl = rec.officialApplicationUrl ?: rec.officialNotificationUrl
                                )
                            )
                        }
                        rec.closingDateIso?.let { date ->
                            add(
                                ExamCalendarEvent(
                                    id = "${rec.id}:close",
                                    recruitmentId = rec.id,
                                    recruitmentTitle = rec.title,
                                    authorityCode = rec.authorityCode,
                                    authorityName = rec.authorityName,
                                    eventType = ReminderType.APPLICATION_CLOSING.name,
                                    title = "Application Deadline: ${rec.title}",
                                    startsAtIso = date,
                                    revisionNumber = rec.revisionNumber,
                                    officialUrl = rec.officialApplicationUrl ?: rec.officialNotificationUrl
                                )
                            )
                        }
                        rec.examDateIso?.let { date ->
                            add(
                                ExamCalendarEvent(
                                    id = "${rec.id}:exam",
                                    recruitmentId = rec.id,
                                    recruitmentTitle = rec.title,
                                    authorityCode = rec.authorityCode,
                                    authorityName = rec.authorityName,
                                    eventType = ReminderType.EXAM_DATE.name,
                                    title = "Examination Date: ${rec.title}",
                                    startsAtIso = date,
                                    revisionNumber = rec.revisionNumber,
                                    officialUrl = rec.officialNotificationUrl
                                )
                            )
                        }
                    }.asSequence()
                }
                .sortedBy { it.startsAtIso }
                .toList()
        }

    override suspend fun fetchServerCalendarEvents(): AppResult<List<ExamCalendarEvent>> =
        withContext(ioDispatcher) {
            try {
                val items = runCatching { cloudServer.fetchCalendarEvents() }.getOrElse {
                    apiService.getCalendarEvents(includeCancelled = true).items
                }
                // Cancel any local reminders tied to server-cancelled events
                items.filter { it.isCancelled }.forEach { cancelled ->
                    val existing = reminderDao.observeActive().first()
                        .filter { it.recruitmentId == cancelled.recruitmentId }
                    existing.forEach { scheduler.cancelUniqueReminder(it.id) }
                    reminderDao.cancelForRecruitment(cancelled.recruitmentId)
                }
                AppResult.Success(items.filterNot { it.isCancelled })
            } catch (throwable: Throwable) {
                AppResult.Error(
                    message = throwable.localizedMessage ?: "Unable to fetch exam calendar",
                    cause = throwable
                )
            }
        }

    override suspend fun scheduleReminder(
        recruitmentId: String?,
        title: String,
        message: String,
        reminderType: ReminderType,
        triggerAtEpochMs: Long,
        revisionNumber: Int
    ): DeadlineReminder = withContext(ioDispatcher) {
        // Deterministic ID per (recruitmentId, reminderType) prevents duplicate notifications
        val id = if (!recruitmentId.isNullOrBlank()) {
            "${recruitmentId}_${reminderType.name}"
        } else {
            "custom_${title.trim().lowercase().hashCode()}_$triggerAtEpochMs"
        }

        val draft = DeadlineReminder(
            id = id,
            recruitmentId = recruitmentId,
            title = title.trim(),
            message = message.trim(),
            reminderType = reminderType,
            triggerAtEpochMs = triggerAtEpochMs,
            revisionNumber = revisionNumber,
            isCancelled = false
        )
        val workId = scheduler.scheduleUniqueReminder(draft)
        val saved = draft.copy(workRequestId = workId)

        reminderDao.upsert(
            ReminderEntity(
                id = saved.id,
                recruitmentId = saved.recruitmentId,
                title = saved.title,
                message = saved.message,
                reminderType = saved.reminderType.name,
                triggerAtEpochMs = saved.triggerAtEpochMs,
                revisionNumber = saved.revisionNumber,
                isCancelled = false,
                workRequestId = workId
            )
        )
        saved
    }

    override suspend fun cancelReminder(reminderId: String) = withContext(ioDispatcher) {
        scheduler.cancelUniqueReminder(reminderId)
        reminderDao.deleteById(reminderId)
    }

    /**
     * Reconciles active local reminders against the latest verified recruitment revisions:
     * 1. Cancels reminders if a recruitment is withdrawn/rejected/archived.
     * 2. Reschedules reminders if a newer verified revision extends a closing deadline or changes an exam date.
     */
    override suspend fun reconcileRemindersWithLatestRevisions(
        latestRecruitments: List<Recruitment>,
        timeZone: TimeZone
    ): Int = withContext(ioDispatcher) {
        val active = reminderDao.observeActive().first()
        val byRecId = latestRecruitments.associateBy { it.id }
        var modifiedCount = 0

        for (rem in active) {
            val recId = rem.recruitmentId ?: continue
            val latest = byRecId[recId] ?: continue

            val isInvalidated = latest.verificationStatus == VerificationStatus.WITHDRAWN ||
                latest.verificationStatus == VerificationStatus.REJECTED ||
                latest.verificationStatus == VerificationStatus.ARCHIVED

            if (isInvalidated) {
                scheduler.cancelUniqueReminder(rem.id)
                reminderDao.cancelForRecruitment(recId)
                modifiedCount += 1
                continue
            }

            if (latest.revisionNumber > rem.revisionNumber) {
                val updatedIso = when (ReminderType.fromRaw(rem.reminderType)) {
                    ReminderType.APPLICATION_CLOSING -> latest.closingDateIso
                    ReminderType.APPLICATION_OPENING -> latest.openingDateIso
                    ReminderType.EXAM_DATE -> latest.examDateIso
                    else -> null
                }
                val updatedTrigger = parseIsoDateToLocalMorningEpoch(updatedIso, timeZone)
                if (updatedTrigger != null && updatedTrigger != rem.triggerAtEpochMs) {
                    val refreshed = DeadlineReminder(
                        id = rem.id,
                        recruitmentId = recId,
                        title = rem.title,
                        message = "${rem.message} (Updated to verified Rev ${latest.revisionNumber})",
                        reminderType = ReminderType.fromRaw(rem.reminderType),
                        triggerAtEpochMs = updatedTrigger,
                        revisionNumber = latest.revisionNumber,
                        isCancelled = false
                    )
                    val newWorkId = scheduler.scheduleUniqueReminder(refreshed)
                    reminderDao.upsert(
                        rem.copy(
                            triggerAtEpochMs = updatedTrigger,
                            revisionNumber = latest.revisionNumber,
                            message = refreshed.message,
                            workRequestId = newWorkId
                        )
                    )
                    modifiedCount += 1
                }
            }
        }
        modifiedCount
    }

    companion object {
        /**
         * Parses an ISO-8601 date (`YYYY-MM-DD`) into 09:00 AM in the user's local [timeZone].
         */
        fun parseIsoDateToLocalMorningEpoch(
            isoDate: String?,
            timeZone: TimeZone = TimeZone.getDefault()
        ): Long? {
            if (isoDate.isNullOrBlank()) return null
            val match = Regex("^(\\d{4})-(\\d{2})-(\\d{2})").find(isoDate.trim()) ?: return null
            val year = match.groupValues[1].toIntOrNull() ?: return null
            val month = match.groupValues[2].toIntOrNull() ?: return null
            val day = match.groupValues[3].toIntOrNull() ?: return null
            if (month !in 1..12 || day !in 1..31) return null

            val cal = Calendar.getInstance(timeZone).apply {
                clear()
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, month - 1)
                set(Calendar.DAY_OF_MONTH, day)
                set(Calendar.HOUR_OF_DAY, 9)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return cal.timeInMillis
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ExamCalendarDataModule {
    @Binds
    @Singleton
    abstract fun bindReminderScheduler(impl: WorkManagerReminderScheduler): ReminderScheduler

    @Binds
    @Singleton
    abstract fun bindExamCalendarRepository(
        impl: OfflineFirstExamCalendarRepository
    ): ExamCalendarRepository
}
