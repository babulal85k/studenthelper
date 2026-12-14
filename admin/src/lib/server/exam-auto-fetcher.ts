import * as fs from 'fs';
import * as path from 'path';

export interface OfficialAuthoritySeed {
  code: string;
  name: string;
  category: string;
  stateCode: string;
  officialWebsiteUrl: string;
}

export interface OfficialPortalPreset {
  id: string;
  authorityCode: string;
  authorityName: string;
  category: string;
  stateCode: string;
  url: string;
  kind: 'HTML' | 'RSS';
}

export interface DiscoveredExamItem {
  id: string;
  title: string;
  url: string;
  isPdf: boolean;
  noticeType: string;
  isRecruitmentCandidate: boolean;
  authorityCode: string;
  authorityName: string;
  category: string;
  stateCodes: string[];
  referenceNumber: string;
  publishedDateIso: string | null;
  summary: string;
}

export interface PortalScanReport {
  portalId: string;
  authorityCode: string;
  authorityName: string;
  url: string;
  status: 'SUCCESS' | 'BLOCKED' | 'FAILED';
  itemsFound: number;
  message?: string;
}

export interface AutoFetchedExamDetails {
  sourceUrl: string;
  contentKind: 'HTML' | 'PDF' | 'HTML+PDF';
  suggestedTarget: 'RECRUITMENT' | 'NOTICE';
  noticeType: string;
  title: string;
  referenceNumber: string;
  authorityCode: string;
  authorityName: string;
  category: string;
  stateCodes: string[];
  vacancyCount: number | null;
  openingDateIso: string | null;
  closingDateIso: string | null;
  examDateIso: string | null;
  qualificationSummary: string | null;
  ageLimitSummary: string | null;
  categoryRelaxationsSummary: string | null;
  applicationFeeSummary: string | null;
  salarySummary: string | null;
  selectionProcedure: string[];
  officialNotificationUrl: string;
  officialApplicationUrl: string | null;
  summary: string;
  extractedFields: string[];
  warnings: string[];
}

export const OFFICIAL_PORTAL_PRESETS: OfficialPortalPreset[] = [
  {
    id: 'upsc',
    authorityCode: 'UPSC',
    authorityName: 'Union Public Service Commission',
    category: 'UPSC',
    stateCode: 'IN',
    url: 'https://upsc.gov.in/whats-new',
    kind: 'HTML',
  },
  {
    id: 'ssc',
    authorityCode: 'SSC',
    authorityName: 'Staff Selection Commission',
    category: 'SSC',
    stateCode: 'IN',
    url: 'https://ssc.gov.in',
    kind: 'HTML',
  },
  {
    id: 'cgpsc',
    authorityCode: 'CGPSC',
    authorityName: 'Chhattisgarh Public Service Commission',
    category: 'STATE_PSC',
    stateCode: 'CG',
    url: 'https://psc.cg.gov.in/Advertisement.php',
    kind: 'HTML',
  },
  {
    id: 'cgpsc-notices',
    authorityCode: 'CGPSC',
    authorityName: 'Chhattisgarh Public Service Commission',
    category: 'STATE_PSC',
    stateCode: 'CG',
    url: 'https://psc.cg.gov.in/Notifications.php',
    kind: 'HTML',
  },
  {
    id: 'cgvyapam',
    authorityCode: 'CGVYAPAM',
    authorityName: 'Chhattisgarh Professional Examination Board',
    category: 'STATE_BOARD',
    stateCode: 'CG',
    url: 'https://vyapam.cgstate.gov.in',
    kind: 'HTML',
  },
  {
    id: 'rrb-bilaspur',
    authorityCode: 'RRB_BILASPUR',
    authorityName: 'Railway Recruitment Board Bilaspur',
    category: 'RRB',
    stateCode: 'CG',
    url: 'https://rrbbilaspur.gov.in',
    kind: 'HTML',
  },
  {
    id: 'mppsc',
    authorityCode: 'MPPSC',
    authorityName: 'Madhya Pradesh Public Service Commission',
    category: 'STATE_PSC',
    stateCode: 'MP',
    url: 'https://mppsc.mp.gov.in',
    kind: 'HTML',
  },
  {
    id: 'mpesb',
    authorityCode: 'MPESB',
    authorityName: 'Madhya Pradesh Employees Selection Board',
    category: 'STATE_BOARD',
    stateCode: 'MP',
    url: 'https://esb.mp.gov.in',
    kind: 'HTML',
  },
  {
    id: 'uppsc',
    authorityCode: 'UPPSC',
    authorityName: 'Uttar Pradesh Public Service Commission',
    category: 'STATE_PSC',
    stateCode: 'UP',
    url: 'https://uppsc.up.nic.in',
    kind: 'HTML',
  },
  {
    id: 'pib',
    authorityCode: 'PIB',
    authorityName: 'Press Information Bureau (Govt of India)',
    category: 'OTHER',
    stateCode: 'IN',
    url: 'https://pib.gov.in/RssMain.aspx?ModId=6&Lang=1&Regid=3',
    kind: 'RSS',
  },
];

const USER_AGENT =
  'StudentHelperAdminBot/1.0 (+https://studenthelper.app; compliant official notice fetcher)';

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

let cachedAuthorities: OfficialAuthoritySeed[] | null = null;

export function loadOfficialAuthorities(): OfficialAuthoritySeed[] {
  if (cachedAuthorities) return cachedAuthorities;
  const candidates = [
    path.resolve(process.cwd(), '../shared/constants/authorities.json'),
    path.resolve(process.cwd(), 'shared/constants/authorities.json'),
  ];
  for (const filePath of candidates) {
    if (fs.existsSync(filePath)) {
      try {
        cachedAuthorities = JSON.parse(
          fs.readFileSync(filePath, 'utf-8'),
        ) as OfficialAuthoritySeed[];
        return cachedAuthorities;
      } catch {
        // ignore parse failure and try next
      }
    }
  }
  cachedAuthorities = OFFICIAL_PORTAL_PRESETS.map((p) => ({
    code: p.authorityCode,
    name: p.authorityName,
    category: p.category,
    stateCode: p.stateCode,
    officialWebsiteUrl: p.url,
  }));
  return cachedAuthorities;
}

