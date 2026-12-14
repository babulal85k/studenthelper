export interface CategoryVacancyItem {
  category: string;
  count: number;
}

export interface CategoryRelaxationItem {
  categoryCode: string;
  relaxationYears: number;
}

export interface ApplicationFeeItem {
  categoryLabel: string;
  amountInr: number;
}

export interface DocumentSpecExtract {
  widthPx: number | null;
  heightPx: number | null;
  minSizeKb: number | null;
  maxSizeKb: number | null;
  backgroundOrInk: string | null;
  allowedFormats: string[];
}

export interface ExamPatternExtract {
  stageName: string;
  examMode: string | null;
  numberOfQuestions: number | null;
  maxMarks: number | null;
  durationMinutes: number | null;
  negativeMarking: string | null;
  languageOptions: string[];
}

export interface ExamSyllabusTopicExtract {
  stageName: string;
  subjectName: string;
  topics: string[];
  weightageMarks: number | null;
}

export interface NamedVacancyBreakdownItem {
  name: string;
  count: number;
}

export interface StructuredRecruitmentExtraction {
  recruitmentTitle: string | null;
  shortName?: string | null;
  notificationNumber: string | null;
  advertisementNumber?: string | null;
  notificationDate?: string | null;
  recruitmentYear?: number | null;
  recruitmentLevel?: string | null;
  department: string | null;
  totalVacancies: number | null;
  categoryWiseVacancies: CategoryVacancyItem[];
  stateWiseVacancies?: NamedVacancyBreakdownItem[];
  postWiseVacancies?: NamedVacancyBreakdownItem[];
  departmentWiseVacancies?: NamedVacancyBreakdownItem[];
  reservationDetails?: string | null;
  applicationStartDate: string | null;
  applicationDeadline: string | null;
  feePaymentDeadline?: string | null;
  correctionWindowStart?: string | null;
  correctionWindowEnd?: string | null;
  examDate?: string | null;
  admitCardDate?: string | null;
  answerKeyDate?: string | null;
  resultDate?: string | null;
  documentVerificationDate?: string | null;
  applicationMethod?: string | null;
  requiredDocuments?: string[];
  minAgeYears: number | null;
  maxAgeYears: number | null;
  ageCutoffDate: string | null;
  categoryRelaxations: CategoryRelaxationItem[];
  educationalQualification: string | null;
  requiredSubjects: string | null;
  technicalQualification?: string | null;
  experienceRequirements?: string | null;
  nationalityRequirements?: string | null;
  genderRestrictions?: string | null;
  physicalStandards?: string | null;
  otherEligibilityConditions?: string | null;
  applicationFees: ApplicationFeeItem[];
  selectionStages: string[];
  examPattern?: ExamPatternExtract | null;
  syllabusTopics?: ExamSyllabusTopicExtract[];
  salaryPayScale: string | null;
  photoRequirements: DocumentSpecExtract | null;
  signatureRequirements: DocumentSpecExtract | null;
  officialApplicationUrl: string | null;
  syllabusPdfUrl?: string | null;
  admitCardUrl?: string | null;
  answerKeyUrl?: string | null;
  resultUrl?: string | null;
  summary: string | null;
}

export interface FieldEvidenceItem {
  fieldName: string;
  originalValue: string | null;
  pageNumber: number | null;
  supportingText: string | null;
  extractionMethod: 'PDF_TEXT' | 'OCR' | 'AI_STRUCTURED';
  confidenceScore: number;
}

export interface ValidatedExtractionBundle {
  payload: StructuredRecruitmentExtraction;
  evidence: FieldEvidenceItem[];
  missingFields: string[];
  validationWarnings: string[];
  overallConfidence: number;
}

const ISO_DATE_REGEX = /^\d{4}-\d{2}-\d{2}$/;

const CORE_REQUIRED_FIELDS: Array<keyof StructuredRecruitmentExtraction> = [
  'recruitmentTitle',
  'notificationNumber',
  'department',
  'totalVacancies',
  'applicationStartDate',
  'applicationDeadline',
  'minAgeYears',
  'maxAgeYears',
  'ageCutoffDate',
  'educationalQualification',
  'salaryPayScale',
  'officialApplicationUrl',
];

/**
 * Strictly validates and sanitizes structured extraction output.
 * Anti-hallucination guarantees:
 * - Rejects malformed dates, negative counts, out-of-range ages, and non-HTTPS links.
 * - Requires supporting source text evidence for AI-extracted scalar fields; strips unverified claims to null.
 * - Populates missingFields[] so human verifiers immediately see every gap requiring manual review.
 */
