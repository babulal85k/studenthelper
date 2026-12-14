# StudentHelper — Live Information Aggregation & Government Recruitment Intelligence Engine

**Product Brand:** StudentHelper  
**Tagline:** *One App. Every Exam. Every Opportunity.*

## 1. End-to-End Ingestion & Verification Pipeline

```
OFFICIAL SOURCE (.gov.in / .nic.in / PIB / Approved RSS)
  -> Source Collector (SSRF-safe, ETag/304 conditional fetch, exponential backoff, CAPTCHA/403 non-bypass)
  -> New Content & Duplicate Detection (PDF SHA-256 + contentHash + refNo + URL + title similarity)
  -> Immutable Official Document Storage (magic-byte check, 25 MB cap, active PDF JS/Launch/XFA scan)
  -> PDF Text & Table Extraction (`pdfjs-dist@4.10.38`, page-numbered text, Indian script detection)
  -> Conditional OCR (only when `NEEDS_OCR` via `GOOGLE_VISION_API_KEY` or `OCR_PROVIDER=tesseract_cli`)
  -> AI / Deterministic Structured Extraction (all 18 recruitment fields + page-level quotes; ungrounded claims stripped to `null`)
  -> Deduplication & 10-Event Change Classification (`ContentRevision` + `SourceChangeEvent` + `AdminAlert`)
  -> Human Verification Center (side-by-side PDF evidence comparison, field corrections preserving originals, `OFFICIALLY_VERIFIED` approval)
  -> Atomic Publishing Pipeline (PostgreSQL normalized tables -> Typesense multi-entity index -> Feed cache invalidation -> Personalized deduplicated FCM)
  -> StudentHelper Live Radar (Android + Web + Admin Health)
```

## 2. Core Safety & Compliance Guarantees
- **Zero Auto-Publishing:** Collectors and AI extraction NEVER mark records `VERIFIED` or `PUBLISHED`. Every item enters the human verification queue.
- **No Anti-Bot / Access Bypass:** CAPTCHA, login walls, HTTP 403/401, and rate limits raise `AccessPolicyBlockedError`, record health metrics, and alert admins for manual upload.
- **Anti-Hallucination Extraction:** Every AI claim must be grounded in verbatim source text with PDF page provenance; ungrounded claims are stripped to `null` and listed in `missingFields[]`.
- **Immutable Original Evidence:** Source PDFs are stored read-only by SHA-256 hash; human field corrections populate `correctedValue` without overwriting `originalValue`, and every state change appends a `ContentRevision` + `AdminAuditLog`.
- **All-India Registry Coverage:** 65 official HTTPS authorities across 100% of India's 28 States, 8 Union Territories, and Central (`IN`), plus 14 registered collector adapters (`SSC`, `UPSC`, `RRB`, `CGPSC`, `CG_VYAPAM`, `MPPSC`, `MPESB`, `PIB_RSS`, `APPROVED_NEWS_RSS`, `STATE_PSC_PORTAL`, `STATE_POLICE_PORTAL`, `STATE_TEACHING_PORTAL`, `OFFICIAL_API`, `RSS_ATOM`, `MANUAL_UPLOAD`).

## 3. Environment Variables (Optional Cloud Integrations)
| Variable | Purpose | Behavior When Unset |
|---|---|---|
| `DATABASE_URL` | PostgreSQL connection string | Required |
| `FIREBASE_PROJECT_ID` / ADC | Firebase Auth, App Check & FCM | Fails closed on auth; FCM logs `SKIPPED_FCM_UNCONFIGURED` |
| `TYPESENSE_HOST` / `TYPESENSE_API_KEY` | Full-text search indexing | Falls back cleanly to PostgreSQL |
| `AI_EXTRACTION_PROVIDER` (`gemini` / `openai`) + API key | Server-side LLM structured extraction | Uses deterministic multi-page extractor |
| `OCR_PROVIDER` (`google_vision` / `tesseract_cli`) + `GOOGLE_VISION_API_KEY` | Conditional scanned PDF/image OCR | Fails honestly with `OCR_PROVIDER_NOT_CONFIGURED` |
| `DOCUMENT_STORAGE_DIR` | Immutable official PDF storage directory | Defaults to `backend/storage/official-documents` |

## 4. Managed Production Scheduling
See `infrastructure/cloud-scheduler-collectors.yaml` for Google Cloud Scheduler + Cloud Tasks OIDC job templates (15-min due collector sweeps and 6-hour Typesense reconciliation).
