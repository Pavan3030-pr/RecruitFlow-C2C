# M3 — RecruitFlow C2C design handoff

M2 baseline: 8d38bf27eb70f67e2ee37bf9dbb13fd8d7d7d086.
Editable Figma: https://www.figma.com/design/Vh56M1C2qH24HgMlKXTz7Z
Status: core visual mockups and implementation specification; not a running frontend.

## Visual identity

Enterprise operations workspace, warm ivory, charcoal and muted bronze, no gradients, no green theme, no decorative imagery. Inter throughout. Dense readable data tables, subtle borders and deliberate hierarchy. Figma contains 14 semantic color variables, seven text styles and seven reusable button/status/navigation components.

| Token | Value |
|---|---|
| canvas | #F3F0EA |
| surface | #FCFAF6 |
| sidebar | #EAE5DB |
| ink | #28251F |
| muted | #635C50 |
| line | #D6CFC2 |
| accent | #765331 |
| accentSoft | #E9DDCC |
| error | #8C3630 |
| errorSoft | #F4E2DE |
| review | #7A551F |
| reviewSoft | #F1E4C9 |
| ok | #4F493E |
| okSoft | #E5DFD3 |

Use 4px spacing increments: 4/8/12/16/20/24/32/48/64. Radius 6px control, 8px panel. Typography: Inter, regular and semibold, display 32, heading 24, section 17, body 14, label/small 12, metric 30; line height 1.4. Desktop sidebar 234px, main padding 32px, gap 20px. Tables 44px rows minimum with accessible labels, action targets 44px where practicable; visible focus outline 2px accent with offset. No color-only semantic states. WCAG 2.2 AA contrast and keyboard tests required at implementation.

## Figma frames

| Frame | Node | Purpose |
|---|---|---|
| Component library | 1:38 | Color, typography, buttons, navigation and status |
| Overview | 1:78 | Derived metrics, funnel, review queue, run history |
| Job discovery | 1:218 | Search, filters, decision table |
| Opportunity review | 1:361 | Provenance, evidence and permitted contact approval |
| Contacts | 1:420 | Review and suppression |
| Outreach | 1:505 | Immutable draft preview and explicit approval; simulated delivery |
| Settings | 1:569 | Integration status and capability constraints |
| Sign in | 1:649 | Demo login and configured OAuth |
| Mobile discovery | 1:665 | 390px list view |

All numbers and contacts in mockups are illustrative synthetic records, not actual results. Figma readback confirmed Inter on all frames, editable native nodes, no flattened images. Overview visually inspected, metric clipping and table-header styling corrected and rechecked. Other screens structurally checked; not all individually visually audited. No interactive prototype link wiring is claimed.

## Route and interaction contracts

/login → /overview → /jobs → /jobs/:id → /contacts → /outreach; operator may inspect /settings at any point. /templates and /activity use shared shell, table and form components; no separate high-fidelity frames yet. P1 /candidates and /reports use the same patterns and remain deferred. Navigation must not expose dead links: disabled/unimplemented destinations omitted until implemented, or explain unavailable capability.

| View | Primary action and API mapping |
|---|---|
| Login | POST /api/v1/auth/demo; authorized OIDC root redirect only if configured |
| Overview | GET analytics/summary and discovery/runs/{id}; mode-separated real data |
| Discovery | POST discovery/runs; GET jobs; filter by classification and keyword; no automatic external search |
| Opportunity review | GET jobs/{id}; POST jobs/{id}/contacts/{contactId}/review; show exact evidence and contact use authorization |
| Contacts | GET contacts; PUT suppressions/{contactId}; confirm suppression |
| Outreach | POST drafts, PUT drafts/{id}, POST approve and send with exact revision/idempotency; invalidate approvals on edit; never claim simulated result sent |
| Templates | GET/POST templates; owner-only versioning; missing placeholders block approval |
| Activity | GET audit and outreach/attempts; mode and status filters; redact restricted data |
| Settings | GET integrations; clearly distinguish sign-in from discovery entitlement |
| Candidates / reports | P1 only; consent and mode-aware aggregate reports |

## Responsive specification

1440 desktop: sidebar plus main; tables use stable columns and aligned numeric values. 768–1023 tablet: compact collapsible sidebar, two-column metric grid, evidence and editor panels stack; table horizontal scrolling only within table container. 360–767 mobile: single column, 16px gutters, drawer navigation, search and filters stack, job results become labeled cards, sticky action only when not obscuring content; dialog fits viewport with internal scroll. 390px mobile reference created; 360 and 768 actual implementation tests pending. No page-level overflow. Respect reduced-motion preference.

## State inventory

- Loading: preserve layout, skeleton for results and metrics, disable duplicate search/submit.
- Empty: explain no matching jobs and provide reset/search action; never fabricate data.
- Provider denied/unavailable: show clear capability status and explicit demo selection; no silent fallback.
- Validation: inline field message, error summary, retain entered data; focus first invalid field.
- Review: show reason codes and source; hard rejection cannot be overridden.
- Draft: preview exact revision; changed content revokes prior approval; no send until approval.
- Sending: disable repeated action; pending/unknown distinct from provider accepted, no auto-retry.
- Suppressed: block delivery, show reason without exposing unnecessary personal data.
- Permission denied: read-only state or safe login redirect.
- Accessibility: semantic headings/table headers, keyboard dialog focus trap/return, labels, aria-live status, reduced motion, visible focus.

## Implementation handoff and quality gate

Map tokens to CSS custom properties, components to React/TypeScript and Radix primitives, API responses to typed data; no hardcoded demo counts in application. Reuse buttons, navigation, badges, panels, data tables and error/loading/empty patterns. Test all controls, responsive widths, contrast, keyboard operation and screen reader names in M20–M21. No paid plugins required. MagicPath unused due to zero credits; Figma used. Design decision: warm ivory/bronze rather than employer blueprint dark analytics, consistent with requested light theme. Employer approval not claimed. M3 core design baseline delivered; full visual audit, separate optional screens and interactive prototype wiring remain incomplete; production UI verification deferred until implementation.
