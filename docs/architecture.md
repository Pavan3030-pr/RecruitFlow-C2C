# M2 — Product architecture and implementation contracts

**Status:** design baseline, not implemented. Based on M1 at commit 6c3614ff3367b730056f13bdc3b21ce5a7f35c37. Date: 2026-12-11. Mandatory assessment first; optional blueprint capabilities follow. This specification defines proposed contracts to implement and test in later milestones.

## 1. Architecture decisions

| ADR | Decision | Rationale / alternative |
|---|---|---|
| ADR-01 | Modular monolith: Java 21 LTS, Spring Boot 3.x compatible maintained release, Maven | One backend and transaction boundary; microservices and queues unnecessary for assessment. Pin supported dependency versions in M4; verify on local macOS and Linux CI. |
| ADR-02 | React + TypeScript + Vite, Tailwind, accessible Radix/shadcn components | Separate UI, generated/typed API models, compact enterprise tables. No paid UI dependency. |
| ADR-03 | PostgreSQL, Spring Data JPA, Flyway migrations | Referential integrity, transactional approval, uniqueness and durable event history. No CSV as source of truth. |
| ADR-04 | Backend-for-frontend; same-origin API and cookie session | Keep OAuth tokens away from browser JS. Local Vite proxy routes /api and auth callbacks to backend; production single-origin reverse proxy or Spring static bundle. Separate origins only with explicit allowlist and cookie/CSRF review. |
| ADR-05 | OAuth/OIDC via Spring Security | LinkedIn sign-in is independent of post discovery access. No browser credential capture or scraping. |
| ADR-06 | Provider ports with fail-closed adapters | Synthetic job provider and local outbox always usable; approved source and Gmail test adapters activated only with verified credentials/authorization; never auto-fallback from live. |
| ADR-07 | DB-backed send attempt state; no broker | One approval per immutable draft, uniqueness and transactional claim; outbound call outside transaction; ambiguous outcomes never automatically retried. |
| ADR-08 | Deterministic filtering and template rendering | Explainable inclusion/exclusion; optional LLM only for truthful resume assistance with consent; not required for P0. |
| ADR-09 | Workspace isolation and audit | Every business record scoped by authenticated workspace; composite FK/queries prevent tenant crossover; no untrusted workspace ID from request body. |
| ADR-10 | Cross-platform local Docker Compose deployment first | Backend, frontend, PostgreSQL. Public demo synthetic-only, no real account secrets. No paid service required. |

## 2. System boundaries and component map

```mermaid
flowchart TB
  U[Operator or reviewer] --> UI[React workspace]
  UI --> API[Same-origin Spring REST and security]
  API --> AUTH[Identity and workspace]
  API --> JOB[Discovery and classification]
  API --> CONTACT[Contact review]
  API --> OUT[Template and outreach]
  API --> AUD[Audit and analytics]
  JOB --> SRC[JobSourcePort]
  SRC --> FIX[Synthetic source]
  SRC --> APPROVED[Approved data provider only]
  OUT --> MAIL[DeliveryPort]
  MAIL --> LOCAL[Local test outbox]
  MAIL --> GMAIL[Authorized Gmail test adapter]
  AUTH --> IDP[LinkedIn OIDC or local demo identity]
  AUTH --> DB[(PostgreSQL)]
  JOB --> DB
  CONTACT --> DB
  OUT --> DB
  AUD --> DB
```

Modules use controller → application service → domain policy → repository/port. Controllers do not query the database directly or call providers. Domain policies use injected Clock, pure decisions and typed reason codes. Outbound HTTP limited to preconfigured provider hosts. No module reads another module's private persistence classes; service DTOs are the boundary.

| Module | Responsibility | M1 traceability |
|---|---|---|
| identity | Session, user, workspace membership, demo entry and OIDC | RF-01 |
| discovery | Search, provenance, import and idempotent persistence | RF-02 |
| classification | Freshness, US geography, role/contract and exclusions | RF-03–05 |
| contacts | Explicit permitted application address, review, suppression, dedup | RF-06–07 |
| outreach | Templates, immutable drafts, approvals, test outbox and Gmail test adapter | RF-07–10 |
| audit | Append-only events, mode-aware aggregation and exports | RF-10, RF-16 |
| candidates | Consented profile and resume lifecycle | RF-13–14 (P1) |
| conversations | Thread matching, approved follow-up drafts and reply status | RF-15 (P1) |
| platform | Configuration, health, error model, migrations and integration tests | RF-11–12, RF-17 |

