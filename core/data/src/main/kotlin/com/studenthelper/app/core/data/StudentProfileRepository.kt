package com.studenthelper.app.core.data

import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.core.database.StudentProfileDao
import com.studenthelper.app.core.datastore.UserPreferencesDataSource
import com.studenthelper.app.core.model.StudentProfile
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

interface StudentProfileRepository {
    fun observeProfile(): Flow<StudentProfile>
    suspend fun saveProfile(profile: StudentProfile)
    suspend fun exportProfileJson(): String
    suspend fun clearProfile()
}

@Singleton
class LocalFirstStudentProfileRepository @Inject constructor(
    private val profileDao: StudentProfileDao,
    private val preferencesDataSource: UserPreferencesDataSource,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : StudentProfileRepository {

    private val prettyJson = Json { prettyPrint = true }

    override fun observeProfile(): Flow<StudentProfile> =
        combine(
            profileDao.observeProfile(),
            preferencesDataSource.userPreferences
        ) { entity, prefs ->
            entity?.toDomain()?.copy(
                preferredLanguage = prefs.selectedLanguage
            ) ?: StudentProfile(
                domicileStateCode = prefs.preferredStateCode.takeIf { it != "IN" },
                preferredLanguage = prefs.selectedLanguage
            )
        }

    override suspend fun saveProfile(profile: StudentProfile) {
        withContext(ioDispatcher) {
            profileDao.upsert(profile.toEntity())
            preferencesDataSource.setLanguage(profile.preferredLanguage)
            profile.domicileStateCode?.takeIf { it.isNotBlank() }?.let { stateCode ->
                preferencesDataSource.setPreferredState(stateCode)
            }
        }
    }

    override suspend fun exportProfileJson(): String = withContext(ioDispatcher) {
        val current = observeProfile().first()
        prettyJson.encodeToString(current)
    }

    override suspend fun clearProfile() = withContext(ioDispatcher) {
        profileDao.clear()
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class StudentProfileDataModule {
    @Binds
    @Singleton
    abstract fun bindStudentProfileRepository(
        impl: LocalFirstStudentProfileRepository
    ): StudentProfileRepository
}
