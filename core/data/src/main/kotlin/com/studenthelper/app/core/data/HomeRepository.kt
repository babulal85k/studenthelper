package com.studenthelper.app.core.data

import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.core.database.NewsNoticeDao
import com.studenthelper.app.core.database.RecruitmentDao
import com.studenthelper.app.core.model.NewsNotice
import com.studenthelper.app.core.model.NoticeModuleType
import com.studenthelper.app.core.model.Recruitment
import com.studenthelper.app.core.model.VerificationStatus
import com.studenthelper.app.core.network.ExamSaathiApiService
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class HomeDashboardFeed(
    val announcements: List<NewsNotice> = emptyList(),
    val latestVacancies: List<Recruitment> = emptyList(),
    val closingSoon: List<Recruitment> = emptyList(),
    val admitCards: List<NewsNotice> = emptyList(),
    val results: List<NewsNotice> = emptyList(),
    val examCalendarEvents: List<NewsNotice> = emptyList(),
    val currentAffairs: List<NewsNotice> = emptyList()
) {
    val isCompletelyEmpty: Boolean
        get() = announcements.isEmpty() &&
            latestVacancies.isEmpty() &&
            closingSoon.isEmpty() &&
            admitCards.isEmpty() &&
            results.isEmpty() &&
            examCalendarEvents.isEmpty() &&
            currentAffairs.isEmpty()
}

interface HomeRepository {
    fun observeDashboard(preferredStateCode: String): Flow<HomeDashboardFeed>
    suspend fun refreshDashboard(preferredStateCode: String): AppResult<Unit>
}

@Singleton
class OfflineFirstHomeRepository @Inject constructor(
    private val recruitmentDao: RecruitmentDao,
    private val newsNoticeDao: NewsNoticeDao,
    private val apiService: ExamSaathiApiService,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val cloudServer: CloudServerDataSource
) : HomeRepository {

    constructor(
        recruitmentDao: RecruitmentDao,
        newsNoticeDao: NewsNoticeDao,
        apiService: ExamSaathiApiService,
        ioDispatcher: CoroutineDispatcher
    ) : this(recruitmentDao, newsNoticeDao, apiService, ioDispatcher, NoOpCloudServerDataSource)

    override fun observeDashboard(preferredStateCode: String): Flow<HomeDashboardFeed> {
        return combine(
            recruitmentDao.observeAll(),
            newsNoticeDao.observeAll()
        ) { recruitmentEntities, noticeEntities ->
            val verifiedRecruitments = recruitmentEntities
                .map { it.toDomain() }
                .filter {
                    it.verificationStatus == VerificationStatus.VERIFIED ||
                        it.verificationStatus == VerificationStatus.PUBLISHED
                }
                .filter {
                    preferredStateCode == "IN" ||
                        it.stateCodes.contains("IN") ||
                        it.stateCodes.contains(preferredStateCode)
                }

            val verifiedNotices = noticeEntities
                .map { it.toDomain() }
                .filter {
                    it.verificationStatus == VerificationStatus.VERIFIED ||
                        it.verificationStatus == VerificationStatus.PUBLISHED
                }
                .filter {
                    preferredStateCode == "IN" ||
                        it.stateCode == "IN" ||
                        it.stateCode == preferredStateCode
                }

            HomeDashboardFeed(
                announcements = verifiedNotices
                    .filter { it.type == NoticeModuleType.ANNOUNCEMENT || it.type == NoticeModuleType.CANCELLATION }
                    .take(5),
                latestVacancies = verifiedRecruitments.take(10),
                closingSoon = verifiedRecruitments
                    .filter { !it.closingDateIso.isNullOrBlank() }
                    .sortedBy { it.closingDateIso }
                    .take(5),
                admitCards = verifiedNotices
                    .filter { it.type == NoticeModuleType.ADMIT_CARD }
                    .take(5),
                results = verifiedNotices
                    .filter { it.type == NoticeModuleType.RESULT || it.type == NoticeModuleType.ANSWER_KEY }
                    .take(5),
                examCalendarEvents = verifiedNotices
                    .filter { it.type == NoticeModuleType.EXAM_SCHEDULE }
                    .take(5),
                currentAffairs = verifiedNotices
                    .filter { it.type == NoticeModuleType.CURRENT_AFFAIRS || it.type == NoticeModuleType.GOVT_SCHEME }
                    .take(5)
            )
        }
    }

    override suspend fun refreshDashboard(preferredStateCode: String): AppResult<Unit> =
        withContext(ioDispatcher) {
            try {
                val stateQuery = preferredStateCode.takeIf { it != "IN" }
                val (rawRecruitments, rawNews) = runCatching {
                    val recs = cloudServer.fetchVerifiedRecruitments(stateCode = stateQuery)
                    val notices = cloudServer.fetchVerifiedNotices(stateCode = stateQuery)
                    recs to notices
                }.getOrElse {
                    val recs = apiService.getRecruitments(stateCode = stateQuery, pageSize = 20).items
                    val notices = apiService.getNews(stateCode = stateQuery, pageSize = 30).items
                    recs to notices
                }

                val verifiedRecruitments = rawRecruitments.filter {
                    it.verificationStatus == VerificationStatus.VERIFIED ||
                        it.verificationStatus == VerificationStatus.PUBLISHED
                }
                val verifiedNews = rawNews.filter {
                    it.verificationStatus == VerificationStatus.VERIFIED ||
                        it.verificationStatus == VerificationStatus.PUBLISHED
                }

                if (verifiedRecruitments.isNotEmpty()) {
                    recruitmentDao.upsertAll(verifiedRecruitments.map { it.toEntity() })
                }
                if (verifiedNews.isNotEmpty()) {
                    newsNoticeDao.upsertAll(verifiedNews.map { it.toEntity() })
                }
                AppResult.Success(Unit)
            } catch (throwable: Throwable) {
                AppResult.Error(
                    message = throwable.localizedMessage ?: "Unable to reach Firebase server",
                    cause = throwable
                )
            }
        }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {
    @Binds
    @Singleton
    abstract fun bindHomeRepository(impl: OfflineFirstHomeRepository): HomeRepository
}