## 3. Primary workflow

```mermaid
sequenceDiagram
  actor O as Operator
  participant UI as React
  participant API as Spring API
  participant P as Authorized or demo source
  participant DB as PostgreSQL
  participant M as Test delivery adapter
  O->>UI: Sign in and select keyword
  UI->>API: POST /api/v1/discovery/runs
  API->>P: Search allowed source
  P-->>API: Posts with provenance
  API->>API: Classify using injected UTC clock
  API->>DB: Upsert posts and append decisions
  API-->>UI: Run counts and status
  O->>UI: Review eligible job and permitted contact
  UI->>API: Approve contact and generate draft
  API->>DB: Persist immutable draft version
  O->>UI: Review exact recipient and body
  UI->>API: Approve version and submit test send
  API->>DB: Atomically claim unique attempt
  API->>M: Deliver approved test message
  M-->>API: Simulated / accepted / failed / unknown
  API->>DB: Record attempt outcome and audit event
  API-->>UI: Truthful result
```

All search, preview and send actions are explicitly initiated. There is no scheduled scraping, automatic unsolicited outreach or bulk delivery endpoint.

### Classification policy

Evaluation order: valid provenance and timestamp → job geography → positive role/contract evidence → exclusion evidence → final decision. Evaluate all evidence and preserve reasons; do not rely on query text alone. UTC time is captured once per run. Eligible interval is [now minus 24h, now]. Unknown or conflicting evidence stays REVIEW, stale/future or confidently irrelevant evidence REJECTED. An explicit C2C + W2 offer is not W2-only. A Java keyword in QA or sales context is not a Java developer role. Contact missing does not change job classification; it blocks outreach. Recheck freshness, current source permission, consent, contact approval and suppression at send time. Use structured authorized metadata first, deterministic text rules on supplied descriptions second; ambiguous natural language needs review. Never allow review to override hard rejection or provider permission.

Keywords accepted: Java Developer, C2C, Bench, Sales, W2, Full-Time, Hotlist. Store requested search keyword separately from classification evidence. Reason codes: STALE, FUTURE_TIMESTAMP, INVALID_TIMESTAMP, US_CONFIRMED, NON_US, LOCATION_UNKNOWN, LOCATION_CONFLICT, JAVA_ROLE, ROLE_MISMATCH, ROLE_UNKNOWN, C2C_ACCEPTED, C2C_UNKNOWN, W2_ONLY, FULL_TIME_ONLY, BENCH_MARKETING, HOTLIST_MARKETING, SALES_ONLY, CONFLICTING_EVIDENCE, SOURCE_UNAUTHORIZED.

## 4. Data model (logical schema; Flyway implementation in M4+)

UUID primary keys unless otherwise noted; TIMESTAMPTZ for instants, NOT NULL by default unless marked optional, UTC storage. Business records include workspace_id and created_at. ENUM-like values represented by constrained text; migration checks enforce allowed values. Foreign keys target (workspace_id,id) on workspace-scoped parents; corresponding unique indexes required. Mutable entities include version (optimistic locking) and updated_at.

