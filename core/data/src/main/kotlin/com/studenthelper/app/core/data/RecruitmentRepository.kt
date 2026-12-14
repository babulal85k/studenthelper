package com.studenthelper.app.core.data

import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.core.database.RecruitmentDao
import com.studenthelper.app.core.database.SavedRecruitmentDao
import com.studenthelper.app.core.database.SavedRecruitmentEntity
import com.studenthelper.app.core.model.AuthorityCategory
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class RecruitmentFilter(
    val query: String = "",
    val stateCode: String? = null,
    val authorityCode: String? = null,
    val qualification: String = "",
    val category: AuthorityCategory? = null,
    val age: Int? = null,
    val closingBeforeIso: String? = null,
    val savedOnly: Boolean = false
) {
    val activeFilterCount: Int
        get() = listOf(
            stateCode != null && stateCode != "IN",
            !authorityCode.isNullOrBlank(),
            qualification.isNotBlank(),
            category != null,
            age != null,
            !closingBeforeIso.isNullOrBlank(),
            savedOnly
        ).count { it }
}

interface RecruitmentRepository {
    fun observeRecruitments(filter: RecruitmentFilter): Flow<List<Recruitment>>
    fun observeRecruitmentById(id: String): Flow<Recruitment?>
    fun observeSavedRecruitmentIds(): Flow<Set<String>>
    suspend fun refreshRecruitments(filter: RecruitmentFilter, page: Int = 1): AppResult<Int>
    suspend fun refreshRecruitmentById(id: String): AppResult<Recruitment>
    suspend fun toggleSavedRecruitment(recruitmentId: String): Boolean
}

