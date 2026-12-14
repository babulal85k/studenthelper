package com.studenthelper.app.core.data

import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.firestore
import com.studenthelper.app.core.common.IoDispatcher
import com.studenthelper.app.core.model.AuthorityCategory
import com.studenthelper.app.core.model.DocumentCategory
import com.studenthelper.app.core.model.ExamCalendarEvent
import com.studenthelper.app.core.model.LiveRadarFeed
import com.studenthelper.app.core.model.LiveRadarItem
import com.studenthelper.app.core.model.NewsNotice
import com.studenthelper.app.core.model.NoticeModuleType
import com.studenthelper.app.core.model.RadarStatusBadge
import com.studenthelper.app.core.model.Recruitment
import com.studenthelper.app.core.model.RecruitmentDocumentSpec
import com.studenthelper.app.core.model.StateRadarActivity
import com.studenthelper.app.core.model.VerificationStatus
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Direct Firebase Cloud Firestore data source allowing StudentHelper Android
 * to fetch verified government recruitments, news, admit cards, results, exam calendar,
 * and Live Radar directly from Firebase (Spark plan compatible, zero PC server required).
 */
interface CloudServerDataSource {
    suspend fun fetchVerifiedRecruitments(stateCode: String? = null): List<Recruitment>
    suspend fun fetchRecruitmentById(id: String): Recruitment?
    suspend fun fetchDocumentSpecs(recruitmentId: String): List<RecruitmentDocumentSpec>
    suspend fun fetchVerifiedNotices(
        moduleType: NoticeModuleType? = null,
        stateCode: String? = null
    ): List<NewsNotice>

    suspend fun fetchCalendarEvents(): List<ExamCalendarEvent>
    suspend fun fetchLiveRadar(stateCode: String? = null): LiveRadarFeed
}

