import { CollectedNoticeCandidate } from './collector.interface';

const OFFICIAL_GOV_DOMAIN_SUFFIXES = ['.gov.in', '.nic.in', '.ac.in', '.org.in'];

export interface UnknownAuthorityProposalCandidate {
  proposedCode: string;
  proposedName: string;
  domain: string;
  officialWebsiteUrl: string;
  stateCode: string;
  category: string;
  discoveredFromUrl: string;
  sampleNoticeTitle: string;
}

/**
 * Detects previously unknown official government examination domains referenced in
 * discovered notices and produces structured proposals for human admin approval.
 * Never auto-registers unapproved authorities into production tables.
 */
export function detectUnknownOfficialAuthorities(
  candidates: CollectedNoticeCandidate[],
  registeredDomains: Set<string>,
  defaultStateCode = 'IN',
): UnknownAuthorityProposalCandidate[] {
  const proposals: UnknownAuthorityProposalCandidate[] = [];
  const seenDomains = new Set<string>();

  for (const candidate of candidates) {
    const urls = [candidate.noticeUrl, ...candidate.documents.map((d) => d.url)];
    for (const rawUrl of urls) {
      let parsed: URL;
      try {
        parsed = new URL(rawUrl);
      } catch {
        continue;
      }
      if (parsed.protocol !== 'https:') continue;

      const host = parsed.hostname.toLowerCase().replace(/^www\./, '');
      const isOfficialDomain = OFFICIAL_GOV_DOMAIN_SUFFIXES.some((suffix) => host.endsWith(suffix));
      if (!isOfficialDomain) continue;
      if (seenDomains.has(host) || isDomainRegistered(host, registeredDomains)) continue;

      seenDomains.add(host);
      const firstLabel = host.split('.')[0] || 'OFFICIAL';
      const proposedCode = firstLabel
        .toUpperCase()
        .replace(/[^A-Z0-9]/g, '_')
        .slice(0, 24);

      proposals.push({
        proposedCode: proposedCode || 'NEW_AUTHORITY',
        proposedName: inferAuthorityDisplayName(host, candidate.title),
        domain: host,
        officialWebsiteUrl: `https://${host}`,
        stateCode: candidate.stateCodes[0] || defaultStateCode || 'IN',
        category: inferAuthorityCategory(host, candidate.title),
        discoveredFromUrl: rawUrl,
        sampleNoticeTitle: candidate.title.slice(0, 240),
      });
    }
  }

  return proposals;
}

function isDomainRegistered(host: string, registeredDomains: Set<string>): boolean {
  for (const reg of registeredDomains) {
    const clean = reg.toLowerCase().replace(/^www\./, '');
    if (!clean) continue;
    if (host === clean || host.endsWith(`.${clean}`) || clean.endsWith(`.${host}`)) {
      return true;
    }
  }
  return false;
}

function inferAuthorityDisplayName(host: string, sampleTitle: string): string {
  const knownHint = sampleTitle.match(
    /\b([A-Z][A-Za-z& ]{3,70}(?:Commission|Board|Corporation|Department|Authority|Institute|University|Police))\b/,
  );
  if (knownHint) {
    return knownHint[1].replace(/\s+/g, ' ').trim();
  }
  const label = host.split('.')[0].replace(/[-_]+/g, ' ').toUpperCase();
  return `${label} Official Portal (${host})`;
}

function inferAuthorityCategory(host: string, title: string): string {
  const combined = `${host} ${title}`.toLowerCase();
  if (/police|constable|si\b|home\s*guard/.test(combined)) return 'POLICE';
  if (/forest|wildlife|van\s*rakshak/.test(combined)) return 'OTHER';
  if (/health|medical|aiims|nursing|nhm|esic/.test(combined)) return 'OTHER';
  if (/tet\b|teach|school|edu|kvs|nvs/.test(combined)) return 'TEACHING';
  if (/bank|ibps|sbi|rbi|nabard|lic/.test(combined)) return 'BANKING';
  if (/army|navy|afcat|defence|coast\s*guard|drdo/.test(combined)) return 'DEFENCE';
  if (/rrb|railway/.test(combined)) return 'RRB';
  if (/psc/.test(combined)) return 'STATE_PSC';
  if (/sssc|ssb|vyapam|esb/.test(combined)) return 'STATE_BOARD';
  return 'OTHER';
}
