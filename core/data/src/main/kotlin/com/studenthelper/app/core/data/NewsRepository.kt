package com.studenthelper.app.core.data

import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.core.database.NewsNoticeDao
import com.studenthelper.app.core.model.NewsNotice
import com.studenthelper.app.core.model.NoticeModuleType
import com.studenthelper.app.core.model.VerificationStatus
import com.studenthelper.app.core.network.ExamSaathiApiService
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

interface NewsRepository {
    fun observeNotices(
        moduleType: NoticeModuleType? = null,
        stateCode: String? = null,
        query: String = ""
    ): Flow<List<NewsNotice>>

    suspend fun refreshNotices(
        moduleType: NoticeModuleType? = null,
        stateCode: String? = null
    ): AppResult<Int>
}

@Singleton
class OfflineFirstNewsRepository @Inject constructor(
    private val newsNoticeDao: NewsNoticeDao,
    private val apiService: ExamSaathiApiService,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val cloudServer: CloudServerDataSource
) : NewsRepository {

    constructor(
        newsNoticeDao: NewsNoticeDao,
        apiService: ExamSaathiApiService,
        ioDispatcher: CoroutineDispatcher
    ) : this(newsNoticeDao, apiService, ioDispatcher, NoOpCloudServerDataSource)

    override fun observeNotices(
        moduleType: NoticeModuleType?,
        stateCode: String?,
        query: String
    ): Flow<List<NewsNotice>> {
        val source = if (moduleType == null) {
            newsNoticeDao.observeAll()
        } else {
            newsNoticeDao.observeByType(moduleType.name)
        }
        val normalizedQuery = query.trim()

        return source.map { entities ->
            entities.asSequence()
                .map { it.toDomain() }
                .filter {
                    it.verificationStatus == VerificationStatus.VERIFIED ||
                        it.verificationStatus == VerificationStatus.PUBLISHED
                }
                .filter { notice ->
                    if (!stateCode.isNullOrBlank() && stateCode != "IN") {
                        if (notice.stateCode != "IN" &&
                            !notice.stateCode.equals(stateCode, ignoreCase = true)
                        ) return@filter false
                    }
                    if (normalizedQuery.isNotBlank()) {
                        val hit = notice.title.contains(normalizedQuery, ignoreCase = true) ||
                            notice.summary.contains(normalizedQuery, ignoreCase = true) ||
                            notice.authorityName.contains(normalizedQuery, ignoreCase = true)
                        if (!hit) return@filter false
                    }
                    true
                }
                .toList()
        }
    }

    override suspend fun refreshNotices(
        moduleType: NoticeModuleType?,
        stateCode: String?
    ): AppResult<Int> = withContext(ioDispatcher) {
        try {
            val stateQuery = stateCode?.takeIf { it != "IN" }
            val items = runCatching {
                cloudServer.fetchVerifiedNotices(moduleType = moduleType, stateCode = stateQuery)
            }.getOrElse {
                apiService.getNews(
                    type = moduleType?.name,
                    stateCode = stateQuery,
                    page = 1,
                    pageSize = 40
                ).items
            }
            val verified = items.filter {
                it.verificationStatus == VerificationStatus.VERIFIED ||
                    it.verificationStatus == VerificationStatus.PUBLISHED
            }
            if (verified.isNotEmpty()) {
                newsNoticeDao.upsertAll(verified.map { it.toEntity() })
            }
            AppResult.Success(verified.size)
        } catch (throwable: Throwable) {
            AppResult.Error(
                message = throwable.localizedMessage ?: "Unable to sync verified notices",
                cause = throwable
            )
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class NewsDataModule {
    @Binds
    @Singleton
    abstract fun bindNewsRepository(impl: OfflineFirstNewsRepository): NewsRepository
}
