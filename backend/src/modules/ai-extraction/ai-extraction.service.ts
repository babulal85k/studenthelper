import {
  BadRequestException,
  Injectable,
  Logger,
  NotFoundException,
  Optional,
} from '@nestjs/common';
import { ExtractionStatus, Prisma, VerificationState } from '@prisma/client';
import { createHash } from 'crypto';
import { PrismaService } from '../../prisma/prisma.service';
import { AuditService } from '../audit/audit.module';
import { DeduplicationService } from '../deduplication/deduplication.service';
import {
  ApplicationFeeItem,
  CategoryRelaxationItem,
  CategoryVacancyItem,
  DocumentSpecExtract,
  FieldEvidenceItem,
  StructuredRecruitmentExtraction,
  ValidatedExtractionBundle,
  validateAndSanitizeExtraction,
} from './ai-extraction.schema';
import { ConditionalOcrService } from './ocr.provider';

export interface PageTextBlock {
  pageNumber: number;
  text: string;
}

export interface ExtractDocumentOptions {
  recordType?: string;
  forceDeterministic?: boolean;
}

const MONTH_MAP: Record<string, string> = {
  jan: '01',
  january: '01',
  feb: '02',
  february: '02',
  mar: '03',
  march: '03',
  apr: '04',
  april: '04',
  may: '05',
  jun: '06',
  june: '06',
  jul: '07',
  july: '07',
  aug: '08',
  august: '08',
  sep: '09',
  sept: '09',
  september: '09',
  oct: '10',
  october: '10',
  nov: '11',
  november: '11',
  dec: '12',
  december: '12',
};

/**
 * Splits `--- PAGE N ---` annotated text back into page-numbered blocks for evidence tracking.
 */
export function splitExtractedPages(fullText: string): PageTextBlock[] {
  const markerRegex = /---\s*PAGE\s+(\d+)\s*---/gi;
  const matches = [...fullText.matchAll(markerRegex)];
  if (matches.length === 0) {
    return [{ pageNumber: 1, text: fullText.trim() }];
  }

  const pages: PageTextBlock[] = [];
  for (let i = 0; i < matches.length; i++) {
    const pageNumber = Number(matches[i][1]);
    const start = (matches[i].index ?? 0) + matches[i][0].length;
    const end = i + 1 < matches.length ? (matches[i + 1].index ?? fullText.length) : fullText.length;
    const text = fullText.slice(start, end).trim();
    if (text.length > 0) {
      pages.push({ pageNumber, text });
    }
  }
  return pages.length > 0 ? pages : [{ pageNumber: 1, text: fullText.trim() }];
}

/**
 * Parses common Indian official notification date formats into strict ISO YYYY-MM-DD.
 * Returns null if ambiguous or invalid (never invents dates).
 */
export function parseIndianDateToIso(raw: string): string | null {
  const cleaned = raw.replace(/\s+/g, ' ').trim();

  // YYYY-MM-DD
  let m = cleaned.match(/\b(20\d{2})[-/.](\d{1,2})[-/.](\d{1,2})\b/);
  if (m) {
    return formatValidIso(Number(m[1]), Number(m[2]), Number(m[3]));
  }

  // DD/MM/YYYY or DD-MM-YYYY or DD.MM.YYYY
  m = cleaned.match(/\b(\d{1,2})[-/.](\d{1,2})[-/.](20\d{2})\b/);
  if (m) {
    return formatValidIso(Number(m[3]), Number(m[2]), Number(m[1]));
  }

  // DD Month YYYY (e.g., 15 January 2026 or 15th Jan, 2026)
  m = cleaned.match(
    /\b(\d{1,2})(?:st|nd|rd|th)?\s+(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t|tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)[,\s]+(20\d{2})\b/i,
  );
  if (m) {
    const month = Number(MONTH_MAP[m[2].toLowerCase()]);
    return formatValidIso(Number(m[3]), month, Number(m[1]));
  }

  return null;
}

function formatValidIso(year: number, month: number, day: number): string | null {
  if (year < 2000 || year > 2100 || month < 1 || month > 12 || day < 1 || day > 31) {
    return null;
  }
  const iso = `${year}-${String(month).padStart(2, '0')}-${String(day).padStart(2, '0')}`;
  const dt = new Date(`${iso}T00:00:00Z`);
  if (
    Number.isNaN(dt.getTime()) ||
    dt.getUTCFullYear() !== year ||
    dt.getUTCMonth() + 1 !== month ||
    dt.getUTCDate() !== day
  ) {
    return null;
  }
  return iso;
}

function excerptAround(text: string, index: number, matchLen: number): string {
  const start = Math.max(0, index - 45);
  const end = Math.min(text.length, index + matchLen + 110);
  return text.slice(start, end).replace(/\s+/g, ' ').trim();
}

/**
 * Deterministic multi-page structured extractor for Indian government notifications (English + Hindi).
 * Every extracted value is anchored to its exact PDF page number and verbatim supporting source text.
 */
