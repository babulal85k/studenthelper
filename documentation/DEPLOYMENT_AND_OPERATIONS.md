# ExamSaathi — Production Deployment, Security, Backup & Monitoring Runbook

## 1. Environment Architecture
ExamSaathi runs across four deployable components sharing a single PostgreSQL source of truth and versioned REST API (`/api/v1`):

| Component | Stack | Production Target | Public Auth |
| --- | --- | --- | --- |
| **Android App** | Kotlin, Jetpack Compose M3, Hilt, Room v3, WorkManager, CameraX, ML Kit, PdfBox | Google Play Store (Signed Release AAB) | Optional Firebase Auth; offline tools & public browsing work without account |
| **Backend API** | NestJS, TypeScript, Prisma ORM, PostgreSQL 16, Typesense, Firebase Admin | Google Cloud Run (`infrastructure/gcp/cloudrun-backend.yaml`) | Public read endpoints; Firebase Auth + RBAC on Admin & `/users/me` |
| **Web Portal** | Next.js 15 App Router, TypeScript, Tailwind CSS, PWA | Cloud Run / Vercel / Firebase Hosting | Optional sign-in; SSR/ISR public feeds |
| **Admin Dashboard** | Next.js 15 TypeScript RBAC Console (19 modules) | Private Cloud Run / Identity-Aware Proxy | Mandatory Firebase Auth + Server-Side RBAC |

---

## 2. Secrets & Credential Isolation (Google Secret Manager)
Never commit credentials or embed service account keys in Android APKs, Web bundles, or Admin client bundles.

Provision the following secrets in **Google Secret Manager** and mount them into Cloud Run (`cloudrun-backend.yaml`):
1. `DATABASE_URL` — Cloud SQL PostgreSQL connection string with TLS (`sslmode=require`).
2. `FIREBASE_PROJECT_ID` — Firebase project ID (Cloud Run runtime service account uses ADC — no JSON key file needed).
3. `TYPESENSE_API_KEY` & `TYPESENSE_HOST` — Search indexing credentials.
4. `GEMINI_API_KEY` (or `AI_API_KEY` + `AI_API_BASE_URL`) — Server-side AI Assistant provider key.
5. `CORS_ALLOWED_ORIGINS` — Exact production domains (e.g., `https://examsaathi.in,https://admin.examsaathi.in`). Never use `*`.
6. `APP_CHECK_ENFORCED=true` — Enables fail-closed `X-Firebase-AppCheck` verification in staging and production.
7. `SWAGGER_ENABLED=false` — Disables interactive Swagger UI in production (`NODE_ENV=production`).

---

## 3. Separate Storage & Access Policies
- **Public Official Notices Bucket** (`gs://<project>-public-notices`): Read-only CDN delivery for verified official PDFs/corrigenda uploaded or mirrored by Verification Officers.
- **Private Student Document Vault**: Stored **locally on Android** inside app-private storage (`filesDir/encrypted_vault/`) encrypted via **Android Keystore AES-256-GCM**. Zero automatic cloud upload. Any optional future user-consented backup bucket MUST enforce per-UID IAM / signed URLs, CMEK encryption, and zero public/analytics access.

---

## 4. Database Migrations, Seeding & Backup / Recovery
### Initial & Release Migrations
```bash
cd backend
npx prisma migrate deploy
npx ts-node prisma/seed.ts   # Seeds 37 States/UTs, 14 Languages, 39 Authorities, 7 Admin Roles — NO fake vacancies
```

### Automated Backups & Point-in-Time Recovery (Cloud SQL PostgreSQL)
1. Enable **Automated Daily Backups** (`02:00 IST` window, 30-day retention) and **Point-in-Time Recovery (PITR)** with 7-day transaction logs.
2. Enable **Deletion Protection** on production Cloud SQL instances.
3. Run a quarterly **Backup Restore Drill** into a staging instance and verify:
   - Row counts across `recruitments`, `verification_logs`, `admin_audit_logs`, and `translations`.
   - `GET /api/v1/health` returns `200 OK` with `database: "up"`.
4. Re-index Typesense from verified PostgreSQL records after any disaster recovery restore.

---

## 5. Observability, Alerting & SLOs
- **Health Probe:** `GET /api/v1/health` executes `SELECT 1` against PostgreSQL (exempt from App Check for Cloud Run liveness/readiness probes).
- **Structured Logging:** Backend emits JSON logs with `x-request-id` tracing across:
  - `assistant_usage` (provider, latency, citation count — zero PII)
  - `telemetry_event` (privacy-sanitized anonymous product events)
  - `reminders_cancelled_for_recruitment`
  - `admin_audit_logs` table (every verification transition, authority change, ad setting update, translation approval)
- **Recommended Cloud Monitoring Alerts:**
  - HTTP 5xx rate > 1% over 5 minutes
  - P95 API latency > 800 ms over 5 minutes
  - Cloud SQL CPU > 80% or disk utilization > 80%
  - Source ingestion failures (`sources.last_status = 'FAILED'`)
  - Spike in `401`/`403` on `/api/v1/admin/*`

---

## 6. Privacy, Consent & Data Retention Policy
- **No Mandatory Account:** Public browsing, eligibility checks, Photo/Signature Studio, CameraX Scanner/OCR, and PDF Workstation work without an account.
- **Zero Document Telemetry:** `PrivacySafeAnalyticsSanitizer` (Android) and `assertPrivacySafeAnalyticsPayload` (Backend) actively reject any telemetry referencing documents, vault files, OCR text, email, phone, DOB, Aadhaar, or PAN patterns.
- **Zero-Ad Productivity Surfaces:** `AdPolicyEnforcer` (Android), `AdvertisingService` (Backend), and `SponsoredAdSlot` (Web) permanently block ads on Photo Studio, Signature cleanup, Document Scanner, PDF Workstation, Vault, File Export, and official notice controls.
- **Data Export & Deletion:** Signed-in users can export account metadata via `GET /api/v1/users/me/export` and permanently delete server records via `DELETE /api/v1/users/me`. Uninstalling Android or deleting vault items permanently destroys local encrypted files.
- **Retention Windows:**
  - Soft-deleted/archived recruitments: retained for revision audit trail (`content_revisions`, `verification_logs`).
  - Admin audit logs: retained minimum 365 days for accountability.
  - Inactive FCM tokens: purged on `UNREGISTERED` FCM response or user sign-out.

---

## 7. Pre-Release Checklist (Staging -> Production)
- [ ] Configure Android release signing keystore via CI secrets (never commit `.jks` files).
- [ ] Provide real production AdMob Unit IDs via release build config (verified: `AdPolicyEnforcer.resolveAdUnitId` blocks Google test IDs in release builds and blocks production IDs in debug builds).
- [ ] Add `app/google-services.json` for Firebase Auth, App Check (Play Integrity), and FCM.
- [ ] Set `APP_CHECK_ENFORCED=true`, `NODE_ENV=production`, and exact `CORS_ALLOWED_ORIGINS` on Cloud Run.
- [ ] Verify Web & Admin HTTP response headers (`Content-Security-Policy`, `X-Frame-Options: DENY`, `Strict-Transport-Security`).
- [ ] Provision initial Super Admin user in `admin_users` mapped to Firebase UID and verify RBAC audit log entry.
- [ ] Run end-to-end connected Android instrumentation tests on physical device/emulator (`connectedDebugAndroidTest`).