export function assertSafePublicHttpsUrl(rawUrl: string): URL {
  let parsed: URL;
  try {
    parsed = new URL(rawUrl.trim());
  } catch {
    throw new Error('Please enter a valid URL starting with https://');
  }
  if (parsed.protocol !== 'https:') {
    throw new Error('Only secure https:// official URLs are allowed.');
  }
  const host = parsed.hostname.toLowerCase();
  if (
    host === 'localhost' ||
    host === '::1' ||
    host.endsWith('.local') ||
    host.endsWith('.internal') ||
    /^127\./.test(host) ||
    /^10\./.test(host) ||
    /^192\.168\./.test(host) ||
    /^169\.254\./.test(host) ||
    /^172\.(1[6-9]|2\d|3[01])\./.test(host)
  ) {
    throw new Error('Private or local network URLs are not allowed.');
  }
  return parsed;
}

function isCaptchaOrBotBlock(status: number, bodySample: string): boolean {
  if (status === 403 || status === 429) return true;
  const lower = bodySample.slice(0, 8000).toLowerCase();
  return (
    lower.includes('cf-turnstile') ||
    lower.includes('g-recaptcha') ||
    lower.includes('hcaptcha') ||
    lower.includes('verify you are human') ||
    lower.includes('just a moment...') ||
    lower.includes('checking your browser before accessing')
  );
}

async function fetchRemoteResource(url: string): Promise<{
  finalUrl: string;
  contentType: string;
  isPdf: boolean;
  text: string;
  buffer: Buffer;
}> {
  const safeUrl = assertSafePublicHttpsUrl(url);
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 16000);
  try {
    const res = await fetch(safeUrl.toString(), {
      method: 'GET',
      redirect: 'follow',
      signal: controller.signal,
      headers: {
        'User-Agent': USER_AGENT,
        Accept: 'text/html,application/xhtml+xml,application/xml,application/pdf,*/*;q=0.8',
      },
    });

    const contentType = (res.headers.get('content-type') ?? '').toLowerCase();
    const finalUrl = res.url || safeUrl.toString();
    assertSafePublicHttpsUrl(finalUrl);

    const arrayBuffer = await res.arrayBuffer();
    if (arrayBuffer.byteLength > 15 * 1024 * 1024) {
      throw new Error('Remote file exceeds 15 MB limit.');
    }
    const buffer = Buffer.from(arrayBuffer);
    const isPdf =
      contentType.includes('application/pdf') ||
      /\.pdf(\?|$)/i.test(finalUrl) ||
      buffer.subarray(0, 5).toString('ascii') === '%PDF-';

    if (!res.ok) {
      const sample = isPdf ? '' : buffer.toString('utf-8', 0, Math.min(buffer.length, 4096));
      if (isCaptchaOrBotBlock(res.status, sample)) {
        throw new Error(
          `Blocked by portal security/CAPTCHA (HTTP ${res.status}). Open the official site in your browser directly.`,
        );
      }
      throw new Error(`Official portal returned HTTP ${res.status}.`);
    }

    const text = isPdf ? '' : buffer.toString('utf-8');
    if (!isPdf && isCaptchaOrBotBlock(res.status, text)) {
      throw new Error(
        'Portal presented a CAPTCHA or anti-bot verification page. StudentHelper never bypasses CAPTCHAs — please review in your browser.',
      );
    }

    return { finalUrl, contentType, isPdf, text, buffer };
  } catch (err: unknown) {
    if (err instanceof Error && err.name === 'AbortError') {
      throw new Error('Request timed out after 16 seconds while connecting to official portal.');
    }
    throw err;
  } finally {
    clearTimeout(timer);
  }
}

async function extractTextFromPdfBuffer(pdfBuffer: Buffer): Promise<{
  text: string;
  pageCount: number;
}> {
  const pdfjs = (await import('pdfjs-dist/legacy/build/pdf.mjs')) as unknown as {
    getDocument: (params: Record<string, unknown>) => {
      promise: Promise<{
        numPages: number;
        getPage: (n: number) => Promise<{
          getTextContent: () => Promise<{ items: Array<{ str?: string }> }>;
        }>;
        destroy: () => Promise<void>;
      }>;
    };
  };

  const task = pdfjs.getDocument({
    data: new Uint8Array(pdfBuffer),
    useSystemFonts: true,
    isEvalSupported: false,
    disableFontFace: true,
    verbosity: 0,
  });

  const doc = await task.promise;
  const maxPages = Math.min(doc.numPages, 15);
  const chunks: string[] = [];
  try {
    for (let i = 1; i <= maxPages; i++) {
      const page = await doc.getPage(i);
      const content = await page.getTextContent();
      const pageText = content.items
        .map((item) => item.str ?? '')
        .join(' ')
        .replace(/\s+/g, ' ')
        .trim();
      if (pageText) chunks.push(pageText);
    }
  } finally {
    await doc.destroy();
  }

  return {
    text: chunks.join('\n'),
    pageCount: doc.numPages,
  };
}