| Table | Principal columns and constraints |
|---|---|
| workspaces | id, name, mode DEMO or AUTHORIZED_TEST, created_at; mode immutable after creation |
| users | id, issuer, subject, display_name, created_at; UNIQUE(issuer,subject); identity based on subject, never email alone |
| memberships | workspace_id, user_id, role OWNER/OPERATOR/REVIEWER; composite PK; FK both |
| provider_connections | workspace_id,id, provider, scope_summary, connection_state, credential_ref optional, authorized_at optional, expires_at optional; UNIQUE(workspace_id,provider); encrypted secret store reference only |
| discovery_runs | workspace_id,id, actor_id, source, query, clock_at, status RUNNING/COMPLETED/PARTIAL/FAILED, error_code optional, completed_at optional; result counts derived from run_posts |
| jobs | workspace_id,id, source, external_id, source_url optional, title, description, published_at optional, country optional, region optional, contract_evidence, classification, reason_codes, source_mode, last_seen_at, version; UNIQUE(workspace_id,source,external_id); imported time separate |
| run_posts | workspace_id,run_id,job_id, decision_snapshot, reasons_snapshot, observed_at; PK(workspace_id,run_id,job_id) |
| contacts | workspace_id,id, display_name optional, email_original, email_key, review_state PENDING/APPROVED/REJECTED, version; UNIQUE(workspace_id,email_key); trimmed/case-insensitive policy conservative; never infer addresses |
| job_contacts | workspace_id,job_id,contact_id, provenance, permitted_use, reviewed_by optional, reviewed_at optional, review_state, version; PK(workspace_id,job_id,contact_id); approval is per job/contact, not global alone |
| suppressions | workspace_id,email_key, reason, created_by, created_at; PK(workspace_id,email_key); all workspace sends respect suppression |
| candidates | workspace_id,id, display_name, profile_summary, consent_state, consent_at optional, revoked_at optional, is_synthetic, version; P0 one synthetic candidate; P1 multi-candidate management |
| resumes | workspace_id,id,candidate_id, storage_key, media_type, size_bytes, sha256, consent_state, created_at; P1; private storage only |
| templates | workspace_id,id,name, revision, subject, body, is_demo, created_by; unique(workspace_id,name,revision); immutable revision rows |
| drafts | workspace_id,id, job_id,contact_id,candidate_id,template_id, current_revision, state, version; parent FKs; job/contact pair FK to job_contacts |
| draft_revisions | workspace_id,draft_id, revision, recipient_snapshot, subject_snapshot, body_snapshot, candidate_snapshot, template_revision, content_sha256, created_by, created_at; PK(workspace_id,draft_id,revision); immutable |
| approvals | workspace_id,id,draft_id,revision, content_sha256, actor_id, approved_at, revoked_at optional; FK draft_revisions; one active approval per draft revision using partial unique index |
| send_attempts | workspace_id,id,job_id,contact_id,candidate_id,draft_id,revision,approval_id,mode, idempotency_key, request_hash, state, provider_message_id optional, provider_thread_id optional, error_code optional, claimed_at, finished_at optional; UNIQUE(workspace_id,idempotency_key); UNIQUE(workspace_id,candidate_id,job_id,contact_id,mode); composite FKs to scoped rows and approved revision; application must check snapshot association and hash |
| conversation_events | workspace_id,id,send_attempt_id,provider_event_id,event_type,occurred_at; P1; unique provider event per workspace |
| audit_events | workspace_id,id,actor_id optional, action, resource_type, resource_id optional, outcome, reason_code optional, trace_id, occurred_at, mode; no tokens, body, resume or raw contact data; application role insert/read only |

Relationships: workspace 1:N memberships, jobs, contacts, candidates, templates; run M:N jobs; jobs M:N contacts; candidate/job/contact 1:N drafts; draft 1:N immutable revisions; revision 1:N approval history (one active); unique candidate/job/contact/mode send attempt; attempt 1:N conversation events. P0 synthetic candidate and resume-free draft; P1 adds uploads and tailoring.

Indexes: jobs(workspace_id,classification,published_at DESC,id); jobs(workspace_id,published_at DESC,id); discovery_runs(workspace_id,created_at DESC); job_contacts(workspace_id,review_state,job_id); audit_events(workspace_id,occurred_at DESC,id); send_attempts(workspace_id,state,claimed_at); candidates(workspace_id,consent_state). Explicit index all referencing FK paths needed for lookup/deletion. Restrict delete for referenced approval/send evidence; redact/anonymize contact/candidate snapshots under approved retention and keep minimal non-personal audit evidence. Purge synthetic demo data on workspace expiry (proposed 30 days); production retention not approved. M4 must test constraints against real PostgreSQL, not only H2.

## 5. API contract v1

Base /api/v1; JSON UTF-8; UUID strings; RFC3339 UTC timestamp strings. All protected operations derive workspace from session; never trust actor/workspace supplied in JSON. OWNER can configure integrations and templates; OPERATOR can search/review/approve authorized test messages; REVIEWER read-only except isolated synthetic demo workspace provisioned with operator capability explicitly. No real-mode grants through demo login. Read pagination default 25, max 100, opaque cursor based on deterministic sort and filter signature. Mutation responses include resource version; stale If-Match/version returns 409. Requests with malformed IDs or unknown fields rejected. Search input max 120 chars; page/result limit bounded (default 50 max 100 per run), provider deadline bounded; text limits and body size enforced. Never fetch user-supplied arbitrary links.

