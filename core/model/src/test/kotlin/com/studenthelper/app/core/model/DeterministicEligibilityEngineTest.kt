package com.studenthelper.app.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeterministicEligibilityEngineTest {

    private val baseRules = EligibilityRuleSet(
        recruitmentId = "rec-ssc-cgl",
        sourceNotificationUrl = "https://ssc.gov.in/notice.pdf",
        cutoffDateIso = "2026-08-01",
        minAgeYears = 18,
        maxAgeYears = 30,
        categoryAgeRelaxations = mapOf(
            ReservationCategory.OBC_NCL to 3,
            ReservationCategory.SC to 5,
            ReservationCategory.ST to 5,
            ReservationCategory.PWBD to 10
        ),
        requiredQualificationLevel = QualificationLevel.GRADUATE,
        requiredSubjects = listOf("Mathematics"),
        minMarksPercentage = 55.0,
        requiredDomicileStates = listOf("CG"),
        minExperienceYears = 1.0,
        qualificationCompletionCutoffIso = "2026-08-01"
    )

    @Test
    fun `exact age calculation handles leap year birthday and exact boundary`() {
        val exact30 = DeterministicEligibilityEngine.calculateExactAge(
            dob = CalendarDate(1996, 8, 1),
            asOf = CalendarDate(2026, 8, 1)
        )
        assertEquals(ExactAge(30, 0, 0), exact30)

        val oneDayOver30 = DeterministicEligibilityEngine.calculateExactAge(
            dob = CalendarDate(1996, 7, 31),
            asOf = CalendarDate(2026, 8, 1)
        )
        assertEquals(ExactAge(30, 0, 1), oneDayOver30)

        val leapDob = DeterministicEligibilityEngine.calculateExactAge(
            dob = CalendarDate(2000, 2, 29),
            asOf = CalendarDate(2026, 2, 28)
        )
        assertEquals(ExactAge(25, 11, 30), leapDob)
    }

    @Test
    fun `candidate meeting all rules returns ELIGIBLE with full rule trace`() {
        val input = EligibilityInput(
            dateOfBirthIso = "1998-05-10",
            highestQualification = "B.Sc. Computer Science (Graduate)",
            subjects = listOf("Mathematics", "Computer Science"),
            marksPercentage = 68.5,
            qualificationCompletedDateIso = "2021-06-15",
            category = ReservationCategory.GENERAL,
            domicileStateCode = "CG",
            experienceYears = 2.0
        )

        val result = DeterministicEligibilityEngine.evaluate(input, baseRules)
        assertEquals(EligibilityDecision.ELIGIBLE, result.decision)
        assertTrue(result.missingInformation.isEmpty())
        assertEquals("2026-08-01", result.cutoffDateIso)
        assertEquals("https://ssc.gov.in/notice.pdf", result.sourceNotificationUrl)
        assertTrue(result.rulesEvaluated.all { it.passed == true })
    }

    @Test
    fun `candidate one day over max age is NOT_ELIGIBLE for General but ELIGIBLE with OBC relaxation`() {
        val generalInput = EligibilityInput(
            dateOfBirthIso = "1996-07-31", // 30y 0m 1d on 2026-08-01
            highestQualification = "Graduate",
            subjects = listOf("Mathematics"),
            marksPercentage = 60.0,
            qualificationCompletedDateIso = "2020-06-01",
            category = ReservationCategory.GENERAL,
            domicileStateCode = "CG",
            experienceYears = 1.5
        )
        val generalResult = DeterministicEligibilityEngine.evaluate(generalInput, baseRules)
        assertEquals(EligibilityDecision.NOT_ELIGIBLE, generalResult.decision)

        val obcResult = DeterministicEligibilityEngine.evaluate(
            generalInput.copy(category = ReservationCategory.OBC_NCL),
            baseRules
        )
        assertEquals(EligibilityDecision.ELIGIBLE, obcResult.decision)
    }

    @Test
    fun `missing voluntary category when relaxation could apply yields NEEDS_VERIFICATION`() {
        val noCategoryInput = EligibilityInput(
            dateOfBirthIso = "1994-08-01", // 32y on 2026-08-01 -> within OBC/SC/ST relaxation
            highestQualification = "Graduate",
            subjects = listOf("Mathematics"),
            marksPercentage = 60.0,
            qualificationCompletedDateIso = "2020-06-01",
            category = null,
            domicileStateCode = "CG",
            experienceYears = 2.0
        )
        val result = DeterministicEligibilityEngine.evaluate(noCategoryInput, baseRules)
        assertEquals(EligibilityDecision.NEEDS_VERIFICATION, result.decision)
        assertTrue(result.missingInformation.any { it.contains("Category", ignoreCase = true) })
    }

    @Test
    fun `under minimum age or wrong domicile or low marks returns NOT_ELIGIBLE`() {
        val underage = EligibilityInput(
            dateOfBirthIso = "2008-08-02", // 17y 11m 30d
            highestQualification = "Graduate",
            subjects = listOf("Mathematics"),
            marksPercentage = 60.0,
            qualificationCompletedDateIso = "2026-06-01",
            category = ReservationCategory.SC,
            domicileStateCode = "CG",
            experienceYears = 1.0
        )
        assertEquals(
            EligibilityDecision.NOT_ELIGIBLE,
            DeterministicEligibilityEngine.evaluate(underage, baseRules).decision
        )

        val wrongDomicile = underage.copy(dateOfBirthIso = "2000-01-01", domicileStateCode = "MH")
        assertEquals(
            EligibilityDecision.NOT_ELIGIBLE,
            DeterministicEligibilityEngine.evaluate(wrongDomicile, baseRules).decision
        )

        val lowMarks = underage.copy(dateOfBirthIso = "2000-01-01", marksPercentage = 54.9)
        assertEquals(
            EligibilityDecision.NOT_ELIGIBLE,
            DeterministicEligibilityEngine.evaluate(lowMarks, baseRules).decision
        )
    }

    @Test
    fun `unconfirmed special conditions yield NEEDS_VERIFICATION`() {
        val rulesWithCondition = EligibilityRuleSet(
            recruitmentId = "rec-police",
            cutoffDateIso = "2026-08-01",
            minAgeYears = 18,
            maxAgeYears = 28,
            otherStatedConditions = listOf("Minimum height 168 cm for male candidates")
        )
        val input = EligibilityInput(dateOfBirthIso = "2002-01-01")
        val pending = DeterministicEligibilityEngine.evaluate(input, rulesWithCondition)
        assertEquals(EligibilityDecision.NEEDS_VERIFICATION, pending.decision)

        val confirmed = DeterministicEligibilityEngine.evaluate(
            input.copy(confirmedConditions = mapOf("Minimum height 168 cm for male candidates" to true)),
            rulesWithCondition
        )
        assertEquals(EligibilityDecision.ELIGIBLE, confirmed.decision)
    }

    @Test
    fun `invalid calendar dates are rejected safely`() {
        assertNull(CalendarDate.parseIso("2025-02-29"))
        assertNull(CalendarDate.parseIso("2026-13-01"))
        assertNull(CalendarDate.parseIso("not-a-date"))
    }
}
