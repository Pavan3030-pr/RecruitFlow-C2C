FROM eclipse-temurin:21-jre AS runtime-base
WORKDIR /app
RUN groupadd -r app && useradd -r -g app app
USER app
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/app.jar"]

# CI reuses the exact verified Maven artifact; no Maven Central requests here.
FROM runtime-base AS ci-runtime
COPY ci-artifact/app.jar app.jar

# Default standalone build still compiles the project from source.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 \
    set -eu; for attempt in 1 2 3; do \
      if mvn -B -ntp -DskipTests package > /tmp/maven-build.log 2>&1; then cat /tmp/maven-build.log; exit 0; fi; \
      cat /tmp/maven-build.log; \
      if [ "$attempt" = 3 ] || ! grep -Eq 'status code: 429|Too Many Requests' /tmp/maven-build.log; then exit 1; fi; \
      sleep "$((attempt * 20))"; \
    done

FROM runtime-base AS runtime
COPY --from=build /src/target/recruitflow-backend-0.1.0-SNAPSHOT.jar app.jar
