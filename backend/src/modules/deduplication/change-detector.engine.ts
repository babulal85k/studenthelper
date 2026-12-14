import { ChangeEventType } from '@prisma/client';

export interface CandidateFingerprint {
  id: string;
  entityType: 'EXTRACTED_RECORD' | 'RECRUITMENT';
  authorityCode: string;
  referenceNumber: string | null;
  recruitmentYear?: number | null;
  title: string;
  officialUrl: string;
  pdfHash: string | null;
  contentHash: string;
  publicationDate: string | null;
  structuredPayload: Record<string, unknown>;
}

export interface DuplicateMatchResult {
  classification: 'EXACT_DUPLICATE' | 'REVISION_MATCH' | 'NEW_RECORD';
  matchedRecord: CandidateFingerprint | null;
  matchedBy:
    | 'PDF_HASH'
    | 'CONTENT_HASH'
    | 'REFERENCE_NUMBER'
    | 'OFFICIAL_URL'
    | 'TITLE_SIMILARITY'
    | null;
  similarityScore: number;
}

export interface FieldChangeDiff {
  field: string;
  previous: unknown;
  incoming: unknown;
}

export interface DetectedChangeResult {
  changeType: ChangeEventType;
  summary: string;
  priority: number;
  diffs: FieldChangeDiff[];
}

export function normalizeRefNumber(ref: string | null | undefined): string {
  if (!ref) return '';
  return ref
    .toUpperCase()
    .replace(/[^A-Z0-9]/g, '')
    .trim();
}

export function normalizeUrlKey(raw: string | null | undefined): string {
  if (!raw) return '';
  try {
    const u = new URL(raw.trim());
    u.hash = '';
    const pathname = u.pathname.replace(/\/+$/, '');
    return `${u.hostname.toLowerCase()}${pathname}${u.search}`;
  } catch {
    return raw.trim().toLowerCase().replace(/\/+$/, '');
  }
}

export function computeTitleSimilarity(a: string, b: string): number {
  const stopWords = new Set(['the', 'of', 'for', 'and', 'in', 'to', 'a', 'an', 'notice', 'exam', 'examination']);
  const toTokens = (s: string) =>
    new Set(
      s
        .toLowerCase()
        .replace(/[^a-z0-9\u0900-\u097f\s]/g, ' ')
        .split(/\s+/)
        .filter((t) => t.length >= 2 && !stopWords.has(t)),
    );

  const setA = toTokens(a);
  const setB = toTokens(b);
  if (setA.size === 0 || setB.size === 0) return 0;

  let intersection = 0;
  for (const token of setA) {
    if (setB.has(token)) intersection++;
  }
  const union = setA.size + setB.size - intersection;
  return union === 0 ? 0 : Number((intersection / union).toFixed(3));
}

/**
 * Compares an incoming candidate against existing records from the same authority using:
 * authorityCode, advertisement/reference number, title similarity, official URL, PDF hash, content hash, and publication date.
 */