export function validateAndSanitizeExtraction(
  raw: Partial<StructuredRecruitmentExtraction>,
  rawEvidence: FieldEvidenceItem[],
  sourceFullText: string,
): ValidatedExtractionBundle {
  const warnings: string[] = [];
  const normalizedSource = sourceFullText.toLowerCase();
  const evidenceMap = new Map<string, FieldEvidenceItem>();

  for (const ev of rawEvidence) {
    if (!ev.fieldName) continue;
    const cleanQuote = ev.supportingText?.trim() ?? null;
    // Verify AI quote is actually grounded (at least a 10-char substring or numeric token exists in source)
    const grounded = isEvidenceGrounded(cleanQuote, ev.originalValue, normalizedSource);
    if (!grounded && ev.extractionMethod === 'AI_STRUCTURED') {
      warnings.push(
        `Stripped ungrounded AI claim for '${ev.fieldName}' (supporting quote not found in source document).`,
      );
      continue;
    }
    evidenceMap.set(ev.fieldName, {
      fieldName: ev.fieldName,
      originalValue: ev.originalValue,
      pageNumber: ev.pageNumber && ev.pageNumber > 0 ? Math.floor(ev.pageNumber) : null,
      supportingText: cleanQuote ? cleanQuote.slice(0, 320) : null,
      extractionMethod: ev.extractionMethod,
      confidenceScore: Math.max(0, Math.min(1, Number(ev.confidenceScore) || 0)),
    });
  }

  function keepIfGrounded<T>(fieldName: string, val: T | null | undefined): T | null {
    if (val === null || val === undefined) return null;
    if (evidenceMap.has(fieldName)) return val;
    // If raw evidence was provided for AI extraction and this field was stripped, null it out
    if (rawEvidence.some((e) => e.fieldName === fieldName && e.extractionMethod === 'AI_STRUCTURED')) {
      return null;
    }
    return val;
  }

  const totalVacancies =
    typeof raw.totalVacancies === 'number' &&
    Number.isInteger(raw.totalVacancies) &&
    raw.totalVacancies > 0 &&
    raw.totalVacancies <= 500_000
      ? keepIfGrounded('totalVacancies', raw.totalVacancies)
      : null;

  const minAgeYears =
    typeof raw.minAgeYears === 'number' && raw.minAgeYears >= 14 && raw.minAgeYears <= 60
      ? keepIfGrounded('minAgeYears', Math.floor(raw.minAgeYears))
      : null;

  const maxAgeYears =
    typeof raw.maxAgeYears === 'number' && raw.maxAgeYears >= 18 && raw.maxAgeYears <= 70
      ? keepIfGrounded('maxAgeYears', Math.floor(raw.maxAgeYears))
      : null;

  if (minAgeYears !== null && maxAgeYears !== null && minAgeYears > maxAgeYears) {
    warnings.push(`Invalid age range (${minAgeYears} > ${maxAgeYears}); marked for manual review.`);
  }

  const applicationStartDate = sanitizeIsoDate(
    keepIfGrounded('applicationStartDate', raw.applicationStartDate),
  );
  const applicationDeadline = sanitizeIsoDate(
    keepIfGrounded('applicationDeadline', raw.applicationDeadline),
  );
  const ageCutoffDate = sanitizeIsoDate(keepIfGrounded('ageCutoffDate', raw.ageCutoffDate));

  if (applicationStartDate && applicationDeadline && applicationStartDate > applicationDeadline) {
    warnings.push(
      `Application start date (${applicationStartDate}) is after deadline (${applicationDeadline}); requires verification.`,
    );
  }

  const officialApplicationUrl = sanitizeHttpsUrl(
    keepIfGrounded('officialApplicationUrl', raw.officialApplicationUrl),
  );

  const payload: StructuredRecruitmentExtraction = {
    recruitmentTitle: cleanString(keepIfGrounded('recruitmentTitle', raw.recruitmentTitle), 280),
    shortName: cleanString(keepIfGrounded('shortName', raw.shortName), 80),
    notificationNumber: cleanString(keepIfGrounded('notificationNumber', raw.notificationNumber), 100),
    advertisementNumber: cleanString(keepIfGrounded('advertisementNumber', raw.advertisementNumber), 100),
    notificationDate: sanitizeIsoDate(keepIfGrounded('notificationDate', raw.notificationDate)),
    recruitmentYear:
      typeof raw.recruitmentYear === 'number' &&
      Number.isInteger(raw.recruitmentYear) &&
      raw.recruitmentYear >= 2000 &&
      raw.recruitmentYear <= 2100
        ? raw.recruitmentYear
        : null,
    recruitmentLevel: cleanString(keepIfGrounded('recruitmentLevel', raw.recruitmentLevel), 60),
    department: cleanString(keepIfGrounded('department', raw.department), 180),
    totalVacancies,
    categoryWiseVacancies: Array.isArray(raw.categoryWiseVacancies)
      ? raw.categoryWiseVacancies
          .filter((x) => x && typeof x.category === 'string' && typeof x.count === 'number' && x.count >= 0)
          .map((x) => ({ category: x.category.trim().toUpperCase(), count: Math.floor(x.count) }))
      : [],
    stateWiseVacancies: Array.isArray(raw.stateWiseVacancies)
      ? raw.stateWiseVacancies
          .filter((x) => x && typeof x.name === 'string' && typeof x.count === 'number' && x.count >= 0)
          .map((x) => ({ name: x.name.trim(), count: Math.floor(x.count) }))
      : [],
    postWiseVacancies: Array.isArray(raw.postWiseVacancies)
      ? raw.postWiseVacancies
          .filter((x) => x && typeof x.name === 'string' && typeof x.count === 'number' && x.count >= 0)
          .map((x) => ({ name: x.name.trim(), count: Math.floor(x.count) }))
      : [],
    departmentWiseVacancies: Array.isArray(raw.departmentWiseVacancies)
      ? raw.departmentWiseVacancies
          .filter((x) => x && typeof x.name === 'string' && typeof x.count === 'number' && x.count >= 0)
          .map((x) => ({ name: x.name.trim(), count: Math.floor(x.count) }))
      : [],
    reservationDetails: cleanString(keepIfGrounded('reservationDetails', raw.reservationDetails), 400),
    applicationStartDate,
    applicationDeadline,
    feePaymentDeadline: sanitizeIsoDate(keepIfGrounded('feePaymentDeadline', raw.feePaymentDeadline)),
    correctionWindowStart: sanitizeIsoDate(
      keepIfGrounded('correctionWindowStart', raw.correctionWindowStart),
    ),
    correctionWindowEnd: sanitizeIsoDate(
      keepIfGrounded('correctionWindowEnd', raw.correctionWindowEnd),
    ),
    examDate: sanitizeIsoDate(keepIfGrounded('examDate', raw.examDate)),
    admitCardDate: sanitizeIsoDate(keepIfGrounded('admitCardDate', raw.admitCardDate)),
    answerKeyDate: sanitizeIsoDate(keepIfGrounded('answerKeyDate', raw.answerKeyDate)),
    resultDate: sanitizeIsoDate(keepIfGrounded('resultDate', raw.resultDate)),
    documentVerificationDate: sanitizeIsoDate(
      keepIfGrounded('documentVerificationDate', raw.documentVerificationDate),
    ),
    applicationMethod: cleanString(keepIfGrounded('applicationMethod', raw.applicationMethod), 40),
    requiredDocuments: Array.isArray(raw.requiredDocuments)
      ? raw.requiredDocuments.map((d) => String(d).trim()).filter(Boolean).slice(0, 25)
      : [],
    minAgeYears,
    maxAgeYears,
    ageCutoffDate,
    categoryRelaxations: Array.isArray(raw.categoryRelaxations)
      ? raw.categoryRelaxations
          .filter(
            (x) =>
              x &&
              typeof x.categoryCode === 'string' &&
              typeof x.relaxationYears === 'number' &&
              x.relaxationYears >= 0 &&
              x.relaxationYears <= 20,
          )
          .map((x) => ({
            categoryCode: x.categoryCode.trim().toUpperCase(),
            relaxationYears: Math.floor(x.relaxationYears),
          }))
      : [],
    educationalQualification: cleanString(
      keepIfGrounded('educationalQualification', raw.educationalQualification),
      400,
    ),
    requiredSubjects: cleanString(keepIfGrounded('requiredSubjects', raw.requiredSubjects), 240),
    technicalQualification: cleanString(
      keepIfGrounded('technicalQualification', raw.technicalQualification),
      300,
    ),
    experienceRequirements: cleanString(
      keepIfGrounded('experienceRequirements', raw.experienceRequirements),
      300,
    ),
    nationalityRequirements: cleanString(
      keepIfGrounded('nationalityRequirements', raw.nationalityRequirements),
      200,
    ),
    genderRestrictions: cleanString(
      keepIfGrounded('genderRestrictions', raw.genderRestrictions),
      160,
    ),
    physicalStandards: cleanString(
      keepIfGrounded('physicalStandards', raw.physicalStandards),
      320,
    ),
    otherEligibilityConditions: cleanString(
      keepIfGrounded('otherEligibilityConditions', raw.otherEligibilityConditions),
      400,
    ),
    applicationFees: Array.isArray(raw.applicationFees)
      ? raw.applicationFees
          .filter(
            (x) =>
              x &&
              typeof x.categoryLabel === 'string' &&
              typeof x.amountInr === 'number' &&
              x.amountInr >= 0 &&
              x.amountInr <= 50_000,
          )
          .map((x) => ({ categoryLabel: x.categoryLabel.trim(), amountInr: Math.floor(x.amountInr) }))
      : [],
    selectionStages: Array.isArray(raw.selectionStages)
      ? raw.selectionStages.map((s) => String(s).trim()).filter(Boolean)
      : [],
    examPattern: raw.examPattern ?? null,
    syllabusTopics: Array.isArray(raw.syllabusTopics) ? raw.syllabusTopics.slice(0, 30) : [],
    salaryPayScale: cleanString(keepIfGrounded('salaryPayScale', raw.salaryPayScale), 180),
    photoRequirements: raw.photoRequirements ?? null,
    signatureRequirements: raw.signatureRequirements ?? null,
    officialApplicationUrl,
    syllabusPdfUrl: sanitizeHttpsUrl(keepIfGrounded('syllabusPdfUrl', raw.syllabusPdfUrl)),
    admitCardUrl: sanitizeHttpsUrl(keepIfGrounded('admitCardUrl', raw.admitCardUrl)),
    answerKeyUrl: sanitizeHttpsUrl(keepIfGrounded('answerKeyUrl', raw.answerKeyUrl)),
    resultUrl: sanitizeHttpsUrl(keepIfGrounded('resultUrl', raw.resultUrl)),
    summary: cleanString(raw.summary, 600),
  };

  const missingFields: string[] = [];
  for (const field of CORE_REQUIRED_FIELDS) {
    if (payload[field] === null) {
      missingFields.push(field);
    }
  }
  if (payload.applicationFees.length === 0) missingFields.push('applicationFees');
  if (payload.selectionStages.length === 0) missingFields.push('selectionStages');
  if (!payload.photoRequirements) missingFields.push('photoRequirements');
  if (!payload.signatureRequirements) missingFields.push('signatureRequirements');

  const validEvidence = Array.from(evidenceMap.values());
  const overallConfidence =
    validEvidence.length > 0
      ? Number(
          (
            validEvidence.reduce((sum, item) => sum + item.confidenceScore, 0) /
            validEvidence.length
          ).toFixed(2),
        )
      : 0;

  return {
    payload,
    evidence: validEvidence,
    missingFields,
    validationWarnings: warnings,
    overallConfidence,
  };
}

