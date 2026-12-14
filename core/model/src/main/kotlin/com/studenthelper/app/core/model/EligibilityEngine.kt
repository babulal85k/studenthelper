package com.studenthelper.app.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class QualificationLevel(val rank: Int, val displayName: String) {
    CLASS_8(1, "8th Pass"),
    CLASS_10(2, "10th / Matriculation"),
    CLASS_12(3, "12th / Higher Secondary"),
    ITI_DIPLOMA(4, "ITI / Diploma"),
    GRADUATE(5, "Graduate / Bachelor's Degree"),
    POST_GRADUATE(6, "Post Graduate / Master's Degree"),
    DOCTORATE(7, "Ph.D. / Doctorate");

    companion object {
        fun inferFromText(raw: String?): QualificationLevel? {
            if (raw.isNullOrBlank()) return null
            val text = raw.lowercase()
            return when {
                text.contains("ph.d") || text.contains("phd") || text.contains("doctorate") -> DOCTORATE
                text.contains("post graduate") || text.contains("postgraduate") ||
                    text.contains("master") || text.contains("m.sc") || text.contains("m.tech") ||
                    text.contains("m.a") || text.contains("mba") || text.contains("mca") -> POST_GRADUATE
                text.contains("graduate") || text.contains("bachelor") || text.contains("degree") ||
                    text.contains("b.tech") || text.contains("b.e") || text.contains("b.sc") ||
                    text.contains("b.a") || text.contains("b.com") || text.contains("llb") ||
                    text.contains("mbbs") -> GRADUATE
                text.contains("diploma") || text.contains("iti") || text.contains("polytechnic") -> ITI_DIPLOMA
                text.contains("12th") || text.contains("10+2") || text.contains("higher secondary") ||
                    text.contains("intermediate") || text.contains("hsc") -> CLASS_12
                text.contains("10th") || text.contains("matric") || text.contains("ssc") ||
                    text.contains("high school") -> CLASS_10
                text.contains("8th") || text.contains("middle") -> CLASS_8
                else -> null
            }
        }
    }
}

@Serializable
data class EligibilityInput(
    val dateOfBirthIso: String? = null,
    val highestQualification: String? = null,
    val qualifications: List<String> = emptyList(),
    val subjects: List<String> = emptyList(),
    val marksPercentage: Double? = null,
    val qualificationCompletedDateIso: String? = null,
    val category: ReservationCategory? = null,
    val domicileStateCode: String? = null,
    val experienceYears: Double? = null,
    val confirmedConditions: Map<String, Boolean> = emptyMap()
)

@Serializable
data class EligibilityRuleSet(
    val recruitmentId: String,
    val sourceNotificationUrl: String? = null,
    val cutoffDateIso: String? = null,
    val minAgeYears: Int? = null,
    val maxAgeYears: Int? = null,
    val categoryAgeRelaxations: Map<ReservationCategory, Int> = emptyMap(),
    val requiredQualificationLevel: QualificationLevel? = null,
    val requiredQualificationKeywords: List<String> = emptyList(),
    val requiredSubjects: List<String> = emptyList(),
    val minMarksPercentage: Double? = null,
    val requiredDomicileStates: List<String> = emptyList(),
    val minExperienceYears: Double? = null,
    val qualificationCompletionCutoffIso: String? = null,
    val otherStatedConditions: List<String> = emptyList()
)

data class CalendarDate(val year: Int, val month: Int, val day: Int) : Comparable<CalendarDate> {
    override fun compareTo(other: CalendarDate): Int {
        if (year != other.year) return year.compareTo(other.year)
        if (month != other.month) return month.compareTo(other.month)
        return day.compareTo(other.day)
    }

    override fun toString(): String = "%04d-%02d-%02d".format(year, month, day)

