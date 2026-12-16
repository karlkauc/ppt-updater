#!/usr/bin/env bash
# PostgreSQL-Integrationstest (PostgresIT) gegen einen frischen Docker-Container.
# Sicherheit: Port nur auf 127.0.0.1, Zufallspasswort nur als Umgebungsvariable, Container wird danach entfernt.
set -euo pipefail
cd "$(dirname "$0")/.."

IMAGE="${POSTGRES_IMAGE:-postgres:17}"
NAME="ppt-updater-pg-test-$$"
PASSWORD="$(openssl rand -base64 32 | tr -d '/+=' | cut -c1-32)"

docker run -d --rm --name "$NAME" -p 127.0.0.1::5432 \
    -e POSTGRES_PASSWORD="$PASSWORD" -e POSTGRES_USER=ppt -e POSTGRES_DB=ppt "$IMAGE" >/dev/null
trap 'docker stop "$NAME" >/dev/null' EXIT

PORT="$(docker port "$NAME" 5432/tcp | head -1 | sed 's/.*://')"
for _ in $(seq 1 60); do
    docker exec "$NAME" pg_isready -U ppt -d ppt >/dev/null 2>&1 && break
    sleep 1
done
sleep 2

PPT_TEST_POSTGRES_URL="jdbc:postgresql://127.0.0.1:$PORT/ppt" \
PPT_TEST_POSTGRES_USER=ppt \
PPT_TEST_POSTGRES_PASSWORD="$PASSWORD" \
    ./gradlew :ppt-updater-core:test --tests '*PostgresIT*' --rerun "$@"