export function extractDeterministicRecruitment(
  pages: PageTextBlock[],
  method: 'PDF_TEXT' | 'OCR',
): { raw: Partial<StructuredRecruitmentExtraction>; evidence: FieldEvidenceItem[] } {
  const evidence: FieldEvidenceItem[] = [];
  const raw: Partial<StructuredRecruitmentExtraction> = {};

  function findFirstAcrossPages(
    patterns: RegExp[],
  ): { match: RegExpMatchArray; pageNumber: number; quote: string } | null {
    for (const page of pages) {
      for (const regex of patterns) {
        const m = page.text.match(regex);
        if (m && m.index !== undefined) {
          return {
            match: m,
            pageNumber: page.pageNumber,
            quote: excerptAround(page.text, m.index, m[0].length),
          };
        }
      }
    }
    return null;
  }

  function recordEvidence(
    fieldName: string,
    originalValue: string | null,
    pageNumber: number | null,
    supportingText: string | null,
    confidenceScore: number,
  ) {
    if (!originalValue) return;
    evidence.push({
      fieldName,
      originalValue,
      pageNumber,
      supportingText,
      extractionMethod: method,
      confidenceScore,
    });
  }

  // 1. Notification Number
  const notifMatch = findFirstAcrossPages([
    /(?:Advt\.?\s*No\.?|Advertisement\s*No\.?|Notification\s*No\.?|CEN\s*No\.?|Notice\s*No\.?|विज्ञापन\s*क्रमांक)\s*[:\-]?\s*([A-Z0-9][A-Z0-9/\-.() ]{2,45})/i,
    /\b(CEN\s+\d{2}\/\d{4}|F\.?\s*No\.?\s*[A-Z0-9/\-.]{4,35})\b/i,
  ]);
  if (notifMatch) {
    const val = notifMatch.match[1].split(/\r?\n/)[0].trim();
    raw.notificationNumber = val;
    recordEvidence('notificationNumber', val, notifMatch.pageNumber, notifMatch.quote, 0.9);
  }

  // 2. Recruitment Title
  const titleMatch = findFirstAcrossPages([
    /(?:Name\s+of\s+(?:the\s+)?(?:Examination|Post|Recruitment)|Recruitment\s+(?:for|of)|Notice\s*:\s*|भर्ती\s+परीक्षा\s*[:\-]?)\s*[:\-]?\s*([^\n]{8,180})/i,
    /^([^\n]{12,160}(?:Examination|Recruitment|Vacancy|भर्ती)[^\n]{0,60})$/im,
  ]);
  if (titleMatch) {
    const val = titleMatch.match[1].replace(/\s+/g, ' ').trim();
    raw.recruitmentTitle = val;
    recordEvidence('recruitmentTitle', val, titleMatch.pageNumber, titleMatch.quote, 0.84);
  }

  // 3. Department / Authority
  const deptMatch = findFirstAcrossPages([
    /(?:Department|Ministry|Commission|Board|Organization|Organising\s+Body|विभाग)\s*[:\-]\s*([^\n]{4,140})/i,
    /\b((?:Staff Selection Commission|Union Public Service Commission|Railway Recruitment Board|Chhattisgarh Public Service Commission|Chhattisgarh Professional Examination Board|Madhya Pradesh Public Service Commission|Madhya Pradesh Employees Selection Board|Institute of Banking Personnel Selection)[^\n]{0,60})/i,
  ]);
  if (deptMatch) {
    const val = deptMatch.match[1].replace(/\s+/g, ' ').trim();
    raw.department = val;
    recordEvidence('department', val, deptMatch.pageNumber, deptMatch.quote, 0.85);
  }

  // 4. Total Vacancies
  const vacMatch = findFirstAcrossPages([
    /(?:Total\s+(?:No\.?\s*of\s*)?(?:Vacancies|Posts)|Tentative\s+Vacancies|कुल\s+(?:रिक्त\s+)?पद)\s*[:\-]?\s*([0-9,]{1,7})/i,
    /([0-9,]{1,7})\s+(?:Total\s+)?(?:Vacancies|Posts)\b/i,
  ]);
  if (vacMatch) {
    const num = Number(vacMatch.match[1].replace(/,/g, ''));
    if (Number.isInteger(num) && num > 0) {
      raw.totalVacancies = num;
      recordEvidence('totalVacancies', String(num), vacMatch.pageNumber, vacMatch.quote, 0.88);
    }
  }

  // 5. Category-wise Vacancies
  const catVacancies: CategoryVacancyItem[] = [];
  const catSeen = new Set<string>();
  for (const page of pages) {
    const regex = /\b(UR|GEN|GENERAL|OBC|SC|ST|EWS|PWBD|ESM)\s*[:\-=]\s*([0-9,]{1,6})\s*(?:posts?|vacancies)?/gi;
    let m: RegExpExecArray | null;
    while ((m = regex.exec(page.text)) !== null) {
      const cat = m[1].toUpperCase() === 'GENERAL' ? 'GEN' : m[1].toUpperCase();
      const count = Number(m[2].replace(/,/g, ''));
      if (!catSeen.has(cat) && Number.isInteger(count) && count >= 0 && count <= 200_000) {
        catSeen.add(cat);
        catVacancies.push({ category: cat, count });
      }
    }
  }
  if (catVacancies.length > 0) {
    raw.categoryWiseVacancies = catVacancies;
    recordEvidence(
      'categoryWiseVacancies',
      catVacancies.map((c) => `${c.category}:${c.count}`).join(', '),
      pages[0].pageNumber,
      catVacancies.map((c) => `${c.category}: ${c.count}`).join(', '),
      0.8,
    );
  }

  // 6. Application Start Date
  const startMatch = findFirstAcrossPages([
    /(?:Start(?:ing)?\s+Date(?:\s+of\s+Online\s+Application)?|Opening\s+Date|Dates?\s+for\s+submission\s+of\s+online\s+applications?|आवेदन\s+प्रारंभ\s+तिथि)\s*[:\-]?\s*([^\n]{6,40})/i,
  ]);
  if (startMatch) {
    const iso = parseIndianDateToIso(startMatch.match[1]);
    if (iso) {
      raw.applicationStartDate = iso;
      recordEvidence('applicationStartDate', iso, startMatch.pageNumber, startMatch.quote, 0.89);
    }
  }

  // 7. Application Deadline
  const closeMatch = findFirstAcrossPages([
    /(?:Last\s+Date(?:\s+and\s+time)?(?:\s+for\s+(?:receipt|submission)\s+of\s+online\s+applications?)?|Closing\s+Date|Application\s+Deadline|अंतिम\s+तिथि)\s*[:\-]?\s*([^\n]{6,45})/i,
  ]);
  if (closeMatch) {
    const iso = parseIndianDateToIso(closeMatch.match[1]);
    if (iso) {
      raw.applicationDeadline = iso;
      recordEvidence('applicationDeadline', iso, closeMatch.pageNumber, closeMatch.quote, 0.9);
    }
  }

  // 8. Age Limit (Min / Max)
  const ageRangeMatch = findFirstAcrossPages([
    /(?:Age\s+Limit|आयु\s+सीमा)\s*[:\-]?\s*(\d{2})\s*(?:to|–|-|से)\s*(\d{2})\s*(?:years?|yrs?|वर्ष)/i,
    /\bMinimum\s+Age\s*[:\-]?\s*(\d{2})\s*(?:years?|yrs?)?[^\n]{0,40}Maximum\s+Age\s*[:\-]?\s*(\d{2})\s*(?:years?|yrs?)?/i,
  ]);
  if (ageRangeMatch) {
    const minAge = Number(ageRangeMatch.match[1]);
    const maxAge = Number(ageRangeMatch.match[2]);
    if (minAge >= 14 && maxAge >= minAge) {
      raw.minAgeYears = minAge;
      raw.maxAgeYears = maxAge;
      recordEvidence('minAgeYears', String(minAge), ageRangeMatch.pageNumber, ageRangeMatch.quote, 0.88);
      recordEvidence('maxAgeYears', String(maxAge), ageRangeMatch.pageNumber, ageRangeMatch.quote, 0.88);
    }
  }

  // 9. Age Cutoff Date
  const cutoffMatch = findFirstAcrossPages([
    /(?:Age\s+(?:Limit\s+)?as\s+on|Crucial\s+Date(?:\s+for\s+age\s+reckoning)?|Age\s+Cutoff\s+Date|आयु\s+गणना\s+तिथि)\s*[:\-]?\s*([^\n]{6,40})/i,
  ]);
  if (cutoffMatch) {
    const iso = parseIndianDateToIso(cutoffMatch.match[1]);
    if (iso) {
      raw.ageCutoffDate = iso;
      recordEvidence('ageCutoffDate', iso, cutoffMatch.pageNumber, cutoffMatch.quote, 0.88);
    }
  }

  // 10. Category Relaxations
  const relaxations: CategoryRelaxationItem[] = [];
  const relaxSeen = new Set<string>();
  for (const page of pages) {
    const regex = /\b(SC\/ST|SC|ST|OBC|PwBD|PWD|ESM|EX-SERVICEMEN)\b[^\n]{0,35}?\b(\d{1,2})\s*(?:years?|yrs?)\s*(?:relaxation|upper\s+age)?/gi;
    let m: RegExpExecArray | null;
    while ((m = regex.exec(page.text)) !== null) {
      const code = m[1].toUpperCase();
      const yrs = Number(m[2]);
      if (yrs > 0 && yrs <= 20) {
        const codes = code === 'SC/ST' ? ['SC', 'ST'] : [code];
        for (const c of codes) {
          if (!relaxSeen.has(c)) {
            relaxSeen.add(c);
            relaxations.push({ categoryCode: c, relaxationYears: yrs });
          }
        }
      }
    }
  }
  if (relaxations.length > 0) {
    raw.categoryRelaxations = relaxations;
    recordEvidence(
      'categoryRelaxations',
      relaxations.map((r) => `${r.categoryCode}:+${r.relaxationYears}y`).join(', '),
      pages[0].pageNumber,
      relaxations.map((r) => `${r.categoryCode} ${r.relaxationYears} years`).join('; '),
      0.82,
    );
  }

  // 11. Educational Qualification & 12. Required Subjects
  const qualMatch = findFirstAcrossPages([
    /(?:Essential\s+Educational\s+Qualification|Educational\s+Qualification|Qualification|शैक्षणिक\s+योग्यता)\s*[:\-]?\s*([^\n]{8,300})/i,
  ]);
  if (qualMatch) {
    const val = qualMatch.match[1].replace(/\s+/g, ' ').trim();
    raw.educationalQualification = val;
    recordEvidence('educationalQualification', val, qualMatch.pageNumber, qualMatch.quote, 0.83);
  }

  const subjMatch = findFirstAcrossPages([
    /(?:Required\s+Subjects?|Mandatory\s+Subjects?|Discipline|Stream)\s*[:\-]\s*([^\n]{4,180})/i,
  ]);
  if (subjMatch) {
    const val = subjMatch.match[1].replace(/\s+/g, ' ').trim();
    raw.requiredSubjects = val;
    recordEvidence('requiredSubjects', val, subjMatch.pageNumber, subjMatch.quote, 0.8);
  }

  // 13. Application Fees
  const fees: ApplicationFeeItem[] = [];
  const feeSeen = new Set<string>();
  for (const page of pages) {
    const regex =
      /\b(General\/OBC|UR\/OBC\/EWS|General|UR|OBC|EWS|SC\/ST\/Female|SC\/ST|SC|ST|Female|PwBD)\b[^\n]{0,40}?(?:Rs\.?|INR|₹)\s*([0-9,]{1,5})/gi;
    let m: RegExpExecArray | null;
    while ((m = regex.exec(page.text)) !== null) {
      const label = m[1].trim();
      const amount = Number(m[2].replace(/,/g, ''));
      if (!feeSeen.has(label.toUpperCase()) && Number.isInteger(amount) && amount >= 0) {
        feeSeen.add(label.toUpperCase());
        fees.push({ categoryLabel: label, amountInr: amount });
      }
    }
    if (/SC\/ST[^\n]{0,30}(?:exempted|nil|free|no\s+fee)/i.test(page.text) && !feeSeen.has('SC/ST')) {
      feeSeen.add('SC/ST');
      fees.push({ categoryLabel: 'SC/ST', amountInr: 0 });
    }
  }
  if (fees.length > 0) {
    raw.applicationFees = fees;
    recordEvidence(
      'applicationFees',
      fees.map((f) => `${f.categoryLabel}:INR ${f.amountInr}`).join(', '),
      pages[0].pageNumber,
      fees.map((f) => `${f.categoryLabel} Rs. ${f.amountInr}`).join('; '),
      0.84,
    );
  }

  // 14. Selection Stages
  const stageCandidates: Array<{ label: string; regex: RegExp }> = [
    { label: 'Computer Based Test (CBT)', regex: /\b(?:Computer\s+Based\s+(?:Test|Examination)|CBT)\b/i },
    { label: 'Preliminary Examination', regex: /\b(?:Preliminary\s+Exam(?:ination)?|Prelims|Tier[\s-]?I)\b/i },
    { label: 'Main Examination', regex: /\b(?:Main\s+Exam(?:ination)?|Mains|Tier[\s-]?II)\b/i },
    { label: 'Physical Efficiency / Standard Test (PET/PST)', regex: /\b(?:PET|PST|Physical\s+(?:Efficiency|Standard)\s+Test)\b/i },
    { label: 'Skill / Typing Test', regex: /\b(?:Skill\s+Test|Typing\s+Test|DEST)\b/i },
    { label: 'Interview / Personality Test', regex: /\b(?:Interview|Personality\s+Test|Viva[\s-]?Voce)\b/i },
    { label: 'Document Verification', regex: /\bDocument\s+Verification\b/i },
    { label: 'Medical Examination', regex: /\bMedical\s+Exam(?:ination)?\b/i },
  ];
  const detectedStages: string[] = [];
  let stagePage: number | null = null;
  for (const candidate of stageCandidates) {
    const found = findFirstAcrossPages([candidate.regex]);
    if (found) {
      detectedStages.push(candidate.label);
      if (stagePage === null) stagePage = found.pageNumber;
    }
  }
  if (detectedStages.length > 0) {
    raw.selectionStages = detectedStages;
    recordEvidence(
      'selectionStages',
      detectedStages.join(' -> '),
      stagePage,
      detectedStages.join(', '),
      0.85,
    );
  }

  // 15. Salary / Pay Scale
  const salaryMatch = findFirstAcrossPages([
    /(?:Pay\s+Scale|Salary|Pay\s+Level|Pay\s+Matrix|वेतनमान)\s*[:\-]?\s*([^\n]{4,140})/i,
    /(Level[\s-]?\d{1,2}\s*\(?(?:Rs\.?|₹)\s*[0-9,]+\s*(?:to|–|-)\s*(?:Rs\.?|₹)?\s*[0-9,]+\)?)/i,
  ]);
  if (salaryMatch) {
    const val = salaryMatch.match[1].replace(/\s+/g, ' ').trim();
    raw.salaryPayScale = val;
    recordEvidence('salaryPayScale', val, salaryMatch.pageNumber, salaryMatch.quote, 0.85);
  }

  // 16. Photo Requirements & 17. Signature Requirements
  const photoSpec = extractDocumentSpec(pages, /photograph|passport\s+size\s+photo|photo\s+requirements?|फोटो/i);
  if (photoSpec) {
    raw.photoRequirements = photoSpec.spec;
    recordEvidence(
      'photoRequirements',
      JSON.stringify(photoSpec.spec),
      photoSpec.pageNumber,
      photoSpec.quote,
      0.84,
    );
  }

  const sigSpec = extractDocumentSpec(pages, /signature|हस्ताक्षर/i);
  if (sigSpec) {
    raw.signatureRequirements = sigSpec.spec;
    recordEvidence(
      'signatureRequirements',
      JSON.stringify(sigSpec.spec),
      sigSpec.pageNumber,
      sigSpec.quote,
      0.84,
    );
  }

  // 18. Official Application URL
  const urlMatch = findFirstAcrossPages([
    /(?:Apply\s+Online|Official\s+Website|Application\s+Portal|Website)\s*[:\-]?\s*(https:\/\/[^\s,;)\]]+)/i,
    /(https:\/\/[a-z0-9.-]+\.(?:gov|nic)\.in(?:\/[^\s,;)\]]*)?)/i,
  ]);
  if (urlMatch) {
    const cleanUrl = urlMatch.match[1].replace(/[.,;)]+$/, '');
    raw.officialApplicationUrl = cleanUrl;
    recordEvidence('officialApplicationUrl', cleanUrl, urlMatch.pageNumber, urlMatch.quote, 0.92);
  }

  // 19. Extended Examination Details (Year, Dates, Eligibility, Pattern, Syllabus, Application Method)
  const yearMatch = findFirstAcrossPages([
    /(?:Examination|Recruitment|Advt\.?\s*No\.?|Notification)\s*[^\n]{0,40}\b(20\d{2})\b/i,
    /\b(202[4-9]|203\d)\b/,
  ]);
  if (yearMatch) {
    const yr = Number(yearMatch.match[1]);
    if (yr >= 2020 && yr <= 2040) {
      raw.recruitmentYear = yr;
      recordEvidence('recruitmentYear', String(yr), yearMatch.pageNumber, yearMatch.quote, 0.9);
    }
  }

  if (raw.notificationNumber) {
    raw.advertisementNumber = raw.notificationNumber;
  }

  const feeDeadlineMatch = findFirstAcrossPages([
    /(?:Last\s+Date\s+(?:for|of)\s+(?:online\s+)?Fee\s+Payment|Fee\s+Payment\s+Deadline)\s*[:\-]?\s*([^\n]{6,45})/i,
  ]);
  if (feeDeadlineMatch) {
    const iso = parseIndianDateToIso(feeDeadlineMatch.match[1]);
    if (iso) {
      raw.feePaymentDeadline = iso;
      recordEvidence('feePaymentDeadline', iso, feeDeadlineMatch.pageNumber, feeDeadlineMatch.quote, 0.88);
    }
  }

  const examDateMatch = findFirstAcrossPages([
    /(?:Date\s+of\s+(?:Computer\s+Based\s+)?Exam(?:ination)?|Tentative\s+Date\s+of\s+Exam(?:ination)?|Exam(?:ination)?\s+Date|परीक्षा\s+तिथि)\s*[:\-]?\s*([^\n]{6,45})/i,
  ]);
  if (examDateMatch) {
    const iso = parseIndianDateToIso(examDateMatch.match[1]);
    if (iso) {
      raw.examDate = iso;
      recordEvidence('examDate', iso, examDateMatch.pageNumber, examDateMatch.quote, 0.86);
    }
  }

  const admitCardDateMatch = findFirstAcrossPages([
    /(?:Admit\s+Card\s+(?:Release|Availability)?\s*Date)\s*[:\-]?\s*([^\n]{6,45})/i,
  ]);
  if (admitCardDateMatch) {
    const iso = parseIndianDateToIso(admitCardDateMatch.match[1]);
    if (iso) {
      raw.admitCardDate = iso;
      recordEvidence('admitCardDate', iso, admitCardDateMatch.pageNumber, admitCardDateMatch.quote, 0.82);
    }
  }

  const resultDateMatch = findFirstAcrossPages([
    /(?:Result\s+(?:Declaration|Release)?\s*Date)\s*[:\-]?\s*([^\n]{6,45})/i,
  ]);
  if (resultDateMatch) {
    const iso = parseIndianDateToIso(resultDateMatch.match[1]);
    if (iso) {
      raw.resultDate = iso;
      recordEvidence('resultDate', iso, resultDateMatch.pageNumber, resultDateMatch.quote, 0.82);
    }
  }

  const methodMatch = findFirstAcrossPages([
    /\b(online\s+applications?\s+only|apply\s+online|mode\s+of\s+application\s*[:\-]?\s*online)\b/i,
    /\b(offline\s+application|by\s+post|mode\s+of\s+application\s*[:\-]?\s*offline)\b/i,
  ]);
  if (methodMatch) {
    const methodVal = /offline|post/i.test(methodMatch.match[0]) ? 'OFFLINE' : 'ONLINE';
    raw.applicationMethod = methodVal;
    recordEvidence('applicationMethod', methodVal, methodMatch.pageNumber, methodMatch.quote, 0.9);
  }

  const nationalityMatch = findFirstAcrossPages([
    /(?:Nationality|Citizenship)\s*[:\-]?\s*([^\n]{6,180})/i,
    /(Citizen\s+of\s+India[^\n]{0,120})/i,
  ]);
  if (nationalityMatch) {
    const val = nationalityMatch.match[1].replace(/\s+/g, ' ').trim();
    raw.nationalityRequirements = val;
    recordEvidence('nationalityRequirements', val, nationalityMatch.pageNumber, nationalityMatch.quote, 0.86);
  }

  const physicalMatch = findFirstAcrossPages([
    /(?:Physical\s+(?:Standard|Measurement|Efficiency)\s*(?:Test|Requirements?)?|Height\s*[:\-]\s*\d{3}\s*cm)\s*[:\-]?\s*([^\n]{6,220})/i,
  ]);
  if (physicalMatch) {
    const val = physicalMatch.match[0].replace(/\s+/g, ' ').trim().slice(0, 280);
    raw.physicalStandards = val;
    recordEvidence('physicalStandards', val, physicalMatch.pageNumber, physicalMatch.quote, 0.82);
  }

  const experienceMatch = findFirstAcrossPages([
    /(?:Essential\s+)?Experience\s*(?:Required|Requirements?)?\s*[:\-]\s*([^\n]{6,220})/i,
  ]);
  if (experienceMatch) {
    const val = experienceMatch.match[1].replace(/\s+/g, ' ').trim();
    raw.experienceRequirements = val;
    recordEvidence('experienceRequirements', val, experienceMatch.pageNumber, experienceMatch.quote, 0.8);
  }

  // Exam Pattern extraction (Questions, Marks, Duration, Negative Marking, Languages)
  const qMatch = findFirstAcrossPages([/(?:Total\s+)?(?:No\.?\s*of\s*)?Questions?\s*[:\-]?\s*(\d{2,4})\b/i, /\b(\d{2,3})\s*(?:objective\s+type\s+)?questions?\b/i]);
  const marksMatch = findFirstAcrossPages([/(?:Max(?:imum)?|Total)\s+Marks\s*[:\-]?\s*(\d{2,4})\b/i]);
  const durMatch = findFirstAcrossPages([/(?:Duration|Time\s+Allowed)\s*[:\-]?\s*(\d{1,3})\s*(hours?|hrs?|minutes?|mins?)/i]);
  const negMatch = findFirstAcrossPages([/(?:Negative\s+Marking)\s*[:\-]?\s*([^\n]{4,120})/i, /(0\.25|0\.33|0\.50|1\/3|1\/4)\s*marks?\s*(?:will\s+be\s+)?deducted/i]);
  if (qMatch || marksMatch || durMatch || negMatch) {
    let durationMinutes: number | null = null;
    if (durMatch) {
      const val = Number(durMatch.match[1]);
      durationMinutes = /hour|hr/i.test(durMatch.match[2]) ? val * 60 : val;
    }
    const langMatches: string[] = [];
    const fullLower = pages.map((p) => p.text).join(' ').toLowerCase();
    if (/\benglish\b/.test(fullLower)) langMatches.push('English');
    if (/\bhindi\b/.test(fullLower)) langMatches.push('Hindi');
    if (/\bbilingual\b/.test(fullLower) && langMatches.length === 0) {
      langMatches.push('English', 'Hindi');
    }
    raw.examPattern = {
      stageName: raw.selectionStages?.[0] ?? 'Written Examination',
      examMode: /computer\s+based|cbt/i.test(fullLower) ? 'CBT' : 'WRITTEN',
      numberOfQuestions: qMatch ? Number(qMatch.match[1]) : null,
      maxMarks: marksMatch ? Number(marksMatch.match[1]) : null,
      durationMinutes,
      negativeMarking: negMatch ? negMatch.match[1].replace(/\s+/g, ' ').trim() : null,
      languageOptions: langMatches,
    };
    const anchor = qMatch ?? marksMatch ?? durMatch ?? negMatch!;
    recordEvidence('examPattern', JSON.stringify(raw.examPattern), anchor.pageNumber, anchor.quote, 0.82);
  }

  // Subject-wise syllabus extraction
  const syllabusRegex =
    /\b(General\s+Intelligence\s*&?\s*Reasoning|General\s+Awareness|Quantitative\s+Aptitude|English\s+Comprehension|General\s+Studies|Mathematics|Computer\s+Knowledge|Hindi\s+Language|Reasoning)\s*[:\-]\s*([^\n]{10,240})/gi;
  const syllabusTopics: Array<{
    stageName: string;
    subjectName: string;
    topics: string[];
    weightageMarks: number | null;
  }> = [];
  const seenSubjects = new Set<string>();
  for (const page of pages) {
    let sm: RegExpExecArray | null;
    while ((sm = syllabusRegex.exec(page.text)) !== null) {
      const subjectName = sm[1].replace(/\s+/g, ' ').trim();
      const key = subjectName.toLowerCase();
      if (seenSubjects.has(key)) continue;
      seenSubjects.add(key);
      const topics = sm[2]
        .split(/[,;•]/)
        .map((t) => t.trim())
        .filter((t) => t.length >= 2)
        .slice(0, 15);
      if (topics.length > 0) {
        syllabusTopics.push({
          stageName: raw.selectionStages?.[0] ?? 'Written Examination',
          subjectName,
          topics,
          weightageMarks: null,
        });
      }
    }
  }
  if (syllabusTopics.length > 0) {
    raw.syllabusTopics = syllabusTopics;
    recordEvidence(
      'syllabusTopics',
      syllabusTopics.map((s) => s.subjectName).join(', '),
      pages[0].pageNumber,
      syllabusTopics.map((s) => `${s.subjectName}: ${s.topics.slice(0, 3).join(', ')}`).join(' | '),
      0.8,
    );
  }

  // Concise factual summary built strictly from extracted fields
  const summaryParts: string[] = [];
  if (raw.recruitmentTitle) summaryParts.push(raw.recruitmentTitle);
  if (raw.notificationNumber) summaryParts.push(`Ref: ${raw.notificationNumber}`);
  if (raw.totalVacancies) summaryParts.push(`Vacancies: ${raw.totalVacancies}`);
  if (raw.applicationDeadline) summaryParts.push(`Deadline: ${raw.applicationDeadline}`);
  if (raw.salaryPayScale) summaryParts.push(`Pay: ${raw.salaryPayScale}`);
  raw.summary = summaryParts.length > 0 ? summaryParts.join(' | ').slice(0, 500) : null;

  return { raw, evidence };
}

