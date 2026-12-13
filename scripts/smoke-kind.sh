#!/usr/bin/env bash
set -euo pipefail

kc=(kubectl --context kind-shiftify)

"${kc[@]}" -n shiftify-dev rollout status deployment/staff --timeout=120s
"${kc[@]}" -n platform wait kafkaconnector/staff-outbox --for=condition=Ready --timeout=120s

admin_password=$("${kc[@]}" -n platform get secret realm-shiftify-dev-users -o jsonpath='{.data.admin-password}' | base64 --decode)
token=$(printf '%s' "$admin_password" | curl -fsS --max-time 15 \
    --data grant_type=password --data client_id=dev-cli --data username=admin \
    --data-urlencode password@- 'http://localhost/auth/realms/shiftify-dev/protocol/openid-connect/token' |
    python3 -c 'import json, sys; print(json.load(sys.stdin)["access_token"])')
unset admin_password

request_id=$(python3 -c 'import uuid; print(uuid.uuid4())')
email="staff-smoke-$request_id@example.test"
body=$(printf '{"name":"Staff Smoke Test","email":"%s","role":"employee","seniority":"junior","contract_hours_per_week":40}' "$email")

create_employee() {
    curl -fsS --max-time 15 'http://localhost/api/staff/v1/employees' \
        -H "Authorization: Bearer $token" -H "Idempotency-Key: $request_id" \
        -H 'Content-Type: application/json' --data-binary "$body"
}

employee_id=$(create_employee | python3 -c 'import json, sys; print(json.load(sys.stdin)["id"])')
replayed_id=$(create_employee | python3 -c 'import json, sys; print(json.load(sys.stdin)["id"])')
test "$employee_id" = "$replayed_id"
printf 'PASS employee creation and retry returned the same ID\n'

curl -fsS --max-time 15 "http://localhost/api/staff/v1/employees/$employee_id" -H "Authorization: Bearer $token" |
    python3 -c 'import json, sys; assert json.load(sys.stdin)["email"] == sys.argv[1]' "$email"
printf '%s' "$token" | python3 -c '
import json, sys, urllib.parse, urllib.request
token, cursor, ids = sys.stdin.read(), None, []
while True:
    query = urllib.parse.urlencode({"limit": 100, **({"cursor": cursor} if cursor else {})})
    request = urllib.request.Request("http://localhost/api/staff/v1/employees?" + query,
                                     headers={"Authorization": "Bearer " + token})
    page = json.load(urllib.request.urlopen(request, timeout=15))
    ids += [item["employee"]["id"] for item in page["items"]]
    if not page["has_more"]:
        break
    cursor = page["items"][-1]["cursor"]
assert sys.argv[1] in ids, "employee missing from the list"
' "$employee_id"
printf 'PASS the employee is readable by id and in the list\n'

broker=$("${kc[@]}" -n platform get pod -l strimzi.io/cluster=kafka,strimzi.io/broker-role=true -o name | head -1)
read_records() {
    "${kc[@]}" -n platform exec "$broker" -c kafka -- bin/kafka-console-consumer.sh \
    --bootstrap-server localhost:9092 --topic staff.employee.v1 --from-beginning --timeout-ms 15000 \
    --property print.headers=true --property print.key=true 2>/dev/null || true
}

read_records | python3 -c '
import json
import sys
import uuid

employee_id, email = sys.argv[1:]
matching_event = None
for line in sys.stdin:
    parts = line.split("\t", 2)
    if len(parts) != 3 or parts[1] != employee_id:
        continue
    headers, _, value = parts
    if "type:employee.created" not in headers.split(","):
        continue
    event = json.loads(value)
    if event["employee_id"] != employee_id or event["email"] != email:
        continue
    uuid.UUID(event["org_id"])
    uuid.UUID(event["event_id"])
    assert event["seniority"] == "junior" and event["contract_hours_per_week"] == 40, event
    assert event["skill_ids"] == [] and event["occurred_at"], event
    if matching_event is not None:
        assert event["event_id"] == matching_event, "retry emitted a second event"
    matching_event = event["event_id"]
if matching_event is None:
    sys.exit("No matching employee.created record on staff.employee.v1")
print("PASS employee.created appeared with the expected Kafka key, type, and JSON value")
' "$employee_id" "$email"
