-- JobConnect initial schema. All UUID values are supplied by the Java application.
-- This migration is intentionally not executed against Supabase by this change.

CREATE TABLE roles (
    id SMALLINT NOT NULL,
    code VARCHAR(30) NOT NULL,
    name VARCHAR(80) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_roles PRIMARY KEY (id),
    CONSTRAINT uk_roles_code UNIQUE (code)
);

CREATE TABLE users (
    id UUID NOT NULL,
    role_id SMALLINT NOT NULL,
    email VARCHAR(320) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    token_version INTEGER NOT NULL DEFAULT 0,
    email_verified_at TIMESTAMPTZ,
    last_login_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT fk_users_role FOREIGN KEY (role_id) REFERENCES roles (id)
);

CREATE TABLE candidate_profiles (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    full_name VARCHAR(150) NOT NULL,
    phone VARCHAR(30),
    headline VARCHAR(200),
    bio TEXT,
    location VARCHAR(200),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_candidate_profiles PRIMARY KEY (id),
    CONSTRAINT uk_candidate_profiles_user_id UNIQUE (user_id),
    CONSTRAINT fk_candidate_profiles_user FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE TABLE employer_profiles (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    full_name VARCHAR(150) NOT NULL,
    phone VARCHAR(30),
    job_title VARCHAR(150),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_employer_profiles PRIMARY KEY (id),
    CONSTRAINT uk_employer_profiles_user_id UNIQUE (user_id),
    CONSTRAINT fk_employer_profiles_user FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE TABLE companies (
    id UUID NOT NULL,
    owner_id UUID NOT NULL,
    name VARCHAR(200) NOT NULL,
    description TEXT,
    website VARCHAR(2048),
    industry VARCHAR(150),
    size VARCHAR(50),
    address VARCHAR(300),
    logo_url VARCHAR(2048),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_companies PRIMARY KEY (id),
    CONSTRAINT uk_companies_owner_id UNIQUE (owner_id),
    CONSTRAINT fk_companies_owner FOREIGN KEY (owner_id) REFERENCES users (id)
);

CREATE TABLE categories (
    id UUID NOT NULL,
    name VARCHAR(120) NOT NULL,
    description TEXT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_categories PRIMARY KEY (id),
    CONSTRAINT uk_categories_name UNIQUE (name)
);

CREATE TABLE skills (
    id UUID NOT NULL,
    name VARCHAR(100) NOT NULL,
    description TEXT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_skills PRIMARY KEY (id),
    CONSTRAINT uk_skills_name UNIQUE (name)
);

CREATE TABLE jobs (
    id UUID NOT NULL,
    company_id UUID NOT NULL,
    created_by UUID NOT NULL,
    category_id UUID NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT NOT NULL,
    requirements TEXT,
    benefits TEXT,
    employment_type VARCHAR(30) NOT NULL,
    workplace_type VARCHAR(30) NOT NULL,
    location VARCHAR(200),
    salary_min NUMERIC(14, 2),
    salary_max NUMERIC(14, 2),
    currency CHAR(3),
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    published_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_jobs PRIMARY KEY (id),
    CONSTRAINT fk_jobs_company FOREIGN KEY (company_id) REFERENCES companies (id),
    CONSTRAINT fk_jobs_created_by FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT fk_jobs_category FOREIGN KEY (category_id) REFERENCES categories (id),
    CONSTRAINT ck_jobs_status CHECK (status IN ('OPEN', 'CLOSED', 'HIDDEN')),
    CONSTRAINT ck_jobs_salary_min_nonnegative CHECK (salary_min IS NULL OR salary_min >= 0),
    CONSTRAINT ck_jobs_salary_max_nonnegative CHECK (salary_max IS NULL OR salary_max >= 0),
    CONSTRAINT ck_jobs_salary_range CHECK (salary_min IS NULL OR salary_max IS NULL OR salary_min <= salary_max)
);

CREATE TABLE job_skills (
    job_id UUID NOT NULL,
    skill_id UUID NOT NULL,
    CONSTRAINT pk_job_skills PRIMARY KEY (job_id, skill_id),
    CONSTRAINT fk_job_skills_job FOREIGN KEY (job_id) REFERENCES jobs (id),
    CONSTRAINT fk_job_skills_skill FOREIGN KEY (skill_id) REFERENCES skills (id)
);

CREATE TABLE candidate_skills (
    candidate_id UUID NOT NULL,
    skill_id UUID NOT NULL,
    proficiency VARCHAR(30),
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_candidate_skills PRIMARY KEY (candidate_id, skill_id),
    CONSTRAINT fk_candidate_skills_candidate FOREIGN KEY (candidate_id) REFERENCES candidate_profiles (id),
    CONSTRAINT fk_candidate_skills_skill FOREIGN KEY (skill_id) REFERENCES skills (id)
);

CREATE TABLE resumes (
    id UUID NOT NULL,
    candidate_id UUID NOT NULL,
    title VARCHAR(150) NOT NULL,
    storage_key VARCHAR(1024) NOT NULL,
    original_filename VARCHAR(255) NOT NULL,
    content_type VARCHAR(120) NOT NULL,
    file_size_bytes BIGINT NOT NULL,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_resumes PRIMARY KEY (id),
    CONSTRAINT uk_resumes_storage_key UNIQUE (storage_key),
    CONSTRAINT fk_resumes_candidate FOREIGN KEY (candidate_id) REFERENCES candidate_profiles (id),
    CONSTRAINT ck_resumes_file_size_positive CHECK (file_size_bytes > 0)
);

CREATE TABLE applications (
    id UUID NOT NULL,
    candidate_id UUID NOT NULL,
    job_id UUID NOT NULL,
    resume_id UUID NOT NULL,
    cover_letter TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    applied_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_applications PRIMARY KEY (id),
    CONSTRAINT uk_applications_candidate_job UNIQUE (candidate_id, job_id),
    CONSTRAINT fk_applications_candidate FOREIGN KEY (candidate_id) REFERENCES candidate_profiles (id),
    CONSTRAINT fk_applications_job FOREIGN KEY (job_id) REFERENCES jobs (id),
    CONSTRAINT fk_applications_resume_restrict FOREIGN KEY (resume_id) REFERENCES resumes (id) ON DELETE RESTRICT,
    CONSTRAINT ck_applications_status CHECK (status IN ('PENDING', 'REVIEWING', 'ACCEPTED', 'REJECTED', 'WITHDRAWN'))
);

CREATE TABLE saved_jobs (
    id UUID NOT NULL,
    candidate_id UUID NOT NULL,
    job_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_saved_jobs PRIMARY KEY (id),
    CONSTRAINT uk_saved_jobs_candidate_job UNIQUE (candidate_id, job_id),
    CONSTRAINT fk_saved_jobs_candidate FOREIGN KEY (candidate_id) REFERENCES candidate_profiles (id),
    CONSTRAINT fk_saved_jobs_job FOREIGN KEY (job_id) REFERENCES jobs (id)
);

CREATE TABLE notifications (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    type VARCHAR(50) NOT NULL,
    title VARCHAR(200) NOT NULL,
    body TEXT NOT NULL,
    resource_type VARCHAR(50),
    resource_id UUID,
    read_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT pk_notifications PRIMARY KEY (id),
    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users (id)
);

CREATE TABLE refresh_tokens (
    id UUID NOT NULL,
    user_id UUID NOT NULL,
    token_hash VARCHAR(255) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    user_agent VARCHAR(500),
    ip_address INET,
    CONSTRAINT pk_refresh_tokens PRIMARY KEY (id),
    CONSTRAINT uk_refresh_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES users (id)
);

-- Secondary and foreign-key indexes.
CREATE INDEX idx_users_role_id ON users (role_id);
CREATE INDEX idx_jobs_created_by ON jobs (created_by);
CREATE INDEX idx_jobs_status_expires_published ON jobs (status, expires_at, published_at DESC);
CREATE INDEX idx_jobs_category_status_published ON jobs (category_id, status, published_at DESC);
CREATE INDEX idx_jobs_company_status_published ON jobs (company_id, status, published_at DESC);
CREATE INDEX idx_job_skills_skill_id ON job_skills (skill_id);
CREATE INDEX idx_candidate_skills_skill_id ON candidate_skills (skill_id);
CREATE INDEX idx_resumes_candidate_id ON resumes (candidate_id);
CREATE UNIQUE INDEX uq_resumes_one_default_per_candidate ON resumes (candidate_id) WHERE is_default = TRUE;
CREATE INDEX idx_applications_job_status_applied ON applications (job_id, status, applied_at DESC);
CREATE INDEX idx_applications_candidate_applied ON applications (candidate_id, applied_at DESC);
CREATE INDEX idx_applications_resume_id ON applications (resume_id);
CREATE INDEX idx_saved_jobs_candidate_created ON saved_jobs (candidate_id, created_at DESC);
CREATE INDEX idx_saved_jobs_job_id ON saved_jobs (job_id);
CREATE INDEX idx_notifications_user_created ON notifications (user_id, created_at DESC);
CREATE INDEX idx_notifications_user_unread_created ON notifications (user_id, created_at DESC) WHERE read_at IS NULL;
CREATE INDEX idx_refresh_tokens_user_id ON refresh_tokens (user_id);

INSERT INTO roles (id, code, name, created_at) VALUES
    (1, 'CANDIDATE', 'CANDIDATE', CURRENT_TIMESTAMP),
    (2, 'EMPLOYER', 'EMPLOYER', CURRENT_TIMESTAMP),
    (3, 'ADMIN', 'ADMIN', CURRENT_TIMESTAMP);