export function matchCandidateAgainstExisting(
  incoming: CandidateFingerprint,
  existingList: CandidateFingerprint[],
): DuplicateMatchResult {
  const sameAuthority = existingList.filter(
    (item) =>
      item.id !== incoming.id &&
      item.authorityCode.toUpperCase() === incoming.authorityCode.toUpperCase(),
  );

  // 1. Exact PDF SHA-256 hash match
  if (incoming.pdfHash) {
    const exactPdf = sameAuthority.find((e) => e.pdfHash && e.pdfHash === incoming.pdfHash);
    if (exactPdf) {
      return {
        classification: 'EXACT_DUPLICATE',
        matchedRecord: exactPdf,
        matchedBy: 'PDF_HASH',
        similarityScore: 1,
      };
    }
  }

  // 2. Exact content hash match within authority
  const exactContent = sameAuthority.find((e) => e.contentHash === incoming.contentHash);
  if (exactContent) {
    return {
      classification: 'EXACT_DUPLICATE',
      matchedRecord: exactContent,
      matchedBy: 'CONTENT_HASH',
      similarityScore: 1,
    };
  }

  // 3. Same normalized advertisement/reference number -> revision or update
  const incomingRef = normalizeRefNumber(incoming.referenceNumber);
  if (incomingRef.length >= 4) {
    const byRef = sameAuthority.find((e) => normalizeRefNumber(e.referenceNumber) === incomingRef);
    if (byRef) {
      return {
        classification: 'REVISION_MATCH',
        matchedRecord: byRef,
        matchedBy: 'REFERENCE_NUMBER',
        similarityScore: 0.95,
      };
    }
  }

  // 4. Same official URL with changed content -> revision/update
  const incomingUrl = normalizeUrlKey(incoming.officialUrl);
  if (incomingUrl) {
    const byUrl = sameAuthority.find((e) => normalizeUrlKey(e.officialUrl) === incomingUrl);
    if (byUrl) {
      return {
        classification: 'REVISION_MATCH',
        matchedRecord: byUrl,
        matchedBy: 'OFFICIAL_URL',
        similarityScore: 0.9,
      };
    }
  }

  // 5. High title similarity within same authority & compatible recruitment year
  let bestTitleMatch: CandidateFingerprint | null = null;
  let bestScore = 0;
  for (const existing of sameAuthority) {
    // Do not collapse distinct annual cycles (e.g. 2025 vs 2026) as duplicates
    if (
      incoming.recruitmentYear &&
      existing.recruitmentYear &&
      incoming.recruitmentYear !== existing.recruitmentYear
    ) {
      continue;
    }
    const score = computeTitleSimilarity(incoming.title, existing.title);
    if (score > bestScore) {
      bestScore = score;
      bestTitleMatch = existing;
    }
  }

  if (bestTitleMatch && bestScore >= 0.72) {
    // Also check if publication date & payload are identical -> treat as duplicate
    const sameDate =
      Boolean(incoming.publicationDate) && incoming.publicationDate === bestTitleMatch.publicationDate;
    if (sameDate && bestScore >= 0.95 && isSameCorePayload(incoming.structuredPayload, bestTitleMatch.structuredPayload)) {
      return {
        classification: 'EXACT_DUPLICATE',
        matchedRecord: bestTitleMatch,
        matchedBy: 'TITLE_SIMILARITY',
        similarityScore: bestScore,
      };
    }
    return {
      classification: 'REVISION_MATCH',
      matchedRecord: bestTitleMatch,
      matchedBy: 'TITLE_SIMILARITY',
      similarityScore: bestScore,
    };
  }

  return {
    classification: 'NEW_RECORD',
    matchedRecord: null,
    matchedBy: null,
    similarityScore: bestScore,
  };
}

/**
 * Classifies one or more ChangeEventTypes from an incoming record and optional matched prior revision.
 * Covers all 10 required Indian recruitment lifecycle event types without ever mutating original data.
 */
