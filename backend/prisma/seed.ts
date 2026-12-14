import { CollectorType, PrismaClient, SourceHealthStatus } from '@prisma/client';
import * as fs from 'fs';
import * as path from 'path';

const prisma = new PrismaClient();

interface StateSeed {
  code: string;
  name: string;
  isUnionTerritory: boolean;
}

interface LanguageSeed {
  code: string;
  englishName: string;
  nativeName: string;
  isRtl: boolean;
}

interface AuthoritySeed {
  code: string;
  name: string;
  category: string;
  stateCode: string;
  officialWebsiteUrl: string;
}

const RECRUITMENT_CATEGORIES = [
  { slug: 'RRB', name: 'Railway Recruitment Boards (RRB)' },
  { slug: 'SSC', name: 'Staff Selection Commission (SSC)' },
  { slug: 'UPSC', name: 'Union Public Service Commission (UPSC)' },
  { slug: 'BANKING', name: 'Banking & Insurance' },
  { slug: 'DEFENCE', name: 'Defence & Paramilitary' },
  { slug: 'STATE_PSC', name: 'State Public Service Commissions' },
  { slug: 'STATE_BOARD', name: 'State Recruitment Boards' },
  { slug: 'POLICE', name: 'Police & Home Guard' },
  { slug: 'TEACHING', name: 'Teaching & TET' },
  { slug: 'PSU', name: 'Public Sector Undertakings (PSU)' },
  { slug: 'APPRENTICESHIP', name: 'Apprenticeships' },
  { slug: 'OTHER', name: 'Other Government Employment' },
];

const NEWS_CATEGORIES = [
  { slug: 'VACANCY_NEWS', name: 'Vacancy News' },
  { slug: 'ANNOUNCEMENT', name: 'Recruitment Announcements' },
  { slug: 'EXAM_SCHEDULE', name: 'Exam Schedules' },
  { slug: 'ADMIT_CARD', name: 'Admit Cards' },
  { slug: 'ANSWER_KEY', name: 'Answer Keys' },
  { slug: 'RESULT', name: 'Results' },
  { slug: 'CUTOFF', name: 'Cutoffs' },
  { slug: 'MERIT_LIST', name: 'Merit Lists' },
  { slug: 'DOCUMENT_VERIFICATION', name: 'Document Verification' },
  { slug: 'CANCELLATION', name: 'Exam Cancellations' },
  { slug: 'GOVT_SCHEME', name: 'Government Schemes' },
  { slug: 'CURRENT_AFFAIRS', name: 'Current Affairs' },
];

const ADMIN_ROLE_MATRIX: Record<string, string[]> = {
  SUPER_ADMIN: ['*'],
  RECRUITMENT_MANAGER: [
    'recruitment:read',
    'recruitment:write',
    'authority:manage',
    'source:ingest',
    'source:manage',
    'radar:admin',
  ],
  VERIFICATION_OFFICER: [
    'recruitment:read',
    'recruitment:verify',
    'recruitment:publish',
    'verification:review',
    'notice:verify',
    'radar:admin',
  ],
  NEWS_EDITOR: ['news:read', 'news:write', 'calendar:write'],
  RESULT_EDITOR: ['news:read', 'admit_card:write', 'result:write', 'answer_key:write', 'calendar:write'],
  TRANSLATOR: ['translation:read', 'translation:write', 'translation:approve'],
  SUPPORT_AGENT: ['ticket:read', 'ticket:reply', 'user:read'],
  ANALYST: ['analytics:read', 'audit:read', 'radar:admin'],
};

