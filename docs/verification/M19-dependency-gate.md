# M19 — Restricted runtime and dependency security gate

Run 48721399316 passed backend, frontend and Compose. The Compose logs explicitly report "Restricted runtime security smoke passed" after real API execution using the restricted database LOGIN with migrations disabled. The previous SQL role creation syntax failure is resolved.

Add a mandatory separate dependency-security CI job using OSV Scanner v2.7.1, pinned to action commit 32d3cd482bdadfb38b186c0ad1b031902d55d932. Scan Maven pom.xml (including supported transitive resolution) and npm package-lock.json. No continue-on-error, no ignore list, no paid API keys and no SARIF write permission. Scanner errors and findings fail the job. See https://google.github.io/osv-scanner/github-action/ and https://google.github.io/osv-scanner/supported-languages-and-lockfiles/.

This is independent vulnerability-database dependency scanning, not a comprehensive source code penetration test or proof of absence of vulnerabilities. It does not scan the built container OS packages. Live HTTPS and production credential isolation must be validated at M22. The new CI gate is pending; M20 has not started.