    companion object {
        fun parseIso(iso: String?): CalendarDate? {
            if (iso.isNullOrBlank()) return null
            val match = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$").matchEntire(iso.trim()) ?: return null
            val year = match.groupValues[1].toIntOrNull() ?: return null
            val month = match.groupValues[2].toIntOrNull() ?: return null
            val day = match.groupValues[3].toIntOrNull() ?: return null
            if (month !in 1..12) return null
            val maxDay = daysInMonth(year, month)
            if (day !in 1..maxDay) return null
            return CalendarDate(year, month, day)
        }

        fun isLeapYear(year: Int): Boolean =
            (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0)

        fun daysInMonth(year: Int, month: Int): Int = when (month) {
            1, 3, 5, 7, 8, 10, 12 -> 31
            4, 6, 9, 11 -> 30
            2 -> if (isLeapYear(year)) 29 else 28
            else -> 0
        }
    }
}

data class ExactAge(val years: Int, val months: Int, val days: Int)

/**
 * Pure deterministic eligibility rules engine.
 * Never relies on AI inference and never issues an official eligibility guarantee.
 */
object DeterministicEligibilityEngine {

    const val OFFICIAL_DISCLAIMER =
        "Informational deterministic check only — not an official eligibility guarantee. " +
            "Always confirm age cutoffs, relaxations, and special conditions in the official notification."

    fun calculateExactAge(dob: CalendarDate, asOf: CalendarDate): ExactAge? {
        if (dob > asOf) return null
        var years = asOf.year - dob.year
        var months = asOf.month - dob.month
        var days = asOf.day - dob.day

        if (days < 0) {
            months -= 1
            val prevMonth = if (asOf.month == 1) 12 else asOf.month - 1
            val prevYear = if (asOf.month == 1) asOf.year - 1 else asOf.year
            days += CalendarDate.daysInMonth(prevYear, prevMonth)
        }
        if (months < 0) {
            years -= 1
            months += 12
        }
        return ExactAge(years, months, days)
    }

    fun evaluate(input: EligibilityInput, rules: EligibilityRuleSet): EligibilityResult {
        val evaluations = mutableListOf<EligibilityRuleEvaluation>()
        val missing = mutableListOf<String>()

        evaluateAgeRules(input, rules, evaluations, missing)
        evaluateQualificationRules(input, rules, evaluations, missing)
        evaluateCompletionDateRule(input, rules, evaluations, missing)
        evaluateSubjectsRule(input, rules, evaluations, missing)
        evaluateMarksRule(input, rules, evaluations, missing)
        evaluateDomicileRule(input, rules, evaluations, missing)
        evaluateExperienceRule(input, rules, evaluations, missing)
        evaluateOtherConditions(input, rules, evaluations, missing)

        if (evaluations.isEmpty()) {
            evaluations += EligibilityRuleEvaluation(
                ruleName = "Structured Notification Rules",
                passed = null,
                explanation = "No machine-structured eligibility rules are published for this recruitment yet. Check the official notification."
            )
            missing += "Structured official notification rules"
        }

        val hasFailure = evaluations.any { it.passed == false }
        val hasPending = evaluations.any { it.passed == null } || missing.isNotEmpty()
        val decision = when {
            hasFailure -> EligibilityDecision.NOT_ELIGIBLE
            hasPending -> EligibilityDecision.NEEDS_VERIFICATION
            else -> EligibilityDecision.ELIGIBLE
        }

        return EligibilityResult(
            recruitmentId = rules.recruitmentId,
            decision = decision,
            cutoffDateIso = rules.cutoffDateIso,
            rulesEvaluated = evaluations,
            missingInformation = missing.distinct(),
            sourceNotificationUrl = rules.sourceNotificationUrl,
            disclaimer = OFFICIAL_DISCLAIMER
        )
    }

