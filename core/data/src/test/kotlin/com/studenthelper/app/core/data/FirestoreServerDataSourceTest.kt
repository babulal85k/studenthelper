package com.studenthelper.app.core.data

import com.studenthelper.app.core.model.AuthorityCategory
import com.studenthelper.app.core.model.NoticeModuleType
import com.studenthelper.app.core.model.RadarStatusBadge
import com.studenthelper.app.core.model.VerificationStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirestoreServerDataSourceTest {

    @Test
    fun `maps Firestore recruitment and news documents accurately and synthesizes LiveRadarFeed`() {
        val rec = FirestoreDocumentMapper.toRecruitment(
            docId = "rec-cgpsc-1",
            data = mapOf(
                "referenceNumber" to "CGPSC/2026/01",
                "title" to "Chhattisgarh State Service Examination 2026",
                "authorityId" to "auth-cgpsc",
                "authorityCode" to "CGPSC",
                "authorityName" to "Chhattisgarh Public Service Commission",
                "category" to "STATE_PSC",
                "stateCodes" to listOf("CG"),
                "vacancyCount" to 242L,
                "closingDateIso" to "2026-07-31",
                "officialApplicationUrl" to "https://psc.cg.gov.in/apply",
                "verificationStatus" to "PUBLISHED",
                "revisionNumber" to 1L
            )
        )
        assertNotNull(rec)
        assertEquals(AuthorityCategory.STATE_PSC, rec!!.category)
        assertEquals(242, rec.vacancyCount)
        assertEquals(VerificationStatus.PUBLISHED, rec.verificationStatus)

        val admitCard = FirestoreDocumentMapper.toNewsNotice(
            docId = "ac-1",
            data = mapOf(
                "type" to "ADMIT_CARD",
                "title" to "CGPSC Prelims E-Admit Card 2026",
                "summary" to "Download from official CGPSC portal.",
                "authorityName" to "CGPSC",
                "stateCode" to "CG",
                "sourceUrl" to "https://psc.cg.gov.in/admit",
                "publishedAtIso" to "2026-08-01T10:00:00Z",
                "retrievedAtIso" to "2026-08-01T10:05:00Z",
                "verificationStatus" to "PUBLISHED",
                "revisionNumber" to 1L
            )
        )
        assertNotNull(admitCard)
        assertEquals(NoticeModuleType.ADMIT_CARD, admitCard!!.type)

        val radar = FirestoreDocumentMapper.buildLiveRadarFromCollections(
            stateFilter = "CG",
            recruitments = listOf(rec),
            notices = listOf(admitCard),
            events = emptyList()
        )
        assertEquals(1, radar.latestPublishedVacancies.size)
        assertEquals(RadarStatusBadge.PUBLISHED, radar.latestPublishedVacancies.first().statusBadge)
        assertTrue(radar.latestPublishedVacancies.first().isOfficiallyVerified)
        assertEquals(1, radar.latestAdmitCards.size)
        assertEquals("CG", radar.stateActivity.first().stateCode)
        assertEquals(1, radar.stateActivity.first().verifiedRecruitments)
    }
}
