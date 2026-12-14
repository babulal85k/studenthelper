export type EligibilityDecision = 'ELIGIBLE' | 'NOT_ELIGIBLE' | 'NEEDS_VERIFICATION';

export type ReservationCategory =
  | 'GENERAL'
  | 'OBC_NCL'
  | 'SC'
  | 'ST'
  | 'EWS'
  | 'PWBD'
  | 'EX_SERVICEMEN';

export type QualificationLevel =
  | 'CLASS_8'
  | 'CLASS_10'
  | 'CLASS_12'
  | 'ITI_DIPLOMA'
  | 'GRADUATE'
  | 'POST_GRADUATE'
  | 'DOCTORATE';

const QUALIFICATION_RANK: Record<QualificationLevel, number> = {
  CLASS_8: 1,
  CLASS_10: 2,
  CLASS_12: 3,
  ITI_DIPLOMA: 4,
  GRADUATE: 5,
  POST_GRADUATE: 6,
  DOCTORATE: 7,
};

const QUALIFICATION_LABEL: Record<QualificationLevel, string> = {
  CLASS_8: '8th Pass',
  CLASS_10: '10th / Matriculation',
  CLASS_12: '12th / Higher Secondary',
  ITI_DIPLOMA: 'ITI / Diploma',
  GRADUATE: "Graduate / Bachelor's Degree",
  POST_GRADUATE: "Post Graduate / Master's Degree",
  DOCTORATE: 'Ph.D. / Doctorate',
};

export interface EligibilityInput {
  dateOfBirthIso?: string | null;
  highestQualification?: string | null;
  qualifications?: string[];
  subjects?: string[];
  marksPercentage?: number | null;
  qualificationCompletedDateIso?: string | null;
  category?: ReservationCategory | null;
  domicileStateCode?: string | null;
  experienceYears?: number | null;
  confirmedConditions?: Record<string, boolean>;
}

export interface EligibilityRuleSet {
  recruitmentId: string;
  sourceNotificationUrl?: string | null;
  cutoffDateIso?: string | null;
  minAgeYears?: number | null;
  maxAgeYears?: number | null;
  categoryAgeRelaxations?: Partial<Record<ReservationCategory, number>>;
  requiredQualificationLevel?: QualificationLevel | null;
  requiredQualificationKeywords?: string[];
  requiredSubjects?: string[];
  minMarksPercentage?: number | null;
  requiredDomicileStates?: string[];
  minExperienceYears?: number | null;
  qualificationCompletionCutoffIso?: string | null;
  otherStatedConditions?: string[];
}

export interface EligibilityRuleEvaluation {
  ruleName: string;
  passed: boolean | null;
  explanation: string;
}

export interface EligibilityResult {
  recruitmentId: string;
  decision: EligibilityDecision;
  cutoffDateIso: string | null;
  rulesEvaluated: EligibilityRuleEvaluation[];
  missingInformation: string[];
  sourceNotificationUrl: string | null;
  disclaimer: string;
}

export interface CalendarDate {
  year: number;
  month: number;
  day: number;
}

export const ELIGIBILITY_DISCLAIMER =
  'Informational deterministic check only — not an official eligibility guarantee. Always confirm age cutoffs, relaxations, and special conditions in the official notification.';

function isLeapYear(year: number): boolean {
  return (year % 4 === 0 && year % 100 !== 0) || year % 400 === 0;
}

function daysInMonth(year: number, month: number): number {
  if ([1, 3, 5, 7, 8, 10, 12].includes(month)) return 31;
  if ([4, 6, 9, 11].includes(month)) return 30;
  if (month === 2) return isLeapYear(year) ? 29 : 28;
  return 0;
}

export function parseIsoDate(iso?: string | null): CalendarDate | null {
  if (!iso) return null;
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(iso.trim());
  if (!match) return null;
  const year = Number(match[1]);
  const month = Number(match[2]);
  const day = Number(match[3]);
  if (month < 1 || month > 12) return null;
  if (day < 1 || day > daysInMonth(year, month)) return null;
  return { year, month, day };
}