    private fun evaluateAgeRules(
        input: EligibilityInput,
        rules: EligibilityRuleSet,
        evaluations: MutableList<EligibilityRuleEvaluation>,
        missing: MutableList<String>
    ) {
        if (rules.minAgeYears == null && rules.maxAgeYears == null) return

        val cutoff = CalendarDate.parseIso(rules.cutoffDateIso)
        if (cutoff == null) {
            evaluations += EligibilityRuleEvaluation(
                ruleName = "Age Limit",
                passed = null,
                explanation = "Official age cutoff date is unavailable; verify exact age eligibility in the official notification."
            )
            missing += "Official age cutoff date"
            return
        }

        val dob = CalendarDate.parseIso(input.dateOfBirthIso)
        if (dob == null) {
            evaluations += EligibilityRuleEvaluation(
                ruleName = "Age Limit",
                passed = null,
                explanation = "Provide your date of birth (YYYY-MM-DD) to compute age as of ${cutoff}."
            )
            missing += "Date of birth"
            return
        }

        val age = calculateExactAge(dob, cutoff)
        if (age == null) {
            evaluations += EligibilityRuleEvaluation(
                ruleName = "Age Limit",
                passed = false,
                explanation = "Date of birth ($dob) is after the cutoff date ($cutoff)."
            )
            return
        }

        val ageLabel = "${age.years}y ${age.months}m ${age.days}d as of $cutoff"

        rules.minAgeYears?.let { minAge ->
            val ok = age.years >= minAge
            evaluations += EligibilityRuleEvaluation(
                ruleName = "Minimum Age ($minAge years)",
                passed = ok,
                explanation = if (ok) {
                    "Calculated age $ageLabel meets minimum requirement of $minAge years."
                } else {
                    "Calculated age $ageLabel is below the minimum requirement of $minAge years."
                }
            )
        }

        rules.maxAgeYears?.let { baseMaxAge ->
            val relaxation = input.category?.let { rules.categoryAgeRelaxations[it] ?: 0 } ?: 0
            val effectiveMax = baseMaxAge + relaxation
            val withinUpperBound = age.years < effectiveMax ||
                (age.years == effectiveMax && age.months == 0 && age.days == 0)

            if (withinUpperBound) {
                val relaxationNote = if (relaxation > 0 && input.category != null) {
                    " (includes +$relaxation years ${input.category.name} relaxation over base $baseMaxAge years)"
                } else {
                    ""
                }
                evaluations += EligibilityRuleEvaluation(
                    ruleName = "Maximum Age ($effectiveMax years)",
                    passed = true,
                    explanation = "Calculated age $ageLabel is within the upper limit of $effectiveMax years$relaxationNote."
                )
            } else if (input.category == null && rules.categoryAgeRelaxations.isNotEmpty()) {
                val maxPossibleRelaxation = rules.categoryAgeRelaxations.values.maxOrNull() ?: 0
                val couldQualifyWithRelaxation = age.years < (baseMaxAge + maxPossibleRelaxation) ||
                    (age.years == (baseMaxAge + maxPossibleRelaxation) && age.months == 0 && age.days == 0)
                if (couldQualifyWithRelaxation) {
                    evaluations += EligibilityRuleEvaluation(
                        ruleName = "Maximum Age ($baseMaxAge years base)",
                        passed = null,
                        explanation = "Calculated age $ageLabel exceeds base limit ($baseMaxAge years), but category age relaxations up to +$maxPossibleRelaxation years exist. Optionally select your category to check relaxation."
                    )
                    missing += "Category (optional, for age relaxation)"
                } else {
                    evaluations += EligibilityRuleEvaluation(
                        ruleName = "Maximum Age ($baseMaxAge years)",
                        passed = false,
                        explanation = "Calculated age $ageLabel exceeds both base limit ($baseMaxAge years) and maximum available relaxation (+$maxPossibleRelaxation years)."
                    )
                }
            } else {
                val relaxationNote = if (relaxation > 0 && input.category != null) {
                    " even with +$relaxation years ${input.category.name} relaxation"
                } else {
                    ""
                }
                evaluations += EligibilityRuleEvaluation(
                    ruleName = "Maximum Age ($effectiveMax years)",
                    passed = false,
                    explanation = "Calculated age $ageLabel exceeds upper age limit of $effectiveMax years$relaxationNote."
                )
            }
        }
    }

