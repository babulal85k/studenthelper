package com.studenthelper.app.core.data

import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.core.database.RecruitmentDao
import com.studenthelper.app.core.database.SavedRecruitmentDao
import com.studenthelper.app.core.database.SavedRecruitmentEntity
import com.studenthelper.app.core.model.ApplicationStatus
import com.studenthelper.app.core.model.ChecklistItem
import com.studenthelper.app.core.model.TrackedApplication
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

interface ApplicationTrackerRepository {
    fun observeTrackedApplications(): Flow<List<TrackedApplication>>
    suspend fun updateStatus(recruitmentId: String, status: ApplicationStatus)
    suspend fun updateNotes(recruitmentId: String, notes: String?)
    suspend fun toggleChecklistItem(recruitmentId: String, itemId: String)
    suspend fun removeTrackedApplication(recruitmentId: String)
}

@Singleton
class LocalApplicationTrackerRepository @Inject constructor(
    private val savedDao: SavedRecruitmentDao,
    private val recruitmentDao: RecruitmentDao,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : ApplicationTrackerRepository {

    private val json = Json { ignoreUnknownKeys = true }

    override fun observeTrackedApplications(): Flow<List<TrackedApplication>> =
        combine(
            savedDao.observeAll(),
            recruitmentDao.observeAll()
        ) { savedList, recruitments ->
            val byId = recruitments.associateBy { it.id }
            savedList.map { saved ->
                val rec = byId[saved.recruitmentId]
                val checklist = decodeChecklist(saved.checklistJson)
                TrackedApplication(
                    recruitmentId = saved.recruitmentId,
                    recruitmentTitle = rec?.title ?: "Saved Recruitment (${saved.recruitmentId})",
                    authorityCode = rec?.authorityCode ?: "GOV",
                    closingDateIso = rec?.closingDateIso,
                    savedAtEpochMs = saved.savedAtEpochMs,
                    status = ApplicationStatus.fromRaw(saved.applicationStatus),
                    notes = saved.notes,
                    checklist = checklist
                )
            }
        }

    override suspend fun updateStatus(recruitmentId: String, status: ApplicationStatus) =
        withContext(ioDispatcher) {
            val current = savedDao.getById(recruitmentId) ?: SavedRecruitmentEntity(
                recruitmentId = recruitmentId,
                savedAtEpochMs = System.currentTimeMillis(),
                applicationStatus = status.name,
                notes = null,
                checklistJson = json.encodeToString(TrackedApplication.defaultChecklist())
            )
            savedDao.upsert(current.copy(applicationStatus = status.name))
        }

    override suspend fun updateNotes(recruitmentId: String, notes: String?) =
        withContext(ioDispatcher) {
            val current = savedDao.getById(recruitmentId) ?: return@withContext
            savedDao.upsert(current.copy(notes = notes?.trim()?.ifBlank { null }))
        }

    override suspend fun toggleChecklistItem(recruitmentId: String, itemId: String) =
        withContext(ioDispatcher) {
            val current = savedDao.getById(recruitmentId) ?: return@withContext
            val updatedChecklist = decodeChecklist(current.checklistJson).map { item ->
                if (item.id == itemId) item.copy(isDone = !item.isDone) else item
            }
            savedDao.upsert(current.copy(checklistJson = json.encodeToString(updatedChecklist)))
        }

    override suspend fun removeTrackedApplication(recruitmentId: String) =
        withContext(ioDispatcher) {
            savedDao.deleteById(recruitmentId)
        }

    private fun decodeChecklist(rawJson: String): List<ChecklistItem> {
        val parsed = runCatching { json.decodeFromString<List<ChecklistItem>>(rawJson) }.getOrNull()
        return if (parsed.isNullOrEmpty()) TrackedApplication.defaultChecklist() else parsed
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class ApplicationTrackerDataModule {
    @Binds
    @Singleton
    abstract fun bindApplicationTrackerRepository(
        impl: LocalApplicationTrackerRepository
    ): ApplicationTrackerRepository
}