function decodeHtmlEntities(input: string): string {
  return input
    .replace(/&nbsp;/gi, ' ')
    .replace(/&amp;/gi, '&')
    .replace(/&lt;/gi, '<')
    .replace(/&gt;/gi, '>')
    .replace(/&quot;/gi, '"')
    .replace(/&#39;|&apos;/gi, "'")
    .replace(/&#(\d+);/g, (_m, dec) => String.fromCharCode(Number(dec)))
    .replace(/\s+/g, ' ')
    .trim();
}

function stripHtmlToPlainText(html: string): string {
  return decodeHtmlEntities(
    html
      .replace(/<script[\s\S]*?<\/script>/gi, ' ')
      .replace(/<style[\s\S]*?<\/style>/gi, ' ')
      .replace(/<noscript[\s\S]*?<\/noscript>/gi, ' ')
      .replace(/<(?:br|p|div|li|tr|h[1-6]|td|th)[^>]*>/gi, '\n')
      .replace(/<[^>]+>/g, ' '),
  )
    .replace(/\s*\n\s*/g, '\n')
    .trim();
}

function extractHtmlMetadata(html: string): {
  title: string;
  description: string;
  h1: string;
} {
  const ogTitle =
    html.match(/<meta[^>]+property=["']og:title["'][^>]+content=["']([^"']+)["']/i)?.[1] ??
    html.match(/<meta[^>]+content=["']([^"']+)["'][^>]+property=["']og:title["']/i)?.[1] ??
    '';
  const titleTag = html.match(/<title[^>]*>([\s\S]*?)<\/title>/i)?.[1] ?? '';
  const h1 = html.match(/<h1[^>]*>([\s\S]*?)<\/h1>/i)?.[1]?.replace(/<[^>]+>/g, ' ') ?? '';
  const desc =
    html.match(/<meta[^>]+name=["']description["'][^>]+content=["']([^"']+)["']/i)?.[1] ??
    html.match(/<meta[^>]+content=["']([^"']+)["'][^>]+name=["']description["']/i)?.[1] ??
    '';

  return {
    title: decodeHtmlEntities(ogTitle || titleTag),
    description: decodeHtmlEntities(desc),
    h1: decodeHtmlEntities(h1),
  };
}

interface ParsedAnchor {
  href: string;
  text: string;
  isPdf: boolean;
}

function extractAnchors(html: string, baseUrl: string): ParsedAnchor[] {
  const anchors: ParsedAnchor[] = [];
  const seen = new Set<string>();
  const regex = /<a\b[^>]*href=["']([^"']+)["'][^>]*>([\s\S]*?)<\/a>/gi;
  let match: RegExpExecArray | null;
  while ((match = regex.exec(html)) !== null) {
    const rawHref = match[1].trim();
    if (!rawHref || rawHref.startsWith('#') || /^javascript:/i.test(rawHref) || /^mailto:/i.test(rawHref)) {
      continue;
    }
    let resolved: string;
    try {
      const u = new URL(rawHref, baseUrl);
      if (u.protocol !== 'https:') continue;
      resolved = u.toString();
    } catch {
      continue;
    }
    const text = decodeHtmlEntities(match[2].replace(/<[^>]+>/g, ' '));
    if (text.length < 6) continue;
    const key = `${resolved}|${text.slice(0, 60).toLowerCase()}`;
    if (seen.has(key)) continue;
    seen.add(key);
    anchors.push({
      href: resolved,
      text: text.slice(0, 260),
      isPdf: /\.pdf(\?|$)/i.test(resolved),
    });
  }
  return anchors;
}

function parseIndianDateToIso(raw: string): string | null {
  const cleaned = raw.replace(/\s+/g, ' ').trim();
  const format = (year: number, month: number, day: number): string | null => {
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
  };

  let m = cleaned.match(/\b(20\d{2})[-/.](\d{1,2})[-/.](\d{1,2})\b/);
  if (m) return format(Number(m[1]), Number(m[2]), Number(m[3]));

  m = cleaned.match(/\b(\d{1,2})[-/.](\d{1,2})[-/.](20\d{2})\b/);
  if (m) return format(Number(m[3]), Number(m[2]), Number(m[1]));

  m = cleaned.match(
    /\b(\d{1,2})(?:st|nd|rd|th)?\s+(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t|tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)[,\s]+(20\d{2})\b/i,
  );
  if (m) {
    const month = Number(MONTH_MAP[m[2].toLowerCase()]);
    return format(Number(m[3]), month, Number(m[1]));
  }
  return null;
}

export function classifyNoticeType(title: string): string {
  const lower = title.toLowerCase();
  if (/admit\s*card|hall\s*ticket|call\s*letter|e-?admit|प्रवेश\s*पत्र/.test(lower)) {
    return 'ADMIT_CARD';
  }
  if (/answer\s*key|model\s*answer|provisional\s*key|उत्तर\s*कुंजी/.test(lower)) {
    return 'ANSWER_KEY';
  }
  if (/merit\s*list|selection\s*list|final\s*list|चयन\s*सूची/.test(lower)) {
    return 'MERIT_LIST';
  }
  if (/cut[\s-]*off|cutoff/.test(lower)) {
    return 'CUTOFF';
  }
  if (/\bresult\b|score\s*card|marks\s*list|परिणाम/.test(lower)) {
    return 'RESULT';
  }
  if (/document\s*verification|counselling|\bdv\b/.test(lower)) {
    return 'DOCUMENT_VERIFICATION';
  }
  if (/cancel|postpone|reschedule|corrigendum|withdrawn/.test(lower)) {
    return 'CANCELLATION';
  }
  if (/exam\s*schedule|time\s*table|exam\s*date|calendar|परीक्षा\s*तिथि/.test(lower)) {
    return 'EXAM_SCHEDULE';
  }
  if (
    /recruitment|vacancy|vacancies|notification|advt|advertisement|examination|bharti|भर्ती|विज्ञापन/.test(
      lower,
    )
  ) {
    return 'VACANCY_NEWS';
  }
  return 'ANNOUNCEMENT';
}

function detectAuthority(
  url: string,
  text: string,
  fallbackCode?: string,
): OfficialAuthoritySeed {
  const authorities = loadOfficialAuthorities();
  let host = '';
  try {
    host = new URL(url).hostname.toLowerCase().replace(/^www\./, '');
  } catch {
    // ignore
  }

  // 1. Exact host match against 65 official authorities
  for (const auth of authorities) {
    try {
      const authHost = new URL(auth.officialWebsiteUrl).hostname
        .toLowerCase()
        .replace(/^www\./, '');
      if (host && (host === authHost || host.endsWith(`.${authHost}`))) {
        return auth;
      }
    } catch {
      // ignore
    }
  }

  // 2. Fallback code hint
  if (fallbackCode) {
    const byCode = authorities.find(
      (a) => a.code.toUpperCase() === fallbackCode.trim().toUpperCase(),
    );
    if (byCode) return byCode;
  }

  // 3. Text mention match (name or code)
  const upperSample = text.slice(0, 6000).toUpperCase();
  for (const auth of authorities) {
    if (auth.name.length >= 10 && upperSample.includes(auth.name.toUpperCase())) {
      return auth;
    }
  }
  for (const auth of authorities) {
    if (auth.code.length >= 3 && new RegExp(`\\b${auth.code.replace('_', '[ _-]?')}\\b`).test(upperSample)) {
      return auth;
    }
  }

  // 4. Derive clean authority from hostname
  const parts = host.split('.').filter(Boolean);
  const derivedCode = (parts[0] || 'OFFICIAL').toUpperCase().replace(/[^A-Z0-9_]/g, '').slice(0, 20) || 'OFFICIAL';
  return {
    code: derivedCode,
    name: host || 'Official Government Authority',
    category: 'OTHER',
    stateCode: 'IN',
    officialWebsiteUrl: host ? `https://${host}` : url,
  };
}

function extractStructuredFieldsFromText(text: string): {
  title: string | null;
  referenceNumber: string | null;
  vacancyCount: number | null;
  openingDateIso: string | null;
  closingDateIso: string | null;
  examDateIso: string | null;
  qualificationSummary: string | null;
  ageLimitSummary: string | null;
  categoryRelaxationsSummary: string | null;
  applicationFeeSummary: string | null;
  salarySummary: string | null;
  selectionProcedure: string[];
} {
  const flat = text.replace(/\r/g, '\n');

  // Reference / Advt No
  const refMatch =
    flat.match(
      /(?:Advt\.?\s*No\.?|Advertisement\s*No\.?|Notification\s*No\.?|CEN\s*No\.?|Notice\s*No\.?|विज्ञापन\s*क्रमांक)\s*[:\-]?\s*([A-Z0-9][A-Z0-9/\-.()]{2,35})/i,
    ) ?? flat.match(/\b(CEN\s+\d{1,2}\/\d{4}|F\.?\s*No\.?\s*[A-Z0-9/\-.]{4,35})\b/i);
  const referenceNumber = refMatch ? refMatch[1].split('\n')[0].trim().slice(0, 80) : null;

  // Title
  const titleMatch =
    flat.match(
      /(?:Name\s+of\s+(?:the\s+)?(?:Examination|Post|Recruitment)|Recruitment\s+(?:for|of)|भर्ती\s+परीक्षा)\s*[:\-]?\s*([^\n]{8,180})/i,
    ) ??
    flat.match(/^([^\n]{10,160}(?:Examination|Recruitment|Vacancy|Exam|भर्ती)[^\n]{0,60})$/im);
  const title = titleMatch ? titleMatch[1].replace(/\s+/g, ' ').trim().slice(0, 260) : null;

  // Vacancy count
  const vacMatch =
    flat.match(
      /(?:Total\s+(?:No\.?\s*of\s*)?(?:Vacancies|Posts)|Tentative\s+Vacancies|कुल\s+(?:रिक्त\s+)?पद)\s*[:\-]?\s*([0-9,]{1,7})/i,
    ) ?? flat.match(/\b([0-9,]{1,7})\s+(?:Total\s+)?(?:Vacancies|Posts)\b/i);
  let vacancyCount: number | null = null;
  if (vacMatch) {
    const n = Number(vacMatch[1].replace(/,/g, ''));
    if (Number.isInteger(n) && n > 0 && n <= 500_000) vacancyCount = n;
  }

  // Opening date
  const startMatch = flat.match(
    /(?:Start(?:ing)?\s+Date(?:\s+of\s+Online\s+Application)?|Opening\s+Date|Dates?\s+for\s+submission\s+of\s+online\s+applications?|Online\s+Application\s+Starts?|आवेदन\s+प्रारंभ\s+तिथि)\s*[:\-]?\s*([^\n]{6,45})/i,
  );
  const openingDateIso = startMatch ? parseIndianDateToIso(startMatch[1]) : null;

  // Closing date
  const closeMatch = flat.match(
    /(?:Last\s+Date(?:\s+and\s+time)?(?:\s+for\s+(?:receipt|submission)\s+of\s+online\s+applications?)?|Closing\s+Date|Application\s+Deadline|अंतिम\s+तिथि)\s*[:\-]?\s*([^\n]{6,50})/i,
  );
  const closingDateIso = closeMatch ? parseIndianDateToIso(closeMatch[1]) : null;

  // Exam date
  const examMatch = flat.match(
    /(?:Date\s+of\s+(?:Computer\s+Based\s+)?Exam(?:ination)?|Exam(?:ination)?\s+Date|Schedule\s+of\s+(?:Tier[\s-]?I|Prelims?|Exam(?:ination)?)|परीक्षा\s+तिथि)\s*[:\-]?\s*([^\n]{6,45})/i,
  );
  const examDateIso = examMatch ? parseIndianDateToIso(examMatch[1]) : null;

  // Age limit
  const ageRange =
    flat.match(
      /(?:Age\s+Limit|आयु\s+सीमा)\s*[:\-]?\s*(\d{2})\s*(?:to|–|-|से)\s*(\d{2})\s*(?:years?|yrs?|वर्ष)/i,
    ) ??
    flat.match(
      /Minimum\s+Age\s*[:\-]?\s*(\d{2})[^\n]{0,40}Maximum\s+Age\s*[:\-]?\s*(\d{2})/i,
    );
  const ageLimitSummary = ageRange
    ? `${ageRange[1]}-${ageRange[2]} years`
    : null;

  // Category relaxations
  const relaxPairs: string[] = [];
  const relaxSeen = new Set<string>();
  const relaxRegex =
    /\b(SC\/ST|SC|ST|OBC|PwBD|PWD|ESM)\b[^\n]{0,35}?\b(\d{1,2})\s*(?:years?|yrs?)\s*(?:relaxation|upper\s+age)?/gi;
  let rm: RegExpExecArray | null;
  while ((rm = relaxRegex.exec(flat)) !== null) {
    const code = rm[1].toUpperCase();
    const yrs = Number(rm[2]);
    if (yrs > 0 && yrs <= 20 && !relaxSeen.has(code)) {
      relaxSeen.add(code);
      relaxPairs.push(`${code}: +${yrs}y`);
    }
  }
  const categoryRelaxationsSummary = relaxPairs.length > 0 ? relaxPairs.join(', ') : null;

  // Qualification
  const qualMatch = flat.match(
    /(?:Essential\s+Educational\s+Qualification|Educational\s+Qualification|Qualification|शैक्षणिक\s+योग्यता)\s*[:\-]?\s*([^\n]{8,280})/i,
  );
  const qualificationSummary = qualMatch
    ? qualMatch[1].replace(/\s+/g, ' ').trim().slice(0, 300)
    : null;

  // Application fees
  const feePairs: string[] = [];
  const feeSeen = new Set<string>();
  if (/SC\/ST[^\n]{0,25}(?:exempted|nil|free|no\s+fee)/i.test(flat)) {
    feeSeen.add('SC/ST');
    feePairs.push('SC/ST: Nil');
  }
  const feeRegex =
    /\b(General\/OBC|UR\/OBC\/EWS|General|UR|OBC|EWS|SC\/ST\/Female|SC\/ST|SC|ST|Female|PwBD)\b\s*(?:candidates?)?\s*[:\-]?\s*(?:Rs\.?|INR|₹)\s*([0-9,]{1,5})\b/gi;
  let fm: RegExpExecArray | null;
  while ((fm = feeRegex.exec(flat)) !== null) {
    const label = fm[1].trim();
    const amt = fm[2].replace(/,/g, '');
    if (!feeSeen.has(label.toUpperCase())) {
      feeSeen.add(label.toUpperCase());
      feePairs.push(`${label}: Rs.${amt}`);
    }
  }
  const applicationFeeSummary = feePairs.length > 0 ? feePairs.join(', ').slice(0, 350) : null;

  // Salary
  const salMatch =
    flat.match(/(?:Pay\s+Scale|Salary|Pay\s+Level|Pay\s+Matrix|वेतनमान)\s*[:\-]?\s*([^\n]{4,140})/i) ??
    flat.match(/(Level[\s-]?\d{1,2}\s*\(?(?:Rs\.?|₹)\s*[0-9,]+\s*(?:to|–|-)\s*(?:Rs\.?|₹)?\s*[0-9,]+\)?)/i);
  const salarySummary = salMatch ? salMatch[1].replace(/\s+/g, ' ').trim().slice(0, 200) : null;

  // Selection stages
  const stageChecks: Array<[string, RegExp]> = [
    ['Computer Based Test (CBT)', /\b(?:Computer\s+Based\s+(?:Test|Examination)|CBT)\b/i],
    ['Preliminary Examination', /\b(?:Preliminary\s+Exam(?:ination)?|Prelims|Tier[\s-]?I)\b/i],
    ['Main Examination', /\b(?:Main\s+Exam(?:ination)?|Mains|Tier[\s-]?II)\b/i],
    ['PET / PST', /\b(?:PET|PST|Physical\s+(?:Efficiency|Standard)\s+Test)\b/i],
    ['Skill / Typing Test', /\b(?:Skill\s+Test|Typing\s+Test|DEST)\b/i],
    ['Interview / Personality Test', /\b(?:Interview|Personality\s+Test|Viva[\s-]?Voce)\b/i],
    ['Document Verification', /\bDocument\s+Verification\b/i],
    ['Medical Examination', /\bMedical\s+Exam(?:ination)?\b/i],
  ];
  const selectionProcedure = stageChecks
    .filter(([, re]) => re.test(flat))
    .map(([label]) => label);

  return {
    title,
    referenceNumber,
    vacancyCount,
    openingDateIso,
    closingDateIso,
    examDateIso,
    qualificationSummary,
    ageLimitSummary,
    categoryRelaxationsSummary,
    applicationFeeSummary,
    salarySummary,
    selectionProcedure,
  };
}

export async function autoExtractFromInput(params: {
  rawText?: string;
  pdfBuffer?: Buffer;
  fileName?: string;
  sourceUrl?: string;
  fallbackTitle?: string;
  fallbackAuthorityCode?: string;
}): Promise<AutoFetchedExamDetails> {
  const warnings: string[] = [];
  let combinedText = params.rawText?.trim() ?? '';
  let contentKind: 'HTML' | 'PDF' | 'HTML+PDF' = params.pdfBuffer ? 'PDF' : 'HTML';

  if (params.pdfBuffer) {
    const pdfRes = await extractTextFromPdfBuffer(params.pdfBuffer);
    combinedText = [combinedText, pdfRes.text].filter(Boolean).join('\n');
    if (pdfRes.text.length < 40) {
      warnings.push(
        `Uploaded PDF (${pdfRes.pageCount} pages) appears to be a scanned image with minimal selectable text.`,
      );
    }
  }

  if (combinedText.length < 15) {
    throw new Error('Could not read enough text from the uploaded PDF or pasted content.');
  }

  const safeUrl = params.sourceUrl?.trim()
    ? assertSafePublicHttpsUrl(params.sourceUrl).toString()
    : '';
  const parsed = extractStructuredFieldsFromText(combinedText);
  const authority = detectAuthority(
    safeUrl,
    `${params.fallbackTitle ?? ''} ${params.fileName ?? ''} ${combinedText.slice(0, 4000)}`,
    params.fallbackAuthorityCode,
  );
  const officialUrl = safeUrl || authority.officialWebsiteUrl;

  const finalTitle = (
    params.fallbackTitle?.trim() ||
    parsed.title ||
    (params.fileName ? params.fileName.replace(/\.pdf$/i, '').replace(/[_-]+/g, ' ').trim() : '') ||
    `${authority.name} Official Exam Notification`
  ).slice(0, 260);

  const noticeType = classifyNoticeType(`${finalTitle} ${combinedText.slice(0, 600)}`);
  const isRecruitment =
    noticeType === 'VACANCY_NEWS' ||
    parsed.vacancyCount !== null ||
    parsed.closingDateIso !== null ||
    /recruitment|vacancy|vacancies|examination|advt/i.test(finalTitle);

  const fallbackRef = `${authority.code}-${new Date().getFullYear()}-${Math.abs(
    simpleHash(`${finalTitle}|${officialUrl}`),
  )
    .toString(36)
    .toUpperCase()
    .slice(0, 6)}`;

  const summary = (
    [
      parsed.vacancyCount ? `Vacancies: ${parsed.vacancyCount}` : null,
      parsed.closingDateIso ? `Closes: ${parsed.closingDateIso}` : null,
      parsed.ageLimitSummary ? `Age: ${parsed.ageLimitSummary}` : null,
      parsed.qualificationSummary ? `Qualification: ${parsed.qualificationSummary}` : null,
    ]
      .filter(Boolean)
      .join(' • ') ||
    combinedText.replace(/\s+/g, ' ').trim().slice(0, 280) ||
    `Official notice published by ${authority.name}.`
  ).slice(0, 550);

  const extractedFields: string[] = [];
  if (parsed.title) extractedFields.push('title');
  if (parsed.referenceNumber) extractedFields.push('referenceNumber');
  if (parsed.vacancyCount !== null) extractedFields.push('vacancyCount');
  if (parsed.openingDateIso) extractedFields.push('openingDateIso');
  if (parsed.closingDateIso) extractedFields.push('closingDateIso');
  if (parsed.examDateIso) extractedFields.push('examDateIso');
  if (parsed.qualificationSummary) extractedFields.push('qualificationSummary');
  if (parsed.ageLimitSummary) extractedFields.push('ageLimitSummary');
  if (parsed.applicationFeeSummary) extractedFields.push('applicationFeeSummary');
  if (parsed.salarySummary) extractedFields.push('salarySummary');
  if (parsed.selectionProcedure.length > 0) extractedFields.push('selectionProcedure');

  return {
    sourceUrl: officialUrl,
    contentKind,
    suggestedTarget: isRecruitment ? 'RECRUITMENT' : 'NOTICE',
    noticeType,
    title: finalTitle,
    referenceNumber: parsed.referenceNumber || fallbackRef,
    authorityCode: authority.code,
    authorityName: authority.name,
    category: authority.category,
    stateCodes: [authority.stateCode || 'IN'],
    vacancyCount: parsed.vacancyCount,
    openingDateIso: parsed.openingDateIso,
    closingDateIso: parsed.closingDateIso,
    examDateIso: parsed.examDateIso,
    qualificationSummary: parsed.qualificationSummary,
    ageLimitSummary: parsed.ageLimitSummary,
    categoryRelaxationsSummary: parsed.categoryRelaxationsSummary,
    applicationFeeSummary: parsed.applicationFeeSummary,
    salarySummary: parsed.salarySummary,
    selectionProcedure: parsed.selectionProcedure,
    officialNotificationUrl: officialUrl,
    officialApplicationUrl: officialUrl,
    summary,
    extractedFields,
    warnings,
  };
}

export async function autoFetchExamDetails(params: {
  url: string;
  fallbackTitle?: string;
  fallbackAuthorityCode?: string;
}): Promise<AutoFetchedExamDetails> {
  const fetched = await fetchRemoteResource(params.url);
  const warnings: string[] = [];

  let combinedText = '';
  let contentKind: 'HTML' | 'PDF' | 'HTML+PDF' = fetched.isPdf ? 'PDF' : 'HTML';
  let pageMetaTitle = '';
  let pageMetaDesc = '';
  let officialNotificationUrl = fetched.finalUrl;
  let officialApplicationUrl: string | null = null;

  if (fetched.isPdf) {
    const pdfRes = await extractTextFromPdfBuffer(fetched.buffer);
    combinedText = pdfRes.text;
    if (combinedText.length < 40) {
      warnings.push(
        `PDF appears to be a scanned image (${pdfRes.pageCount} pages) with minimal selectable text. Review and fill missing fields manually.`,
      );
    }
  } else {
    const meta = extractHtmlMetadata(fetched.text);
    pageMetaTitle = meta.h1 || meta.title;
    pageMetaDesc = meta.description;
    combinedText = stripHtmlToPlainText(fetched.text);

    const anchors = extractAnchors(fetched.text, fetched.finalUrl);
    const applyAnchor = anchors.find((a) =>
      /apply\s*online|registration|candidate\s*login|application\s*form/i.test(a.text),
    );
    if (applyAnchor) {
      officialApplicationUrl = applyAnchor.href;
    }

    const pdfAnchor = anchors.find(
      (a) =>
        a.isPdf &&
        /notification|advt|advertisement|notice|recruitment|brochure|english|corrigendum/i.test(
          `${a.text} ${a.href}`,
        ),
    );
    if (pdfAnchor) {
      officialNotificationUrl = pdfAnchor.href;
      // Follow linked official notification PDF to enrich vacancy/date/fee details
      try {
        const pdfFetched = await fetchRemoteResource(pdfAnchor.href);
        if (pdfFetched.isPdf) {
          const pdfRes = await extractTextFromPdfBuffer(pdfFetched.buffer);
          if (pdfRes.text.length > 80) {
            combinedText = `${combinedText}\n${pdfRes.text}`;
            contentKind = 'HTML+PDF';
          }
        }
      } catch {
        warnings.push('Linked notification PDF could not be downloaded automatically.');
      }
    }
  }

  const parsed = extractStructuredFieldsFromText(combinedText);
  const authority = detectAuthority(
    fetched.finalUrl,
    `${params.fallbackTitle ?? ''} ${pageMetaTitle} ${combinedText.slice(0, 4000)}`,
    params.fallbackAuthorityCode,
  );

  const finalTitle = (
    params.fallbackTitle?.trim() ||
    parsed.title ||
    pageMetaTitle ||
    `${authority.name} Official Exam Notification`
  ).slice(0, 260);

  const noticeType = classifyNoticeType(`${finalTitle} ${combinedText.slice(0, 600)}`);
  const isRecruitment =
    noticeType === 'VACANCY_NEWS' ||
    parsed.vacancyCount !== null ||
    parsed.closingDateIso !== null ||
    /recruitment|vacancy|vacancies|examination|advt/i.test(finalTitle);

  const fallbackRef = `${authority.code}-${new Date().getFullYear()}-${Math.abs(
    simpleHash(fetched.finalUrl),
  )
    .toString(36)
    .toUpperCase()
    .slice(0, 6)}`;

  const summary = (
    pageMetaDesc ||
    [
      parsed.vacancyCount ? `Vacancies: ${parsed.vacancyCount}` : null,
      parsed.closingDateIso ? `Closes: ${parsed.closingDateIso}` : null,
      parsed.ageLimitSummary ? `Age: ${parsed.ageLimitSummary}` : null,
      parsed.qualificationSummary ? `Qualification: ${parsed.qualificationSummary}` : null,
    ]
      .filter(Boolean)
      .join(' • ') ||
    combinedText.replace(/\s+/g, ' ').trim().slice(0, 280) ||
    `Official notice published by ${authority.name}.`
  ).slice(0, 550);

  const extractedFields: string[] = [];
  if (parsed.title || pageMetaTitle) extractedFields.push('title');
  if (parsed.referenceNumber) extractedFields.push('referenceNumber');
  if (parsed.vacancyCount !== null) extractedFields.push('vacancyCount');
  if (parsed.openingDateIso) extractedFields.push('openingDateIso');
  if (parsed.closingDateIso) extractedFields.push('closingDateIso');
  if (parsed.examDateIso) extractedFields.push('examDateIso');
  if (parsed.qualificationSummary) extractedFields.push('qualificationSummary');
  if (parsed.ageLimitSummary) extractedFields.push('ageLimitSummary');
  if (parsed.applicationFeeSummary) extractedFields.push('applicationFeeSummary');
  if (parsed.salarySummary) extractedFields.push('salarySummary');
  if (parsed.selectionProcedure.length > 0) extractedFields.push('selectionProcedure');

  return {
    sourceUrl: fetched.finalUrl,
    contentKind,
    suggestedTarget: isRecruitment ? 'RECRUITMENT' : 'NOTICE',
    noticeType,
    title: finalTitle,
    referenceNumber: parsed.referenceNumber || fallbackRef,
    authorityCode: authority.code,
    authorityName: authority.name,
    category: authority.category,
    stateCodes: [authority.stateCode || 'IN'],
    vacancyCount: parsed.vacancyCount,
    openingDateIso: parsed.openingDateIso,
    closingDateIso: parsed.closingDateIso,
    examDateIso: parsed.examDateIso,
    qualificationSummary: parsed.qualificationSummary,
    ageLimitSummary: parsed.ageLimitSummary,
    categoryRelaxationsSummary: parsed.categoryRelaxationsSummary,
    applicationFeeSummary: parsed.applicationFeeSummary,
    salarySummary: parsed.salarySummary,
    selectionProcedure: parsed.selectionProcedure,
    officialNotificationUrl,
    officialApplicationUrl: officialApplicationUrl || fetched.finalUrl,
    summary,
    extractedFields,
    warnings,
  };
}

function parseRssItems(xml: string, preset: OfficialPortalPreset): DiscoveredExamItem[] {
  const items: DiscoveredExamItem[] = [];
  const regex = /<item\b[^>]*>([\s\S]*?)<\/item>/gi;
  let m: RegExpExecArray | null;
  while ((m = regex.exec(xml)) !== null) {
    const block = m[1];
    const title = decodeHtmlEntities(
      (block.match(/<title[^>]*>(?:<!\[CDATA\[)?([\s\S]*?)(?:\]\]>)?<\/title>/i)?.[1] ?? '').trim(),
    );
    const link = (
      block.match(/<link[^>]*>(?:<!\[CDATA\[)?([\s\S]*?)(?:\]\]>)?<\/link>/i)?.[1] ?? ''
    ).trim();
    const desc = decodeHtmlEntities(
      (
        block.match(/<description[^>]*>(?:<!\[CDATA\[)?([\s\S]*?)(?:\]\]>)?<\/description>/i)?.[1] ??
        ''
      ).replace(/<[^>]+>/g, ' '),
    );
    const pubDateRaw = (block.match(/<pubDate[^>]*>([\s\S]*?)<\/pubDate>/i)?.[1] ?? '').trim();
    if (!title || !link.startsWith('https://')) continue;

    let publishedDateIso: string | null = null;
    if (pubDateRaw) {
      const parsedDt = new Date(pubDateRaw);
      if (!Number.isNaN(parsedDt.getTime())) {
        publishedDateIso = parsedDt.toISOString().slice(0, 10);
      }
    }

    const noticeType = classifyNoticeType(title);
    items.push({
      id: `rss-${preset.authorityCode}-${Math.abs(simpleHash(link)).toString(36)}`,
      title: title.slice(0, 260),
      url: link,
      isPdf: /\.pdf(\?|$)/i.test(link),
      noticeType,
      isRecruitmentCandidate: noticeType === 'VACANCY_NEWS',
      authorityCode: preset.authorityCode,
      authorityName: preset.authorityName,
      category: preset.category,
      stateCodes: [preset.stateCode],
      referenceNumber: `${preset.authorityCode}-${Math.abs(simpleHash(link)).toString(36).toUpperCase().slice(0, 6)}`,
      publishedDateIso,
      summary: (desc || title).slice(0, 400),
    });
  }
  return items.slice(0, 20);
}

const EXAM_KEYWORDS_REGEX =
  /recruitment|vacancy|vacancies|exam|examination|notification|advt|advertisement|admit\s*card|hall\s*ticket|result|answer\s*key|merit\s*list|cut[\s-]*off|schedule|counselling|document\s*verification|bharti|corrigendum|post|selection|भर्ती|परीक्षा|परिणाम|प्रवेश\s*पत्र|विज्ञापन/i;

export async function scanOfficialPortals(params: {
  portalIds?: string[];
  customUrl?: string;
}): Promise<{ items: DiscoveredExamItem[]; reports: PortalScanReport[] }> {
  const targets: OfficialPortalPreset[] = [];

  if (params.customUrl?.trim()) {
    const safe = assertSafePublicHttpsUrl(params.customUrl);
    const auth = detectAuthority(safe.toString(), '');
    targets.push({
      id: 'custom',
      authorityCode: auth.code,
      authorityName: auth.name,
      category: auth.category,
      stateCode: auth.stateCode || 'IN',
      url: safe.toString(),
      kind: /\.xml|rss/i.test(safe.toString()) ? 'RSS' : 'HTML',
    });
  } else if (params.portalIds && params.portalIds.length > 0) {
    const set = new Set(params.portalIds);
    targets.push(...OFFICIAL_PORTAL_PRESETS.filter((p) => set.has(p.id)));
  } else {
    targets.push(...OFFICIAL_PORTAL_PRESETS);
  }

  const allItems: DiscoveredExamItem[] = [];
  const seenUrls = new Set<string>();
  const reports: PortalScanReport[] = [];

  await Promise.all(
    targets.map(async (preset) => {
      try {
        const res = await fetchRemoteResource(preset.url);
        let found: DiscoveredExamItem[] = [];

        if (preset.kind === 'RSS' || res.text.trim().startsWith('<?xml') || res.text.includes('<rss')) {
          found = parseRssItems(res.text, preset);
        } else {
          const anchors = extractAnchors(res.text, res.finalUrl);
          for (const a of anchors) {
            if (!a.isPdf && (a.text.length < 16 || !EXAM_KEYWORDS_REGEX.test(a.text))) continue;
            if (seenUrls.has(a.href)) continue;
            seenUrls.add(a.href);

            const noticeType = classifyNoticeType(a.text);
            const refMatch = a.text.match(/(?:Advt\.?\s*No\.?|CEN|No\.?)\s*[:\-]?\s*([A-Z0-9/\-.]{3,30})/i);
            found.push({
              id: `scan-${preset.authorityCode}-${Math.abs(simpleHash(a.href)).toString(36)}`,
              title: a.text,
              url: a.href,
              isPdf: a.isPdf,
              noticeType,
              isRecruitmentCandidate: noticeType === 'VACANCY_NEWS',
              authorityCode: preset.authorityCode,
              authorityName: preset.authorityName,
              category: preset.category,
              stateCodes: [preset.stateCode],
              referenceNumber:
                refMatch?.[1]?.trim() ||
                `${preset.authorityCode}-${Math.abs(simpleHash(a.href)).toString(36).toUpperCase().slice(0, 6)}`,
              publishedDateIso: parseIndianDateToIso(a.text),
              summary: `Official ${preset.authorityCode} notice (${a.isPdf ? 'PDF' : 'Webpage'}): ${a.text}`.slice(
                0,
                400,
              ),
            });
            if (found.length >= 20) break;
          }
        }

        allItems.push(...found);
        reports.push({
          portalId: preset.id,
          authorityCode: preset.authorityCode,
          authorityName: preset.authorityName,
          url: preset.url,
          status: 'SUCCESS',
          itemsFound: found.length,
        });
      } catch (err: unknown) {
        const msg = err instanceof Error ? err.message : 'Scan failed';
        const isBlocked = /CAPTCHA|403|429|security/i.test(msg);
        reports.push({
          portalId: preset.id,
          authorityCode: preset.authorityCode,
          authorityName: preset.authorityName,
          url: preset.url,
          status: isBlocked ? 'BLOCKED' : 'FAILED',
          itemsFound: 0,
          message: msg.slice(0, 200),
        });
      }
    }),
  );

  return { items: allItems, reports };
}

function simpleHash(input: string): number {
  let h = 0;
  for (let i = 0; i < input.length; i++) {
    h = (Math.imul(31, h) + input.charCodeAt(i)) | 0;
  }
  return h;
}
