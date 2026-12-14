# ExamSaathi (Studenthelper)

**Production-ready Competitive Examination Assistance Ecosystem for Indian Students**  
Android (Kotlin / Jetpack Compose M3) · Backend (NestJS / PostgreSQL / Prisma / Typesense) · Web Portal (Next.js / Tailwind / PWA) · Admin Console (Next.js RBAC Dashboard)

---

## Repository Structure

```text
Studenthelper/
├── app/                     # Android single-activity shell, Navigation Compose, WorkManager setup
├── core/
│   ├── model/               # Pure Kotlin domain models, DeterministicEligibilityEngine, AdPolicyEnforcer, Indian registries
│   ├── common/              # Dispatchers, AppResult, LocaleFormatter, PrivacySafeAnalyticsSanitizer
│   ├── security/            # Android Keystore AES-256-GCM CryptoManager
│   ├── datastore/           # DataStore user preferences, theme, language, consent
│   ├── database/            # Room v3 local-first database (recruitments, saved/checklists, vault, reminders, profile, doc specs)
│   ├── network/             # Retrofit + OkHttp ExamSaathiApiService, ConnectivityManagerNetworkMonitor
│   ├── data/                # Offline-first repositories (Home, Recruitment, Profile, Encrypted Vault, Tracker, News, Calendar/WorkManager, Assistant)
│   └── ui/                  # Material 3 blue/white theme, 14 Indian language strings, reusable & policy-guarded components
├── feature/
│   ├── onboarding/          # 14-language & state selection onboarding
│   ├── home/                # Home dashboard (search, vacancies, closing soon, quick tools, admit cards, results, calendar)
│   ├── jobs/                # Multi-facet recruitment search, filters, bookmarks & full official details
│   ├── tools/               # Offline Photo & Signature Studio, CameraX Document Scanner + OCR, PDF Workstation
│   ├── profile/             # Local-first Student Profile, Encrypted Document Vault, Eligibility Checker, Saved Tracker
│   ├── news/                # 12 verified notice modules (Admit Cards, Results, Answer Keys, Cutoffs, News) + Exam Calendar & Reminders
│   └── assistant/           # Official-source RAG AI ExamSaathi Assistant with citations & privacy guards
├── backend/                 # NestJS REST API (/api/v1), 46-table Prisma PostgreSQL schema, RBAC, RAG AI, Typesense, Ad/Analytics guards
├── web/                     # Responsive Next.js 15 public web portal (20 routes, 14-language switcher w/ Urdu RTL, PWA)
├── admin/                   # Responsive Next.js 15 19-module Admin Dashboard with 7 RBAC roles & verification workflow
├── shared/                  # OpenAPI v1 spec + canonical JSON registries (37 States/UTs, 14 Languages, 39 Authorities)
├── infrastructure/          # Local docker-compose (Postgres 16, Typesense, Redis) & GCP Cloud Run manifest
└── documentation/           # Setup, architecture, deployment, backup, monitoring & retention runbooks
```

---

## Key Engineering Guarantees
1. **No Fabricated Government Data:** Zero mock vacancies are seeded as production data; every recruitment enters strictly via `DRAFT -> EXTRACTED -> PENDING_REVIEW -> VERIFIED -> PUBLISHED`.
2. **Account-Free Public & Offline Utility:** Public recruitment feeds, deterministic eligibility checks, Photo & Signature Studio, CameraX Scanner/OCR, and PDF Workstation work without requiring login.
3. **Local-First Encrypted Document Vault:** Personal certificates are encrypted on-device with Android Keystore AES-256-GCM; zero automatic cloud uploads and zero document contents in analytics or ads.
4. **Deterministic Eligibility Engine:** Pure Gregorian calendar math with exact cutoff dates, leap years, and voluntary category age relaxations — never delegated to AI guesses and never claiming an official guarantee.
5. **Ad-Free Document Tools:** Advertising is strictly blocked at backend, Android, and web layers during Photo/Signature editing, Document Scanning, PDF processing, Vault access, and File Export.
6. **14 Indian Languages with Numeric Preservation:** Supports English, Hindi, Chhattisgarhi, Marathi, Gujarati, Punjabi, Bengali, Odia, Assamese, Urdu (RTL), Tamil, Telugu, Kannada, and Malayalam while rejecting translations that mutate numeric eligibility requirements.

---

## Build & Verification Commands

### Android (Windows PowerShell)
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat :core:model:test :core:common:testDebugUnitTest :core:data:testDebugUnitTest :feature:onboarding:testDebugUnitTest :feature:home:testDebugUnitTest :feature:jobs:testDebugUnitTest :feature:tools:testDebugUnitTest :feature:profile:testDebugUnitTest :feature:news:testDebugUnitTest :feature:assistant:testDebugUnitTest :app:assembleDebug :app:testDebugUnitTest
```

### Backend (NestJS + Prisma + Jest)
```powershell
cd backend
npm install
$env:DATABASE_URL="postgresql://examsaathi:examsaathi_dev_password@localhost:5432/examsaathi?schema=public"
npx prisma validate
npx prisma generate
npm run build
npm test
```

### Public Web Portal (Next.js)
```powershell
cd web
npm install
npm run typecheck
npm run build
```

### Admin Dashboard (Next.js)
```powershell
cd admin
npm install
npm run typecheck
npm run build
```

See [SETUP_AND_ARCHITECTURE.md](documentation/SETUP_AND_ARCHITECTURE.md) and [DEPLOYMENT_AND_OPERATIONS.md](documentation/DEPLOYMENT_AND_OPERATIONS.md) for full local setup, Cloud Run deployment, Cloud SQL backup/PITR, and production launch procedures.
