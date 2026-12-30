# RecruitFlow | API C2C assessment

This Python 3.10+ companion runs independently of the Spring Boot workspace. It uses only the standard library. From the assessment/c2c-cli branch in Codespaces, macOS or Linux run

```sh
cd assessment
python3 -m unittest -v
python3 main.py
python3 main.py
```

The first run in a fresh home directory screens eight synthetic records and saves two local draft messages. The second demonstrates duplicate prevention. Inspect ~/.recruitflow/preview for EML files, recruiters.csv, email_sent_history.csv, analytics_report.html and the SQLite ledger. Use a temporary HOME for a fresh demo. These files contain private information when using your own data. Keep them outside the repository.

## Connect a permitted source

Use `python3 main.py --posts /private/posts.json` with a JSON array of records like the following, using actual publication timestamps with timezone offsets.

```json
[{"title":"Java Developer","country":"US","published_at":"2026-12-30T09:00:00Z","text":"C2C Spring Boot. Apply to jobs@example.org","recruiter":"Recruiting team","url":"https://example.org/post/1"}]
```

For an approved HTTPS API set FEED_URL and FEED_TOKEN privately and run `python3 main.py --feed`. The endpoint must accept a Bearer token, seven repeated keyword parameters, country=US and an ISO UTC since parameter, and return the same JSON array (one page, up to 2 MB). Configure a provider adapter if the contract differs. The fixture and file modes assume preselected search results. All modes screen locally. US country metadata is required. W2, full-time, sales and bench/hotlist material are excluded conservatively even in mixed offers. Review ambiguous language manually.

LinkedIn identity remains in the web app. Fix the documented invalid_client configuration with the app owner. This CLI does not collect LinkedIn cookies, automate passwords, or provide a LinkedIn search entitlement. No employer feed or approved template is bundled.

## Review and delivery

Use the web workspace to review candidate evidence and export a consented resume. The CLI takes a reviewed PDF and only mentions skills present in both evidence and posting. It does not rewrite the PDF. Supply a private profile via --profile /private/profile.json, for example

```json
{
  "name":"Alex Demo",
  "consent":false,
  "evidence":"Java Spring Boot SQL",
  "pdf":"/private/reviewed.pdf",
  "suppress":["optout@example.org"],
  "subject":"{role} | {name}",
  "body":"Hi {recruiter},\\nI am interested in {role}. Relevant skills: {skills}.\\n{name}",
  "followup":"Hi {recruiter}, is the {role} position still open?\\n{name}"
}
```

Replace the example with the approved template and actual evidence. Obtain consent and verify the exact PDF, recipient, application invitation, suppression list and source before considering delivery. Use one stable unique candidate name per profile. The template can also use {url}. Avoid skills in follow-ups as historical post text is not retained.

Preview is the default. Only --live with an explicit profile, consent set to true, PDF and external input enables Gmail SMTP over SSL and read-only IMAP. Configure GMAIL_EMAIL and GMAIL_APP_PASSWORD privately on a trusted computer. Never commit credentials. Each message requires typing SEND after review. --limit caps proposals per run (default 5), including follow-ups. No automatic daily scheduling or bulk approvals. The live ledger is separate and private under ~/.recruitflow/live. Keep one operator per ledger.

Incoming headers must match both sender and thread ID to stop follow-ups. Review alternate senders, opt-outs and late replies manually before approving. One follow-up becomes eligible after seven days, after new drafts. Recheck the historical source. A reservation is written before SMTP to avoid double sends on interruption. Reconcile ambiguous reservations with Sent Mail manually. A reserved ID is not proof of delivery. No CC or BCC by default.

The offline tests mock network services. They do not certify live API access or delivery.
