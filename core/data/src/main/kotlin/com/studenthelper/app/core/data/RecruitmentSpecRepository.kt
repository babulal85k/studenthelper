package com.studenthelper.app.core.data

import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.core.database.RecruitmentDao
import com.studenthelper.app.core.database.RecruitmentDocumentSpecDao
import com.studenthelper.app.core.model.Recruitment
import com.studenthelper.app.core.model.RecruitmentDocumentSpec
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

interface RecruitmentSpecRepository {
    fun observeVerifiedRecruitments(): Flow<List<Recruitment>>
    fun observeSpecsForRecruitment(recruitmentId: String): Flow<List<RecruitmentDocumentSpec>>
    suspend fun refreshSpecsForRecruitment(recruitmentId: String): AppResult<List<RecruitmentDocumentSpec>>
}

@Singleton
class OfflineFirstRecruitmentSpecRepository @Inject constructor(
    private val recruitmentDao: RecruitmentDao,
    private val specDao: RecruitmentDocumentSpecDao,
    private val apiService: ExamSaathiApiService,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : RecruitmentSpecRepository {

    override fun observeVerifiedRecruitments(): Flow<List<Recruitment>> =
        recruitmentDao.observeAll().map { entities ->
            entities.map { it.toDomain() }
                .filter {
                    it.verificationStatus == VerificationStatus.VERIFIED ||
                        it.verificationStatus == VerificationStatus.PUBLISHED
                }
        }

    override fun observeSpecsForRecruitment(recruitmentId: String): Flow<List<RecruitmentDocumentSpec>> =
        specDao.observeForRecruitment(recruitmentId).map { entities ->
            entities.map { it.toDomain() }
        }

    override suspend fun refreshSpecsForRecruitment(recruitmentId: String): AppResult<List<RecruitmentDocumentSpec>> =
        withContext(ioDispatcher) {
            try {
                val specs = apiService.getDocumentSpecs(recruitmentId)
                if (specs.isNotEmpty()) {
                    specDao.upsertAll(specs.map { it.toEntity() })
                }
                AppResult.Success(specs)
            } catch (throwable: Throwable) {
                AppResult.Error(
                    message = throwable.localizedMessage ?: "Unable to load recruitment specifications",
                    cause = throwable
                )
            }
        }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SpecRepositoryModule {
    @Binds
    @Singleton
    abstract fun bindRecruitmentSpecRepository(
        impl: OfflineFirstRecruitmentSpecRepository
    ): RecruitmentSpecRepository
}