    private fun evaluateQualificationRules(
        input: EligibilityInput,
        rules: EligibilityRuleSet,
        evaluations: MutableList<EligibilityRuleEvaluation>,
        missing: MutableList<String>
    ) {
        if (rules.requiredQualificationLevel == null && rules.requiredQualificationKeywords.isEmpty()) return

        val candidateQuals = buildList {
            input.highestQualification?.takeIf { it.isNotBlank() }?.let(::add)
            addAll(input.qualifications.filter { it.isNotBlank() })
        }

        if (candidateQuals.isEmpty()) {
            evaluations += EligibilityRuleEvaluation(
                ruleName = "Educational Qualification",
                passed = null,
                explanation = "Add your educational qualification to check against required education criteria."
            )
            missing += "Educational qualification"
            return
        }

        rules.requiredQualificationLevel?.let { requiredLevel ->
            val highestCandidateLevel = candidateQuals
                .mapNotNull { QualificationLevel.inferFromText(it) }
                .maxByOrNull { it.rank }

            if (highestCandidateLevel == null) {
                evaluations += EligibilityRuleEvaluation(
                    ruleName = "Educational Qualification (${requiredLevel.displayName})",
                    passed = null,
                    explanation = "Could not deterministically map '${candidateQuals.joinToString(", ")}' to a standard qualification level. Verify equivalence in the notification."
                )
                missing += "Standardized qualification level"
            } else {
                val ok = highestCandidateLevel.rank >= requiredLevel.rank
                evaluations += EligibilityRuleEvaluation(
                    ruleName = "Educational Qualification (${requiredLevel.displayName})",
                    passed = ok,
                    explanation = if (ok) {
                        "Highest qualification (${highestCandidateLevel.displayName}) meets or exceeds ${requiredLevel.displayName}."
                    } else {
                        "Highest qualification (${highestCandidateLevel.displayName}) is below required ${requiredLevel.displayName}."
                    }
                )
            }
        }

        if (rules.requiredQualificationKeywords.isNotEmpty()) {
            val combined = candidateQuals.joinToString(" ").lowercase()
            val matched = rules.requiredQualificationKeywords.any { kw ->
                combined.contains(kw.lowercase())
            }
            evaluations += EligibilityRuleEvaluation(
                ruleName = "Specific Degree / Stream",
                passed = matched,
                explanation = if (matched) {
                    "Qualification matches required stream (${rules.requiredQualificationKeywords.joinToString(" / ")})."
                } else {
                    "None of your qualifications match the required stream keywords (${rules.requiredQualificationKeywords.joinToString(" / ")})."
                }
            )
        }
    }

    private fun evaluateCompletionDateRule(
        input: EligibilityInput,
        rules: EligibilityRuleSet,
        evaluations: MutableList<EligibilityRuleEvaluation>,
        missing: MutableList<String>
    ) {
        val cutoffIso = rules.qualificationCompletionCutoffIso ?: return
        val cutoff = CalendarDate.parseIso(cutoffIso) ?: return
        val completed = CalendarDate.parseIso(input.qualificationCompletedDateIso)
        if (completed == null) {
            evaluations += EligibilityRuleEvaluation(
                ruleName = "Qualification Completion Cutoff ($cutoff)",
                passed = null,
                explanation = "Enter your qualification completion/result date to confirm completion on or before $cutoff."
            )
            missing += "Qualification completion date"
            return
        }
        val ok = completed <= cutoff
        evaluations += EligibilityRuleEvaluation(
            ruleName = "Qualification Completion Cutoff ($cutoff)",
            passed = ok,
            explanation = if (ok) {
                "Qualification completed on $completed, on or before cutoff $cutoff."
            } else {
                "Qualification completion date ($completed) is after the required cutoff ($cutoff)."
            }
        )
    }

    private fun evaluateSubjectsRule(
        input: EligibilityInput,
        rules: EligibilityRuleSet,
        evaluations: MutableList<EligibilityRuleEvaluation>,
        missing: MutableList<String>
    ) {
        if (rules.requiredSubjects.isEmpty()) return
        if (input.subjects.isEmpty()) {
            evaluations += EligibilityRuleEvaluation(
                ruleName = "Required Subjects",
                passed = null,
                explanation = "Notification requires subject(s): ${rules.requiredSubjects.joinToString(", ")}. Enter your subjects to verify."
            )
            missing += "Subjects studied"
            return
        }
        val candidateSubjects = input.subjects.map { it.trim().lowercase() }
        val missingSubjects = rules.requiredSubjects.filter { req ->
            candidateSubjects.none { it.contains(req.trim().lowercase()) }
        }
        val ok = missingSubjects.isEmpty()
        evaluations += EligibilityRuleEvaluation(
            ruleName = "Required Subjects",
            passed = ok,
            explanation = if (ok) {
                "All required subjects (${rules.requiredSubjects.joinToString(", ")}) are present."
            } else {
                "Missing required subject(s): ${missingSubjects.joinToString(", ")}."
            }
        )
    }