@Singleton
class FirebaseFirestoreServerDataSource @Inject constructor(
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher
) : CloudServerDataSource {

    private fun firestoreOrThrow(): FirebaseFirestore = Firebase.firestore

    private suspend fun ensureFirebaseSession() {
        runCatching {
            val auth = Firebase.auth
            if (auth.currentUser == null) {
                auth.signInAnonymously().awaitTask()
            }
        }
    }

    override suspend fun fetchVerifiedRecruitments(stateCode: String?): List<Recruitment> =
        withContext(ioDispatcher) {
            ensureFirebaseSession()
            val snapshot = firestoreOrThrow()
                .collection(COLLECTION_RECRUITMENTS)
                .whereIn("verificationStatus", listOf("VERIFIED", "PUBLISHED"))
                .limit(100)
                .get()
                .awaitTask()

            val normalizedState = stateCode?.trim()?.uppercase()?.takeIf { it.isNotEmpty() && it != "IN" && it != "ALL" }
            snapshot.documents
                .mapNotNull { doc -> FirestoreDocumentMapper.toRecruitment(doc.id, doc.data) }
                .filter { rec ->
                    normalizedState == null ||
                        rec.stateCodes.contains("IN") ||
                        rec.stateCodes.any { it.equals(normalizedState, ignoreCase = true) }
                }
        }

    override suspend fun fetchRecruitmentById(id: String): Recruitment? =
        withContext(ioDispatcher) {
            ensureFirebaseSession()
            val doc = firestoreOrThrow()
                .collection(COLLECTION_RECRUITMENTS)
                .document(id)
                .get()
                .awaitTask()
            if (!doc.exists()) return@withContext null
            FirestoreDocumentMapper.toRecruitment(doc.id, doc.data)
        }

    override suspend fun fetchDocumentSpecs(recruitmentId: String): List<RecruitmentDocumentSpec> =
        withContext(ioDispatcher) {
            ensureFirebaseSession()
            val snapshot = firestoreOrThrow()
                .collection(COLLECTION_RECRUITMENTS)
                .document(recruitmentId)
                .collection(SUBCOLLECTION_DOCUMENT_SPECS)
                .get()
                .awaitTask()
            snapshot.documents.mapNotNull { doc ->
                FirestoreDocumentMapper.toDocumentSpec(doc.id, recruitmentId, doc.data)
            }
        }

    override suspend fun fetchVerifiedNotices(
        moduleType: NoticeModuleType?,
        stateCode: String?
    ): List<NewsNotice> = withContext(ioDispatcher) {
        ensureFirebaseSession()
        val snapshot = firestoreOrThrow()
            .collection(COLLECTION_NEWS_NOTICES)
            .whereIn("verificationStatus", listOf("VERIFIED", "PUBLISHED"))
            .limit(100)
            .get()
            .awaitTask()

        val normalizedState = stateCode?.trim()?.uppercase()?.takeIf { it.isNotEmpty() && it != "IN" && it != "ALL" }
        snapshot.documents
            .mapNotNull { doc -> FirestoreDocumentMapper.toNewsNotice(doc.id, doc.data) }
            .filter { notice ->
                (moduleType == null || notice.type == moduleType) &&
                    (normalizedState == null ||
                        notice.stateCode.equals("IN", ignoreCase = true) ||
                        notice.stateCode.equals(normalizedState, ignoreCase = true))
            }
            .sortedByDescending { it.publishedAtIso }
    }

    override suspend fun fetchCalendarEvents(): List<ExamCalendarEvent> =
        withContext(ioDispatcher) {
            ensureFirebaseSession()
            val snapshot = firestoreOrThrow()
                .collection(COLLECTION_CALENDAR_EVENTS)
                .limit(150)
                .get()
                .awaitTask()
            snapshot.documents
                .mapNotNull { doc -> FirestoreDocumentMapper.toCalendarEvent(doc.id, doc.data) }
                .sortedBy { it.startsAtIso }
        }

    override suspend fun fetchLiveRadar(stateCode: String?): LiveRadarFeed =
        withContext(ioDispatcher) {
            ensureFirebaseSession()
            val db = firestoreOrThrow()
            val normalizedState = stateCode?.trim()?.uppercase()?.takeIf { it.isNotEmpty() && it != "ALL" }

            // Prefer precomputed live_radar/latest snapshot when no specific state filter is applied
            if (normalizedState == null) {
                val snapshotDoc = runCatching {
                    db.collection(COLLECTION_LIVE_RADAR).document("latest").get().awaitTask()
                }.getOrNull()
                if (snapshotDoc != null && snapshotDoc.exists()) {
                    val parsed = FirestoreDocumentMapper.toLiveRadarFeed(snapshotDoc.data)
                    if (parsed != null) return@withContext parsed
                }
            }

            // Synthesize Live Radar directly from Firestore verified collections
            val recruitments = fetchVerifiedRecruitments(normalizedState)
            val notices = fetchVerifiedNotices(stateCode = normalizedState)
            val events = fetchCalendarEvents()
            FirestoreDocumentMapper.buildLiveRadarFromCollections(
                stateFilter = normalizedState,
                recruitments = recruitments,
                notices = notices,
                events = events
            )
        }

    companion object {
        const val COLLECTION_RECRUITMENTS = "recruitments"
        const val SUBCOLLECTION_DOCUMENT_SPECS = "document_specs"
        const val COLLECTION_NEWS_NOTICES = "news_notices"
        const val COLLECTION_CALENDAR_EVENTS = "exam_calendar_events"
        const val COLLECTION_LIVE_RADAR = "live_radar"
    }
}

object FirestoreDocumentMapper {

    fun toRecruitment(docId: String, data: Map<String, Any>?): Recruitment? {
        if (data == null) return null
        val title = data["title"] as? String ?: return null
        val authorityCode = data["authorityCode"] as? String ?: "OFFICIAL"
        val statusRaw = data["verificationStatus"] as? String ?: return null
        val status = runCatching { VerificationStatus.valueOf(statusRaw.uppercase()) }
            .getOrNull() ?: return null

        val categoryRaw = (data["category"] as? String).orEmpty()
        val category = AuthorityCategory.entries.firstOrNull {
            it.name.equals(categoryRaw, ignoreCase = true)
        } ?: AuthorityCategory.OTHER

        val stateCodes = (data["stateCodes"] as? List<*>)
            ?.mapNotNull { it as? String }
            ?.ifEmpty { listOf("IN") }
            ?: listOf("IN")

        val selectionProcedure = (data["selectionProcedure"] as? List<*>)
            ?.mapNotNull { it as? String }
            ?: emptyList()

        return Recruitment(
            id = (data["id"] as? String) ?: docId,
            referenceNumber = (data["referenceNumber"] as? String) ?: docId,
            title = title,
            authorityId = (data["authorityId"] as? String) ?: authorityCode,
            authorityName = (data["authorityName"] as? String) ?: authorityCode,
            authorityCode = authorityCode,
            category = category,
            stateCodes = stateCodes,
            vacancyCount = (data["vacancyCount"] as? Number)?.toInt(),
            qualificationSummary = data["qualificationSummary"] as? String,
            ageLimitSummary = data["ageLimitSummary"] as? String,
            categoryRelaxationsSummary = data["categoryRelaxationsSummary"] as? String,
            applicationFeeSummary = data["applicationFeeSummary"] as? String,
            salarySummary = data["salarySummary"] as? String,
            selectionProcedure = selectionProcedure,
            openingDateIso = data["openingDateIso"] as? String,
            closingDateIso = data["closingDateIso"] as? String,
            examDateIso = data["examDateIso"] as? String,
            officialNotificationUrl = data["officialNotificationUrl"] as? String,
            officialApplicationUrl = data["officialApplicationUrl"] as? String,
            verificationStatus = status,
            lastVerifiedAtIso = data["lastVerifiedAtIso"] as? String,
            revisionNumber = (data["revisionNumber"] as? Number)?.toInt() ?: 1,
            revisionNotes = data["revisionNotes"] as? String,
            isMachineTranslated = (data["isMachineTranslated"] as? Boolean) ?: false
        )
    }

