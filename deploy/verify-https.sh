#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
set -a
source .env.production
set +a
base="https://${PUBLIC_HOST:?}"
jar=$(mktemp); headers=$(mktemp)
trap 'rm -f "$jar" "$headers"' EXIT
ready=false
for i in $(seq 1 30); do
  if curl --max-time 5 -fsS "$base/api/v1/health" | grep -q '"status":"UP"'; then ready=true; break; fi
  sleep 2
done
test "$ready" = true
curl --max-time 10 -fsS -D "$headers" -o /dev/null "$base/"
grep -qi '^strict-transport-security:' "$headers"
grep -qi '^content-security-policy:' "$headers"
code=$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/v1/jobs")
test "$code" = 401 || test "$code" = 403
csrf=$(curl --max-time 10 -fsS -c "$jar" -b "$jar" "$base/api/v1/auth/csrf" | jq -er .token)
curl --max-time 10 -fsS -D "$headers" -c "$jar" -b "$jar" -H "Origin: $base" -H "X-CSRF-TOKEN: $csrf" -X POST "$base/api/v1/auth/demo" | jq -e '.workspaceMode=="DEMO" and .role=="OPERATOR"'
grep -i '^set-cookie: JSESSIONID=' "$headers" | grep -qi 'Secure'
grep -i '^set-cookie: JSESSIONID=' "$headers" | grep -qi 'HttpOnly'
curl --max-time 10 -fsS -b "$jar" "$base/api/v1/auth/capabilities" | jq -e '.linkedinPostSearch==false and .externalEmailDelivery==false'
csrf=$(curl --max-time 10 -fsS -c "$jar" -b "$jar" "$base/api/v1/auth/csrf" | jq -er .token)
curl --max-time 10 -fsS -b "$jar" -c "$jar" -H "Origin: $base" -H "X-CSRF-TOKEN: $csrf" -X POST "$base/api/v1/auth/logout"
test "$(curl -sS --max-time 10 -b "$jar" -o /dev/null -w '%{http_code}' "$base/api/v1/session")" = 401
echo 'Public HTTPS, secure session, authorization and simulation-only capability checks passed.'