@Singleton
class OfflineFirstRecruitmentRepository @Inject constructor(
    private val recruitmentDao: RecruitmentDao,
    private val savedDao: SavedRecruitmentDao,
    private val apiService: ExamSaathiApiService,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val cloudServer: CloudServerDataSource
) : RecruitmentRepository {

    constructor(
        recruitmentDao: RecruitmentDao,
        savedDao: SavedRecruitmentDao,
        apiService: ExamSaathiApiService,
        ioDispatcher: CoroutineDispatcher
    ) : this(recruitmentDao, savedDao, apiService, ioDispatcher, NoOpCloudServerDataSource)

    override fun observeRecruitments(filter: RecruitmentFilter): Flow<List<Recruitment>> {
        return combine(
            recruitmentDao.observeAll(),
            savedDao.observeAll()
        ) { entities, saved ->
            val savedSet = saved.map { it.recruitmentId }.toSet()
            val normalizedQuery = filter.query.trim()
            val normalizedQual = filter.qualification.trim()

            entities.asSequence()
                .map { it.toDomain() }
                .filter {
                    it.verificationStatus == VerificationStatus.VERIFIED ||
                        it.verificationStatus == VerificationStatus.PUBLISHED
                }
                .filter { rec ->
                    if (filter.savedOnly && rec.id !in savedSet) return@filter false
                    if (!filter.stateCode.isNullOrBlank() && filter.stateCode != "IN") {
                        if (!rec.stateCodes.contains("IN") &&
                            !rec.stateCodes.any { it.equals(filter.stateCode, ignoreCase = true) }
                        ) return@filter false
                    }
                    if (!filter.authorityCode.isNullOrBlank() &&
                        !rec.authorityCode.equals(filter.authorityCode, ignoreCase = true)
                    ) return@filter false
                    if (filter.category != null && rec.category != filter.category) return@filter false
                    if (normalizedQual.isNotBlank()) {
                        val qual = rec.qualificationSummary.orEmpty()
                        if (!qual.contains(normalizedQual, ignoreCase = true)) return@filter false
                    }
                    if (filter.age != null) {
                        val bounds = parseAgeBounds(rec.ageLimitSummary)
                        if (bounds != null && filter.age !in bounds.first..bounds.second) {
                            return@filter false
                        }
                    }
                    if (!filter.closingBeforeIso.isNullOrBlank()) {
                        val closing = rec.closingDateIso
                        if (closing.isNullOrBlank() || closing > filter.closingBeforeIso) {
                            return@filter false
                        }
                    }
                    if (normalizedQuery.isNotBlank()) {
                        val matches = rec.title.contains(normalizedQuery, ignoreCase = true) ||
                            rec.referenceNumber.contains(normalizedQuery, ignoreCase = true) ||
                            rec.authorityName.contains(normalizedQuery, ignoreCase = true) ||
                            rec.authorityCode.contains(normalizedQuery, ignoreCase = true) ||
                            rec.qualificationSummary.orEmpty().contains(normalizedQuery, ignoreCase = true)
                        if (!matches) return@filter false
                    }
                    true
                }
                .toList()
        }
    }

    override fun observeRecruitmentById(id: String): Flow<Recruitment?> =
        recruitmentDao.observeById(id).map { entity ->
            entity?.toDomain()?.takeIf {
                it.verificationStatus == VerificationStatus.VERIFIED ||
                    it.verificationStatus == VerificationStatus.PUBLISHED
            }
        }

    override fun observeSavedRecruitmentIds(): Flow<Set<String>> =
        savedDao.observeAll().map { list -> list.map { it.recruitmentId }.toSet() }

    override suspend fun refreshRecruitments(
        filter: RecruitmentFilter,
        page: Int
    ): AppResult<Int> = withContext(ioDispatcher) {
        try {
            val stateQuery = filter.stateCode?.takeIf { it != "IN" }
            val items = runCatching {
                cloudServer.fetchVerifiedRecruitments(stateCode = stateQuery)
            }.getOrElse {
                apiService.getRecruitments(
                    query = filter.query.trim().ifBlank { null },
                    stateCode = stateQuery,
                    authorityCode = filter.authorityCode?.ifBlank { null },
                    qualification = filter.qualification.trim().ifBlank { null },
                    category = filter.category?.name,
                    age = filter.age,
                    closingBeforeIso = filter.closingBeforeIso?.ifBlank { null },
                    page = page,
                    pageSize = 30
                ).items
            }
            val verified = items.filter {
                it.verificationStatus == VerificationStatus.VERIFIED ||
                    it.verificationStatus == VerificationStatus.PUBLISHED
            }
            if (verified.isNotEmpty()) {
                recruitmentDao.upsertAll(verified.map { it.toEntity() })
            }
            AppResult.Success(verified.size)
        } catch (throwable: Throwable) {
            AppResult.Error(
                message = throwable.localizedMessage ?: "Unable to sync recruitments",
                cause = throwable
            )
        }
    }

    override suspend fun refreshRecruitmentById(id: String): AppResult<Recruitment> =
        withContext(ioDispatcher) {
            try {
                val rec = runCatching { cloudServer.fetchRecruitmentById(id) }.getOrNull()
                    ?: apiService.getRecruitmentById(id)
                require(
                    rec.verificationStatus == VerificationStatus.VERIFIED ||
                        rec.verificationStatus == VerificationStatus.PUBLISHED
                ) {
                    "Recruitment is not verified."
                }
                recruitmentDao.upsertAll(listOf(rec.toEntity()))
                AppResult.Success(rec)
            } catch (throwable: Throwable) {
                AppResult.Error(
                    message = throwable.localizedMessage ?: "Unable to fetch recruitment details",
                    cause = throwable
                )
            }
        }

    override suspend fun toggleSavedRecruitment(recruitmentId: String): Boolean =
        withContext(ioDispatcher) {
            val currentIds = savedDao.observeAll().first().map { it.recruitmentId }.toSet()
            if (recruitmentId in currentIds) {
                savedDao.deleteById(recruitmentId)
                false
            } else {
                savedDao.upsert(
                    SavedRecruitmentEntity(
                        recruitmentId = recruitmentId,
                        savedAtEpochMs = System.currentTimeMillis(),
                        applicationStatus = "SAVED",
                        notes = null
                    )
                )
                true
            }
        }

    internal fun parseAgeBounds(ageLimitSummary: String?): Pair<Int, Int>? {
        if (ageLimitSummary.isNullOrBlank()) return null
        val match = Regex("(\\d{2})\\s*[-–to]+\\s*(\\d{2})").find(ageLimitSummary) ?: return null
        val minAge = match.groupValues[1].toIntOrNull() ?: return null
        val maxAge = match.groupValues[2].toIntOrNull() ?: return null
        return if (minAge <= maxAge) minAge to maxAge else null
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RecruitmentDataModule {
    @Binds
    @Singleton
    abstract fun bindRecruitmentRepository(
        impl: OfflineFirstRecruitmentRepository
    ): RecruitmentRepository
}