function extractDocumentSpec(
  pages: PageTextBlock[],
  keywordRegex: RegExp,
): { spec: DocumentSpecExtract; pageNumber: number; quote: string } | null {
  for (const page of pages) {
    const lines = page.text.split(/\r?\n/);
    for (let i = 0; i < lines.length; i++) {
      if (!keywordRegex.test(lines[i])) continue;
      const snippet = lines.slice(i, Math.min(lines.length, i + 3)).join(' ');
      const dimMatch = snippet.match(/(\d{2,4})\s*(?:px|pixels?)?\s*[xX×]\s*(\d{2,4})\s*(?:px|pixels?)/i);
      const sizeRange = snippet.match(/(\d{1,4})\s*(?:KB|kb)\s*(?:to|–|-)\s*(\d{1,4})\s*(?:KB|kb)/i);
      const maxOnly = !sizeRange ? snippet.match(/(?:max(?:imum)?|up\s*to|not\s+exceeding)\s*(\d{1,4})\s*(?:KB|kb)/i) : null;

      if (!dimMatch && !sizeRange && !maxOnly) continue;

      const formats: string[] = [];
      if (/jpe?g/i.test(snippet)) formats.push('JPEG');
      if (/png/i.test(snippet)) formats.push('PNG');
      if (formats.length === 0) formats.push('JPEG');

      const bgMatch = snippet.match(
        /(white\s+background|light\s+background|black\s+ink(?:\s+on\s+white\s+paper)?|blue\s+ink)/i,
      );

      return {
        pageNumber: page.pageNumber,
        quote: snippet.replace(/\s+/g, ' ').trim().slice(0, 260),
        spec: {
          widthPx: dimMatch ? Number(dimMatch[1]) : null,
          heightPx: dimMatch ? Number(dimMatch[2]) : null,
          minSizeKb: sizeRange ? Number(sizeRange[1]) : null,
          maxSizeKb: sizeRange ? Number(sizeRange[2]) : maxOnly ? Number(maxOnly[1]) : null,
          backgroundOrInk: bgMatch ? bgMatch[1] : null,
          allowedFormats: formats,
        },
      };
    }
  }
  return null;
}