const SOURCE_ADAPTERS: Array<{
  adapterKey: string;
  displayName: string;
  collectorType: CollectorType;
  supportedCategories: string[];
  defaultIntervalMins: number;
  description: string;
}> = [
  {
    adapterKey: 'SSC_OFFICIAL',
    displayName: 'SSC Official Portal Collector',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    supportedCategories: ['RECRUITMENT', 'RESULT', 'ADMIT_CARD', 'ANSWER_KEY'],
    defaultIntervalMins: 20,
    description: 'Monitors official ssc.gov.in notice boards and permitted public PDF notices.',
  },
  {
    adapterKey: 'UPSC_OFFICIAL',
    displayName: 'UPSC Official Notice Collector',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    supportedCategories: ['RECRUITMENT', 'EXAM_SCHEDULE', 'RESULT', 'ADMIT_CARD'],
    defaultIntervalMins: 20,
    description: 'Monitors official upsc.gov.in What’s New & Examination Notification feeds.',
  },
  {
    adapterKey: 'RRB_OFFICIAL',
    displayName: 'RRB Regional & Central Collector',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    supportedCategories: ['RECRUITMENT', 'RESULT', 'ADMIT_CARD', 'ANSWER_KEY'],
    defaultIntervalMins: 20,
    description: 'Monitors official Indian Railways / regional RRB public CEN notices.',
  },
  {
    adapterKey: 'CG_VYAPAM_OFFICIAL',
    displayName: 'CG Vyapam Official Collector',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    supportedCategories: ['RECRUITMENT', 'ADMIT_CARD', 'ANSWER_KEY', 'RESULT'],
    defaultIntervalMins: 20,
    description: 'Monitors official vyapam.cgstate.gov.in notices and model answers.',
  },
  {
    adapterKey: 'CGPSC_OFFICIAL',
    displayName: 'CGPSC Official Collector',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    supportedCategories: ['RECRUITMENT', 'EXAM_SCHEDULE', 'RESULT', 'ADMIT_CARD'],
    defaultIntervalMins: 20,
    description: 'Monitors official psc.cg.gov.in recruitment advertisements and results.',
  },
  {
    adapterKey: 'MPESB_OFFICIAL',
    displayName: 'MPESB Official Collector',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    supportedCategories: ['RECRUITMENT', 'ADMIT_CARD', 'RESULT', 'ANSWER_KEY'],
    defaultIntervalMins: 20,
    description: 'Monitors official esb.mp.gov.in rulebooks, admit cards, and results.',
  },
  {
    adapterKey: 'MPPSC_OFFICIAL',
    displayName: 'MPPSC Official Collector',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    supportedCategories: ['RECRUITMENT', 'EXAM_SCHEDULE', 'RESULT', 'ANSWER_KEY'],
    defaultIntervalMins: 20,
    description: 'Monitors official mppsc.mp.gov.in What’s New & advertisements.',
  },
  {
    adapterKey: 'PIB_RSS',
    displayName: 'PIB Official Government Press Release RSS',
    collectorType: CollectorType.RSS,
    supportedCategories: ['NEWS', 'GOVT_SCHEME', 'CURRENT_AFFAIRS'],
    defaultIntervalMins: 45,
    description: 'Consumes official Press Information Bureau RSS feeds with full attribution.',
  },
  {
    adapterKey: 'OFFICIAL_API',
    displayName: 'Official Government JSON API Adapter',
    collectorType: CollectorType.OFFICIAL_API,
    supportedCategories: ['RECRUITMENT', 'RESULT', 'NEWS'],
    defaultIntervalMins: 30,
    description: 'Generic adapter for permitted official HTTPS JSON endpoints.',
  },
  {
    adapterKey: 'RSS_ATOM',
    displayName: 'Approved RSS / Atom Feed Adapter',
    collectorType: CollectorType.RSS,
    supportedCategories: ['NEWS', 'RECRUITMENT', 'CURRENT_AFFAIRS'],
    defaultIntervalMins: 45,
    description: 'Generic RSS 2.0 / Atom parser for government and authorized news feeds.',
  },
  {
    adapterKey: 'STATE_PSC_PORTAL',
    displayName: 'All-India State PSC & UT Portal Collector',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    supportedCategories: ['RECRUITMENT', 'EXAM_SCHEDULE', 'RESULT', 'ADMIT_CARD', 'ANSWER_KEY'],
    defaultIntervalMins: 60,
    description: 'Configurable official portal monitor for all 28 State PSCs and 8 UT recruitment boards.',
  },
  {
    adapterKey: 'STATE_POLICE_PORTAL',
    displayName: 'All-India State Police Recruitment Collector',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    supportedCategories: ['RECRUITMENT', 'ADMIT_CARD', 'RESULT', 'EXAM_SCHEDULE'],
    defaultIntervalMins: 60,
    description: 'Monitors official state police constable, SI, PET/PST, and selection list portals.',
  },
  {
    adapterKey: 'STATE_TEACHING_PORTAL',
    displayName: 'All-India State Teaching & TET Portal Collector',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    supportedCategories: ['RECRUITMENT', 'EXAM_SCHEDULE', 'RESULT', 'ANSWER_KEY'],
    defaultIntervalMins: 60,
    description: 'Monitors official state TET, PRT/TGT/PGT, lecturer, and counselling portals.',
  },
  {
    adapterKey: 'BANKING_PORTAL',
    displayName: 'Public Sector Banking & Insurance Collector (IBPS/SBI/RBI/NABARD/LIC)',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    supportedCategories: ['RECRUITMENT', 'ADMIT_CARD', 'RESULT', 'EXAM_SCHEDULE'],
    defaultIntervalMins: 30,
    description: 'Monitors official IBPS, SBI, RBI, NABARD, LIC and PSU banking recruitment portals.',
  },
  {
    adapterKey: 'DEFENCE_PORTAL',
    displayName: 'Indian Defence & Paramilitary Collector (Army/Navy/IAF/ICG/DRDO/CAPF)',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    supportedCategories: ['RECRUITMENT', 'ADMIT_CARD', 'RESULT', 'EXAM_SCHEDULE'],
    defaultIntervalMins: 45,
    description: 'Monitors official Indian Army, Navy, Air Force AFCAT, Coast Guard, CAPF, and DRDO notices.',
  },
  {
    adapterKey: 'STATE_SSC_PORTAL',
    displayName: 'All-India State Staff Selection Commissions Collector',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    supportedCategories: ['RECRUITMENT', 'ADMIT_CARD', 'ANSWER_KEY', 'RESULT'],
    defaultIntervalMins: 45,
    description: 'Monitors UPSSSC, BSSC, HSSC, RSSB, OSSSC, UKSSSC, JSSC, and other State SSC portals.',
  },
  {
    adapterKey: 'FOREST_DEPT_PORTAL',
    displayName: 'Central & State Forest Department Collector',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    supportedCategories: ['RECRUITMENT', 'EXAM_SCHEDULE', 'RESULT'],
    defaultIntervalMins: 60,
    description: 'Monitors official state & central Forest Guard, Ranger, Forester, and Wildlife portals.',
  },
  {
    adapterKey: 'HEALTH_DEPT_PORTAL',
    displayName: 'Health, Medical & Nursing Recruitment Collector (AIIMS/ESIC/NHM)',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    supportedCategories: ['RECRUITMENT', 'ADMIT_CARD', 'RESULT', 'EXAM_SCHEDULE'],
    defaultIntervalMins: 45,
    description: 'Monitors official AIIMS, ESIC, NHM, and state medical/nursing recruitment portals.',
  },
  {
    adapterKey: 'ENGINEERING_TECHNICAL_PORTAL',
    displayName: 'Engineering, Technical & PSU Departmental Collector',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    supportedCategories: ['RECRUITMENT', 'EXAM_SCHEDULE', 'RESULT', 'ANSWER_KEY'],
    defaultIntervalMins: 60,
    description: 'Monitors ISRO, BARC, ONGC, NTPC, BHEL, and state JE/AE technical recruitment portals.',
  },
  {
    adapterKey: 'MANUAL_UPLOAD',
    displayName: 'Verified Admin Manual Document Upload',
    collectorType: CollectorType.MANUAL_UPLOAD,
    supportedCategories: ['RECRUITMENT', 'RESULT', 'ADMIT_CARD', 'ANSWER_KEY', 'NEWS'],
    defaultIntervalMins: 360,
    description: 'Human-submitted official notices and PDFs routed straight to extraction & verification.',
  },
];

