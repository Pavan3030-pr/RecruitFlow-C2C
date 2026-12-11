#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077
host=${1:?Usage: bash deploy/init-env.sh public.example.com}
[[ "$host" =~ ^[a-zA-Z0-9]([a-zA-Z0-9.-]*[a-zA-Z0-9])?$ ]] || { echo 'Invalid hostname' >&2; exit 1; }
[[ ! -e .env.production ]] || { echo '.env.production already exists; refusing to overwrite' >&2; exit 1; }
{
  printf 'PUBLIC_HOST=%s\n' "$host"
  for key in DB_ADMIN_PASSWORD DB_MIGRATION_PASSWORD DB_RUNTIME_PASSWORD; do
    printf '%s=%s\n' "$key" "$(openssl rand -hex 32)"
  done
} > .env.production
echo 'Created private deployment configuration (.env.production, mode 600).'