@Injectable()
export class AiExtractionService {
  private readonly logger = new Logger(AiExtractionService.name);

  constructor(
    private readonly prisma: PrismaService,
    private readonly ocrService: ConditionalOcrService,
    private readonly auditService: AuditService,
    @Optional() private readonly deduplicationService?: DeduplicationService,
  ) {}

  getConfiguredAiProvider(): string {
    const raw = (process.env.AI_EXTRACTION_PROVIDER ?? '').trim().toLowerCase();
    if (raw === 'gemini' && process.env.GEMINI_API_KEY) return 'gemini';
    if (raw === 'openai' && process.env.OPENAI_API_KEY) return 'openai';
    if (!raw && process.env.GEMINI_API_KEY) return 'gemini';
    if (!raw && process.env.OPENAI_API_KEY) return 'openai';
    return 'deterministic';
  }

  listExtractedRecords(status?: VerificationState) {
    return this.prisma.extractedRecord.findMany({
      where: status ? { verificationState: status } : undefined,
      include: {
        document: {
          select: {
            id: true,
            fileName: true,
            pageCount: true,
            usedOcr: true,
            detectedLanguage: true,
            originalUrl: true,
          },
        },
        _count: { select: { evidence: true } },
      },
      orderBy: { createdAt: 'desc' },
      take: 100,
    });
  }

