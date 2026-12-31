# JobConnect localhost validation

Validation date: 2026-12-25. Java 17 / Spring Boot 3.5.16 retained.

## Environment boundaries

- The configured Supabase PostgreSQL database was used only for startup validation and read-only API smoke checks.
- All registration, company/job creation, account locking and other business writes were executed against an automatically started **isolated native PostgreSQL 14.22 instance** on a loopback port.
- The isolated schema was generated from JPA mappings; Flyway was disabled. A test-only partial unique CV index reproduced the default-CV rule. This is not a replay or validation of V1 migration execution.
- Browser tests used Chrome headless and Vite on port 5174. An API fixture ID check aborts writes if the Vite proxy does not point to the isolated backend.
- CV integration used the actual private Supabase `resumes` bucket. Only unique test objects were uploaded; tracked objects were removed during test teardown. The standalone Storage test also verified that its deleted object was no longer listed.
- No SMTP messages were sent. Deployment, Docker and CI/CD were not used.

## Observed results

The complete opt-in Maven suite passed **62 JUnit tests, zero failures/errors/skips**, including one isolated system test containing **25 workflow checks**. Those 25 checks are assertions inside the system test, not 25 additional JUnit tests.

| Area | Status | Evidence / exercised scope |
| --- | --- | --- |
| Guest | PASS | Browser keyword/location search; job detail, company list/detail |
| Employer registration/profile | PASS | UI registration with automatic login, profile update |
| Employer company | PASS | UI creation/update, actual HTTP requests and isolated DB writes |
| Jobs | PASS | UI publish/edit; OPEN status; omitted skill list preserved; close/hide and rejection of applications to closed jobs |
| Candidate registration/profile/skills | PASS | UI registration/login, profile update and skill selection |
| Private CVs | PASS | UI upload/download, default selection, rename and unreferenced deletion; real Storage round trip validates downloaded bytes and anonymous-access denial |
| Saved jobs / applications | PASS | UI save/unsave and application; duplicate application rejection; referenced CV cannot be deleted |
| Employer application workflow | PASS | UI list/detail/download/review; API acceptance and invalid terminal transition rejection |
| Candidate withdrawal | PASS | UI withdrawal, persisted WITHDRAWN status and terminal-state rejection |
| Admin | PASS | All management list routes; Category/Skill create/update; account lock/unlock; job hiding |
| JWT / refresh / logout | PASS | JWT filter tests plus real HTTP refresh rotation/replay rejection/logout; locked account rejects old access/refresh tokens even after unlock |
| Ownership | PASS | Another Employer cannot read an owned job or download an applicant CV; Candidate role cannot access Admin API |
| Notifications | PASS, limited | Real API list/paging and browser list routes. Notifications may be empty; automatic event delivery and every notification mutation were not proven by this system scenario |
| Browser diagnostics | PASS for tested scenario | No unexpected JavaScript/page errors or API network errors; an initial own-company 404 before creation is expected |
| Responsive layout | PASS, limited | Desktop workflow; mobile homepage overflow check and screenshot. This is not an exhaustive device/browser accessibility audit |
| Swagger | PASS | UI loads, OpenAPI exposes operations with Bearer scheme and module tags; generated record/request schemas and error contracts |
| Backend build | PASS | Maven clean compile |
| Frontend build | PASS with warning | Vite build succeeds; React Router `use client` bundling warnings remain |
| Secret scan | PASS within scope | No configured credentials detected in publishable text files; populated .env and generated directories excluded |

## Fixes and improvements

- Added Springdoc OpenAPI and public localhost Swagger documentation endpoints; API business endpoints retain their authorization rules.
- Fixed selected applicant-list state being lost during a status update; refreshes retain the selected job and reload its applications.
- Fixed dashboard pagination/form state surviving unrelated route changes and added an explicit missing-route view.
- Added an accessible name to the category selector and repaired malformed Vietnamese labels.
- Tightened registration field lengths / BCrypt byte limits, missing application status, missing account-status input and company URL validation.
- Added Hibernate batch fetching to reduce lazy-loading query amplification. This mitigates N+1 risk; it is not a claim of full query-plan or load-test optimization. Open Session in View remains enabled.
- Removed unused imports and the superseded nullable-filter JPQL query; optional job filters use the tested Criteria query.
- Added portable local-launcher cache paths, root Git ignore rules, a credential scan utility, English README and screenshots.

## Remaining limits

- There is no `.git` directory in this workspace. Tracked files, commit history and previously published secrets cannot be audited here; the scan covers publishable working files. No repository was pushed.
- The Admin company functionality follows the current API design: listing/lookup, not unspecified destructive CRUD operations.
- The main Supabase database was not populated with demo/test accounts. Its data may be empty, and interactive Admin login requires an existing authorized Admin account. The isolated system test supplies its own temporary Admin account.
- Not every possible form input, transition ordering, race condition, device, browser or filter combination has been tested. Unit/MVC tests and the system workflow cover the listed scenarios.
- Access/refresh tokens are currently stored in browser localStorage. Production session storage and broader hardening remain outside the localhost portfolio scope.
- Reconciliation scheduling/retry/grace-period rules have unit coverage; this run did not wait 24 hours and then delete historical objects on the live bucket.
- Supabase service credentials and PostgreSQL TLS/access rules remain environment-specific. No credentials are included in documentation or screenshots.

## Demo assessment

The tested implementation is suitable for a **Java Backend Fresher portfolio and a scoped localhost demo**. Present the verified features and explain the transaction/security decisions and the limits above. It should not be described as production-certified or as having exhaustive QA coverage.