| Method and path | Request / filters | Success response | Access |
|---|---|---|---|
| GET /health | none | 200 minimal status, no secrets | public |
| GET /session | none | 200 user, role, workspaceMode, capabilities, CSRF bootstrap info | authenticated |
| POST /auth/demo | explicit demo action + CSRF | 200 isolated synthetic session, rotated cookie | local/demo-enabled only |
| GET /oauth2/authorization/linkedin | Spring Security standard redirect (root, not API prefix) | 302 authorization | enabled only |
| GET /login/oauth2/code/linkedin | provider callback (root) | 302 to app on verified state/nonce | provider flow |
| POST /auth/logout | CSRF | 204 session invalidated | authenticated |
| GET /integrations | none | 200 provider capability flags and status, no secrets | authenticated |
| POST /discovery/runs | source, keyword, limit; explicit source mode | 201 run id, status, clockAt, counts | operator+ |
| GET /discovery/runs/{id} | none | 200 run details incl partial/error | authenticated |
| GET /jobs | decision, keyword, cursor, limit | 200 paginated jobs with provenance/reasons | authenticated |
| GET /jobs/{id} | none | 200 job and permitted contact review status | authenticated |
| GET /contacts | reviewState, jobId, cursor | 200 paginated contacts and provenance | authenticated |
| POST /jobs/{id}/contacts/{contactId}/review | decision, version, reason | 200 updated association | operator+ |
| PUT /suppressions/{contactId} | reason | 200 suppression state (idempotent) | operator+ |
| GET /templates | none | 200 versions | authenticated |
| POST /templates | name, subject, body, expectedRevision optional | 201 immutable revision | owner |
| GET /candidates | cursor | 200 authorized candidate summaries | authenticated |
| POST /drafts | jobId, contactId, candidateId, templateId | 201 draft snapshot, revision, contentHash, state | operator+ |
| GET /drafts/{id} | none | 200 current exact preview | authenticated |
| PUT /drafts/{id} | expectedVersion, subject, body | 200 new revision, previous approval revoked | operator+ |
| POST /drafts/{id}/approve | revision, contentHash, version | 201 approval id, immutable revision | operator+ |
| POST /drafts/{id}/send | approvalId, revision; Idempotency-Key header required | 201 attempt outcome or 202 in progress; replay 200/202 same attempt | operator+ |
| GET /outreach/attempts | mode, state, cursor | 200 attempt history | authenticated |
| GET /outreach/attempts/{id} | none | 200 attempt outcome (unknown requires manual reconciliation) | authenticated |
| GET /analytics/summary | mode, date range | 200 derived counts with asOf | authenticated |
| GET /audit | action, resourceType, cursor | 200 redacted audit page | owner/reviewer |
| GET /exports/jobs.csv | filters; safe export | 200 text/csv | owner/operator |
| POST /candidates | P1 consented profile | 201 candidate | operator+ (P1) |
| POST /candidates/{id}/resumes | P1 multipart validated upload | 201 resume metadata | operator+ (P1) |
| POST /drafts/{id}/follow-up | P1 eligible thread reference | 201 new review draft | operator+ (P1) |
| POST /conversations/sync | P1 authorized account | 200 sync results | operator+ (P1) |

Paths in table relative to /api/v1 except explicitly root callbacks. operator+ means OWNER or OPERATOR, not global privilege. Reviewer read access limited to assigned workspace and redacted views; candidate resume data not visible to reviewer. Use 401 anonymous, 403 insufficient role or CSRF, 404 absent or cross-workspace resource, 409 state/duplicate/idempotency conflict, 422 valid JSON but invalid domain transition, 429 bounded rate limit with Retry-After, 502/503 unavailable integration; no stack traces. Spring RFC 9457 problem details with extension code, traceId, fieldErrors optional. Provider failure on a recorded discovery run returns persisted FAILED/PARTIAL resource, not invented success; if run cannot be created return problem response. Auth callback errors return safe UI route without tokens. OpenAPI implementation/generated spec in M4/M23; this is the baseline contract.

### Representative JSON (synthetic)

