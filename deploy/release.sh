#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
test -f .env.production
# Only this local operator script reads bootstrap credentials; never pass them to the web runtime.
set -a
source .env.production
set +a
: "${PUBLIC_HOST:?}" "${DB_ADMIN_PASSWORD:?}" "${DB_MIGRATION_PASSWORD:?}" "${DB_RUNTIME_PASSWORD:?}"
[[ "$DB_ADMIN_PASSWORD" != "$DB_MIGRATION_PASSWORD" && "$DB_ADMIN_PASSWORD" != "$DB_RUNTIME_PASSWORD" && "$DB_MIGRATION_PASSWORD" != "$DB_RUNTIME_PASSWORD" ]] || { echo 'Database identities require distinct secrets' >&2; exit 1; }
dc=(docker compose --project-name recruitflow-prod --env-file .env.production -f compose.production.yaml)
if [[ -n "${PRODUCTION_COMPOSE_OVERRIDE:-}" ]]; then dc+=(-f "$PRODUCTION_COMPOSE_OVERRIDE"); fi
"${dc[@]}" config --quiet
"${dc[@]}" build backend frontend
"${dc[@]}" up -d --wait db
"${dc[@]}" exec -T -e DB_MIGRATION_PASSWORD -e DB_RUNTIME_PASSWORD db psql -v ON_ERROR_STOP=1 -U recruitflow_admin -d recruitflow < deploy/provision.sql
# Backup existing database before applying migrations; protected local file, no public artifact.
umask 077
mkdir -p deploy/backups
backup="deploy/backups/recruitflow-$(date -u +%Y%m%dT%H%M%SZ).dump"
"${dc[@]}" exec -T db pg_dump -Fc -U recruitflow_admin -d recruitflow > "$backup"
"${dc[@]}" --profile maintenance run --rm --no-deps migrate
# SET ROLE ensures grants are issued by the actual migration/schema owner.
{ printf 'SET ROLE recruitflow_migration;\n'; cat scripts/security/grant-runtime.sql; } | "${dc[@]}" exec -T db psql -v ON_ERROR_STOP=1 -v runtime_role=recruitflow_runtime -U recruitflow_admin -d recruitflow
"${dc[@]}" up -d --no-build backend frontend edge
"${dc[@]}" restart frontend edge
echo 'Release containers started. Run bash deploy/verify-https.sh to verify the public endpoint.'