const INITIAL_OFFICIAL_SOURCES: Array<{
  authorityCode: string;
  sourceName: string;
  stateCode: string;
  sourceCategory: string;
  sourceType: string;
  adapterType: string;
  collectorType: CollectorType;
  endpointUrl: string;
  collectionIntervalMinutes: number;
  accessPolicy: string;
}> = [
  {
    authorityCode: 'SSC',
    sourceName: 'SSC Latest Notices',
    stateCode: 'IN',
    sourceCategory: 'CENTRAL',
    sourceType: 'RECRUITMENT_PORTAL',
    adapterType: 'SSC_OFFICIAL',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    endpointUrl: 'https://ssc.gov.in/home/notice-board',
    collectionIntervalMinutes: 20,
    accessPolicy: 'PUBLIC_OFFICIAL_HTTPS_NO_BYPASS',
  },
  {
    authorityCode: 'UPSC',
    sourceName: 'UPSC Active Examinations & Notices',
    stateCode: 'IN',
    sourceCategory: 'CENTRAL',
    sourceType: 'RECRUITMENT_PORTAL',
    adapterType: 'UPSC_OFFICIAL',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    endpointUrl: 'https://upsc.gov.in/whats-new',
    collectionIntervalMinutes: 20,
    accessPolicy: 'PUBLIC_OFFICIAL_HTTPS_NO_BYPASS',
  },
  {
    authorityCode: 'RRB_BILASPUR',
    sourceName: 'RRB Bilaspur Official Notices',
    stateCode: 'CG',
    sourceCategory: 'CENTRAL',
    sourceType: 'RECRUITMENT_PORTAL',
    adapterType: 'RRB_OFFICIAL',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    endpointUrl: 'https://rrbbilaspur.gov.in/',
    collectionIntervalMinutes: 20,
    accessPolicy: 'PUBLIC_OFFICIAL_HTTPS_NO_BYPASS',
  },
  {
    authorityCode: 'CGVYAPAM',
    sourceName: 'CG Vyapam Notice Board & Exams',
    stateCode: 'CG',
    sourceCategory: 'CHHATTISGARH',
    sourceType: 'RECRUITMENT_PORTAL',
    adapterType: 'CG_VYAPAM_OFFICIAL',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    endpointUrl: 'https://vyapam.cgstate.gov.in/',
    collectionIntervalMinutes: 20,
    accessPolicy: 'PUBLIC_OFFICIAL_HTTPS_NO_BYPASS',
  },
  {
    authorityCode: 'CGPSC',
    sourceName: 'CGPSC Advertisements & Notifications',
    stateCode: 'CG',
    sourceCategory: 'CHHATTISGARH',
    sourceType: 'RECRUITMENT_PORTAL',
    adapterType: 'CGPSC_OFFICIAL',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    endpointUrl: 'https://psc.cg.gov.in/htm/Advertisement.htm',
    collectionIntervalMinutes: 20,
    accessPolicy: 'PUBLIC_OFFICIAL_HTTPS_NO_BYPASS',
  },
  {
    authorityCode: 'MPESB',
    sourceName: 'MPESB Latest Updates & Rulebooks',
    stateCode: 'MP',
    sourceCategory: 'MADHYA_PRADESH',
    sourceType: 'RECRUITMENT_PORTAL',
    adapterType: 'MPESB_OFFICIAL',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    endpointUrl: 'https://esb.mp.gov.in/e_default.html',
    collectionIntervalMinutes: 20,
    accessPolicy: 'PUBLIC_OFFICIAL_HTTPS_NO_BYPASS',
  },
  {
    authorityCode: 'MPPSC',
    sourceName: 'MPPSC What’s New & Advertisements',
    stateCode: 'MP',
    sourceCategory: 'MADHYA_PRADESH',
    sourceType: 'RECRUITMENT_PORTAL',
    adapterType: 'MPPSC_OFFICIAL',
    collectorType: CollectorType.AUTHORIZED_WEBSITE_MONITOR,
    endpointUrl: 'https://mppsc.mp.gov.in/whatsnew',
    collectionIntervalMinutes: 20,
    accessPolicy: 'PUBLIC_OFFICIAL_HTTPS_NO_BYPASS',
  },
  {
    authorityCode: 'PIB',
    sourceName: 'PIB Official Press Releases RSS',
    stateCode: 'IN',
    sourceCategory: 'NEWS',
    sourceType: 'GOVERNMENT_NEWS_RSS',
    adapterType: 'PIB_RSS',
    collectorType: CollectorType.RSS,
    endpointUrl: 'https://pib.gov.in/RssMain.aspx?ModId=6&Lang=1&Regid=3',
    collectionIntervalMinutes: 45,
    accessPolicy: 'PUBLIC_OFFICIAL_RSS',
  },
];