function compareDates(a: CalendarDate, b: CalendarDate): number {
  if (a.year !== b.year) return a.year - b.year;
  if (a.month !== b.month) return a.month - b.month;
  return a.day - b.day;
}

export function calculateExactAge(
  dob: CalendarDate,
  asOf: CalendarDate,
): { years: number; months: number; days: number } | null {
  if (compareDates(dob, asOf) > 0) return null;
  let years = asOf.year - dob.year;
  let months = asOf.month - dob.month;
  let days = asOf.day - dob.day;

  if (days < 0) {
    months -= 1;
    const prevMonth = asOf.month === 1 ? 12 : asOf.month - 1;
    const prevYear = asOf.month === 1 ? asOf.year - 1 : asOf.year;
    days += daysInMonth(prevYear, prevMonth);
  }
  if (months < 0) {
    years -= 1;
    months += 12;
  }
  return { years, months, days };
}

export function inferQualificationLevel(raw?: string | null): QualificationLevel | null {
  if (!raw || !raw.trim()) return null;
  const text = raw.toLowerCase();
  if (text.includes('ph.d') || text.includes('phd') || text.includes('doctorate')) return 'DOCTORATE';
  if (
    text.includes('post graduate') ||
    text.includes('postgraduate') ||
    text.includes('master') ||
    text.includes('m.sc') ||
    text.includes('m.tech') ||
    text.includes('mba') ||
    text.includes('mca')
  ) {
    return 'POST_GRADUATE';
  }
  if (
    text.includes('graduate') ||
    text.includes('bachelor') ||
    text.includes('degree') ||
    text.includes('b.tech') ||
    text.includes('b.e') ||
    text.includes('b.sc') ||
    text.includes('b.a') ||
    text.includes('b.com') ||
    text.includes('llb') ||
    text.includes('mbbs')
  ) {
    return 'GRADUATE';
  }
  if (text.includes('diploma') || text.includes('iti') || text.includes('polytechnic')) {
    return 'ITI_DIPLOMA';
  }
  if (
    text.includes('12th') ||
    text.includes('10+2') ||
    text.includes('higher secondary') ||
    text.includes('intermediate') ||
    text.includes('hsc')
  ) {
    return 'CLASS_12';
  }
  if (text.includes('10th') || text.includes('matric') || text.includes('high school')) {
    return 'CLASS_10';
  }
  if (text.includes('8th') || text.includes('middle')) return 'CLASS_8';
  return null;
}