POST /api/v1/discovery/runs
```json
{"source":"DEMO","keyword":"Java Developer","limit":50}
```
201 response:
```json
{"id":"00000000-0000-4000-8000-000000000001","status":"COMPLETED","source":"DEMO","clockAt":"2026-12-11T03:00:00Z","counts":{"processed":6,"eligible":2,"review":1,"rejected":3}}
```
GET /api/v1/jobs response item:
```json
{"id":"00000000-0000-4000-8000-000000000002","title":"Java Developer","source":"DEMO","publishedAt":"2026-12-11T02:00:00Z","country":"US","contractTypes":["C2C"],"decision":"ELIGIBLE","reasons":["US_CONFIRMED","JAVA_ROLE","C2C_ACCEPTED"],"contactState":"PENDING"}
```
Page envelope: {"items":[],"nextCursor":null,"asOf":"2026-12-11T03:00:00Z"}.
POST /drafts/{id}/approve: {"revision":2,"contentHash":"<SHA-256 of canonical immutable revision>","version":3}.
Send body: {"approvalId":"00000000-0000-4000-8000-000000000003","revision":2}; header Idempotency-Key: unique UUID. Result state SIMULATED for local outbox, PROVIDER_ACCEPTED only when authorized Gmail API acknowledges.
Problem response: {"type":"about:blank","title":"State conflict","status":409,"detail":"Draft revision has changed.","code":"STALE_APPROVAL","traceId":"example-trace"}. No live PII in examples.

## 6. State machines and concurrency

Run: RUNNING → COMPLETED | PARTIAL | FAILED; terminal counts derived from run snapshots; re-run new ID. Job: ELIGIBLE | REVIEW | REJECTED recomputed at discovery and rechecked at send; reasons immutable per run. Association: PENDING → APPROVED | REJECTED; change invalidates dependent approval; suppression always wins.

Draft: DRAFT → APPROVED → SUBMITTED; edit APPROVED → DRAFT with new immutable revision, never edit submitted snapshot. Approval hash covers exact recipient, subject, body, candidate and template revision, with canonical UTF-8 serialization and SHA-256. An approval for another draft or workspace cannot authorize submission.

Attempt: CLAIMED → SIMULATED | PROVIDER_ACCEPTED | FAILED | UNKNOWN. SIMULATED means no external transmission; PROVIDER_ACCEPTED does not mean inbox delivery; FAILED only known non-acceptance; UNKNOWN for uncertain call, crash after claim or timeout. No automated send retry; operator reconciles provider evidence. P0 deliberately disallows second attempts for same candidate/job/contact/mode even after failure; future explicit recovery workflow requires separate design and audit. Mode immutable; synthetic contact addresses use reserved example.invalid domain and cannot be passed to external adapter. Authorized-test mode only sends to a verified allowlisted test recipient, never a harvested third-party address. Live recruiting dispatch is out of scope until permissions and employer terms verified.

Send transaction A: lock scoped draft, candidate, job/contact association and workspace suppression coordination row (workspace row for P0); check mode, eligibility, consent, no suppression, exact hash, approval active, candidate/job/contact uniqueness and idempotency request hash; create CLAIMED attempt + submit draft + audit in one commit. Transaction B: call provider outside DB transaction with timeout, then record outcome + audit atomically. A worker crash leaves CLAIMED until reconciliation marks UNKNOWN. Suppression and revocation mutations take same workspace coordination lock; after claim, cancellation is not guaranteed, so UI discloses in-flight status. Recheck suppression immediately before external call; never promise recall. Same idempotency key+hash returns existing attempt; different hash 409; unique tuple conflict returns prior result or 409, no new dispatch. Rate cap proposed 10 authorized tests per workspace per UTC day, 1 in-flight; enforce in claim transaction. Local synthetic outbox uses same guard without external traffic.

## 7. Integration ports

