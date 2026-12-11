# M20 browser runner recovery

Run 48725699578: backend, frontend, and dependency-security passed. Compose failed before browser tests at Install pinned browser test tooling: Playwright does not support chromium on ubuntu26.04-x64. Pin the Compose/browser job to ubuntu-24.04, a supported runner for Playwright 1.56.1. All application tests, restricted database runtime, browser assertions, screenshots, and the OSV gate remain unchanged. The replacement run must pass before M21. No claim of browser verification until the suite executes.