export function evaluateDeterministicEligibility(
  input: EligibilityInput,
  rules: EligibilityRuleSet,
): EligibilityResult {
  const evaluations: EligibilityRuleEvaluation[] = [];
  const missing: string[] = [];

  // 1. Age rules
  if (rules.minAgeYears != null || rules.maxAgeYears != null) {
    const cutoff = parseIsoDate(rules.cutoffDateIso);
    if (!cutoff) {
      evaluations.push({
        ruleName: 'Age Limit',
        passed: null,
        explanation: 'Official age cutoff date is unavailable; verify age rules in official notice.',
      });
      missing.push('Official age cutoff date');
    } else {
      const dob = parseIsoDate(input.dateOfBirthIso);
      if (!dob) {
        evaluations.push({
          ruleName: 'Age Limit',
          passed: null,
          explanation: `Provide date of birth (YYYY-MM-DD) to compute age as of ${rules.cutoffDateIso}.`,
        });
        missing.push('Date of birth');
      } else {
        const age = calculateExactAge(dob, cutoff);
        if (!age) {
          evaluations.push({
            ruleName: 'Age Limit',
            passed: false,
            explanation: `Date of birth (${input.dateOfBirthIso}) is after cutoff date (${rules.cutoffDateIso}).`,
          });
        } else {
          const ageLabel = `${age.years}y ${age.months}m ${age.days}d as of ${rules.cutoffDateIso}`;
          if (rules.minAgeYears != null) {
            const ok = age.years >= rules.minAgeYears;
            evaluations.push({
              ruleName: `Minimum Age (${rules.minAgeYears} years)`,
              passed: ok,
              explanation: ok
                ? `Calculated age ${ageLabel} meets minimum requirement of ${rules.minAgeYears} years.`
                : `Calculated age ${ageLabel} is below minimum requirement of ${rules.minAgeYears} years.`,
            });
          }
          if (rules.maxAgeYears != null) {
            const relaxMap = rules.categoryAgeRelaxations ?? {};
            const relaxation = input.category ? (relaxMap[input.category] ?? 0) : 0;
            const effectiveMax = rules.maxAgeYears + relaxation;
            const within =
              age.years < effectiveMax ||
              (age.years === effectiveMax && age.months === 0 && age.days === 0);

            if (within) {
              const note =
                relaxation > 0 && input.category
                  ? ` (includes +${relaxation} years ${input.category} relaxation over base ${rules.maxAgeYears} years)`
                  : '';
              evaluations.push({
                ruleName: `Maximum Age (${effectiveMax} years)`,
                passed: true,
                explanation: `Calculated age ${ageLabel} is within upper limit of ${effectiveMax} years${note}.`,
              });
            } else if (!input.category && Object.keys(relaxMap).length > 0) {
              const maxRelax = Math.max(...Object.values(relaxMap).filter((v): v is number => typeof v === 'number'));
              const possible =
                age.years < rules.maxAgeYears + maxRelax ||
                (age.years === rules.maxAgeYears + maxRelax && age.months === 0 && age.days === 0);
              if (possible) {
                evaluations.push({
                  ruleName: `Maximum Age (${rules.maxAgeYears} years base)`,
                  passed: null,
                  explanation: `Calculated age ${ageLabel} exceeds base limit (${rules.maxAgeYears} years), but category relaxations up to +${maxRelax} years apply. Voluntarily provide category to evaluate.`,
                });
                missing.push('Category (optional, for age relaxation)');
              } else {
                evaluations.push({
                  ruleName: `Maximum Age (${rules.maxAgeYears} years)`,
                  passed: false,
                  explanation: `Calculated age ${ageLabel} exceeds both base limit (${rules.maxAgeYears} years) and maximum available relaxation (+${maxRelax} years).`,
                });
              }
            } else {
              evaluations.push({
                ruleName: `Maximum Age (${effectiveMax} years)`,
                passed: false,
                explanation: `Calculated age ${ageLabel} exceeds upper limit of ${effectiveMax} years.`,
              });
            }
          }
        }
      }
    }
  }

  // 2. Qualification level & keywords
  const candidateQuals = [
    ...(input.highestQualification ? [input.highestQualification] : []),
    ...(input.qualifications ?? []),
  ].filter((q) => q.trim().length > 0);

  if (rules.requiredQualificationLevel || (rules.requiredQualificationKeywords?.length ?? 0) > 0) {
    if (candidateQuals.length === 0) {
      evaluations.push({
        ruleName: 'Educational Qualification',
        passed: null,
        explanation: 'Add your educational qualification to check against notification criteria.',
      });
      missing.push('Educational qualification');
    } else {
      if (rules.requiredQualificationLevel) {
        const inferred = candidateQuals
          .map((q) => inferQualificationLevel(q))
          .filter((lvl): lvl is QualificationLevel => lvl !== null);
        if (inferred.length === 0) {
          evaluations.push({
            ruleName: `Educational Qualification (${QUALIFICATION_LABEL[rules.requiredQualificationLevel]})`,
            passed: null,
            explanation: `Could not deterministically map '${candidateQuals.join(', ')}' to a standard level. Verify equivalence in the notification.`,
          });
          missing.push('Standardized qualification level');
        } else {
          const highest = inferred.reduce((a, b) =>
            QUALIFICATION_RANK[b] > QUALIFICATION_RANK[a] ? b : a,
          );
          const ok = QUALIFICATION_RANK[highest] >= QUALIFICATION_RANK[rules.requiredQualificationLevel];
          evaluations.push({
            ruleName: `Educational Qualification (${QUALIFICATION_LABEL[rules.requiredQualificationLevel]})`,
            passed: ok,
            explanation: ok
              ? `Highest qualification (${QUALIFICATION_LABEL[highest]}) meets or exceeds ${QUALIFICATION_LABEL[rules.requiredQualificationLevel]}.`
              : `Highest qualification (${QUALIFICATION_LABEL[highest]}) is below required ${QUALIFICATION_LABEL[rules.requiredQualificationLevel]}.`,
          });
        }
      }

      if (rules.requiredQualificationKeywords && rules.requiredQualificationKeywords.length > 0) {
        const combined = candidateQuals.join(' ').toLowerCase();
        const matched = rules.requiredQualificationKeywords.some((kw) =>
          combined.includes(kw.toLowerCase()),
        );
        evaluations.push({
          ruleName: 'Specific Degree / Stream',
          passed: matched,
          explanation: matched
            ? `Qualification matches required stream (${rules.requiredQualificationKeywords.join(' / ')}).`
            : `Qualifications do not match required stream (${rules.requiredQualificationKeywords.join(' / ')}).`,
        });
      }
    }
  }

  // 3. Qualification completion date
  const completionCutoff = parseIsoDate(rules.qualificationCompletionCutoffIso);
  if (completionCutoff) {
    const completed = parseIsoDate(input.qualificationCompletedDateIso);
    if (!completed) {
      evaluations.push({
        ruleName: `Qualification Completion Cutoff (${rules.qualificationCompletionCutoffIso})`,
        passed: null,
        explanation: `Enter your qualification completion date to verify completion on or before ${rules.qualificationCompletionCutoffIso}.`,
      });
      missing.push('Qualification completion date');
    } else {
      const ok = compareDates(completed, completionCutoff) <= 0;
      evaluations.push({
        ruleName: `Qualification Completion Cutoff (${rules.qualificationCompletionCutoffIso})`,
        passed: ok,
        explanation: ok
          ? `Completed on ${input.qualificationCompletedDateIso}, on or before cutoff ${rules.qualificationCompletionCutoffIso}.`
          : `Completion date (${input.qualificationCompletedDateIso}) is after cutoff ${rules.qualificationCompletionCutoffIso}.`,
      });
    }
  }

  // 4. Required subjects
  if (rules.requiredSubjects && rules.requiredSubjects.length > 0) {
    const subs = (input.subjects ?? []).map((s) => s.trim().toLowerCase()).filter(Boolean);
    if (subs.length === 0) {
      evaluations.push({
        ruleName: 'Required Subjects',
        passed: null,
        explanation: `Notification requires subject(s): ${rules.requiredSubjects.join(', ')}.`,
      });
      missing.push('Subjects studied');
    } else {
      const missingSubs = rules.requiredSubjects.filter(
        (req) => !subs.some((s) => s.includes(req.trim().toLowerCase())),
      );
      const ok = missingSubs.length === 0;
      evaluations.push({
        ruleName: 'Required Subjects',
        passed: ok,
        explanation: ok
          ? `All required subjects (${rules.requiredSubjects.join(', ')}) are present.`
          : `Missing required subject(s): ${missingSubs.join(', ')}.`,
      });
    }
  }

  // 5. Minimum marks
  if (rules.minMarksPercentage != null) {
    if (input.marksPercentage == null) {
      evaluations.push({
        ruleName: `Minimum Marks (${rules.minMarksPercentage}%)`,
        passed: null,
        explanation: `Enter qualifying percentage to verify ${rules.minMarksPercentage}% threshold.`,
      });
      missing.push('Qualifying marks percentage');
    } else {
      const ok = input.marksPercentage >= rules.minMarksPercentage;
      evaluations.push({
        ruleName: `Minimum Marks (${rules.minMarksPercentage}%)`,
        passed: ok,
        explanation: ok
          ? `Marks (${input.marksPercentage}%) meet minimum requirement (${rules.minMarksPercentage}%).`
          : `Marks (${input.marksPercentage}%) are below required ${rules.minMarksPercentage}%.`,
      });
    }
  }

  // 6. Domicile state
  const restrictedStates = (rules.requiredDomicileStates ?? [])
    .map((s) => s.toUpperCase())
    .filter((s) => s && s !== 'IN');
  if (restrictedStates.length > 0) {
    const domicile = input.domicileStateCode?.toUpperCase();
    if (!domicile || domicile === 'IN') {
      evaluations.push({
        ruleName: `State Domicile (${restrictedStates.join(', ')})`,
        passed: null,
        explanation: `Select your domicile state to verify state-specific eligibility (${restrictedStates.join(', ')}).`,
      });
      missing.push('Domicile state');
    } else {
      const ok = restrictedStates.includes(domicile);
      evaluations.push({
        ruleName: `State Domicile (${restrictedStates.join(', ')})`,
        passed: ok,
        explanation: ok
          ? `Domicile state (${domicile}) matches eligible state coverage.`
          : `Domicile state (${domicile}) does not match required state(s): ${restrictedStates.join(', ')}.`,
      });
    }
  }

  // 7. Experience
  if (rules.minExperienceYears != null && rules.minExperienceYears > 0) {
    if (input.experienceYears == null) {
      evaluations.push({
        ruleName: `Work Experience (${rules.minExperienceYears} yrs)`,
        passed: null,
        explanation: `Enter relevant work experience to verify the ${rules.minExperienceYears}-year requirement.`,
      });
      missing.push('Relevant work experience');
    } else {
      const ok = input.experienceYears >= rules.minExperienceYears;
      evaluations.push({
        ruleName: `Work Experience (${rules.minExperienceYears} yrs)`,
        passed: ok,
        explanation: ok
          ? `Experience (${input.experienceYears} yrs) meets minimum requirement (${rules.minExperienceYears} yrs).`
          : `Experience (${input.experienceYears} yrs) is below required ${rules.minExperienceYears} yrs.`,
      });
    }
  }

  // 8. Other stated conditions
  for (const cond of rules.otherStatedConditions ?? []) {
    const confirmed = input.confirmedConditions?.[cond];
    if (confirmed === true) {
      evaluations.push({ ruleName: 'Additional Condition', passed: true, explanation: `Self-confirmed: ${cond}` });
    } else if (confirmed === false) {
      evaluations.push({ ruleName: 'Additional Condition', passed: false, explanation: `Condition not met: ${cond}` });
    } else {
      evaluations.push({ ruleName: 'Additional Condition', passed: null, explanation: `Manual verification needed: ${cond}` });
      missing.push(`Verify condition: ${cond}`);
    }
  }

  if (evaluations.length === 0) {
    evaluations.push({
      ruleName: 'Structured Notification Rules',
      passed: null,
      explanation: 'No structured rules are stored for this check yet. Consult the official notification.',
    });
    missing.push('Structured official notification rules');
  }

  const hasFailure = evaluations.some((e) => e.passed === false);
  const hasPending = evaluations.some((e) => e.passed === null) || missing.length > 0;
  const decision: EligibilityDecision = hasFailure
    ? 'NOT_ELIGIBLE'
    : hasPending
      ? 'NEEDS_VERIFICATION'
      : 'ELIGIBLE';

  return {
    recruitmentId: rules.recruitmentId,
    decision,
    cutoffDateIso: rules.cutoffDateIso ?? null,
    rulesEvaluated: evaluations,
    missingInformation: Array.from(new Set(missing)),
    sourceNotificationUrl: rules.sourceNotificationUrl ?? null,
    disclaimer: ELIGIBILITY_DISCLAIMER,
  };
}
