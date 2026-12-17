# RecruitFlow C2C — Privacy Policy

Last updated: 17 December 2026

RecruitFlow C2C is an independent software assessment prototype, not an official LinkedIn or Gmail product. This policy describes the current demo and the optional authorized test deployment. The operator is the project maintainer, [Pavan3030-pr](https://github.com/Pavan3030-pr).

## Information processed

The public demo uses synthetic candidate, job and contact records. Do not upload real resumes, real candidate details, or personal contact data to the public demo. Session cookies, workspace identifiers, user actions, consent state and security audit events are processed to provide the service and protect it.

Synthetic document import processes the extracted resume text and a fingerprint of the source file. The original uploaded document binary is not stored by the application. A layout-retaining export processes the exact original file again, adds an approved evidence annex and returns the resulting file. Do not import real documents in the public demo.

If a separate authorized test deployment is activated, LinkedIn OpenID Connect is used to verify an approved account. The app processes the issuer, subject identifier and display name associated with an enrolled workspace. It does not request a LinkedIn password or claim permission to search all LinkedIn posts. Authorized source records may include job descriptions, source links, original publication timestamps and explicitly permitted application contacts. Only records the operator is authorized to process may be imported.

Optional Gmail connectivity tests use a configured consenting mailbox and recipient. Only an explicitly approved test message, its provider identifiers, limited thread metadata and reply/opt-out state are processed. This is not a general mailbox reader. Optional free-model skill ordering sends only canonical verified skill names, not a candidate's full resume or identity, to the configured model provider.

## Purposes and sharing

Information supports authentication, workspace isolation, job eligibility review, draft preparation, consent tracking, test delivery and reporting. Hosting and storage use Vercel, Render and Neon; when enabled, authorized provider integrations use LinkedIn, Google and OpenRouter under their applicable terms. The app does not sell personal information or use it for advertising. Do not use this prototype for unauthorized scraping or unsolicited bulk outreach.

## Security and retention

The application uses HTTPS, secure HTTP-only session cookies, restricted database access and workspace isolation. Demo workspaces are configured for expiry after 30 days; cleanup runs periodically, and hosting or database backups may retain information separately. Authorized test records are retained only as necessary for their approved purpose and must be reviewed or removed by the operator when no longer needed. Provider authorization can be withdrawn through the corresponding provider account settings; this does not automatically erase records already stored.

## Choices and contact

Users can sign out, withdraw candidate consent, suppress a contact and remove active synthetic profiles and their resume records. Certain historical records are retained for accountability. To request access, correction, or deletion, contact the project maintainer through the [project repository](https://github.com/Pavan3030-pr/RecruitFlow-C2C) or the [maintainer's public GitHub profile](https://github.com/Pavan3030-pr). Do not post personal information, passwords, tokens or private resumes in a public issue. Arrange a private channel for any sensitive request.

## Changes

This policy must be reviewed and updated by the operator before enabling real recruitment data or additional external processing. The current public deployment remains a synthetic assessment demo.