export function detectStructuredChanges(
  incoming: CandidateFingerprint,
  previous: CandidateFingerprint | null,
): DetectedChangeResult[] {
  const results: DetectedChangeResult[] = [];
  const combinedText = `${incoming.title} ${String(incoming.structuredPayload.summary ?? '')}`.toLowerCase();

  // High-priority lifecycle announcements (can occur standalone or as an update to an existing recruitment)
  if (/\b(cancel(?:led|lation)?|withdrawn|annulled|abandoned|निरस्त|रद्द)\b/i.test(combinedText)) {
    results.push({
      changeType: ChangeEventType.RECRUITMENT_CANCELLATION,
      summary: `Recruitment cancellation/withdrawal notice detected: ${incoming.title}`,
      priority: 95,
      diffs: [{ field: 'status', previous: previous ? 'ACTIVE' : null, incoming: 'CANCELLED' }],
    });
  }

  if (/\b(postpone(?:d|ment)?|reschedule(?:d)?|defer(?:red)?|स्थगित)\b/i.test(combinedText)) {
    results.push({
      changeType: ChangeEventType.EXAM_POSTPONEMENT,
      summary: `Exam postponement or schedule change detected: ${incoming.title}`,
      priority: 90,
      diffs: [{ field: 'examSchedule', previous: previous?.title ?? null, incoming: incoming.title }],
    });
  }

  if (/\b(admit\s*card|hall\s*ticket|call\s*letter|e-?admit|प्रवेश\s*पत्र)\b/i.test(combinedText)) {
    results.push({
      changeType: ChangeEventType.NEW_ADMIT_CARD,
      summary: `New admit card / hall ticket announcement detected: ${incoming.title}`,
      priority: 80,
      diffs: [{ field: 'admitCardUrl', previous: null, incoming: incoming.officialUrl }],
    });
  }

  if (/\b(answer\s*key|provisional\s*key|model\s*answer|response\s*sheet|उत्तर\s*कुंजी)\b/i.test(combinedText)) {
    results.push({
      changeType: ChangeEventType.NEW_ANSWER_KEY,
      summary: `New answer key announcement detected: ${incoming.title}`,
      priority: 75,
      diffs: [{ field: 'answerKeyUrl', previous: null, incoming: incoming.officialUrl }],
    });
  }

  if (/\b(final\s*result|exam\s*result|results?\b|merit\s*list|cut[\s-]?off|selection\s*list|परिणाम)\b/i.test(combinedText)) {
    results.push({
      changeType: ChangeEventType.NEW_RESULT,
      summary: `New result / merit list / cutoff announcement detected: ${incoming.title}`,
      priority: 80,
      diffs: [{ field: 'resultUrl', previous: null, incoming: incoming.officialUrl }],
    });
  }

  // Field-level comparison when matched against a prior revision
  if (previous) {
    const prevP = previous.structuredPayload;
    const nextP = incoming.structuredPayload;

    // Deadline extension check
    const prevDeadline = asIso(prevP.applicationDeadline);
    const nextDeadline = asIso(nextP.applicationDeadline);
    const deadlineKeyword = /\b(extend(?:ed|sion)?|last\s*date\s*extended|अंतिम\s*तिथि\s*बढ़ाई)\b/i.test(
      combinedText,
    );
    if ((prevDeadline && nextDeadline && nextDeadline > prevDeadline) || deadlineKeyword) {
      results.push({
        changeType: ChangeEventType.DEADLINE_EXTENSION,
        summary:
          prevDeadline && nextDeadline
            ? `Application deadline extended from ${prevDeadline} to ${nextDeadline}`
            : `Application deadline extension detected: ${incoming.title}`,
        priority: 88,
        diffs: [{ field: 'applicationDeadline', previous: prevDeadline, incoming: nextDeadline }],
      });
    }

    // Vacancy increase / decrease check
    const prevVac = asNumber(prevP.totalVacancies);
    const nextVac = asNumber(nextP.totalVacancies);
    if (prevVac !== null && nextVac !== null && prevVac !== nextVac) {
      const direction = nextVac > prevVac ? 'increased' : 'decreased';
      results.push({
        changeType: ChangeEventType.VACANCY_CHANGE,
        summary: `Vacancy count ${direction} from ${prevVac} to ${nextVac}`,
        priority: 82,
        diffs: [{ field: 'totalVacancies', previous: prevVac, incoming: nextVac }],
      });
    }

    // Eligibility change check (age limits, cutoff, qualification, subjects, relaxations)
    const eligibilityFields = [
      'minAgeYears',
      'maxAgeYears',
      'ageCutoffDate',
      'educationalQualification',
      'requiredSubjects',
      'categoryRelaxations',
    ];
    const eligDiffs: FieldChangeDiff[] = [];
    for (const field of eligibilityFields) {
      if (prevP[field] !== undefined && nextP[field] !== undefined && !deepEqual(prevP[field], nextP[field])) {
        eligDiffs.push({ field, previous: prevP[field], incoming: nextP[field] });
      }
    }
    if (eligDiffs.length > 0) {
      results.push({
        changeType: ChangeEventType.ELIGIBILITY_CHANGE,
        summary: `Eligibility criteria modified (${eligDiffs.map((d) => d.field).join(', ')})`,
        priority: 85,
        diffs: eligDiffs,
      });
    }

    // Corrigendum / general correction check
    const otherFields = ['applicationStartDate', 'applicationFees', 'salaryPayScale', 'selectionStages', 'officialApplicationUrl'];
    const otherDiffs: FieldChangeDiff[] = [];
    for (const field of otherFields) {
      if (prevP[field] !== undefined && nextP[field] !== undefined && !deepEqual(prevP[field], nextP[field])) {
        otherDiffs.push({ field, previous: prevP[field], incoming: nextP[field] });
      }
    }
    const corrigendumKeyword = /\b(corrigendum|addendum|amendment|revised|clarification|शुद्धिपत्र)\b/i.test(
      combinedText,
    );
    if (results.length === 0 || (otherDiffs.length > 0 && corrigendumKeyword)) {
      results.push({
        changeType: ChangeEventType.CORRECTED_NOTIFICATION,
        summary: `Corrected notification / corrigendum detected for ${incoming.referenceNumber ?? incoming.title}`,
        priority: 72,
        diffs:
          otherDiffs.length > 0
            ? otherDiffs
            : [{ field: 'contentHash', previous: previous.contentHash, incoming: incoming.contentHash }],
      });
    }
  } else if (results.length === 0) {
    // Standalone corrigendum keyword without prior DB record still flagged as CORRECTED_NOTIFICATION
    if (/\b(corrigendum|addendum|amendment|शुद्धिपत्र)\b/i.test(combinedText)) {
      results.push({
        changeType: ChangeEventType.CORRECTED_NOTIFICATION,
        summary: `Corrigendum notice discovered: ${incoming.title}`,
        priority: 72,
        diffs: [{ field: 'title', previous: null, incoming: incoming.title }],
      });
    } else if (/\b(last\s*date\s*extended|deadline\s*extended|date\s*extension)\b/i.test(combinedText)) {
      results.push({
        changeType: ChangeEventType.DEADLINE_EXTENSION,
        summary: `Deadline extension notice discovered: ${incoming.title}`,
        priority: 85,
        diffs: [{ field: 'applicationDeadline', previous: null, incoming: incoming.structuredPayload.applicationDeadline ?? null }],
      });
    } else {
      results.push({
        changeType: ChangeEventType.NEW_NOTIFICATION,
        summary: `New official notification discovered: ${incoming.title}`,
        priority: 60,
        diffs: [
          { field: 'title', previous: null, incoming: incoming.title },
          { field: 'referenceNumber', previous: null, incoming: incoming.referenceNumber },
        ],
      });
    }
  }

  return results;
}

