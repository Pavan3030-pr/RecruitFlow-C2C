# M5 failure recovery and hardening

Run 48709119584: frontend succeeded; backend and compose-smoke failed. Both rejected missing CSRF but returned 401 instead of the contracted 403. The default access denied response used an error dispatch that was itself blocked by the deny-all policy. Configure a direct 403 response and permit only internal ERROR dispatch (not external /error access). Do not relax CSRF or authorization, and retain the original failing assertions.

Additional work: bounded process-local demo workspace creation (30 per minute, tested concurrently); successful and negative signed OIDC callback integration tests against an in-process IdP using an ephemeral RSA key and synthetic provider endpoints; enrolled reviewer succeeds, wrong nonce/audience, expired token and unknown identity rejected. Existing integration checks still run. No live provider traffic or real secrets. CI result pending until new run concludes.

Remaining external blockers: approved LinkedIn app/client credentials, registered callback URL, authorized account enrollment and live end-to-end provider consent. Demo local use works without these. Production public rate limiting (distributed), demo retention cleanup, browser accessibility and production deployment remain separate later milestones. M6 must not be started until current CI passes.
