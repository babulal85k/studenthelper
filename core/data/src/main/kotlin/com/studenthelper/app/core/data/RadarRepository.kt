package com.studenthelper.app.core.data

import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.core.model.LiveRadarFeed
import com.studenthelper.app.core.network.ExamSaathiApiService
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

interface RadarRepository {
    suspend fun fetchLiveRadar(stateCode: String? = null): AppResult<LiveRadarFeed>
}

@Singleton
class RemoteRadarRepository @Inject constructor(
    private val apiService: ExamSaathiApiService,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val cloudServer: CloudServerDataSource
) : RadarRepository {

    constructor(
        apiService: ExamSaathiApiService,
        ioDispatcher: CoroutineDispatcher
    ) : this(apiService, ioDispatcher, NoOpCloudServerDataSource)

    override suspend fun fetchLiveRadar(stateCode: String?): AppResult<LiveRadarFeed> =
        withContext(ioDispatcher) {
            try {
                val normalized = stateCode?.trim()?.uppercase()?.takeIf { it.isNotEmpty() && it != "ALL" }
                val feed = runCatching { cloudServer.fetchLiveRadar(stateCode = normalized) }.getOrElse {
                    apiService.getLiveRadar(stateCode = normalized)
                }
                AppResult.Success(feed)
            } catch (t: Throwable) {
                AppResult.Error(
                    message = t.message ?: "Unable to connect to Firebase Live Radar.",
                    cause = t
                )
            }
        }
}

@Module
@InstallIn(SingletonComponent::class)
interface RadarDataModule {
    @Binds
    @Singleton
    fun bindRadarRepository(impl: RemoteRadarRepository): RadarRepository
}