  async getExtractedRecordById(id: string) {
    const record = await this.prisma.extractedRecord.findUnique({
      where: { id },
      include: {
        document: true,
        evidence: { orderBy: [{ pageNumber: 'asc' }, { fieldName: 'asc' }] },
        verificationItems: true,
      },
    });
    if (!record) {
      throw new NotFoundException(`Extracted record '${id}' not found.`);
    }
    return record;
  }

  /**
   * Runs conditional OCR ONLY when required (status NEEDS_OCR or insufficient native text).
   */
  async runConditionalOcr(documentId: string, adminId?: string, force = false) {
    const doc = await this.prisma.sourceDocument.findUnique({ where: { id: documentId } });
    if (!doc) {
      throw new NotFoundException(`Source document '${documentId}' not found.`);
    }

    if (
      !force &&
      doc.extractionStatus === ExtractionStatus.COMPLETED &&
      !doc.usedOcr &&
      (doc.extractedText?.trim().length ?? 0) >= 80
    ) {
      return {
        skipped: true,
        reason: 'NATIVE_TEXT_ALREADY_EXTRACTED',
        document: doc,
      };
    }

    if (!doc.storageUri) {
      throw new BadRequestException(
        'Document file is not stored locally yet. Process or upload the document before OCR.',
      );
    }

    try {
      const ocr = await this.ocrService.runOcrOnFile(doc.storageUri, doc.mimeType, ['en', 'hi']);
      const updated = await this.prisma.sourceDocument.update({
        where: { id: doc.id },
        data: {
          usedOcr: true,
          extractedText: ocr.text,
          detectedLanguage: ocr.detectedLanguage,
          extractionStatus: ocr.text.length > 0 ? ExtractionStatus.COMPLETED : ExtractionStatus.FAILED,
          errorMessage: ocr.text.length > 0 ? null : 'OCR returned empty text.',
        },
      });

      if (adminId) {
        await this.auditService.record({
          adminId,
          action: 'DOCUMENT_OCR_COMPLETED',
          entityType: 'SourceDocument',
          entityId: doc.id,
          metadata: { provider: ocr.provider, detectedLanguage: ocr.detectedLanguage },
        });
      }

      return { skipped: false, provider: ocr.provider, document: updated };
    } catch (error) {
      const msg = error instanceof Error ? error.message : String(error);
      await this.prisma.sourceDocument.update({
        where: { id: doc.id },
        data: { extractionStatus: ExtractionStatus.FAILED, errorMessage: msg.slice(0, 500) },
      });
      await this.prisma.adminAlert.create({
        data: {
          sourceId: doc.sourceId,
          severity: 'ERROR',
          category: 'OCR_FAILURE',
          message: `OCR failed for document '${doc.fileName}': ${msg.slice(0, 300)}`,
          metadata: { documentId: doc.id },
        },
      });
      throw error;
    }
  }