    private fun evaluateMarksRule(
        input: EligibilityInput,
        rules: EligibilityRuleSet,
        evaluations: MutableList<EligibilityRuleEvaluation>,
        missing: MutableList<String>
    ) {
        val minMarks = rules.minMarksPercentage ?: return
        val actual = input.marksPercentage
        if (actual == null) {
            evaluations += EligibilityRuleEvaluation(
                ruleName = "Minimum Marks ($minMarks%)",
                passed = null,
                explanation = "Enter your qualifying exam percentage to check the $minMarks% threshold."
            )
            missing += "Qualifying marks percentage"
            return
        }
        val ok = actual >= minMarks
        evaluations += EligibilityRuleEvaluation(
            ruleName = "Minimum Marks ($minMarks%)",
            passed = ok,
            explanation = if (ok) {
                "Entered marks ($actual%) meet minimum requirement ($minMarks%)."
            } else {
                "Entered marks ($actual%) are below minimum requirement ($minMarks%)."
            }
        )
    }

    private fun evaluateDomicileRule(
        input: EligibilityInput,
        rules: EligibilityRuleSet,
        evaluations: MutableList<EligibilityRuleEvaluation>,
        missing: MutableList<String>
    ) {
        val restrictedStates = rules.requiredDomicileStates
            .map { it.uppercase() }
            .filter { it.isNotBlank() && it != "IN" }
        if (restrictedStates.isEmpty()) return

        val domicile = input.domicileStateCode?.uppercase()?.takeIf { it.isNotBlank() && it != "IN" }
        if (domicile == null) {
            evaluations += EligibilityRuleEvaluation(
                ruleName = "State Domicile (${restrictedStates.joinToString(", ")})",
                passed = null,
                explanation = "Select your domicile state to verify state-specific eligibility (${restrictedStates.joinToString(", ")})."
            )
            missing += "Domicile state"
            return
        }
        val ok = domicile in restrictedStates
        evaluations += EligibilityRuleEvaluation(
            ruleName = "State Domicile (${restrictedStates.joinToString(", ")})",
            passed = ok,
            explanation = if (ok) {
                "Domicile state ($domicile) matches eligible state coverage."
            } else {
                "Domicile state ($domicile) does not match required state(s): ${restrictedStates.joinToString(", ")}."
            }
        )
    }

    private fun evaluateExperienceRule(
        input: EligibilityInput,
        rules: EligibilityRuleSet,
        evaluations: MutableList<EligibilityRuleEvaluation>,
        missing: MutableList<String>
    ) {
        val minExp = rules.minExperienceYears ?: return
        if (minExp <= 0.0) return
        val actual = input.experienceYears
        if (actual == null) {
            evaluations += EligibilityRuleEvaluation(
                ruleName = "Work Experience ($minExp yrs)",
                passed = null,
                explanation = "Enter relevant work experience (years) to verify the $minExp-year requirement."
            )
            missing += "Relevant work experience"
            return
        }
        val ok = actual >= minExp
        evaluations += EligibilityRuleEvaluation(
            ruleName = "Work Experience ($minExp yrs)",
            passed = ok,
            explanation = if (ok) {
                "Experience ($actual yrs) meets minimum requirement ($minExp yrs)."
            } else {
                "Experience ($actual yrs) is below required $minExp yrs."
            }
        )
    }