function asIso(v: unknown): string | null {
  return typeof v === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(v) ? v : null;
}

function asNumber(v: unknown): number | null {
  return typeof v === 'number' && Number.isFinite(v) ? v : null;
}

function deepEqual(a: unknown, b: unknown): boolean {
  return JSON.stringify(a ?? null) === JSON.stringify(b ?? null);
}

function isSameCorePayload(a: Record<string, unknown>, b: Record<string, unknown>): boolean {
  const keys = ['totalVacancies', 'applicationDeadline', 'minAgeYears', 'maxAgeYears', 'educationalQualification'];
  return keys.every((k) => deepEqual(a[k], b[k]));
}

export interface DocumentVersionComparisonResult {
  hasChanges: boolean;
  changedFields: FieldChangeDiff[];
  addedLinesCount: number;
  removedLinesCount: number;
  summary: string;
}

/**
 * Compares two official document versions (text + extracted structured payloads)
 * to identify revised notifications and exact field-level changes without silently overwriting history.
 */
export function compareDocumentVersions(
  previousText: string,
  currentText: string,
  previousPayload: Record<string, unknown> = {},
  currentPayload: Record<string, unknown> = {},
): DocumentVersionComparisonResult {
  const trackedFields = [
    'recruitmentTitle',
    'notificationNumber',
    'totalVacancies',
    'applicationStartDate',
    'applicationDeadline',
    'feePaymentDeadline',
    'examDate',
    'admitCardDate',
    'resultDate',
    'minAgeYears',
    'maxAgeYears',
    'ageCutoffDate',
    'educationalQualification',
    'salaryPayScale',
    'applicationFees',
    'selectionStages',
    'examPattern',
    'syllabusTopics',
  ];

  const changedFields: FieldChangeDiff[] = [];
  for (const field of trackedFields) {
    if (!deepEqual(previousPayload[field], currentPayload[field])) {
      changedFields.push({
        field,
        previous: previousPayload[field] ?? null,
        incoming: currentPayload[field] ?? null,
      });
    }
  }

  const prevLines = new Set(
    previousText
      .split(/\r?\n/)
      .map((l) => l.trim())
      .filter((l) => l.length >= 6),
  );
  const currLines = new Set(
    currentText
      .split(/\r?\n/)
      .map((l) => l.trim())
      .filter((l) => l.length >= 6),
  );

  let addedLinesCount = 0;
  for (const l of currLines) {
    if (!prevLines.has(l)) addedLinesCount++;
  }
  let removedLinesCount = 0;
  for (const l of prevLines) {
    if (!currLines.has(l)) removedLinesCount++;
  }

  const hasChanges = changedFields.length > 0 || addedLinesCount > 0 || removedLinesCount > 0;
  const summary = !hasChanges
    ? 'No changes detected between document versions.'
    : changedFields.length > 0
      ? `Revised notification detected (${changedFields.length} structured fields changed: ${changedFields
          .map((c) => c.field)
          .join(', ')}; +${addedLinesCount}/-${removedLinesCount} text lines).`
      : `Document text updated (+${addedLinesCount}/-${removedLinesCount} lines).`;

  return {
    hasChanges,
    changedFields,
    addedLinesCount,
    removedLinesCount,
    summary,
  };
}
