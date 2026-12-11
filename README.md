# RecruitFlow C2C

Recruitment operations workspace for discovering relevant US Java C2C opportunities from authorized data, reviewing application contacts and preparing accountable outreach.

**Status:** M1 requirements baseline only. No application, live integrations or passing runtime tests are claimed yet.

## M1 — Requirements and acceptance criteria

Baseline: 11 December 2026. Assessment submission deadline communicated in the hiring form: 19:00 IST, 11 December 2026. Sources: hiring form and employer-provided C2C technical blueprint (reviewed as project inputs; not redistributed). The assessment's core workflow takes precedence over optional extensions. The recorded video and official email template still need confirmation.

### Scope and personas

- Operator: authorized recruiting team member who discovers jobs, reviews matches and approves outreach.
- Candidate: consenting client whose verified profile is used for applications.
- Reviewer: assessment evaluator using synthetic data and test delivery without personal accounts or credentials.
- P0: mandatory workflow and demo. P1: full blueprint extensions, only after P0. P2: polish and deployment enhancements.
- The form lists Java Developer, C2C, Bench, Sales, W2, Full-Time and Hotlist. The blueprint explicitly excludes bench marketing, hotlists, full-time-only and unrelated roles from C2C hiring results. Treat all listed terms as searchable/classification terms, not a mandatory conjunction. W2-only, full-time-only, sales-only and consultant-marketing posts are excluded from the C2C queue; posts explicitly accepting C2C alongside other contracts are eligible if other criteria pass. Ambiguity goes to review. Confirm interpretation with employer.

### Functional traceability matrix

| ID | Priority | Requirement | Observable acceptance criteria | Milestone |
|---|---|---|---|---|
| RF-01 | P0 | LinkedIn authentication | With an authorized app, operator completes OAuth/OIDC consent and returns to authenticated session; invalid state, denial or expired session fails safely; logout invalidates local session. Without credentials, visibly labeled demo login only. | M5 |
| RF-02 | P0 | Job discovery | Search accepts role and all seven form keywords individually; results come from approved provider or synthetic fixture/import with source, post ID, timestamp and provenance; provider errors are visible and never replaced silently with demo data. | M6 |
| RF-03 | P0 | Freshness | Injected UTC clock; accept published timestamp within inclusive rolling 24h window; reject older, future, missing or invalid timestamps; never substitute import time. | M7 |
| RF-04 | P0 | Geography | Accept explicit US job location or verified US-remote restriction, not recruiter location; reject non-US; unknown/conflicting geography requires review. | M7 |
| RF-05 | P0 | Role and contract | Require relevant Java development role and explicit C2C eligibility; exclude mismatched roles and bench/hotlist marketing; reject W2/full-time-only offers; unclear cases go to review with reason code. | M7 |
| RF-06 | P0 | Contact review | Parse supplied business application contact fields from authorized job records; show source and role, validate email syntax and permitted use; missing/invalid/unapproved contacts cannot enter send queue. No inferred emails or personal profile harvesting. | M8 |
| RF-07 | P0 | Deduplication | Reimport same provider/post ID without duplicate record; canonical contact comparison and candidate + opportunity + recipient uniqueness prevent repeat sends; suppression checked across campaigns; concurrent requests cannot double-dispatch. | M8–M9 |
| RF-08 | P0 | Email template | Versioned editable subject/body with validated placeholders; preview recipient, candidate, source and exact rendered text; missing values prevent approval. Employer template remains pending; demo template explicitly labeled. | M9 |
| RF-09 | P0 | Gmail delivery | Default local test adapter with visible test-only status; optional Gmail API with operator-granted scope and explicitly authorized test recipient; exact preview requires approval; record provider ID/status or failure. Never label simulated messages as sent. | M9 |
| RF-10 | P0 | Review and audit | Record actor, action, timestamp, resource and outcome for approvals, exclusions, sending and errors; no passwords or tokens in logs; reviewer can inspect history. | M9, M18–M19 |
| RF-11 | P0 | UI workflow | Operator can discover, filter, inspect, approve and view results without dead controls; support desktop/mobile, keyboard navigation, loading/empty/error states and truthful counts. | M13–M17 |
| RF-12 | P0 | Demo and submission | Reproducible setup, seeded synthetic fixtures, test report, recorded walkthrough showing successful and rejected cases, known limitations and verified Drive viewing permissions; candidate submits video link to HR. | M20–M24 |
| RF-13 | P1 | Candidate management | Consenting candidate profiles isolated by owner; valid resume upload and delete; role preferences and review. | M10 |
| RF-14 | P1 | Resume matching | Highlight existing verified skills, never invent experience, qualifications or work authorization; candidate reviews modifications; preserve original file, export via cross-platform approach, no paid model required. | M11 |
| RF-15 | P1 | Follow-up and reply tracking | Match actual thread/message IDs, honor replies and opt-outs, draft eligible follow-up for approval; no repeated unsolicited bulk contact. Missing read permission disables sync with explanation. | M12 |
| RF-16 | P1 | Analytics and export | Counts derive from database events with test/live separated; export only authorized data with safe CSV escaping; distinguish simulated, provider accepted, failed, unknown and replied; provider acceptance is not proof of inbox delivery. | M14, M18 |
| RF-17 | P2 | Deployment | Reproducible Docker/local setup and CI; public demo uses synthetic data only; health endpoint exposes no secrets. | M22–M23 |