    private fun evaluateOtherConditions(
        input: EligibilityInput,
        rules: EligibilityRuleSet,
        evaluations: MutableList<EligibilityRuleEvaluation>,
        missing: MutableList<String>
    ) {
        rules.otherStatedConditions.forEach { condition ->
            val confirmed = input.confirmedConditions[condition]
            when (confirmed) {
                true -> evaluations += EligibilityRuleEvaluation(
                    ruleName = "Additional Condition",
                    passed = true,
                    explanation = "Self-confirmed: $condition"
                )
                false -> evaluations += EligibilityRuleEvaluation(
                    ruleName = "Additional Condition",
                    passed = false,
                    explanation = "Condition not met: $condition"
                )
                null -> {
                    evaluations += EligibilityRuleEvaluation(
                        ruleName = "Additional Condition",
                        passed = null,
                        explanation = "Manual verification needed: $condition"
                    )
                    missing += "Verify condition: $condition"
                }
            }
        }
    }

    /**
     * Derives a conservative rule set from a verified Recruitment record.
     * Never invents missing cutoff dates or unstated rules.
     */
    fun ruleSetFromRecruitment(recruitment: Recruitment): EligibilityRuleSet {
        val ageMatch = recruitment.ageLimitSummary?.let {
            Regex("(\\d{2})\\s*[-–to]+\\s*(\\d{2})").find(it)
        }
        val minAge = ageMatch?.groupValues?.get(1)?.toIntOrNull()
        val maxAge = ageMatch?.groupValues?.get(2)?.toIntOrNull()
        val relaxations = parseRelaxations(recruitment.categoryRelaxationsSummary)
        val requiredLevel = QualificationLevel.inferFromText(recruitment.qualificationSummary)
        val domicileStates = recruitment.stateCodes.filter { !it.equals("IN", ignoreCase = true) }

        return EligibilityRuleSet(
            recruitmentId = recruitment.id,
            sourceNotificationUrl = recruitment.officialNotificationUrl,
            cutoffDateIso = recruitment.closingDateIso,
            minAgeYears = minAge,
            maxAgeYears = maxAge,
            categoryAgeRelaxations = relaxations,
            requiredQualificationLevel = requiredLevel,
            requiredDomicileStates = if (recruitment.stateCodes.any { it.equals("IN", ignoreCase = true) }) {
                emptyList()
            } else {
                domicileStates
            },
            otherStatedConditions = listOfNotNull(
                recruitment.qualificationSummary?.takeIf { requiredLevel == null }?.let {
                    "Confirm qualification equivalence: $it"
                }
            )
        )
    }

    internal fun parseRelaxations(summary: String?): Map<ReservationCategory, Int> {
        if (summary.isNullOrBlank()) return emptyMap()
        val result = mutableMapOf<ReservationCategory, Int>()
        val lower = summary.lowercase()
        Regex("sc\\s*/\\s*st[^\\d]{0,12}(\\d{1,2})").find(lower)?.groupValues?.get(1)?.toIntOrNull()?.let {
            result[ReservationCategory.SC] = it
            result[ReservationCategory.ST] = it
        }
        Regex("\\bsc\\b[^\\d]{0,12}(\\d{1,2})").find(lower)?.groupValues?.get(1)?.toIntOrNull()?.let {
            result.putIfAbsent(ReservationCategory.SC, it)
        }
        Regex("\\bst\\b[^\\d]{0,12}(\\d{1,2})").find(lower)?.groupValues?.get(1)?.toIntOrNull()?.let {
            result.putIfAbsent(ReservationCategory.ST, it)
        }
        Regex("\\bobc\\b[^\\d]{0,16}(\\d{1,2})").find(lower)?.groupValues?.get(1)?.toIntOrNull()?.let {
            result[ReservationCategory.OBC_NCL] = it
        }
        Regex("(pwbd|pwd)[^\\d]{0,16}(\\d{1,2})").find(lower)?.groupValues?.get(2)?.toIntOrNull()?.let {
            result[ReservationCategory.PWBD] = it
        }
        Regex("(ex-servicemen|esm)[^\\d]{0,16}(\\d{1,2})").find(lower)?.groupValues?.get(2)?.toIntOrNull()?.let {
            result[ReservationCategory.EX_SERVICEMEN] = it
        }
        return result
    }
}