- JobSourcePort.search(SearchRequest) → SourceResult(records, source, status, errors). DemoSource deterministic fixture timestamps relative to injected Clock; approved provider adapter only after documented access contract. Required provenance externalId, sourceMode, sourceUrl if supplied, actual published timestamp if known, title, description and permitted contact fields if supplied. Unknown fields are not fabricated. No scraping, password login, profile/email guessing or access bypass. Bound response size, timeout, retries only for safe reads with provider-approved rate limits.
- IdentityPort via Spring Security OIDC; use approved LinkedIn app credentials, issuer/audience/state/nonce validation and account subject, separate job source entitlement. Demo sessions explicitly synthetic, isolated and unavailable in authorized production configuration. Session fixation protection, 30 min inactivity proposed, server-side logout.
- DeliveryPort.deliver(ApprovedMessage, AttemptId) → SIMULATED / PROVIDER_ACCEPTED / FAILED / UNKNOWN plus provider references when supplied. Local adapter writes test outbox/audit. Gmail OAuth least privilege gmail.send, not broad mailbox scope; P1 reply sync separate consent. Encrypted token storage or configured secret reference; no token logs. Explicit allowlist and disabled-by-default external delivery. No automatic third-party emails.
- Optional P1 ResumeAssistPort matches verified skills only and requires candidate approval; no raw resumes to external model without consent; deterministic fallback, no paid model. ConversationPort reads only authorized thread metadata, replies suppress follow-up; no auto-send.

## 8. Security and failure handling

| Threat | Design control | Planned verification |
|---|---|---|
| CSRF/session theft/OIDC replay | Same-origin HttpOnly Secure SameSite=Lax session in HTTPS, CSRF token for mutation, rotate session, validate state/nonce | AT-01, AT-11 |
| Tenant leakage/IDOR | Role and membership checks on every protected route, composite FKs, scoped queries; 404 on foreign IDs | AT-11 |
| SQL injection/XSS/CSV injection | Parameter binding, plain-text rendering, validated sort allowlist, formula-prefix neutralization and quoted CSV | AT-11 |
| SSRF/provider misuse | Fixed provider endpoints, no URL fetch from job data, bounded sizes/timeouts, no auth bypass | AT-10 |
| Duplicate or unintended dispatch | Explicit approval, immutable hash, unique tuple, suppression/consent, transaction locks, test allowlist and rate limit | AT-08–10 |
| Secret/PII leakage | Env/secret store, encrypted credentials, redacted structured logs, no PII in public demo, retention and access controls | AT-11, AT-14 |
| Incorrect classification | Injected clock, structured evidence, reason codes, review state and no auto-outreach | AT-02–06 |
| Partial outage | Source-mode visible, no hidden fallback, retry safe reads only, terminal attempt states and correlation IDs | AT-10, AT-12 |
| Malicious upload (P1) | Size/type/magic checks, private storage, random keys, malware scanning before processing, consent | AT-15 |

CORS same-origin default; local proxy avoids permissive CORS. Security headers CSP, frame-ancestors, nosniff, referrer policy; HSTS only HTTPS production. No secrets in source; logs structured with traceId, actor reference, status and timings only. Credentials never passed to frontend. Public health only liveness; readiness internal. No wildcard CORS credentials. Rate-limit authentication and search; deny by default. Dependency scanning, secret scanning and CI gates M19–M22. Retention policy requires employer confirmation before real data.

## 9. Frontend information architecture (M3 visual design follows)

| Route | Purpose / core states |
|---|---|
| /login | Demo entry and authorized sign-in status; consent denied/error |
| /overview | Real derived counts, mode banner, recent runs and test outcomes |
| /jobs | Keyword controls, decisions, search status, sortable/filterable data table |
| /jobs/:id | Provenance, classification reasons, permitted contact review |
| /contacts | Review queue, suppression and duplicate visibility |
| /outreach | Draft editor, exact preview, approval and per-message test submission; UNKNOWN distinct |
| /templates | Versioned templates and demo label |
| /activity | Audit timeline and attempt history |
| /settings | Integration capability status, workspace mode and safe configuration |
| /candidates, /reports | P1 management and analytics extensions |

Use React Router and typed API client; query cache invalidated after mutations, no optimistic "sent" status, loading/empty/error/permission states explicit. Keep table controls keyboard accessible. Mobile uses compact list/detail views and accessible dialogs. Figma/MagicPath optional; warm ivory/charcoal/bronze visual design in M3. UI cannot bypass server rules.

## 10. Proposed repository layout

