-- ExamSaathi Initial Normalized PostgreSQL Migration (46 tables)

CREATE TYPE "VerificationState" AS ENUM (
    'DRAFT',
    'EXTRACTED',
    'PENDING_REVIEW',
    'VERIFIED',
    'PUBLISHED',
    'REJECTED',
    'WITHDRAWN',
    'ARCHIVED'
);

CREATE TYPE "EligibilityOutcome" AS ENUM (
    'ELIGIBLE',
    'NOT_ELIGIBLE',
    'NEEDS_VERIFICATION'
);

CREATE TABLE "users" (
    "id" TEXT NOT NULL,
    "firebase_uid" TEXT NOT NULL,
    "email" TEXT,
    "phone" TEXT,
    "is_active" BOOLEAN NOT NULL DEFAULT true,
    "deleted_at" TIMESTAMPTZ(6),
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL,
    CONSTRAINT "users_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "users_firebase_uid_key" ON "users"("firebase_uid");
CREATE UNIQUE INDEX "users_email_key" ON "users"("email");

CREATE TABLE "user_profiles" (
    "id" TEXT NOT NULL,
    "user_id" TEXT NOT NULL,
    "full_name" TEXT NOT NULL,
    "date_of_birth" DATE,
    "domicile_state_code" TEXT,
    "preferred_lang_code" TEXT NOT NULL DEFAULT 'en',
    "category" TEXT,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL,
    CONSTRAINT "user_profiles_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "user_profiles_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE UNIQUE INDEX "user_profiles_user_id_key" ON "user_profiles"("user_id");

CREATE TABLE "user_preferences" (
    "id" TEXT NOT NULL,
    "user_id" TEXT NOT NULL,
    "notifications_enabled" BOOLEAN NOT NULL DEFAULT true,
    "exam_interests" TEXT[] DEFAULT ARRAY[]::TEXT[],
    "updated_at" TIMESTAMPTZ(6) NOT NULL,
    CONSTRAINT "user_preferences_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "user_preferences_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE UNIQUE INDEX "user_preferences_user_id_key" ON "user_preferences"("user_id");

CREATE TABLE "user_qualifications" (
    "id" TEXT NOT NULL,
    "user_id" TEXT NOT NULL,
    "level" TEXT NOT NULL,
    "stream" TEXT,
    "percentage" DOUBLE PRECISION,
    "completed_on" DATE,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "user_qualifications_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "user_qualifications_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "user_qualifications_user_id_idx" ON "user_qualifications"("user_id");

CREATE TABLE "states" (
    "code" TEXT NOT NULL,
    "name" TEXT NOT NULL,
    "is_union_territory" BOOLEAN NOT NULL DEFAULT false,
    CONSTRAINT "states_pkey" PRIMARY KEY ("code")
);

CREATE TABLE "languages" (
    "code" TEXT NOT NULL,
    "english_name" TEXT NOT NULL,
    "native_name" TEXT NOT NULL,
    "is_rtl" BOOLEAN NOT NULL DEFAULT false,
    "is_active" BOOLEAN NOT NULL DEFAULT true,
    CONSTRAINT "languages_pkey" PRIMARY KEY ("code")
);

CREATE TABLE "recruitment_authorities" (
    "id" TEXT NOT NULL,
    "code" TEXT NOT NULL,
    "name" TEXT NOT NULL,
    "category" TEXT NOT NULL,
    "state_code" TEXT NOT NULL,
    "official_website_url" TEXT NOT NULL,
    "is_active" BOOLEAN NOT NULL DEFAULT true,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "recruitment_authorities_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "recruitment_authorities_state_code_fkey" FOREIGN KEY ("state_code") REFERENCES "states"("code") ON DELETE RESTRICT ON UPDATE CASCADE
);
CREATE UNIQUE INDEX "recruitment_authorities_code_key" ON "recruitment_authorities"("code");
CREATE INDEX "recruitment_authorities_state_code_idx" ON "recruitment_authorities"("state_code");

CREATE TABLE "recruitment_categories" (
    "id" TEXT NOT NULL,
    "slug" TEXT NOT NULL,
    "name" TEXT NOT NULL,
    CONSTRAINT "recruitment_categories_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "recruitment_categories_slug_key" ON "recruitment_categories"("slug");

CREATE TABLE "recruitments" (
    "id" TEXT NOT NULL,
    "reference_number" TEXT NOT NULL,
    "title" TEXT NOT NULL,
    "authority_id" TEXT NOT NULL,
    "category_id" TEXT NOT NULL,
    "verification_state" "VerificationState" NOT NULL DEFAULT 'DRAFT',
    "last_verified_at" TIMESTAMPTZ(6),
    "published_at" TIMESTAMPTZ(6),
    "revision_number" INTEGER NOT NULL DEFAULT 1,
    "salary_summary" TEXT,
    "deleted_at" TIMESTAMPTZ(6),
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL,
    CONSTRAINT "recruitments_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "recruitments_authority_id_fkey" FOREIGN KEY ("authority_id") REFERENCES "recruitment_authorities"("id") ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT "recruitments_category_id_fkey" FOREIGN KEY ("category_id") REFERENCES "recruitment_categories"("id") ON DELETE RESTRICT ON UPDATE CASCADE
);
CREATE UNIQUE INDEX "recruitments_authority_id_reference_number_key" ON "recruitments"("authority_id", "reference_number");
CREATE INDEX "recruitments_verification_state_published_at_idx" ON "recruitments"("verification_state", "published_at");

CREATE TABLE "recruitment_states" (
    "recruitment_id" TEXT NOT NULL,
    "state_code" TEXT NOT NULL,
    CONSTRAINT "recruitment_states_pkey" PRIMARY KEY ("recruitment_id", "state_code"),
    CONSTRAINT "recruitment_states_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT "recruitment_states_state_code_fkey" FOREIGN KEY ("state_code") REFERENCES "states"("code") ON DELETE RESTRICT ON UPDATE CASCADE
);

CREATE TABLE "recruitment_dates" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "date_type" TEXT NOT NULL,
    "event_date" TIMESTAMPTZ(6) NOT NULL,
    "notes" TEXT,
    CONSTRAINT "recruitment_dates_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "recruitment_dates_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "recruitment_dates_recruitment_id_date_type_idx" ON "recruitment_dates"("recruitment_id", "date_type");

CREATE TABLE "vacancy_totals" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "post_name" TEXT NOT NULL,
    "total_count" INTEGER NOT NULL,
    "breakdown_json" JSONB,
    CONSTRAINT "vacancy_totals_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "vacancy_totals_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "vacancy_totals_recruitment_id_idx" ON "vacancy_totals"("recruitment_id");

CREATE TABLE "eligibility_rules" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "cutoff_date" DATE,
    "domicile_state" TEXT,
    "experience_req" TEXT,
    "other_notes" TEXT,
    CONSTRAINT "eligibility_rules_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "eligibility_rules_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "eligibility_rules_recruitment_id_idx" ON "eligibility_rules"("recruitment_id");

CREATE TABLE "qualification_rules" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "required_level" TEXT NOT NULL,
    "required_stream" TEXT,
    "min_percentage" DOUBLE PRECISION,
    "completion_date" DATE,
    CONSTRAINT "qualification_rules_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "qualification_rules_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "qualification_rules_recruitment_id_idx" ON "qualification_rules"("recruitment_id");

CREATE TABLE "age_rules" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "min_age_years" INTEGER NOT NULL,
    "max_age_years" INTEGER NOT NULL,
    "cutoff_date" DATE NOT NULL,
    CONSTRAINT "age_rules_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "age_rules_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "age_rules_recruitment_id_idx" ON "age_rules"("recruitment_id");

CREATE TABLE "age_relaxations" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "category_code" TEXT NOT NULL,
    "relaxation_years" INTEGER NOT NULL,
    CONSTRAINT "age_relaxations_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "age_relaxations_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE UNIQUE INDEX "age_relaxations_recruitment_id_category_code_key" ON "age_relaxations"("recruitment_id", "category_code");

CREATE TABLE "application_fees" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "category_label" TEXT NOT NULL,
    "amount_inr" INTEGER NOT NULL,
    "notes" TEXT,
    CONSTRAINT "application_fees_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "application_fees_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "application_fees_recruitment_id_idx" ON "application_fees"("recruitment_id");

CREATE TABLE "selection_stages" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "stage_order" INTEGER NOT NULL,
    "stage_name" TEXT NOT NULL,
    "description" TEXT,
    CONSTRAINT "selection_stages_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "selection_stages_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "selection_stages_recruitment_id_stage_order_idx" ON "selection_stages"("recruitment_id", "stage_order");

CREATE TABLE "recruitment_documents" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "document_type" TEXT NOT NULL,
    "label" TEXT NOT NULL,
    "width_px" INTEGER,
    "height_px" INTEGER,
    "min_size_kb" INTEGER,
    "max_size_kb" INTEGER,
    "allowed_formats" TEXT[] NOT NULL,
    "background_requirement" TEXT,
    CONSTRAINT "recruitment_documents_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "recruitment_documents_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "recruitment_documents_recruitment_id_idx" ON "recruitment_documents"("recruitment_id");

CREATE TABLE "official_links" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "link_type" TEXT NOT NULL,
    "label" TEXT NOT NULL,
    "url" TEXT NOT NULL,
    CONSTRAINT "official_links_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "official_links_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "official_links_recruitment_id_idx" ON "official_links"("recruitment_id");

CREATE TABLE "official_notices" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "title" TEXT NOT NULL,
    "notice_url" TEXT NOT NULL,
    "sha256_hash" TEXT,
    "retrieved_at" TIMESTAMPTZ(6) NOT NULL,
    CONSTRAINT "official_notices_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "official_notices_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "official_notices_recruitment_id_idx" ON "official_notices"("recruitment_id");

CREATE TABLE "recruitment_updates" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "revision" INTEGER NOT NULL,
    "summary" TEXT NOT NULL,
    "notice_url" TEXT,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "recruitment_updates_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "recruitment_updates_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "recruitment_updates_recruitment_id_revision_idx" ON "recruitment_updates"("recruitment_id", "revision");

CREATE TABLE "sources" (
    "id" TEXT NOT NULL,
    "authority_id" TEXT NOT NULL,
    "adapter_type" TEXT NOT NULL,
    "endpoint_url" TEXT NOT NULL,
    "is_active" BOOLEAN NOT NULL DEFAULT true,
    "last_run_at" TIMESTAMPTZ(6),
    "last_status" TEXT,
    CONSTRAINT "sources_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "sources_authority_id_fkey" FOREIGN KEY ("authority_id") REFERENCES "recruitment_authorities"("id") ON DELETE RESTRICT ON UPDATE CASCADE
);
CREATE INDEX "sources_authority_id_idx" ON "sources"("authority_id");

CREATE TABLE "admin_roles" (
    "id" TEXT NOT NULL,
    "name" TEXT NOT NULL,
    CONSTRAINT "admin_roles_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "admin_roles_name_key" ON "admin_roles"("name");

CREATE TABLE "admin_permissions" (
    "id" TEXT NOT NULL,
    "role_id" TEXT NOT NULL,
    "permission" TEXT NOT NULL,
    CONSTRAINT "admin_permissions_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "admin_permissions_role_id_fkey" FOREIGN KEY ("role_id") REFERENCES "admin_roles"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE UNIQUE INDEX "admin_permissions_role_id_permission_key" ON "admin_permissions"("role_id", "permission");

CREATE TABLE "admin_users" (
    "id" TEXT NOT NULL,
    "firebase_uid" TEXT NOT NULL,
    "email" TEXT NOT NULL,
    "display_name" TEXT NOT NULL,
    "role_id" TEXT NOT NULL,
    "is_active" BOOLEAN NOT NULL DEFAULT true,
    CONSTRAINT "admin_users_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "admin_users_role_id_fkey" FOREIGN KEY ("role_id") REFERENCES "admin_roles"("id") ON DELETE RESTRICT ON UPDATE CASCADE
);
CREATE UNIQUE INDEX "admin_users_firebase_uid_key" ON "admin_users"("firebase_uid");
CREATE UNIQUE INDEX "admin_users_email_key" ON "admin_users"("email");

CREATE TABLE "verification_logs" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "actor_admin_id" TEXT NOT NULL,
    "from_state" "VerificationState" NOT NULL,
    "to_state" "VerificationState" NOT NULL,
    "comment" TEXT,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "verification_logs_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "verification_logs_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT "verification_logs_actor_admin_id_fkey" FOREIGN KEY ("actor_admin_id") REFERENCES "admin_users"("id") ON DELETE RESTRICT ON UPDATE CASCADE
);
CREATE INDEX "verification_logs_recruitment_id_idx" ON "verification_logs"("recruitment_id");

CREATE TABLE "saved_recruitments" (
    "user_id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "saved_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "saved_recruitments_pkey" PRIMARY KEY ("user_id", "recruitment_id"),
    CONSTRAINT "saved_recruitments_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT "saved_recruitments_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);

CREATE TABLE "user_applications" (
    "id" TEXT NOT NULL,
    "user_id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "status" TEXT NOT NULL,
    "notes" TEXT,
    "updated_at" TIMESTAMPTZ(6) NOT NULL,
    CONSTRAINT "user_applications_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "user_applications_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE,
    CONSTRAINT "user_applications_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE UNIQUE INDEX "user_applications_user_id_recruitment_id_key" ON "user_applications"("user_id", "recruitment_id");

CREATE TABLE "application_checklists" (
    "id" TEXT NOT NULL,
    "application_id" TEXT NOT NULL,
    "label" TEXT NOT NULL,
    "is_completed" BOOLEAN NOT NULL DEFAULT false,
    CONSTRAINT "application_checklists_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "application_checklists_application_id_fkey" FOREIGN KEY ("application_id") REFERENCES "user_applications"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "application_checklists_application_id_idx" ON "application_checklists"("application_id");

CREATE TABLE "deadline_reminders" (
    "id" TEXT NOT NULL,
    "user_id" TEXT NOT NULL,
    "recruitment_id" TEXT,
    "reminder_type" TEXT NOT NULL,
    "trigger_at" TIMESTAMPTZ(6) NOT NULL,
    "is_cancelled" BOOLEAN NOT NULL DEFAULT false,
    CONSTRAINT "deadline_reminders_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "deadline_reminders_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "deadline_reminders_user_id_trigger_at_idx" ON "deadline_reminders"("user_id", "trigger_at");

CREATE TABLE "notification_tokens" (
    "id" TEXT NOT NULL,
    "user_id" TEXT NOT NULL,
    "fcm_token" TEXT NOT NULL,
    "platform" TEXT NOT NULL,
    "updated_at" TIMESTAMPTZ(6) NOT NULL,
    CONSTRAINT "notification_tokens_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "notification_tokens_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE UNIQUE INDEX "notification_tokens_fcm_token_key" ON "notification_tokens"("fcm_token");
CREATE INDEX "notification_tokens_user_id_idx" ON "notification_tokens"("user_id");

CREATE TABLE "user_consents" (
    "id" TEXT NOT NULL,
    "user_id" TEXT NOT NULL,
    "consent_type" TEXT NOT NULL,
    "granted" BOOLEAN NOT NULL,
    "recorded_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "user_consents_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "user_consents_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "user_consents_user_id_consent_type_idx" ON "user_consents"("user_id", "consent_type");

CREATE TABLE "news_categories" (
    "id" TEXT NOT NULL,
    "slug" TEXT NOT NULL,
    "name" TEXT NOT NULL,
    CONSTRAINT "news_categories_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "news_categories_slug_key" ON "news_categories"("slug");

CREATE TABLE "news_sources" (
    "id" TEXT NOT NULL,
    "name" TEXT NOT NULL,
    "official_url" TEXT NOT NULL,
    CONSTRAINT "news_sources_pkey" PRIMARY KEY ("id")
);

CREATE TABLE "news_articles" (
    "id" TEXT NOT NULL,
    "category_id" TEXT NOT NULL,
    "source_id" TEXT NOT NULL,
    "title" TEXT NOT NULL,
    "summary" TEXT NOT NULL,
    "source_url" TEXT NOT NULL,
    "state_code" TEXT NOT NULL DEFAULT 'IN',
    "published_at" TIMESTAMPTZ(6) NOT NULL,
    "retrieved_at" TIMESTAMPTZ(6) NOT NULL,
    "verification_state" "VerificationState" NOT NULL DEFAULT 'PENDING_REVIEW',
    "revision_number" INTEGER NOT NULL DEFAULT 1,
    "deleted_at" TIMESTAMPTZ(6),
    CONSTRAINT "news_articles_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "news_articles_category_id_fkey" FOREIGN KEY ("category_id") REFERENCES "news_categories"("id") ON DELETE RESTRICT ON UPDATE CASCADE,
    CONSTRAINT "news_articles_source_id_fkey" FOREIGN KEY ("source_id") REFERENCES "news_sources"("id") ON DELETE RESTRICT ON UPDATE CASCADE
);
CREATE INDEX "news_articles_verification_state_published_at_idx" ON "news_articles"("verification_state", "published_at");

CREATE TABLE "exam_events" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "event_type" TEXT NOT NULL,
    "title" TEXT NOT NULL,
    "starts_at" TIMESTAMPTZ(6) NOT NULL,
    "ends_at" TIMESTAMPTZ(6),
    "is_cancelled" BOOLEAN NOT NULL DEFAULT false,
    CONSTRAINT "exam_events_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "exam_events_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "exam_events_starts_at_idx" ON "exam_events"("starts_at");

CREATE TABLE "results" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "title" TEXT NOT NULL,
    "official_url" TEXT NOT NULL,
    "published_at" TIMESTAMPTZ(6) NOT NULL,
    "verification_state" "VerificationState" NOT NULL DEFAULT 'PENDING_REVIEW',
    CONSTRAINT "results_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "results_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "results_recruitment_id_idx" ON "results"("recruitment_id");

CREATE TABLE "answer_keys" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "title" TEXT NOT NULL,
    "official_url" TEXT NOT NULL,
    "published_at" TIMESTAMPTZ(6) NOT NULL,
    "verification_state" "VerificationState" NOT NULL DEFAULT 'PENDING_REVIEW',
    CONSTRAINT "answer_keys_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "answer_keys_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "answer_keys_recruitment_id_idx" ON "answer_keys"("recruitment_id");

CREATE TABLE "cutoff_records" (
    "id" TEXT NOT NULL,
    "recruitment_id" TEXT NOT NULL,
    "category_code" TEXT NOT NULL,
    "cutoff_score" DOUBLE PRECISION NOT NULL,
    "max_score" DOUBLE PRECISION,
    "stage_name" TEXT NOT NULL,
    CONSTRAINT "cutoff_records_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "cutoff_records_recruitment_id_fkey" FOREIGN KEY ("recruitment_id") REFERENCES "recruitments"("id") ON DELETE CASCADE ON UPDATE CASCADE
);
CREATE INDEX "cutoff_records_recruitment_id_idx" ON "cutoff_records"("recruitment_id");

CREATE TABLE "translations" (
    "id" TEXT NOT NULL,
    "entity_type" TEXT NOT NULL,
    "entity_id" TEXT NOT NULL,
    "field_name" TEXT NOT NULL,
    "language_code" TEXT NOT NULL,
    "translated_text" TEXT NOT NULL,
    "is_machine_translated" BOOLEAN NOT NULL DEFAULT true,
    "human_reviewed_by" TEXT,
    "updated_at" TIMESTAMPTZ(6) NOT NULL,
    CONSTRAINT "translations_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "translations_entity_type_entity_id_field_name_language_code_key" ON "translations"("entity_type", "entity_id", "field_name", "language_code");

CREATE TABLE "content_revisions" (
    "id" TEXT NOT NULL,
    "entity_type" TEXT NOT NULL,
    "entity_id" TEXT NOT NULL,
    "revision" INTEGER NOT NULL,
    "diff_json" JSONB NOT NULL,
    "created_by" TEXT NOT NULL,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "content_revisions_pkey" PRIMARY KEY ("id")
);
CREATE INDEX "content_revisions_entity_type_entity_id_revision_idx" ON "content_revisions"("entity_type", "entity_id", "revision");

CREATE TABLE "admin_audit_logs" (
    "id" TEXT NOT NULL,
    "admin_id" TEXT NOT NULL,
    "action" TEXT NOT NULL,
    "entity_type" TEXT NOT NULL,
    "entity_id" TEXT NOT NULL,
    "metadata" JSONB,
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT "admin_audit_logs_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "admin_audit_logs_admin_id_fkey" FOREIGN KEY ("admin_id") REFERENCES "admin_users"("id") ON DELETE RESTRICT ON UPDATE CASCADE
);
CREATE INDEX "admin_audit_logs_admin_id_created_at_idx" ON "admin_audit_logs"("admin_id", "created_at");

CREATE TABLE "advertisement_settings" (
    "id" TEXT NOT NULL,
    "platform" TEXT NOT NULL,
    "placement_key" TEXT NOT NULL,
    "enabled" BOOLEAN NOT NULL DEFAULT false,
    "test_mode" BOOLEAN NOT NULL DEFAULT true,
    "frequency_cap_hr" INTEGER NOT NULL DEFAULT 4,
    "updated_at" TIMESTAMPTZ(6) NOT NULL,
    CONSTRAINT "advertisement_settings_pkey" PRIMARY KEY ("id")
);
CREATE UNIQUE INDEX "advertisement_settings_placement_key_key" ON "advertisement_settings"("placement_key");

CREATE TABLE "advertisement_campaigns" (
    "id" TEXT NOT NULL,
    "name" TEXT NOT NULL,
    "platform" TEXT NOT NULL,
    "status" TEXT NOT NULL,
    "starts_at" TIMESTAMPTZ(6) NOT NULL,
    "ends_at" TIMESTAMPTZ(6) NOT NULL,
    CONSTRAINT "advertisement_campaigns_pkey" PRIMARY KEY ("id")
);

CREATE TABLE "feature_flags" (
    "key" TEXT NOT NULL,
    "enabled" BOOLEAN NOT NULL DEFAULT false,
    "description" TEXT,
    "updated_at" TIMESTAMPTZ(6) NOT NULL,
    CONSTRAINT "feature_flags_pkey" PRIMARY KEY ("key")
);

CREATE TABLE "app_configurations" (
    "key" TEXT NOT NULL,
    "value_json" JSONB NOT NULL,
    "updated_at" TIMESTAMPTZ(6) NOT NULL,
    CONSTRAINT "app_configurations_pkey" PRIMARY KEY ("key")
);

CREATE TABLE "support_tickets" (
    "id" TEXT NOT NULL,
    "user_id" TEXT,
    "email" TEXT NOT NULL,
    "subject" TEXT NOT NULL,
    "message" TEXT NOT NULL,
    "status" TEXT NOT NULL DEFAULT 'OPEN',
    "created_at" TIMESTAMPTZ(6) NOT NULL DEFAULT CURRENT_TIMESTAMP,
    "updated_at" TIMESTAMPTZ(6) NOT NULL,
    CONSTRAINT "support_tickets_pkey" PRIMARY KEY ("id"),
    CONSTRAINT "support_tickets_user_id_fkey" FOREIGN KEY ("user_id") REFERENCES "users"("id") ON DELETE SET NULL ON UPDATE CASCADE
);
CREATE INDEX "support_tickets_status_idx" ON "support_tickets"("status");