  /**
   * Extracts structured recruitment fields + page-level evidence from a processed SourceDocument.
   * AI extraction is NEVER verification: always saves as EXTRACTED and queues PENDING_REVIEW.
   */
  async extractFromDocument(
    documentId: string,
    adminId?: string,
    options: ExtractDocumentOptions = {},
  ) {
    const doc = await this.prisma.sourceDocument.findUnique({
      where: { id: documentId },
      include: { source: { include: { authority: true } } },
    });
    if (!doc) {
      throw new NotFoundException(`Source document '${documentId}' not found.`);
    }

    if (doc.extractionStatus === ExtractionStatus.NEEDS_OCR) {
      throw new BadRequestException(
        'Document requires OCR before structured extraction. Run conditional OCR first.',
      );
    }

    const fullText = doc.extractedText?.trim() ?? '';
    if (fullText.length < 20) {
      throw new BadRequestException(
        'Document has no extracted text available. Process the PDF or run OCR first.',
      );
    }

    const pages = splitExtractedPages(fullText);
    const baseMethod: 'PDF_TEXT' | 'OCR' = doc.usedOcr ? 'OCR' : 'PDF_TEXT';
    const deterministic = extractDeterministicRecruitment(pages, baseMethod);

    const configuredProvider = options.forceDeterministic
      ? 'deterministic'
      : this.getConfiguredAiProvider();

    let usedProvider = 'deterministic';
    let mergedRaw: Partial<StructuredRecruitmentExtraction> = deterministic.raw;
    let mergedEvidence: FieldEvidenceItem[] = [...deterministic.evidence];

    if (configuredProvider === 'gemini' || configuredProvider === 'openai') {
      try {
        const aiResult = await this.invokeConfiguredAiProvider(configuredProvider, pages);
        if (aiResult) {
          usedProvider = configuredProvider;
          mergedRaw = { ...deterministic.raw, ...stripNulls(aiResult.raw) };
          mergedEvidence = [...deterministic.evidence, ...aiResult.evidence];
        }
      } catch (error) {
        const msg = error instanceof Error ? error.message : String(error);
        this.logger.warn(`AI provider '${configuredProvider}' failed, falling back to deterministic extractor: ${msg}`);
        await this.prisma.adminAlert.create({
          data: {
            sourceId: doc.sourceId,
            severity: 'WARNING',
            category: 'AI_EXTRACTION_FAILURE',
            message: `AI provider '${configuredProvider}' failed on '${doc.fileName}'; fell back to deterministic parser.`,
            metadata: { documentId: doc.id, error: msg.slice(0, 250) },
          },
        });
      }
    }

    const validated: ValidatedExtractionBundle = validateAndSanitizeExtraction(
      mergedRaw,
      mergedEvidence,
      fullText,
    );

    const title =
      validated.payload.recruitmentTitle ??
      doc.fileName.replace(/\.[a-z0-9]+$/i, '') ??
      'Untitled Official Notice';
    const authorityCode = doc.source.authority.code;
    const stateCodes = doc.source.stateCode ? [doc.source.stateCode] : [];
    const contentHash = createHash('sha256')
      .update(
        JSON.stringify({
          authorityCode,
          notificationNumber: validated.payload.notificationNumber,
          title,
          totalVacancies: validated.payload.totalVacancies,
          applicationDeadline: validated.payload.applicationDeadline,
          docSha: doc.sha256Hash,
        }),
      )
      .digest('hex');

    // Enforce strict separation: AI extraction ALWAYS creates EXTRACTED (never VERIFIED/PUBLISHED)
    const saved = await this.prisma.$transaction(async (tx) => {
      const record = await tx.extractedRecord.create({
        data: {
          sourceId: doc.sourceId,
          documentId: doc.id,
          recordType: options.recordType ?? 'RECRUITMENT',
          authorityCode,
          referenceNumber: validated.payload.notificationNumber,
          title,
          sourceUrl: validated.payload.officialApplicationUrl ?? doc.originalUrl,
          stateCodes,
          structuredPayload: {
            ...validated.payload,
            validationWarnings: validated.validationWarnings,
          } as unknown as Prisma.InputJsonValue,
          missingFields: validated.missingFields,
          aiProvider: usedProvider,
          extractionStatus: ExtractionStatus.COMPLETED,
          overallConfidence: validated.overallConfidence,
          verificationState: VerificationState.EXTRACTED,
          contentHash,
        },
      });

      if (validated.evidence.length > 0) {
        await tx.extractionEvidence.createMany({
          data: validated.evidence.map((ev) => ({
            extractedRecordId: record.id,
            documentId: doc.id,
            fieldName: ev.fieldName,
            originalValue: ev.originalValue,
            pageNumber: ev.pageNumber,
            supportingText: ev.supportingText,
            extractionMethod: ev.extractionMethod,
            confidenceScore: ev.confidenceScore,
            verificationState: VerificationState.PENDING_REVIEW,
          })),
        });
      }

      await tx.verificationQueueItem.upsert({
        where: {
          entityType_entityId: {
            entityType: 'EXTRACTED_RECORD',
            entityId: record.id,
          },
        },
        update: {
          extractedRecordId: record.id,
          status: VerificationState.PENDING_REVIEW,
          priority: validated.missingFields.length > 4 ? 65 : 50,
        },
        create: {
          entityType: 'EXTRACTED_RECORD',
          entityId: record.id,
          extractedRecordId: record.id,
          status: VerificationState.PENDING_REVIEW,
          priority: validated.missingFields.length > 4 ? 65 : 50,
        },
      });

      return record;
    });

    if (adminId) {
      await this.auditService.record({
        adminId,
        action: 'AI_EXTRACTION_COMPLETED',
        entityType: 'ExtractedRecord',
        entityId: saved.id,
        metadata: {
          documentId: doc.id,
          aiProvider: usedProvider,
          evidenceCount: validated.evidence.length,
          missingFieldsCount: validated.missingFields.length,
          overallConfidence: validated.overallConfidence,
        },
      });
    }

    if (this.deduplicationService) {
      try {
        await this.deduplicationService.evaluateExtractedRecord(
          saved.id,
          adminId ?? 'system:ai-extraction',
        );
      } catch (err) {
        this.logger.warn(
          `Post-extraction deduplication failed for record=${saved.id}: ${err instanceof Error ? err.message : String(err)}`,
        );
      }
    }

    return this.getExtractedRecordById(saved.id);
  }

