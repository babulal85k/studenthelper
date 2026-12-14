package com.studenthelper.app.core.network

import com.studenthelper.app.core.model.CalendarEventsResponse
import com.studenthelper.app.core.model.CentralAdConfig
import com.studenthelper.app.core.model.EligibilityResult
import com.studenthelper.app.core.model.LiveRadarFeed
import com.studenthelper.app.core.model.NewsNotice
import com.studenthelper.app.core.model.PagedResponse
import com.studenthelper.app.core.model.Recruitment
import com.studenthelper.app.core.model.RecruitmentAuthority
import com.studenthelper.app.core.model.RecruitmentDocumentSpec
import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

@Serializable
data class HealthStatusDto(
    val status: String,
    val timestamp: String
)

@Serializable
data class EligibilityCheckRequestDto(
    val recruitmentId: String,
    val dateOfBirthIso: String? = null,
    val qualifications: List<String> = emptyList(),
    val category: String? = null,
    val domicileStateCode: String? = null
)

@Serializable
data class AssistantChatRequestDto(
    val message: String,
    val recruitmentId: String? = null,
    val languageCode: String = "en",
    val conversationId: String? = null
)

@Serializable
data class AssistantCitationDto(
    val title: String,
    val authorityName: String,
    val url: String
)

@Serializable
data class AssistantChatResponseDto(
    val conversationId: String,
    val answer: String,
    val verifiedFactsNote: String,
    val citations: List<AssistantCitationDto> = emptyList()
)

@Serializable
data class AnalyticsEventRequestDto(
    val eventName: String,
    val platform: String = "ANDROID",
    val properties: Map<String, String> = emptyMap()
)

interface ExamSaathiApiService {
    @GET("health")
    suspend fun getHealth(): HealthStatusDto

    @GET("recruitments")
    suspend fun getRecruitments(
        @Query("q") query: String? = null,
        @Query("state") stateCode: String? = null,
        @Query("authority") authorityCode: String? = null,
        @Query("qualification") qualification: String? = null,
        @Query("category") category: String? = null,
        @Query("age") age: Int? = null,
        @Query("closingBefore") closingBeforeIso: String? = null,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 20
    ): PagedResponse<Recruitment>

    @GET("recruitments/{id}")
    suspend fun getRecruitmentById(@Path("id") id: String): Recruitment

    @GET("recruitments/{id}/document-specs")
    suspend fun getDocumentSpecs(@Path("id") recruitmentId: String): List<RecruitmentDocumentSpec>

    @GET("authorities")
    suspend fun getAuthorities(): List<RecruitmentAuthority>

    @GET("news")
    suspend fun getNews(
        @Query("type") type: String? = null,
        @Query("state") stateCode: String? = null,
        @Query("page") page: Int = 1,
        @Query("pageSize") pageSize: Int = 20
    ): PagedResponse<NewsNotice>

    @GET("radar/live")
    suspend fun getLiveRadar(
        @Query("state") stateCode: String? = null
    ): LiveRadarFeed

    @GET("calendar/events")
    suspend fun getCalendarEvents(
        @Query("from") fromIso: String? = null,
        @Query("to") toIso: String? = null,
        @Query("includeCancelled") includeCancelled: Boolean = true
    ): CalendarEventsResponse

    @POST("eligibility/evaluate")
    suspend fun evaluateEligibility(
        @Body request: EligibilityCheckRequestDto
    ): EligibilityResult

    @POST("assistant/chat")
    suspend fun askAssistant(
        @Body request: AssistantChatRequestDto
    ): AssistantChatResponseDto

    @DELETE("assistant/conversations/{id}")
    suspend fun clearAssistantConversation(@Path("id") conversationId: String)

    @GET("advertising/config")
    suspend fun getAdvertisingConfig(
        @Query("platform") platform: String = "ANDROID"
    ): CentralAdConfig

    @POST("analytics/events")
    suspend fun recordAnalyticsEvent(
        @Body request: AnalyticsEventRequestDto
    )
}