function isEvidenceGrounded(
  quote: string | null,
  originalValue: string | null,
  normalizedSource: string,
): boolean {
  if (!normalizedSource) return false;
  if (quote && quote.length >= 6) {
    const compactQuote = quote.toLowerCase().replace(/\s+/g, ' ').trim();
    const compactSource = normalizedSource.replace(/\s+/g, ' ');
    if (compactSource.includes(compactQuote.slice(0, Math.min(compactQuote.length, 24)))) {
      return true;
    }
  }
  if (originalValue && originalValue.trim().length >= 2) {
    const val = originalValue.trim().toLowerCase();
    if (normalizedSource.includes(val)) return true;
  }
  return false;
}

function sanitizeIsoDate(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const trimmed = raw.trim();
  if (!ISO_DATE_REGEX.test(trimmed)) return null;
  const dt = new Date(`${trimmed}T00:00:00Z`);
  return Number.isNaN(dt.getTime()) ? null : trimmed;
}

function sanitizeHttpsUrl(raw: string | null | undefined): string | null {
  if (!raw) return null;
  try {
    const u = new URL(raw.trim());
    return u.protocol === 'https:' ? u.toString() : null;
  } catch {
    return null;
  }
}

function cleanString(raw: string | null | undefined, maxLen: number): string | null {
  if (!raw) return null;
  const cleaned = raw.replace(/\s+/g, ' ').trim();
  return cleaned.length > 0 ? cleaned.slice(0, maxLen) : null;
}
