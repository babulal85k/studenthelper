package com.studenthelper.app.core.data

import com.studenthelper.app.core.common.AppResult
import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.core.network.AssistantChatRequestDto
import com.studenthelper.app.core.network.AssistantCitationDto
import com.studenthelper.app.core.network.ExamSaathiApiService
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class AssistantReply(
    val conversationId: String,
    val answer: String,
    val verifiedFactsNote: String,
    val citations: List<AssistantCitationDto>
)

interface AssistantRepository {
    suspend fun ask(
        message: String,
        languageCode: String,
        recruitmentId: String? = null,
        conversationId: String? = null
    ): AppResult<AssistantReply>

    suspend fun clearConversation(conversationId: String)
}

@Singleton
class RemoteExamSaathiAssistantRepository @Inject constructor(
    private val apiService: ExamSaathiApiService,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : AssistantRepository {

    override suspend fun ask(
        message: String,
        languageCode: String,
        recruitmentId: String?,
        conversationId: String?
    ): AppResult<AssistantReply> = withContext(ioDispatcher) {
        val trimmed = message.trim()
        if (trimmed.isEmpty()) {
            return@withContext AppResult.Error("Please enter a question.")
        }

        // Client-side defense-in-depth policy checks matching server guardrails
        if (Regex("(submit|fill|apply).{0,25}(my|for me|form|application)", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) {
            return@withContext AppResult.Success(
                AssistantReply(
                    conversationId = conversationId ?: UUID.randomUUID().toString(),
                    answer = "ExamSaathi cannot submit or fill government applications on your behalf. Please complete registration directly on the official authority portal.",
                    verifiedFactsNote = "Platform Policy: Official portals are required for all application submissions.",
                    citations = emptyList()
                )
            )
        }

        try {
            val res = apiService.askAssistant(
                AssistantChatRequestDto(
                    message = trimmed,
                    recruitmentId = recruitmentId,
                    languageCode = languageCode,
                    conversationId = conversationId
                )
            )
            AppResult.Success(
                AssistantReply(
                    conversationId = res.conversationId,
                    answer = res.answer,
                    verifiedFactsNote = res.verifiedFactsNote,
                    citations = res.citations
                )
            )
        } catch (throwable: Throwable) {
            AppResult.Error(
                message = "Assistant server is currently unreachable (${throwable.localizedMessage ?: "offline"}). " +
                    "ExamSaathi will never invent recruitment details offline — use the offline Photo/PDF tools or deterministic Eligibility Checker.",
                cause = throwable
            )
        }
    }

    override suspend fun clearConversation(conversationId: String) {
        withContext(ioDispatcher) {
            runCatching { apiService.clearAssistantConversation(conversationId) }
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AssistantDataModule {
    @Binds
    @Singleton
    abstract fun bindAssistantRepository(
        impl: RemoteExamSaathiAssistantRepository
    ): AssistantRepository
}
