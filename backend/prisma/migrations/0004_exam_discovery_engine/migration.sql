-- Milestone 2/5: StudentHelper Automatic Exam Discovery & Information Engine
-- Additive idempotent migration extending recruitments, extracted_records,
-- and creating exam_patterns, exam_syllabus, and proposed_authorities.

DO $$ BEGIN
    CREATE TYPE "ProposedAuthorityStatus" AS ENUM (
        'PENDING',
        'APPROVED',
        'REJECTED'
    );
EXCEPTION WHEN duplicate_object THEN null;
END $$;

ALTER TABLE "recruitments"
    ADD COLUMN IF NOT EXISTS "short_name" TEXT,
    ADD COLUMN IF NOT EXISTS "conducting_department" TEXT,
    ADD COLUMN IF NOT EXISTS "recruitment_level" TEXT,
    ADD COLUMN IF NOT EXISTS "advertisement_number" TEXT,
    ADD COLUMN IF NOT EXISTS "recruitment_year" INTEGER,
    ADD COLUMN IF NOT EXISTS "application_method" TEXT,
    ADD COLUMN IF NOT EXISTS "nationality_req" TEXT,
    ADD COLUMN IF NOT EXISTS "gender_restriction" TEXT,
    ADD COLUMN IF NOT EXISTS "physical_standards" TEXT,
    ADD COLUMN IF NOT EXISTS "technical_qualification" TEXT,
    ADD COLUMN IF NOT EXISTS "reservation_details" TEXT,
    ADD COLUMN IF NOT EXISTS "required_documents" TEXT[] NOT NULL DEFAULT ARRAY[]::TEXT[],
    ADD COLUMN IF NOT EXISTS "is_postponed" BOOLEAN NOT NULL DEFAULT false,
    ADD COLUMN IF NOT EXISTS "is_cancelled" BOOLEAN NOT NULL DEFAULT false;

CREATE INDEX IF NOT EXISTS "recruitments_recruitment_year_idx" ON "recruitments"("recruitment_year");

ALTER TABLE "extracted_records"
    ADD COLUMN IF NOT EXISTS "recruitment_year" INTEGER;

CREATE TABLE IF NOT EXISTS "exam_patterns" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "stage_name" TEXT NOT NULL,
    "exam_mode" TEXT,
    "number_of_questions" INTEGER,
    "max_marks" DOUBLE PRECISION,
    "duration_minutes" INTEGER,
    "negative_marking" TEXT,
    "language_options" TEXT[] NOT NULL DEFAULT ARRAY[]::TEXT[],
    "sections_json" JSONB,
    CONSTRAINT "exam_patterns_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "exam_patterns_recruitment_id_fkey"
        FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE INDEX IF NOT EXISTS "exam_patterns_recruitment_id_idx" ON "exam_patterns"("recruitment_id");

CREATE TABLE IF NOT EXISTS "exam_syllabus" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "stage_name" TEXT NOT NULL,
    "subject_name" TEXT NOT NULL,
    "topics" TEXT[] NOT NULL DEFAULT ARRAY[]::TEXT[],
    "weightage_marks" DOUBLE PRECISION,
    "syllabus_pdf_url" TEXT,
    CONSTRAINT "exam_syllabus_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "exam_syllabus_recruitment_id_fkey"
        FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE INDEX IF NOT EXISTS "exam_syllabus_recruitment_id_stage_name_idx"
    ON "exam_syllabus"("recruitment_id", "stage_name");

CREATE TABLE IF NOT EXISTS "proposed_authorities" (
    "id" TEXT NOT NULL,
    "proposed_code" TEXT NOT NULL,
    "proposed_name" TEXT NOT NULL,
    "domain" TEXT NOT NULL,
    "official_website_url" TEXT NOT NULL,
    "state_code" TEXT NOT NULL DEFAULT 'IN',
    "category" TEXT NOT NULL DEFAULT 'OTHER',
    "discovered_from_source_id" TEXT,
    "discovered_from_url" TEXT NOT NULL,
    "sample_notice_title" TEXT,
    "status" "ProposedAuthorityStatus" NOT NULL DEFAULT 'PENDING',
    "reviewed_by_admin_id" TEXT,
    "reviewed_at" TIMESTAMPTZ(6),
    "review_notes" TEXT,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "proposed_authorities_pkey" PRIMARY KEY ("id")
);

CREATE UNIQUE INDEX IF NOT EXISTS "proposed_authorities_domain_key" ON "proposed_authorities"("domain");
CREATE INDEX IF NOT EXISTS "proposed_authorities_status_created_at_idx"
    ON "proposed_authorities"("status", "created_at");
