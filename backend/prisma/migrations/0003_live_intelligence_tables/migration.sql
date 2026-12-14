-- Step 2: StudentHelper Live Information Aggregation & Recruitment Intelligence Engine tables
-- Additive migration preserving all existing tables and data.

DO $$ BEGIN
    CREATE TYPE "CollectorType" AS ENUM (
        'OFFICIAL_API',
        'RSS',
        'AUTHORIZED_WEBSITE_MONITOR',
        'MANUAL_UPLOAD',
        'AUTHORIZED_DOCUMENT_FEED'
    );
EXCEPTION WHEN duplicate_object THEN null;
END $$;

DO $$ BEGIN
    CREATE TYPE "SourceHealthStatus" AS ENUM (
        'HEALTHY',
        'DEGRADED',
        'FAILING',
        'BLOCKED',
        'DISABLED',
        'UNKNOWN'
    );
EXCEPTION WHEN duplicate_object THEN null;
END $$;

DO $$ BEGIN
    CREATE TYPE "SourceRunStatus" AS ENUM (
        'RUNNING',
        'SUCCESS',
        'PARTIAL',
        'FAILED',
        'SKIPPED_LOCKED',
        'BLOCKED_ACCESS_POLICY'
    );
EXCEPTION WHEN duplicate_object THEN null;
END $$;

DO $$ BEGIN
    CREATE TYPE "ChangeEventType" AS ENUM (
        'NEW_NOTIFICATION',
        'CORRECTED_NOTIFICATION',
        'DEADLINE_EXTENSION',
        'VACANCY_CHANGE',
        'ELIGIBILITY_CHANGE',
        'EXAM_POSTPONEMENT',
        'RECRUITMENT_CANCELLATION',
        'NEW_ADMIT_CARD',
        'NEW_ANSWER_KEY',
        'NEW_RESULT'
    );
EXCEPTION WHEN duplicate_object THEN null;
END $$;

DO $$ BEGIN
    CREATE TYPE "ExtractionStatus" AS ENUM (
        'PENDING',
        'PROCESSING',
        'COMPLETED',
        'FAILED',
        'NEEDS_OCR'
    );
EXCEPTION WHEN duplicate_object THEN null;
END $$;

-- Extend existing user_preferences with granular notification filters
ALTER TABLE "user_preferences"
    ADD COLUMN IF NOT EXISTS "preferred_states" TEXT[] NOT NULL DEFAULT ARRAY[]::TEXT[],
    ADD COLUMN IF NOT EXISTS "preferred_authorities" TEXT[] NOT NULL DEFAULT ARRAY[]::TEXT[],
    ADD COLUMN IF NOT EXISTS "news_alerts_enabled" BOOLEAN NOT NULL DEFAULT true,
    ADD COLUMN IF NOT EXISTS "result_alerts_enabled" BOOLEAN NOT NULL DEFAULT true,
    ADD COLUMN IF NOT EXISTS "deadline_alerts_enabled" BOOLEAN NOT NULL DEFAULT true;

-- Extend existing sources table with full Government Source Registry fields
ALTER TABLE "sources"
    ADD COLUMN IF NOT EXISTS "source_name" TEXT NOT NULL DEFAULT '',
    ADD COLUMN IF NOT EXISTS "state_code" TEXT NOT NULL DEFAULT 'IN',
    ADD COLUMN IF NOT EXISTS "source_category" TEXT NOT NULL DEFAULT 'RECRUITMENT',
    ADD COLUMN IF NOT EXISTS "source_type" TEXT NOT NULL DEFAULT 'OFFICIAL_PORTAL',
    ADD COLUMN IF NOT EXISTS "collector_type" "CollectorType" NOT NULL DEFAULT 'AUTHORIZED_WEBSITE_MONITOR',
    ADD COLUMN IF NOT EXISTS "collection_interval_minutes" INTEGER NOT NULL DEFAULT 30,
    ADD COLUMN IF NOT EXISTS "access_policy" TEXT NOT NULL DEFAULT 'PUBLIC_OFFICIAL_HTTPS',
    ADD COLUMN IF NOT EXISTS "last_checked_at" TIMESTAMPTZ(6),
    ADD COLUMN IF NOT EXISTS "last_successful_at" TIMESTAMPTZ(6),
    ADD COLUMN IF NOT EXISTS "last_detected_update_at" TIMESTAMPTZ(6),
    ADD COLUMN IF NOT EXISTS "error_status" TEXT,
    ADD COLUMN IF NOT EXISTS "consecutive_failures" INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS "health_status" "SourceHealthStatus" NOT NULL DEFAULT 'UNKNOWN',
    ADD COLUMN IF NOT EXISTS "etag" TEXT,
    ADD COLUMN IF NOT EXISTS "last_modified_header" TEXT,
    ADD COLUMN IF NOT EXISTS "is_locked" BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS "locked_at" TIMESTAMPTZ(6),
    ADD COLUMN IF NOT EXISTS "config_json" JSONB,
    ADD COLUMN IF NOT EXISTS "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ADD COLUMN IF NOT EXISTS "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP;

