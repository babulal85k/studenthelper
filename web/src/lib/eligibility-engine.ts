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

const QUAL_RANK: Record<QualificationLevel, number> = {
  CLASS_8: 1,
  CLASS_10: 2,
  CLASS_12: 3,
  ITI_DIPLOMA: 4,
  GRADUATE: 5,
  POST_GRADUATE: 6,
  DOCTORATE: 7,
};

export interface EligibilityCheckPayload {
  dateOfBirthIso?: string;
  highestQualification?: string;
  subjects?: string[];
  marksPercentage?: number;
  qualificationCompletedDateIso?: string;
  category?: ReservationCategory;
  domicileStateCode?: string;
  experienceYears?: number;
  customRules: {
    cutoffDateIso?: string;
    minAgeYears?: number;
    maxAgeYears?: number;
    categoryAgeRelaxations?: Partial<Record<ReservationCategory, number>>;
    requiredQualificationLevel?: QualificationLevel;
    requiredSubjects?: string[];
    minMarksPercentage?: number;
    requiredDomicileStates?: string[];
    minExperienceYears?: number;
    qualificationCompletionCutoffIso?: string;
  };
}

export interface EligibilityRuleEvaluation {
  ruleName: string;
  passed: boolean | null;
  explanation: string;
}

export interface EligibilityCheckResponse {
  recruitmentId: string;
  decision: EligibilityDecision;
  cutoffDateIso: string | null;
  rulesEvaluated: EligibilityRuleEvaluation[];
  missingInformation: string[];
  sourceNotificationUrl: string | null;
  disclaimer: string;
}

function daysInMonth(year: number, month: number): number {
  if ([1, 3, 5, 7, 8, 10, 12].includes(month)) return 31;
  if ([4, 6, 9, 11].includes(month)) return 30;
  const leap = (year % 4 === 0 && year % 100 !== 0) || year % 400 === 0;
  return month === 2 ? (leap ? 29 : 28) : 0;
}

function parseIso(iso?: string): { y: number; m: number; d: number } | null {
  if (!iso) return null;
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(iso.trim());
  if (!match) return null;
  const y = Number(match[1]);
  const m = Number(match[2]);
  const d = Number(match[3]);
  if (m < 1 || m > 12 || d < 1 || d > daysInMonth(y, m)) return null;
  return { y, m, d };
}

function inferLevel(raw?: string): QualificationLevel | null {
  if (!raw) return null;
  const t = raw.toLowerCase();
  if (t.includes('phd') || t.includes('ph.d') || t.includes('doctorate')) return 'DOCTORATE';
  if (t.includes('post') || t.includes('master') || t.includes('m.tech') || t.includes('m.sc')) return 'POST_GRADUATE';
  if (t.includes('graduate') || t.includes('bachelor') || t.includes('b.tech') || t.includes('degree')) return 'GRADUATE';
  if (t.includes('diploma') || t.includes('iti')) return 'ITI_DIPLOMA';
  if (t.includes('12th') || t.includes('10+2') || t.includes('higher secondary')) return 'CLASS_12';
  if (t.includes('10th') || t.includes('matric')) return 'CLASS_10';
  if (t.includes('8th')) return 'CLASS_8';
  return null;
}