    fun toDocumentSpec(
        docId: String,
        recruitmentId: String,
        data: Map<String, Any>?
    ): RecruitmentDocumentSpec? {
        if (data == null) return null
        val typeRaw = (data["documentType"] as? String).orEmpty().uppercase()
        val category = when {
            typeRaw.contains("PHOTO") -> DocumentCategory.PHOTOGRAPH
            typeRaw.contains("SIGN") -> DocumentCategory.SIGNATURE
            else -> DocumentCategory.entries.firstOrNull { it.name == typeRaw }
                ?: DocumentCategory.OTHER_CERTIFICATE
        }
        val formats = (data["allowedFormats"] as? List<*>)
            ?.mapNotNull { it as? String }
            ?.ifEmpty { listOf("JPEG") }
            ?: listOf("JPEG")

        return RecruitmentDocumentSpec(
            id = (data["id"] as? String) ?: docId,
            recruitmentId = recruitmentId,
            documentType = category,
            label = (data["label"] as? String) ?: category.displayName,
            widthPx = (data["widthPx"] as? Number)?.toInt(),
            heightPx = (data["heightPx"] as? Number)?.toInt(),
            minSizeKb = (data["minSizeKb"] as? Number)?.toInt(),
            maxSizeKb = (data["maxSizeKb"] as? Number)?.toInt(),
            allowedFormats = formats,
            backgroundRequirement = data["backgroundRequirement"] as? String
        )
    }

    fun toNewsNotice(docId: String, data: Map<String, Any>?): NewsNotice? {
        if (data == null) return null
        val title = data["title"] as? String ?: return null
        val sourceUrl = data["sourceUrl"] as? String ?: return null
        val statusRaw = data["verificationStatus"] as? String ?: return null
        val status = runCatching { VerificationStatus.valueOf(statusRaw.uppercase()) }
            .getOrNull() ?: return null

        val typeRaw = (data["type"] as? String).orEmpty().uppercase().replace('-', '_')
        val moduleType = NoticeModuleType.entries.firstOrNull { it.name == typeRaw }
            ?: NoticeModuleType.ANNOUNCEMENT

        return NewsNotice(
            id = (data["id"] as? String) ?: docId,
            type = moduleType,
            title = title,
            summary = (data["summary"] as? String).orEmpty(),
            authorityName = (data["authorityName"] as? String) ?: "Official Authority",
            stateCode = (data["stateCode"] as? String) ?: "IN",
            sourceUrl = sourceUrl,
            publishedAtIso = (data["publishedAtIso"] as? String).orEmpty(),
            retrievedAtIso = (data["retrievedAtIso"] as? String).orEmpty(),
            verificationStatus = status,
            revisionNumber = (data["revisionNumber"] as? Number)?.toInt() ?: 1,
            relatedRecruitmentId = data["relatedRecruitmentId"] as? String,
            isMachineTranslated = (data["isMachineTranslated"] as? Boolean) ?: false
        )
    }

    fun toCalendarEvent(docId: String, data: Map<String, Any>?): ExamCalendarEvent? {
        if (data == null) return null
        val title = data["title"] as? String ?: return null
        val startsAtIso = data["startsAtIso"] as? String ?: return null
        return ExamCalendarEvent(
            id = (data["id"] as? String) ?: docId,
            recruitmentId = (data["recruitmentId"] as? String).orEmpty(),
            recruitmentTitle = (data["recruitmentTitle"] as? String) ?: title,
            authorityCode = (data["authorityCode"] as? String) ?: "OFFICIAL",
            authorityName = (data["authorityName"] as? String) ?: "Official Authority",
            eventType = (data["eventType"] as? String) ?: "EXAM_DATE",
            title = title,
            startsAtIso = startsAtIso,
            endsAtIso = data["endsAtIso"] as? String,
            isCancelled = (data["isCancelled"] as? Boolean) ?: false,
            revisionNumber = (data["revisionNumber"] as? Number)?.toInt() ?: 1,
            officialUrl = data["officialUrl"] as? String
        )
    }