### Safety, security and quality requirements

| ID | Acceptance criterion |
|---|---|
| NFR-01 | Authentication and authorization enforced server-side; anonymous access to protected API returns 401, wrong role returns 403, cross-candidate access rejected. |
| NFR-02 | OAuth state/nonce checked; secure session cookies and CSRF protection; TLS for provider traffic; least-privilege scopes. Secrets only in protected environment or secret store; no raw LinkedIn passwords, cookies or tokens in Git, logs or UI. |
| NFR-03 | No unauthorized LinkedIn browser automation, scraping, access-control circumvention, bulk contact harvesting or unsolicited bulk sending. Live provider access is disabled until appropriate permission is verified. Respect provider rules, recipient opt-outs and employer-authorized use. |
| NFR-04 | Validate inputs, restrict upload size/type, escape untrusted post content, use parameterized queries, enforce restricted CORS, limit outbound requests and avoid arbitrary URL fetching. |
| NFR-05 | Default synthetic data; collect only necessary permitted business contact information; isolate candidate data and document consent, deletion and retention. Proposed demo retention: 30 days or earlier deletion; production policy requires owner approval. |
| NFR-06 | Test delivery defaults to disabled live sending; explicit per-message approval tied to immutable draft version; bounded send limits; suppress opted-out contacts; ambiguous provider timeout marked unknown pending reconciliation, never automatically resent. |
| NFR-07 | Design targets: warm ivory/charcoal/muted bronze, clear hierarchy, compact data tables, visible focus, WCAG 2.2 AA contrast targets, responsive layouts at 360, 768 and 1440 px; no decorative gradients or placeholder controls. |
| NFR-08 | Proposed performance targets measured in documented local environment: 1,000 fixture records; p95 filter response under 500 ms across 100 warmed requests; no external latency counted as local latency. Record actual timings and failures. |
| NFR-09 | CI gates: backend unit/integration tests, frontend typecheck/build and core end-to-end workflow; critical auth/filter/send/duplicate/suppression cases required; no critical/high exploitable known issues accepted without documented review. |
| NFR-10 | No mandatory paid APIs or hosting. Local operation supported on macOS/Linux; provide .env.example with placeholders only; demo usable without third-party credentials. |

### Acceptance test plan (not yet executed)