export function evaluateEligibilityLocally(
  payload: EligibilityCheckPayload,
): EligibilityCheckResponse {
  const rules = payload.customRules;
  const evaluations: EligibilityRuleEvaluation[] = [];
  const missing: string[] = [];

  if (rules.minAgeYears != null || rules.maxAgeYears != null) {
    const cutoff = parseIso(rules.cutoffDateIso);
    const dob = parseIso(payload.dateOfBirthIso);
    if (!cutoff) {
      evaluations.push({
        ruleName: 'Age Limit',
        passed: null,
        explanation: 'Enter cutoff date (YYYY-MM-DD) to compute exact age.',
      });
      missing.push('Age cutoff date');
    } else if (!dob) {
      evaluations.push({
        ruleName: 'Age Limit',
        passed: null,
        explanation: `Enter your Date of Birth (YYYY-MM-DD) to compute age on ${rules.cutoffDateIso}.`,
      });
      missing.push('Date of birth');
    } else {
      let years = cutoff.y - dob.y;
      let months = cutoff.m - dob.m;
      let days = cutoff.d - dob.d;
      if (days < 0) {
        months -= 1;
        const pm = cutoff.m === 1 ? 12 : cutoff.m - 1;
        const py = cutoff.m === 1 ? cutoff.y - 1 : cutoff.y;
        days += daysInMonth(py, pm);
      }
      if (months < 0) {
        years -= 1;
        months += 12;
      }
      if (years < 0) {
        evaluations.push({
          ruleName: 'Age Limit',
          passed: false,
          explanation: 'Date of birth is after cutoff date.',
        });
      } else {
        const label = `${years}y ${months}m ${days}d as of ${rules.cutoffDateIso}`;
        if (rules.minAgeYears != null) {
          const ok = years >= rules.minAgeYears;
          evaluations.push({
            ruleName: `Minimum Age (${rules.minAgeYears} yrs)`,
            passed: ok,
            explanation: ok ? `${label} meets minimum age.` : `${label} is below ${rules.minAgeYears} years.`,
          });
        }
        if (rules.maxAgeYears != null) {
          const relaxMap = rules.categoryAgeRelaxations ?? {};
          const relax = payload.category ? (relaxMap[payload.category] ?? 0) : 0;
          const effMax = rules.maxAgeYears + relax;
          const ok = years < effMax || (years === effMax && months === 0 && days === 0);
          if (ok) {
            evaluations.push({
              ruleName: `Maximum Age (${effMax} yrs)`,
              passed: true,
              explanation: `${label} is within upper limit (${effMax} yrs${relax > 0 ? `, includes +${relax} yrs ${payload.category} relaxation` : ''}).`,
            });
          } else if (!payload.category && Object.keys(relaxMap).length > 0) {
            const maxRelax = Math.max(...Object.values(relaxMap).filter((n): n is number => typeof n === 'number'));
            const possible = years < rules.maxAgeYears + maxRelax || (years === rules.maxAgeYears + maxRelax && months === 0 && days === 0);
            evaluations.push({
              ruleName: `Maximum Age (${rules.maxAgeYears} yrs base)`,
              passed: possible ? null : false,
              explanation: possible
                ? `${label} exceeds base limit (${rules.maxAgeYears} yrs) but may qualify with category age relaxation.`
                : `${label} exceeds maximum relaxed age limit.`,
            });
            if (possible) missing.push('Category (optional, for age relaxation)');
          } else {
            evaluations.push({
              ruleName: `Maximum Age (${effMax} yrs)`,
              passed: false,
              explanation: `${label} exceeds maximum limit of ${effMax} years.`,
            });
          }
        }
      }
    }
  }

  if (rules.requiredQualificationLevel) {
    const level = inferLevel(payload.highestQualification);
    if (!level) {
      evaluations.push({
        ruleName: 'Educational Qualification',
        passed: null,
        explanation: 'Select or enter your highest education level.',
      });
      missing.push('Educational qualification');
    } else {
      const ok = QUAL_RANK[level] >= QUAL_RANK[rules.requiredQualificationLevel];
      evaluations.push({
        ruleName: `Qualification (${rules.requiredQualificationLevel.replace('_', ' ')})`,
        passed: ok,
        explanation: ok
          ? `Your education (${level.replace('_', ' ')}) meets or exceeds the requirement.`
          : `Your education (${level.replace('_', ' ')}) is below required ${rules.requiredQualificationLevel.replace('_', ' ')}.`,
      });
    }
  }

  if (rules.minMarksPercentage != null) {
    if (payload.marksPercentage == null || Number.isNaN(payload.marksPercentage)) {
      evaluations.push({
        ruleName: `Minimum Marks (${rules.minMarksPercentage}%)`,
        passed: null,
        explanation: 'Enter your qualifying marks percentage.',
      });
      missing.push('Marks percentage');
    } else {
      const ok = payload.marksPercentage >= rules.minMarksPercentage;
      evaluations.push({
        ruleName: `Minimum Marks (${rules.minMarksPercentage}%)`,
        passed: ok,
        explanation: ok
          ? `${payload.marksPercentage}% meets minimum ${rules.minMarksPercentage}%.`
          : `${payload.marksPercentage}% is below minimum ${rules.minMarksPercentage}%.`,
      });
    }
  }

  const domList = (rules.requiredDomicileStates ?? []).filter((s) => s && s !== 'IN');
  if (domList.length > 0) {
    if (!payload.domicileStateCode || payload.domicileStateCode === 'IN') {
      evaluations.push({
        ruleName: `Domicile (${domList.join(', ')})`,
        passed: null,
        explanation: 'Select your domicile state to verify state-specific eligibility.',
      });
      missing.push('Domicile state');
    } else {
      const ok = domList.includes(payload.domicileStateCode.toUpperCase());
      evaluations.push({
        ruleName: `Domicile (${domList.join(', ')})`,
        passed: ok,
        explanation: ok
          ? `Domicile ${payload.domicileStateCode} matches eligible states.`
          : `Domicile ${payload.domicileStateCode} does not match required ${domList.join(', ')}.`,
      });
    }
  }

  const hasFail = evaluations.some((e) => e.passed === false);
  const hasPending = evaluations.some((e) => e.passed === null) || missing.length > 0;

  return {
    recruitmentId: 'custom-check',
    decision: hasFail ? 'NOT_ELIGIBLE' : hasPending ? 'NEEDS_VERIFICATION' : 'ELIGIBLE',
    cutoffDateIso: rules.cutoffDateIso ?? null,
    rulesEvaluated: evaluations,
    missingInformation: Array.from(new Set(missing)),
    sourceNotificationUrl: null,
    disclaimer:
      'Informational deterministic check only — not an official eligibility guarantee. Always confirm against the official recruitment notification.',
  };
}