  /**
   * Generates a short, original, attributed news summary (<= 260 chars) without reproducing full copyrighted text.
   */
  generateShortNewsSummary(headline: string, rawText: string, publisher: string): string {
    const cleanHeadline = headline.replace(/\s+/g, ' ').trim();
    const firstSentence =
      rawText
        .replace(/\s+/g, ' ')
        .trim()
        .split(/(?<=[.!?।])\s+/)[0] ?? '';
    const base =
      firstSentence.length >= 25 && firstSentence.toLowerCase() !== cleanHeadline.toLowerCase()
        ? `${cleanHeadline}. ${firstSentence}`
        : cleanHeadline;
    const attribution = ` (Source: ${publisher.trim()})`;
    const maxBody = Math.max(40, 260 - attribution.length);
    const trimmedBody = base.length > maxBody ? `${base.slice(0, maxBody - 1).trim()}…` : base;
    return `${trimmedBody}${attribution}`;
  }

  private async invokeConfiguredAiProvider(
    provider: 'gemini' | 'openai',
    pages: PageTextBlock[],
  ): Promise<{ raw: Partial<StructuredRecruitmentExtraction>; evidence: FieldEvidenceItem[] } | null> {
    const truncatedText = pages
      .map((p) => `--- PAGE ${p.pageNumber} ---\n${p.text}`)
      .join('\n\n')
      .slice(0, 24_000);

    const systemPrompt = [
      'You are an extraction engine for Indian government recruitment notifications.',
      'Return ONLY valid JSON with shape: { "payload": { ... }, "evidence": [ { "fieldName", "originalValue", "pageNumber", "supportingText", "confidenceScore" } ] }.',
      'CRITICAL RULES:',
      '1. NEVER invent vacancy numbers, dates, salary, age limits, qualifications, or application links.',
      '2. If a field is absent or uncertain in the text, return null.',
      '3. Every non-null field MUST include a verbatim supportingText quote and integer pageNumber from the provided text.',
      '4. Use YYYY-MM-DD for dates.',
    ].join('\n');

    let rawJsonText = '';
    if (provider === 'gemini') {
      const apiKey = process.env.GEMINI_API_KEY!;
      const model = process.env.GEMINI_MODEL ?? 'gemini-2.0-flash';
      const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent?key=${encodeURIComponent(apiKey)}`;
      const res = await fetch(url, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          contents: [
            {
              role: 'user',
              parts: [{ text: `${systemPrompt}\n\nDOCUMENT:\n${truncatedText}` }],
            },
          ],
          generationConfig: { temperature: 0, responseMimeType: 'application/json' },
        }),
      });
      if (!res.ok) throw new Error(`Gemini HTTP ${res.status}`);
      const json = (await res.json()) as {
        candidates?: Array<{ content?: { parts?: Array<{ text?: string }> } }>;
      };
      rawJsonText = json.candidates?.[0]?.content?.parts?.[0]?.text ?? '';
    } else {
      const apiKey = process.env.OPENAI_API_KEY!;
      const model = process.env.OPENAI_MODEL ?? 'gpt-4o-mini';
      const res = await fetch('https://api.openai.com/v1/chat/completions', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${apiKey}`,
        },
        body: JSON.stringify({
          model,
          temperature: 0,
          response_format: { type: 'json_object' },
          messages: [
            { role: 'system', content: systemPrompt },
            { role: 'user', content: truncatedText },
          ],
        }),
      });
      if (!res.ok) throw new Error(`OpenAI HTTP ${res.status}`);
      const json = (await res.json()) as {
        choices?: Array<{ message?: { content?: string } }>;
      };
      rawJsonText = json.choices?.[0]?.message?.content ?? '';
    }

    if (!rawJsonText.trim()) return null;
    const parsed = JSON.parse(rawJsonText) as {
      payload?: Partial<StructuredRecruitmentExtraction>;
      evidence?: Array<Omit<FieldEvidenceItem, 'extractionMethod'>>;
    };

    return {
      raw: parsed.payload ?? {},
      evidence: (parsed.evidence ?? []).map((e) => ({
        ...e,
        extractionMethod: 'AI_STRUCTURED' as const,
      })),
    };
  }
}

function stripNulls<T extends Record<string, unknown>>(obj: T): Partial<T> {
  const out: Partial<T> = {};
  for (const [k, v] of Object.entries(obj)) {
    if (v !== null && v !== undefined) {
      out[k as keyof T] = v as T[keyof T];
    }
  }
  return out;
}
