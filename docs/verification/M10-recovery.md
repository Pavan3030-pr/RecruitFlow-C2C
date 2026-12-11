# M10 — CI recovery

Run 48713288776: Maven verify and frontend passed. Docker source build failed to resolve Spring Boot 4.1.1 parent because Maven Central returned HTTP 429. No candidate tests were disabled and no dependency version changed.

CI runtime smoke now depends on the successful backend verification job. Uploads the packaged JAR and SHA-256 manifest from that exact workflow/commit, downloads it and validates checksum, then builds the shared non-root runtime image using the CI-only Compose override. PostgreSQL, Flyway, frontend source build, proxy, health, authentication/logout and candidate seed smoke remain checked. Default docker compose up --build retains the Maven source build, with cache and bounded retry only for explicit HTTP 429; other failures fail immediately. CI no longer compiles backend twice; standalone source-build execution of this revised Dockerfile is not claimed until separately tested. Artifact retention one day. CI pending.