CREATE INDEX IF NOT EXISTS "sources_state_code_source_category_idx" ON "sources"("state_code", "source_category");
CREATE INDEX IF NOT EXISTS "sources_is_active_health_status_idx" ON "sources"("is_active", "health_status");

-- Create source_adapters
CREATE TABLE IF NOT EXISTS "source_adapters" (
    "id" TEXT NOT NULL,
    "adapter_key" TEXT NOT NULL,
    "display_name" TEXT NOT NULL,
    "collector_type" "CollectorType" NOT NULL,
    "supported_categories" TEXT[] NOT NULL DEFAULT ARRAY[]::TEXT[],
    "default_interval_mins" INTEGER NOT NULL DEFAULT 30,
    "requires_auth_config" BOOLEAN NOT NULL DEFAULT false,
    "is_enabled" BOOLEAN NOT NULL DEFAULT true,
    "description" TEXT,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "source_adapters_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX IF NOT EXISTS "source_adapters_adapter_key_key" ON "source_adapters"("adapter_key");

-- Create source_runs
CREATE TABLE IF NOT EXISTS "source_runs" (
    "id" TEXT NOT NULL,
    "source_id" TEXT NOT NULL,
    "status" "SourceRunStatus" NOT NULL DEFAULT 'RUNNING',
    "started_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "finished_at" TIMESTAMPTZ(6),
    "duration_ms" INTEGER,
    "http_status_code" INTEGER,
    "items_fetched" INTEGER NOT NULL DEFAULT 0,
    "new_items_count" INTEGER NOT NULL DEFAULT 0,
    "duplicate_count" INTEGER NOT NULL DEFAULT 0,
    "documents_found" INTEGER NOT NULL DEFAULT 0,
    "content_hash" TEXT,
    "error_message" TEXT,
    "retry_attempt" INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT "source_runs_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "source_runs_source_id_fkey" FOREIGN KEY ("source_id") REFERENCES "sources"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX IF NOT EXISTS "source_runs_source_id_started_at_idx" ON "source_runs"("source_id", "started_at");
CREATE INDEX IF NOT EXISTS "source_runs_status_started_at_idx" ON "source_runs"("status", "started_at");

-- Create source_documents
CREATE TABLE IF NOT EXISTS "source_documents" (
    "id" TEXT NOT NULL,
    "source_id" TEXT NOT NULL,
    "source_run_id" TEXT,
    "original_url" TEXT NOT NULL,
    "storage_uri" TEXT,
    "file_name" TEXT NOT NULL,
    "mime_type" TEXT NOT NULL,
    "file_size_bytes" INTEGER NOT NULL DEFAULT 0,
    "sha256_hash" TEXT NOT NULL,
    "page_count" INTEGER,
    "extraction_status" "ExtractionStatus" NOT NULL DEFAULT 'PENDING',
    "used_ocr" BOOLEAN NOT NULL DEFAULT false,
    "detected_language" TEXT,
    "extracted_text" TEXT,
    "extracted_tables" JSONB,
    "safety_scan_passed" BOOLEAN NOT NULL DEFAULT false,
    "error_message" TEXT,
    "downloaded_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "source_documents_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "source_documents_source_id_fkey" FOREIGN KEY ("source_id") REFERENCES "sources"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE UNIQUE INDEX IF NOT EXISTS "source_documents_sha256_hash_key" ON "source_documents"("sha256_hash");
CREATE INDEX IF NOT EXISTS "source_documents_source_id_downloaded_at_idx" ON "source_documents"("source_id", "downloaded_at");
CREATE INDEX IF NOT EXISTS "source_documents_extraction_status_idx" ON "source_documents"("extraction_status");

-- Create raw_articles
CREATE TABLE IF NOT EXISTS "raw_articles" (
    "id" TEXT NOT NULL,
    "source_id" TEXT NOT NULL,
    "external_id" TEXT,
    "headline" TEXT NOT NULL,
    "short_summary" TEXT,
    "publisher" TEXT NOT NULL,
    "original_url" TEXT NOT NULL,
    "content_hash" TEXT NOT NULL,
    "language_code" TEXT NOT NULL DEFAULT 'en',
    "state_code" TEXT NOT NULL DEFAULT 'IN',
    "category_slug" TEXT NOT NULL DEFAULT 'ANNOUNCEMENT',
    "image_attribution" TEXT,
    "published_at" TIMESTAMPTZ(6),
    "retrieved_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "verification_state" "VerificationState" NOT NULL DEFAULT 'DISCOVERED',
    "published_news_id" TEXT,
    CONSTRAINT "raw_articles_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "raw_articles_source_id_fkey" FOREIGN KEY ("source_id") REFERENCES "sources"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE UNIQUE INDEX IF NOT EXISTS "raw_articles_content_hash_key" ON "raw_articles"("content_hash");
CREATE INDEX IF NOT EXISTS "raw_articles_source_id_retrieved_at_idx" ON "raw_articles"("source_id", "retrieved_at");
CREATE INDEX IF NOT EXISTS "raw_articles_verification_state_state_code_idx" ON "raw_articles"("verification_state", "state_code");

-- Create extracted_records
CREATE TABLE IF NOT EXISTS "extracted_records" (
    "id" TEXT NOT NULL,
    "source_id" TEXT NOT NULL,
    "document_id" TEXT,
    "record_type" TEXT NOT NULL DEFAULT 'RECRUITMENT',
    "authority_code" TEXT NOT NULL,
    "reference_number" TEXT,
    "title" TEXT NOT NULL,
    "source_url" TEXT NOT NULL,
    "state_codes" TEXT[] NOT NULL DEFAULT ARRAY[]::TEXT[],
    "structured_payload" JSONB NOT NULL,
    "missing_fields" TEXT[] NOT NULL DEFAULT ARRAY[]::TEXT[],
    "ai_provider" TEXT NOT NULL DEFAULT 'deterministic',
    "extraction_status" "ExtractionStatus" NOT NULL DEFAULT 'COMPLETED',
    "overall_confidence" DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    "verification_state" "VerificationState" NOT NULL DEFAULT 'EXTRACTED',
    "content_hash" TEXT NOT NULL,
    "linked_entity_id" TEXT,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "extracted_records_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "extracted_records_document_id_fkey" FOREIGN KEY ("document_id") REFERENCES "source_documents"("id") ON DELETE SET NULL ON UPDATE CASCADE
);
CREATE INDEX IF NOT EXISTS "extracted_records_authority_code_verification_state_idx" ON "extracted_records"("authority_code", "verification_state");
CREATE INDEX IF NOT EXISTS "extracted_records_content_hash_idx" ON "extracted_records"("content_hash");
CREATE INDEX IF NOT EXISTS "extracted_records_extraction_status_idx" ON "extracted_records"("extraction_status");

-- Create extraction_evidence
CREATE TABLE IF NOT EXISTS "extraction_evidence" (
    "id" TEXT NOT NULL,
    "extracted_record_id" TEXT NOT NULL,
    "document_id" TEXT,
    "field_name" TEXT NOT NULL,
    "original_value" TEXT,
    "corrected_value" TEXT,
    "page_number" INTEGER,
    "supporting_text" TEXT,
    "extraction_method" TEXT NOT NULL DEFAULT 'PDF_TEXT',
    "confidence_score" DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    "verification_state" "VerificationState" NOT NULL DEFAULT 'PENDING_REVIEW',
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "extraction_evidence_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "extraction_evidence_extracted_record_id_fkey" FOREIGN KEY ("extracted_record_id") REFERENCES "extracted_records"("id") ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT "extraction_evidence_document_id_fkey" FOREIGN KEY ("document_id") REFERENCES "source_documents"("id") ON DELETE SET NULL ON UPDATE CASCADE
);
CREATE INDEX IF NOT EXISTS "extraction_evidence_extracted_record_id_field_name_idx" ON "extraction_evidence"("extracted_record_id", "field_name");

-- Create verification_queue
CREATE TABLE IF NOT EXISTS "verification_queue" (
    "id" TEXT NOT NULL,
    "entity_type" TEXT NOT NULL,
    "entity_id" TEXT NOT NULL,
    "extracted_record_id" TEXT,
    "priority" INTEGER NOT NULL DEFAULT 50,
    "status" "VerificationState" NOT NULL DEFAULT 'PENDING_REVIEW',
    "assigned_admin_id" TEXT,
    "reviewer_admin_id" TEXT,
    "review_notes" TEXT,
    "verified_at" TIMESTAMPTZ(6),
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "verification_queue_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "verification_queue_extracted_record_id_fkey" FOREIGN KEY ("extracted_record_id") REFERENCES "extracted_records"("id") ON DELETE SET NULL ON UPDATE CASCADE
);
CREATE UNIQUE INDEX IF NOT EXISTS "verification_queue_entity_type_entity_id_key" ON "verification_queue"("entity_type", "entity_id");
CREATE INDEX IF NOT EXISTS "verification_queue_status_priority_idx" ON "verification_queue"("status", "priority");

-- Create source_change_events
CREATE TABLE IF NOT EXISTS "source_change_events" (
    "id" TEXT NOT NULL,
    "source_id" TEXT NOT NULL,
    "entity_type" TEXT NOT NULL DEFAULT 'RECRUITMENT',
    "entity_id" TEXT,
    "change_type" "ChangeEventType" NOT NULL,
    "summary" TEXT NOT NULL,
    "previous_hash" TEXT,
    "new_hash" TEXT NOT NULL,
    "diff_json" JSONB,
    "official_url" TEXT NOT NULL,
    "requires_review" BOOLEAN NOT NULL DEFAULT true,
    "detected_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "source_change_events_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "source_change_events_source_id_fkey" FOREIGN KEY ("source_id") REFERENCES "sources"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX IF NOT EXISTS "source_change_events_source_id_detected_at_idx" ON "source_change_events"("source_id", "detected_at");
CREATE INDEX IF NOT EXISTS "source_change_events_change_type_detected_at_idx" ON "source_change_events"("change_type", "detected_at");

-- Create admin_alerts
CREATE TABLE IF NOT EXISTS "admin_alerts" (
    "id" TEXT NOT NULL,
    "source_id" TEXT,
    "severity" TEXT NOT NULL DEFAULT 'WARNING',
    "category" TEXT NOT NULL,
    "message" TEXT NOT NULL,
    "metadata" JSONB,
    "is_resolved" BOOLEAN NOT NULL DEFAULT false,
    "resolved_at" TIMESTAMPTZ(6),
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "admin_alerts_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "admin_alerts_source_id_fkey" FOREIGN KEY ("source_id") REFERENCES "sources"("id") ON DELETE SET NULL ON UPDATE CASCADE
);
CREATE INDEX IF NOT EXISTS "admin_alerts_is_resolved_created_at_idx" ON "admin_alerts"("is_resolved", "created_at");

-- Create notification_dispatches
CREATE TABLE IF NOT EXISTS "notification_dispatches" (
    "id" TEXT NOT NULL,
    "dedupe_key" TEXT NOT NULL,
    "entity_type" TEXT NOT NULL,
    "entity_id" TEXT NOT NULL,
    "event_type" TEXT NOT NULL,
    "target_user_count" INTEGER NOT NULL DEFAULT 0,
    "success_count" INTEGER NOT NULL DEFAULT 0,
    "failure_count" INTEGER NOT NULL DEFAULT 0,
    "status" TEXT NOT NULL DEFAULT 'QUEUED',
    "error_message" TEXT,
    "dispatched_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "notification_dispatches_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX IF NOT EXISTS "notification_dispatches_dedupe_key_key" ON "notification_dispatches"("dedupe_key");
CREATE INDEX IF NOT EXISTS "notification_dispatches_status_dispatched_at_idx" ON "notification_dispatches"("status", "dispatched_at");
