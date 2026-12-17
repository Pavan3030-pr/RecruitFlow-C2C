# RecruitFlow C2C

Recruitment operations platform for US Corp-to-Corp (C2C) Java developer opportunities. RecruitFlow brings job discovery, evidence-based screening, candidate management and controlled outreach into a single web workspace.

[![CI](https://github.com/Pavan3030-pr/RecruitFlow-C2C/actions/workflows/ci.yml/badge.svg)](https://github.com/Pavan3030-pr/RecruitFlow-C2C/actions/workflows/ci.yml)
[![Public browser tests](https://github.com/Pavan3030-pr/RecruitFlow-C2C/actions/workflows/public-acceptance.yml/badge.svg)](https://github.com/Pavan3030-pr/RecruitFlow-C2C/actions/workflows/public-acceptance.yml)

**[Open application](https://recruitflow-c2c.vercel.app)** · [Architecture](docs/architecture.md) · [Deployment guide](docs/deployment-vercel-render.md) · [Privacy policy](PRIVACY.md)

## Overview

RecruitFlow reduces manual recruitment screening by applying explicit eligibility rules to job records, linking application contacts to their source and preparing outreach for human approval. It maintains a traceable record of decisions, consent, message revisions and activity.

The public assessment workspace runs on Vercel, Render and Neon. Select **Enter demo** to explore the end-to-end workflow without supplying credentials or using personal candidate information. The public workspace uses synthetic records and local email simulation.

## Features

| Module | Capabilities |
| --- | --- |
| Job discovery | Seven assessment search terms, source-linked records, filtering and CSV export |
| Eligibility screening | Rolling 24-hour publication window, US location, Java developer relevance and explicit C2C eligibility; exclusion of bench marketing, hotlists and incompatible roles or contracts |
| Contact management | Application contact extraction from permitted source records, review, deduplication and suppression |
| Candidate workspace | Synthetic candidate profiles, consent tracking, resume lifecycle and deletion |
| Resume matching | Evidence-based skill matching, original text retention, static DOCX/PDF import, approval, layout-retaining document export and TXT/DOCX/PDF generation; optional free-model skill prioritization |
| Outreach | Versioned templates, personalized drafts, exact-revision approval, duplicate prevention, simulated outbox and batch draft preparation |
| Conversation tracking | Simulated replies, opt-outs and follow-up eligibility; separate authorized Gmail test integration |
| Analytics | Database-derived pipeline metrics, HTML and CSV reports, and audit history |
| Access control | Isolated workspaces, role-based permissions, secure sessions, OAuth/OIDC integration and logout |

## Architecture

```mermaid
flowchart LR
    U["Operator / Reviewer"] --> F["React + TypeScript"]
    F -->|"Same-origin API / session"| B["Spring Boot REST API"]
    B --> D["PostgreSQL"]
    B --> J["Discovery and eligibility"]
    B --> R["Resume matching"]
    B --> O["Outreach and conversation tracking"]
    J --> S["Synthetic fixtures / approved sources"]
    R -. "Optional" .-> A["OpenRouter"]
    O -. "Authorized test only" .-> G["Gmail API"]
    B -. "OIDC" .-> L["LinkedIn identity"]
```

The backend is a modular monolith with server-side authorization and transactional database operations. External integrations are separated from the synthetic assessment workflow. In production, the frontend proxies API and authentication requests to the backend through the same public origin.

### Technology stack

| Layer | Technology |
| --- | --- |
| Frontend | React 19, TypeScript, Vite, Tailwind CSS |
| Backend | Java 21, Spring Boot 4, Spring Security, REST APIs, JPA and JDBC |
| Database | PostgreSQL, Flyway SQL migrations |
| Document export | Bounded OOXML parsing and DOCX generation, Apache PDFBox |
| Integrations | LinkedIn OpenID Connect, Gmail API, OpenRouter |
| Infrastructure | Docker Compose, Vercel, Render, Neon |
| Quality | Maven, JUnit, Playwright, GitHub Actions, dependency security checks |

## Getting started

### Public application

1. Visit [recruitflow-c2c.vercel.app](https://recruitflow-c2c.vercel.app).
2. Select **Enter demo**.
3. Open **Job discovery** and run the seven search keywords.
4. Inspect eligible jobs and approve a source-linked contact.
5. Review a synthetic candidate, enter resume text or import a static synthetic DOCX/PDF, match it to an eligible job, and approve the exact revision. For a layout-retaining export, select the original file again if needed. Generate an outreach draft.
6. Approve the message revision, authorize the local simulation and inspect analytics.

### Local development

Requirements: Git, Docker with Compose v2. The containerized workflow does not require any third-party API keys.

```bash
git clone https://github.com/Pavan3030-pr/RecruitFlow-C2C.git
cd RecruitFlow-C2C
cp .env.example .env
```

Set a unique local `DB_PASSWORD` in `.env`, then run:

```bash
docker compose up --build -d
docker compose ps
curl -f http://localhost:8080/api/v1/health
```

| Service | Address |
| --- | --- |
| Web application | http://localhost:5173 |
| Backend health | http://localhost:8080/api/v1/health |
| PostgreSQL | localhost:5433 |

Stop the local services with `docker compose down`. The database volume is retained.

### Configuration

Local defaults are defined in [`.env.example`](.env.example). The default Compose deployment enables synthetic workspaces and disables LinkedIn login. Additional optional integrations are configured on the backend as documented in [application.yml](backend/src/main/resources/application.yml).

| Configuration | Purpose |
| --- | --- |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | Backend database connection |
| `APP_MODE`, `APP_BASE_URL` | Workspace mode and public origin |
| `DEMO_LOGIN_ENABLED` | Isolated synthetic workspace access |
| `LINKEDIN_LOGIN_ENABLED`, `LINKEDIN_CLIENT_ID`, `LINKEDIN_CLIENT_SECRET` | Optional OIDC authentication |
| `LINKEDIN_OWNER_EMAIL` | Owner email allowlist in assessment mode |
| `GMAIL_TEST_*` | Restricted Gmail test connection and recipient |
| `RESUME_AI_ENABLED`, `OPENROUTER_API_KEY`, `RESUME_AI_MODEL` | Optional free-model skill prioritization |
| `APPROVED_FEED_*` | Administrator-configured authorized job feed |

Do not commit secrets. Production configuration requires HTTPS, secure cookies, restricted database permissions and explicit integration authorization. See the [deployment guide](docs/deployment-vercel-render.md) for details.

### Document handling

Resume matching requires a currently eligible job and candidate consent. Static, text-based DOCX and PDF files up to 1 MiB are supported (PDFs up to 12 pages). The imported text and original-file fingerprint are stored; the original binary is not retained by the application. Layout-retaining export requires the exact source bytes and approved match revision. It retains the existing DOCX content and formatting or PDF pages, adding an evidence annex rather than rewriting arbitrary text in place. Word pagination may vary by viewer. Encrypted, scanned/image-only, active-content and unsupported documents are rejected; generated text-based TXT/DOCX/PDF exports remain available. Use synthetic documents in the public demo.

## Repository layout

```text
RecruitFlow-C2C/
├── backend/               Spring Boot API and database migrations
├── frontend/              React and TypeScript web application
├── scripts/               Browser verification and security utilities
├── docs/                  Architecture and deployment documentation
├── .github/workflows/     CI, public acceptance and recording workflows
├── compose.yaml           Local container orchestration
├── .env.example           Local configuration template
└── PRIVACY.md             Privacy policy
```

## Testing and quality

The repository includes automated backend tests, frontend type checking, production builds, dependency scanning, container smoke tests and Playwright browser verification.

```bash
# Frontend (Node.js 22.12+)
cd frontend
npm ci
npm test
npm run build
```

Backend verification uses Java 21, Maven and the configured test database. The complete reproducible test environment and commands are defined in the [CI workflow](.github/workflows/ci.yml).

Evidence: [automated quality gates](https://github.com/Pavan3030-pr/RecruitFlow-C2C/actions/workflows/ci.yml) and [verified public browser walkthrough](https://github.com/Pavan3030-pr/RecruitFlow-C2C/actions/runs/48759234542).

The recorded assessment walkthrough processed 12 synthetic opportunities: 2 eligible, 1 requiring review and 9 rejected. It verified contact review, resume exports, one simulated outreach event, analytics exports and session invalidation after logout. These are assessment fixture results, not live LinkedIn search results or delivered recruiter emails.

## Security and privacy

- Server-side workspace isolation and role-based access checks.
- OAuth state, nonce, token signature and owner identity validation.
- Secure HTTP-only production cookies, CSRF protection and session invalidation.
- Explicit candidate consent, deletion and bounded synthetic-data retention.
- Version-bound approval, idempotent outreach attempts and opt-out enforcement.
- Restricted database runtime role in production and redacted authentication diagnostics.

## Integration status and limitations

| Integration | Current status |
| --- | --- |
| Public assessment workflow | Deployed and browser verified with synthetic data |
| LinkedIn sign-in | Implemented and configured; live authentication is currently blocked by a provider `invalid_client` response |
| LinkedIn post search | Requires separately authorized data access; not enabled |
| Gmail | Authorized test-recipient transport implemented; live send and reply verification pending |
| OpenRouter | Optional free-model skill prioritization implemented; live response verification pending |
| Resume customization | Static DOCX/PDF import, evidence-based matching, generated exports and original-layout retention via an appended evidence annex; arbitrary in-place generative rewriting and OCR are not supported |
| Employer-specific email template | Versioned sample template provided; official template not supplied |

The application uses approved data access rather than unrestricted LinkedIn scraping. Gmail API is used in place of SMTP/IMAP credentials, and document exports are cross-platform. These implementation choices do not imply employer approval of the assessment alternatives.

## Author

**Chandra Pavansai** — Computer Science and Engineering, CMR Technical Campus.

[GitHub](https://github.com/Pavan3030-pr)
