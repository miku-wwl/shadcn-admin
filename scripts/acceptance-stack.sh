#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$root"
delivery="${1:?Supply source or images}"
export ACCEPTANCE_MODE="${2:?Supply demo or production}"
case "$delivery:$ACCEPTANCE_MODE" in
  source:demo|source:production|images:demo|images:production) ;;
  *) echo "Invalid acceptance mode." >&2; exit 2 ;;
esac
export COMPOSE_PROJECT_NAME="shadcn-r2-${ACCEPTANCE_MODE}-$(openssl rand -hex 6)"
export ACCEPTANCE_EVIDENCE_DIR="$(realpath -m "${ACCEPTANCE_EVIDENCE_DIR:-$root/acceptance}")"
mkdir -p "$ACCEPTANCE_EVIDENCE_DIR"
export ACCEPTANCE_COMPOSE_DIR="$root"
export APP_PORT="${APP_PORT:-18080}" MAILPIT_PORT="${MAILPIT_PORT:-18025}"
export ACCEPTANCE_HTTPS_PORT="${ACCEPTANCE_HTTPS_PORT:-18443}"
export ADMIN_EMAIL=acceptance@example.invalid POSTGRES_DB=shadcn POSTGRES_USER=shadcn
for variable in POSTGRES_PASSWORD ADMIN_PASSWORD APP_TOKEN_SECRET; do
  value="$(openssl rand -hex 24)"
  if [[ "${GITHUB_ACTIONS:-false}" == true ]]; then
    printf '::add-mask::%s\n' "$value"
  fi
  export "$variable=$value"
done
unset value
export SPRING_PROFILES_ACTIVE="$ACCEPTANCE_MODE" OPENAPI_ENABLED=true SESSION_COOKIE_SECURE=false
export REGISTRATION_ENABLED=false SMTP_HOST=mailpit SMTP_PORT=1025 SMTP_AUTH=false SMTP_STARTTLS=false
unset SMTP_USERNAME SMTP_PASSWORD
export APP_BASE_URL="http://127.0.0.1:$APP_PORT" MAILPIT_URL="http://127.0.0.1:$MAILPIT_PORT"
export APP_PUBLIC_URL="$APP_BASE_URL"

fixtures="$(mktemp -d "${RUNNER_TEMP:-/tmp}/shadcn-r2.XXXXXXXX")"
export COMPOSE_FILE="$root/compose.yaml"
profile=()
cleanup() {
  docker compose "${profile[@]}" down --volumes --remove-orphans >/dev/null 2>&1 || true
  rm -rf -- "$fixtures"
}
trap cleanup EXIT

if [[ "$delivery" == images ]]; then
  export ACCEPTANCE_COMPOSE_DIR="$fixtures/deployment"
  mkdir -p "$ACCEPTANCE_COMPOSE_DIR"
  cp "$root/compose.release.yaml" "$root/.env.example" "$ACCEPTANCE_COMPOSE_DIR/"
  export COMPOSE_FILE="$ACCEPTANCE_COMPOSE_DIR/compose.release.yaml"
  umask 077
  printf 'ADMIN_EMAIL=%s\nADMIN_PASSWORD=%s\nPOSTGRES_PASSWORD=%s\nAPP_TOKEN_SECRET=%s\n' \
    "$ADMIN_EMAIL" "$ADMIN_PASSWORD" "$POSTGRES_PASSWORD" "$APP_TOKEN_SECRET" > "$ACCEPTANCE_COMPOSE_DIR/.env"
  umask 022
  for ref in "${SHADCN_FRONTEND_IMAGE:?}" "${SHADCN_BACKEND_IMAGE:?}"; do
    [[ "$ref" =~ ^ghcr\.io/.+@sha256:[0-9a-f]{64}$ ]]
    docker pull --platform linux/amd64 "$ref"
  done
else
  docker compose -f "$root/compose.release.yaml" config --quiet
  # Build in the same Compose project that will start the images.
  docker compose build
fi

if [[ "$ACCEPTANCE_MODE" == demo ]]; then
  profile=(--profile mail)
  export REGISTRATION_ENABLED=true ACCEPTANCE_RESTART=true
