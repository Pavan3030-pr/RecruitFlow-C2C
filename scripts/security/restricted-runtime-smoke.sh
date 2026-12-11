#!/usr/bin/env bash
# Exercise the same API with only runtime permissions; no owner credentials in backend.
set -euo pipefail
base=http://localhost:5173
ready=false
for i in $(seq 1 60); do
  if curl --max-time 3 -fsS "$base/api/v1/health" | grep -q '"status":"UP"'; then ready=true; break; fi
  sleep 2
done
test "$ready" = true
jar=$(mktemp)
trap 'rm -f "$jar"' EXIT
get() { curl --max-time 15 -fsS -b "$jar" "$base/api/v1$1"; }
write() {
  local method=$1 path=$2 body=${3-} key=${4-}
  local csrf
  csrf=$(curl --max-time 15 -fsS -c "$jar" -b "$jar" "$base/api/v1/auth/csrf" | jq -er .token)
  local args=(-fsS --max-time 15 -b "$jar" -c "$jar" -X "$method" -H "X-CSRF-TOKEN: $csrf" -H "Origin: $base")
  if [[ -n "$body" ]]; then args+=(-H 'Content-Type: application/json' --data "$body"); fi
  if [[ -n "$key" ]]; then args+=(-H "Idempotency-Key: $key"); fi
  curl "${args[@]}" "$base/api/v1$path"
}
write POST /auth/demo | jq -e '.role=="OPERATOR" and .workspaceMode=="DEMO"'
write POST /discovery/runs '{"source":"DEMO","keyword":"Java Developer","limit":50}' | jq -e '.status=="COMPLETED" and .counts.eligible>=1'
# Repeat search exercises the contact upsert with a non-owner database account.
write POST /discovery/runs '{"source":"DEMO","keyword":"Java Developer","limit":50}' | jq -e '.status=="COMPLETED"'
contact=$(get '/contacts?effectiveState=PENDING&limit=100' | jq -ec '.items[0]')
job=$(jq -er .jobId <<<"$contact")
cid=$(jq -er .contactId <<<"$contact")
version=$(jq -er .version <<<"$contact")
write POST "/jobs/$job/contacts/$cid/review" "$(jq -nc --argjson v "$version" '{state:"APPROVED",version:$v,reason:"Synthetic permission verified"}')" | jq -e '.effectiveState=="APPROVED"'
candidate=$(get '/candidates?limit=25' | jq -er '.items[0].id')
template=$(get /templates | jq -er '.[0].id')
draft=$(write POST /drafts "$(jq -nc --arg j "$job" --arg c "$cid" --arg p "$candidate" --arg t "$template" '{jobId:$j,contactId:$c,candidateId:$p,templateId:$t}')")
did=$(jq -er .id <<<"$draft")
confirmation=$(jq -c '{revision,contentHash}' <<<"$draft")
write POST "/drafts/$did/approve" "$confirmation" | jq -e '.state=="APPROVED"'
attempt=$(write POST "/drafts/$did/send" "$confirmation" 'restricted-ci-simulation-01')
jq -e '.state=="SIMULATED" and .mode=="DEMO"' <<<"$attempt"
aid=$(jq -er .id <<<"$attempt")
write POST "/outreach/attempts/$aid/events" '{"type":"OPT_OUT"}' 'restricted-ci-optout-01' | jq -e '.state=="SUPPRESSED"'
get '/analytics/summary' | jq -e '.messages.simulated==1 and .contacts.suppressed>=1'
get '/audit?category=SECURITY&limit=100' | jq -e '[.items[].action]|index("LOCAL_ATTEMPT_SIMULATED")!=null'
resume=$(write POST "/candidates/$candidate/resumes" '{"title":"Synthetic CI resume","text":"Skills: Java, Spring Boot","syntheticAcknowledged":true}')
rid=$(jq -er .id <<<"$resume")
match=$(write POST "/candidates/$candidate/resumes/$rid/match" "$(jq -nc --arg job "$job" '{jobId:$job}')")
mid=$(jq -er .id <<<"$match")
write POST "/candidates/$candidate/resumes/$rid/approve" "$(jq -c '{matchId:.id,outputHash}' <<<"$match")"
get "/candidates/$candidate/resumes/$rid/export?matchId=$mid" | grep -F 'Skills: Java, Spring Boot'
write DELETE "/candidates/$candidate/resumes/$rid"
write POST /auth/logout
test "$(curl -s -o /dev/null -w '%{http_code}' -b "$jar" "$base/api/v1/session")" = 401
echo 'Restricted runtime security smoke passed.'