    @Suppress("UNCHECKED_CAST")
    fun toLiveRadarFeed(data: Map<String, Any>?): LiveRadarFeed? {
        if (data == null) return null
        fun parseItems(key: String): List<LiveRadarItem> {
            val rawList = data[key] as? List<*> ?: return emptyList()
            return rawList.mapNotNull { entry ->
                val map = entry as? Map<String, Any> ?: return@mapNotNull null
                val title = map["title"] as? String ?: return@mapNotNull null
                val badgeRaw = (map["statusBadge"] as? String)?.uppercase() ?: "DISCOVERED"
                val badge = runCatching { RadarStatusBadge.valueOf(badgeRaw) }
                    .getOrDefault(RadarStatusBadge.DISCOVERED)
                LiveRadarItem(
                    id = (map["id"] as? String) ?: title.hashCode().toString(),
                    title = title,
                    authorityCode = (map["authorityCode"] as? String) ?: "OFFICIAL",
                    authorityName = (map["authorityName"] as? String) ?: "Official Authority",
                    stateCodes = (map["stateCodes"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
                    statusBadge = badge,
                    isOfficiallyVerified = (map["isOfficiallyVerified"] as? Boolean)
                        ?: (badge != RadarStatusBadge.DISCOVERED),
                    category = (map["category"] as? String) ?: "VACANCY",
                    officialUrl = map["officialUrl"] as? String,
                    vacancyCount = (map["vacancyCount"] as? Number)?.toInt(),
                    closingDateIso = map["closingDateIso"] as? String,
                    timestampIso = (map["timestampIso"] as? String).orEmpty(),
                    note = map["note"] as? String
                )
            }
        }

        val stateActivity = (data["stateActivity"] as? List<*>)?.mapNotNull { entry ->
            val map = entry as? Map<String, Any> ?: return@mapNotNull null
            val code = map["stateCode"] as? String ?: return@mapNotNull null
            StateRadarActivity(
                stateCode = code,
                verifiedRecruitments = (map["verifiedRecruitments"] as? Number)?.toInt() ?: 0,
                discoveredNotices = (map["discoveredNotices"] as? Number)?.toInt() ?: 0
            )
        } ?: emptyList()

        return LiveRadarFeed(
            generatedAtIso = (data["generatedAtIso"] as? String).orEmpty(),
            stateFilter = data["stateFilter"] as? String,
            latestDiscoveredNotices = parseItems("latestDiscoveredNotices"),
            latestVerifiedRecruitments = parseItems("latestVerifiedRecruitments"),
            latestPublishedVacancies = parseItems("latestPublishedVacancies"),
            closingSoonApplications = parseItems("closingSoonApplications"),
            latestResults = parseItems("latestResults"),
            latestAdmitCards = parseItems("latestAdmitCards"),
            recentAnswerKeys = parseItems("recentAnswerKeys"),
            examPostponements = parseItems("examPostponements"),
            importantCorrections = parseItems("importantCorrections"),
            stateActivity = stateActivity
        )
    }

    fun buildLiveRadarFromCollections(
        stateFilter: String?,
        recruitments: List<Recruitment>,
        notices: List<NewsNotice>,
        events: List<ExamCalendarEvent>
    ): LiveRadarFeed {
        fun Recruitment.toRadarItem(badge: RadarStatusBadge) = LiveRadarItem(
            id = id,
            title = title,
            authorityCode = authorityCode,
            authorityName = authorityName,
            stateCodes = stateCodes,
            statusBadge = badge,
            isOfficiallyVerified = true,
            category = "VACANCY",
            officialUrl = officialApplicationUrl ?: officialNotificationUrl,
            vacancyCount = vacancyCount,
            closingDateIso = closingDateIso,
            timestampIso = lastVerifiedAtIso.orEmpty(),
            note = "Ref: $referenceNumber"
        )

        fun NewsNotice.toRadarItem() = LiveRadarItem(
            id = id,
            title = title,
            authorityCode = authorityName.take(12).uppercase(),
            authorityName = authorityName,
            stateCodes = listOf(stateCode),
            statusBadge = if (verificationStatus == VerificationStatus.PUBLISHED) {
                RadarStatusBadge.PUBLISHED
            } else {
                RadarStatusBadge.VERIFIED
            },
            isOfficiallyVerified = true,
            category = type.name,
            officialUrl = sourceUrl,
            timestampIso = publishedAtIso,
            note = summary
        )

        val published = recruitments
            .filter { it.verificationStatus == VerificationStatus.PUBLISHED }
            .map { it.toRadarItem(RadarStatusBadge.PUBLISHED) }
        val verified = recruitments
            .filter { it.verificationStatus == VerificationStatus.VERIFIED }
            .map { it.toRadarItem(RadarStatusBadge.VERIFIED) }
        val closingSoon = recruitments
            .filter { !it.closingDateIso.isNullOrBlank() }
            .sortedBy { it.closingDateIso }
            .take(10)
            .map {
                it.toRadarItem(
                    if (it.verificationStatus == VerificationStatus.PUBLISHED) {
                        RadarStatusBadge.PUBLISHED
                    } else {
                        RadarStatusBadge.VERIFIED
                    }
                )
            }

        val stateCounts = mutableMapOf<String, Int>()
        recruitments.forEach { rec ->
            rec.stateCodes.forEach { code ->
                stateCounts[code] = (stateCounts[code] ?: 0) + 1
            }
        }

        val postponements = events
            .filter { it.eventType.equals("EXAM_POSTPONEMENT", ignoreCase = true) || it.isCancelled }
            .map { ev ->
                LiveRadarItem(
                    id = ev.id,
                    title = ev.title,
                    authorityCode = ev.authorityCode,
                    authorityName = ev.authorityName,
                    statusBadge = RadarStatusBadge.PUBLISHED,
                    isOfficiallyVerified = true,
                    category = ev.eventType,
                    officialUrl = ev.officialUrl,
                    closingDateIso = ev.startsAtIso,
                    timestampIso = ev.startsAtIso,
                    note = if (ev.isCancelled) "Cancelled" else "Exam Postponed / Rescheduled"
                )
            }

        return LiveRadarFeed(
            stateFilter = stateFilter,
            latestVerifiedRecruitments = verified,
            latestPublishedVacancies = published,
            closingSoonApplications = closingSoon,
            latestResults = notices
                .filter { it.type == NoticeModuleType.RESULT || it.type == NoticeModuleType.MERIT_LIST }
                .map { it.toRadarItem() },
            latestAdmitCards = notices
                .filter { it.type == NoticeModuleType.ADMIT_CARD }
                .map { it.toRadarItem() },
            recentAnswerKeys = notices
                .filter { it.type == NoticeModuleType.ANSWER_KEY }
                .map { it.toRadarItem() },
            examPostponements = postponements,
            stateActivity = stateCounts.entries
                .sortedByDescending { it.value }
                .map { StateRadarActivity(stateCode = it.key, verifiedRecruitments = it.value) }
        )
    }
}

private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { task ->
        if (task.isSuccessful) {
            @Suppress("UNCHECKED_CAST")
            cont.resume(task.result as T)
        } else {
            cont.resumeWithException(
                task.exception ?: IllegalStateException("Firebase task failed without exception")
            )
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
interface FirebaseServerDataModule {
    @Binds
    @Singleton
    fun bindCloudServerDataSource(impl: FirebaseFirestoreServerDataSource): CloudServerDataSource
}

internal object NoOpCloudServerDataSource : CloudServerDataSource {
    override suspend fun fetchVerifiedRecruitments(stateCode: String?): List<Recruitment> =
        throw UnsupportedOperationException("CloudServerDataSource not configured")

    override suspend fun fetchRecruitmentById(id: String): Recruitment? = null

    override suspend fun fetchDocumentSpecs(recruitmentId: String): List<RecruitmentDocumentSpec> =
        throw UnsupportedOperationException("CloudServerDataSource not configured")

    override suspend fun fetchVerifiedNotices(
        moduleType: NoticeModuleType?,
        stateCode: String?
    ): List<NewsNotice> = throw UnsupportedOperationException("CloudServerDataSource not configured")

    override suspend fun fetchCalendarEvents(): List<ExamCalendarEvent> =
        throw UnsupportedOperationException("CloudServerDataSource not configured")

    override suspend fun fetchLiveRadar(stateCode: String?): LiveRadarFeed =
        throw UnsupportedOperationException("CloudServerDataSource not configured")
}