| Case | Input / action | Expected outcome |
|---|---|---|
| AT-01 | Valid OAuth callback; invalid state; denied consent; missing keys | Valid session only for valid callback; clear safe failure otherwise |
| AT-02 | US Java C2C post 2h old with authorized contact | Eligible, source visible, contact pending review |
| AT-03 | Exactly 24h old; 24h + 1s; future; missing timestamp | Eligible at boundary; others rejected or held |
| AT-04 | US-remote; India; remote unspecified; conflicting locations | Eligible; rejected; review; review |
| AT-05 | Java C2C/W2; Java W2-only; full-time-only; QA C2C; bench hotlist | Eligible; remaining rejected |
| AT-06 | Java sales/hiring ambiguity; no explicit C2C | Review, never automatically eligible |
| AT-07 | Duplicate post; case-variant email; malformed or missing contact | One post/contact; invalid entries blocked |
| AT-08 | Missing template value; edit after approval; approve exact version | Block; invalidate approval; test delivery allowed only for approved version |
| AT-09 | Concurrent duplicate send; suppression; unapproved recipient | No double send; suppressed and unapproved blocked |
| AT-10 | Provider 401/403/429, network timeout and uncertain send result | Clear errors; bounded retry for safe reads; no blind send retry; reconcile unknown outcome |
| AT-11 | Anonymous / cross-tenant request, malicious HTML and CSV formula input | Access denied and content safely rendered/exported |
| AT-12 | Dashboard after successful test run and failed test run | Correct derived counts, visible mode and event history |
| AT-13 | 360/768/1440 px viewport; keyboard-only interaction; contrast audit | Usable layout, focus and readable controls |
| AT-14 | Fresh clone with no paid credentials | Documented local demo runs; no real email dispatch |
| AT-15 | Resume includes no requested skill; user opts out; recruiter replies | No fabricated skills; no follow-up to opted-out or replied thread (P1) |

### Delivery order

M1 requirements → M2 architecture/API/database/security contracts → M3 design system and UX → M4 initialization → M5 auth → M6 discovery → M7 filtering → M8 contacts → M9 email → M10 candidate profiles → M11 resume matching → M12 reply/follow-up → M13 shell → M14 dashboard → M15 jobs → M16 contacts UI → M17 outreach UI → M18 candidate/analytics → M19 security → M20 tests → M21 performance/accessibility → M22 CI/deployment → M23 documentation → M24 submission.

Deadline-first execution: P0 vertical slice through M9 plus the minimum M13–M17 screens and required testing/documentation/demo. P1/P2 cannot block core assessment submission. Mark deferred milestones honestly.

### Decisions and unresolved dependencies

| Dependency | Status / mitigation |
|---|---|
| LinkedIn unrestricted member-post search | Not granted by ordinary OIDC scopes; employer-approved provider and explicit permissions required. Demo uses synthetic fixture/import, no unauthorized scraping. |
| LinkedIn login credentials | Not provided; test OAuth with mock identity provider, live only after approved app configuration. |
| Employer email format | Not supplied; versioned demo template until received. |
| Gmail authorized account | Not configured; local outbox by default, real delivery only to authorized test address with appropriate permission. |
| Official walkthrough video | Not verified; reconcile any additional requirements before submission. |
| Employer acceptance of demo fallback | Unconfirmed; disclose clearly, do not represent fixture results as live LinkedIn data. |
| Design tooling | Figma available; MagicPath account credit limitation means custom React/Figma fallback. |
| Stack | Proposed Spring Boot/Java, PostgreSQL and React/TypeScript; Gmail API instead of SMTP password and cross-platform document export instead of Windows COM. These are implementation decisions, not claims of employer approval. |
| Stipend / terms | Not confirmed; no paid purchases or use of personal recruiting accounts as a prerequisite. |

### Public technical references

- LinkedIn OIDC: https://learn.microsoft.com/en-us/linkedin/consumer/integrations/self-serve/sign-in-with-linkedin-v2
- LinkedIn API access: https://learn.microsoft.com/en-us/linkedin/shared/authentication/getting-access
- LinkedIn prohibited automation: https://www.linkedin.com/help/linkedin/answer/a1341387/prohibited-software-and-extensions
- Gmail scope selection: https://developers.google.com/workspace/gmail/api/auth/scopes
- Gmail sending: https://developers.google.com/workspace/gmail/api/guides/sending

### Milestone gate

M1 is complete when the assessment workflow, blueprint extensions, priorities, measurable acceptance tests, design/security constraints, delivery sequence and open dependencies are documented and verified in GitHub. No runtime test results are expected at M1; application verification begins with implementation. M2 may proceed after M1 readback, with open provider dependencies carried forward as release blockers for live mode.

Final P0 demo gate: RF-01 through RF-12 tested in supported mode, relevant NFRs checked, real-versus-test boundaries visible, evidence captured and limitations disclosed. A fully live assessment additionally requires approved provider access, official template, authorized mail credentials and successful live tests; demo-only completion cannot satisfy that gate.
