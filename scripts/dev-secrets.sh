#!/usr/bin/env bash
set -euo pipefail

kc=(kubectl --context kind-shiftify -n shiftify-dev)

ensure_basic_auth() {
    local name=$1 username=$2 password
    if "${kc[@]}" get secret "$name" >/dev/null 2>&1; then
        return
    fi

    password=$(od -An -N24 -tx1 /dev/urandom | tr -d '[:space:]')
    "${kc[@]}" create secret generic "$name" --type=kubernetes.io/basic-auth \
        --from-literal="username=$username" --from-literal="password=$password"
    "${kc[@]}" label secret "$name" app.kubernetes.io/part-of=shiftify shiftify.io/generated=dev cnpg.io/reload=true
}

ensure_basic_auth staff-db-debezium debezium
ensure_basic_auth staff-db-outbox-cleanup staff_outbox_cleanup