else
  export ACCEPTANCE_TLS_DIR="$fixtures/tls"
  mkdir -p "$ACCEPTANCE_TLS_DIR"
  cp "$root/e2e/nginx-https.conf" "$ACCEPTANCE_TLS_DIR/nginx.conf"
  openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj '/CN=127.0.0.1' \
    -addext 'subjectAltName=IP:127.0.0.1' \
    -keyout "$ACCEPTANCE_TLS_DIR/localhost.key" -out "$ACCEPTANCE_TLS_DIR/localhost.crt" 2>/dev/null
  chmod 0644 "$ACCEPTANCE_TLS_DIR/localhost.key"
  export ACCEPTANCE_TLS_IMAGE="${SHADCN_FRONTEND_IMAGE:-$COMPOSE_PROJECT_NAME-frontend}"
  export COMPOSE_FILE="$COMPOSE_FILE:$root/e2e/compose.https.yaml"
  export APP_BASE_URL="https://127.0.0.1:$ACCEPTANCE_HTTPS_PORT" APP_PUBLIC_URL="https://127.0.0.1:$ACCEPTANCE_HTTPS_PORT"
fi

docker compose "${profile[@]}" config --quiet
docker compose "${profile[@]}" up -d --no-build --wait --wait-timeout 120
curl --silent --show-error --fail --retry 12 --retry-connrefused --retry-delay 1 \
  "http://127.0.0.1:$APP_PORT/healthz" >/dev/null
curl --silent --show-error --fail "http://127.0.0.1:$APP_PORT/actuator/health/readiness" \
  | jq -e '.status == "UP"' >/dev/null

if [[ "$delivery" == images ]]; then
  for service in frontend backend; do
    container="$(docker compose ps -q "$service")"
    ref="$(docker inspect --format '{{.Config.Image}}' "$container")"
    if [[ "$service" == frontend ]]; then
      expected="$SHADCN_FRONTEND_IMAGE"
    else
      expected="$SHADCN_BACKEND_IMAGE"
    fi
    [[ "$ref" == "$expected" ]]
    [[ "$(docker inspect --format '{{.Image}}' "$container")" == "$(docker image inspect --format '{{.Id}}' "$expected")" ]]
    [[ "$(docker image inspect --format '{{.Os}}/{{.Architecture}}' "$expected")" == linux/amd64 ]]
    docker image inspect --format '{{json .RepoDigests}}' "$expected" | jq -e --arg ref "$expected" 'index($ref) != null'
  done
fi

postgres="$(docker compose ps -q postgres)"
docker inspect --format '{{json .HostConfig.PortBindings}}' "$postgres" | jq -e 'length == 0' >/dev/null
[[ "$(docker inspect --format '{{.Config.User}}' "$(docker compose ps -q frontend)")" == 101:101 ]]
[[ "$(docker inspect --format '{{.Config.User}}' "$(docker compose ps -q backend)")" == 10001:10001 ]]
if [[ "$ACCEPTANCE_MODE" == demo ]]; then
  curl --silent --show-error --fail "$APP_BASE_URL/v3/api-docs" > "$fixtures/openapi.raw.json"
  node scripts/openapi.mjs "$fixtures/openapi.raw.json" "$ACCEPTANCE_EVIDENCE_DIR/openapi.json"
  cmp "$ACCEPTANCE_EVIDENCE_DIR/openapi.json" docs/openapi.json
  if timeout 90s docker compose run --rm --no-deps \
      -e SPRING_PROFILES_ACTIVE=production -e APP_PUBLIC_URL=https://127.0.0.1 \
      backend > "$fixtures/rejected-demo.log" 2>&1; then
    echo "Production unexpectedly accepted the demo database." >&2
    exit 1
  fi
  grep -qF 'Production requires a separate database without demo seed data.' "$fixtures/rejected-demo.log"
else
  curl --silent --show-error --fail --cacert "$ACCEPTANCE_TLS_DIR/localhost.crt" "$APP_BASE_URL/healthz" >/dev/null
  demo_rows="$(docker compose exec -T postgres psql -U shadcn -d shadcn -At -v ON_ERROR_STOP=1 <<'SQL'
SELECT (SELECT count(*) FROM users WHERE demo)
     + (SELECT count(*) FROM tasks WHERE demo)
     + (SELECT count(*) FROM sales_transactions WHERE demo)
     + (SELECT count(*) FROM analytics_daily WHERE demo)
     + (SELECT count(*) FROM subscriptions WHERE demo);
SQL
)"
  [[ "$demo_rows" == 0 ]]
fi
pnpm test:e2e

jq -n --arg mode "$ACCEPTANCE_MODE" --arg delivery "$delivery" \
  --arg revision "$(git rev-parse HEAD)" \
  --arg frontend "${SHADCN_FRONTEND_IMAGE:-source}" --arg backend "${SHADCN_BACKEND_IMAGE:-source}" \
  '{mode:$mode, delivery:$delivery, sourceRevision:$revision, frontend:$frontend, backend:$backend,
    postgresHostPort:false, health:"UP", result:"passed"}' \
  > "$ACCEPTANCE_EVIDENCE_DIR/${delivery}-${ACCEPTANCE_MODE}.json"