```text
README.md
docs/
  architecture.md
  design/                 # M3 design tokens and flows
  verification/           # executed evidence only
backend/
  pom.xml
  src/main/java/com/recruitflow/
    identity/
    discovery/
    classification/
    contacts/
    outreach/
    candidates/
    conversations/
    audit/
    platform/
  src/main/resources/
    application.yml
    db/migration/
  src/test/java/com/recruitflow/
frontend/
  package.json
  src/
    app/
    components/
    features/
    lib/api/
    styles/
  tests/
compose.yaml
.env.example
.gitignore
.github/workflows/ci.yml
```

This is a target directory layout, not files that currently exist. M4 initializes skeleton and pins dependencies. Proposed env keys: APP_MODE=DEMO, APP_BASE_URL, DB_URL, DB_USER, DB_PASSWORD, LINKEDIN_CLIENT_ID/SECRET, GMAIL_CLIENT_ID/SECRET, GMAIL_TEST_RECIPIENT, ENABLE_EXTERNAL_TEST_DELIVERY=false. Secret values never committed; startup rejects inconsistent mode/credential configuration rather than silently switching modes. Local ports proposed backend 8080, frontend 5173, DB host 5433 (avoid existing 5432 conflict); DB port not published in production. Local HTTP cookies explicitly dev-only; HTTPS required outside local dev.

## 11. Verification strategy and release gate

- Unit: fixed-clock boundaries, classification evidence, contact/email validation, template rendering, canonical hash, state transitions.
- Integration: Testcontainers PostgreSQL, Flyway schema, composite FK and uniqueness, parallel duplicate claim and idempotency conflict, workspace isolation, CSRF/auth, suppression/revocation, mock OIDC/provider errors.
- API contract: request/response validation, statuses, pagination, mode segregation and redacted errors. P0 routes documented and implemented or visibly disabled when permission absent.
- UI: Playwright synthetic walkthrough: login → search → filter → review → preview → approve → simulated result; negative cases no send, error/empty states; 360/768/1440 widths.
- Performance: 1,000 fixtures and 100 warmed filter requests, p95 <500 ms local target; report actual hardware, environment and outcomes.
- CI: backend test, frontend lint/typecheck/build, integration/E2E when environment supports; scan dependencies and secrets; record commit and exact commands.
- Demo release: fresh clone, no paid credentials, synthetic-only results, clearly labeled simulated messages, no live claims. Live assessment remains blocked on approved data API, real credentials, employer template, employer acceptance and verified live tests. See RF-01–17 / NFR-01–10 / AT-01–15 in M1.

### M2 traceability checklist

| M1 group | Architectural coverage |
|---|---|
| RF-01 | Identity/OIDC, session, roles, integration capability |
| RF-02–05 | Source port, jobs/runs, classification rules, UTC boundary |
| RF-06–07 | Contacts/job association, suppression, constraints and idempotency |
| RF-08–10 | Templates, immutable drafts, approval/attempt machine, audit |
| RF-11–12 | Frontend routes, UI states, demo gate and verification plan |
| RF-13–15 | Candidate/resume/conversation boundaries (P1) |
| RF-16–17 | Derived analytics, export, local deployment and CI |
| NFR-01–06 | Security, scoped schema, retention, provider and dispatch controls |
| NFR-07–10 | Frontend constraints, performance targets, testing and no paid dependency |
| AT-01–15 | Planned unit/integration/API/UI/negative tests; no execution claimed |

### Open decisions and limitations

Employer's Python/SMTP/Windows blueprint is not literally reproduced: Spring Boot, OAuth/Gmail API and cross-platform local architecture are proposed alternatives. Employer approval of demo-only discovery, exact filtering interpretation, official template, walkthrough video and stipend remains unconfirmed. Authorized LinkedIn post search is not granted by login alone; an approved source must be separately supplied. Gmail account credentials and explicit test recipient unavailable. P0 does not implement external recruiter dispatch. Retention, rate caps, session duration, versions and deployment ports are proposed engineering choices to validate in M4/M19. MagicPath zero credits; Figma/custom design fallback. No code, migration, API, deployment or runtime tests created at M2. Proceed to M3 design only after GitHub readback; do not claim live assessment coverage from design documents.

M2 gate: architecture decisions, module/sequence diagrams, relational schema and constraints, API contract, state/concurrency model, integration modes, threat controls, repository layout, UI route map, M1 traceability and implementation test plan are present. Readback verifies artifact integrity; implementation verification remains deferred.