async function main() {
  const sharedDir = path.resolve(__dirname, '../../shared/constants');
  const states: StateSeed[] = JSON.parse(fs.readFileSync(path.join(sharedDir, 'states.json'), 'utf8'));
  const languages: LanguageSeed[] = JSON.parse(fs.readFileSync(path.join(sharedDir, 'languages.json'), 'utf8'));
  const authorities: AuthoritySeed[] = JSON.parse(fs.readFileSync(path.join(sharedDir, 'authorities.json'), 'utf8'));

  for (const state of states) {
    await prisma.state.upsert({
      where: { code: state.code },
      update: { name: state.name, isUnionTerritory: state.isUnionTerritory },
      create: state,
    });
  }

  for (const lang of languages) {
    await prisma.language.upsert({
      where: { code: lang.code },
      update: { englishName: lang.englishName, nativeName: lang.nativeName, isRtl: lang.isRtl },
      create: lang,
    });
  }

  for (const cat of RECRUITMENT_CATEGORIES) {
    await prisma.recruitmentCategory.upsert({
      where: { slug: cat.slug },
      update: { name: cat.name },
      create: cat,
    });
  }

  for (const cat of NEWS_CATEGORIES) {
    await prisma.newsCategory.upsert({
      where: { slug: cat.slug },
      update: { name: cat.name },
      create: cat,
    });
  }

  const authorityIdByCode = new Map<string, string>();
  for (const auth of authorities) {
    const saved = await prisma.recruitmentAuthority.upsert({
      where: { code: auth.code },
      update: {
        name: auth.name,
        category: auth.category,
        stateCode: auth.stateCode,
        officialWebsiteUrl: auth.officialWebsiteUrl,
      },
      create: auth,
    });
    authorityIdByCode.set(saved.code, saved.id);
  }

  for (const adapter of SOURCE_ADAPTERS) {
    await prisma.sourceAdapter.upsert({
      where: { adapterKey: adapter.adapterKey },
      update: {
        displayName: adapter.displayName,
        collectorType: adapter.collectorType,
        supportedCategories: adapter.supportedCategories,
        defaultIntervalMins: adapter.defaultIntervalMins,
        description: adapter.description,
      },
      create: adapter,
    });
  }

  for (const src of INITIAL_OFFICIAL_SOURCES) {
    const authorityId = authorityIdByCode.get(src.authorityCode);
    if (!authorityId) continue;
    const existing = await prisma.source.findFirst({
      where: { authorityId, endpointUrl: src.endpointUrl },
    });
    if (!existing) {
      await prisma.source.create({
        data: {
          authorityId,
          sourceName: src.sourceName,
          stateCode: src.stateCode,
          sourceCategory: src.sourceCategory,
          sourceType: src.sourceType,
          adapterType: src.adapterType,
          collectorType: src.collectorType,
          endpointUrl: src.endpointUrl,
          collectionIntervalMinutes: src.collectionIntervalMinutes,
          accessPolicy: src.accessPolicy,
          isActive: true,
          healthStatus: SourceHealthStatus.UNKNOWN,
        },
      });
    }
  }

  for (const [roleName, permissions] of Object.entries(ADMIN_ROLE_MATRIX)) {
    const role = await prisma.adminRole.upsert({
      where: { name: roleName },
      update: {},
      create: { name: roleName },
    });
    for (const permission of permissions) {
      await prisma.adminPermission.upsert({
        where: { roleId_permission: { roleId: role.id, permission } },
        update: {},
        create: { roleId: role.id, permission },
      });
    }
  }

  // Note: Zero fabricated recruitments are seeded; real notices enter exclusively via official source collectors or verified admin entry.
}

main()
  .catch((err) => {
    console.error('Seed failed:', err);
    process.exit(1);
  })
  .finally(async () => {
    await prisma.$disconnect();
  });
