#!/usr/bin/env bash
set -euo pipefail

output="${1:?Supply evidence directory}"
frontend="${2:?Supply frontend image}"
backend="${3:?Supply backend image}"
node="$(awk '$1 == "FROM" && $4 == "frontend-deps" {print $2}' Dockerfile)"
jdk="$(awk '$1 == "FROM" && $4 == "backend-build" {print $2}' Dockerfile)"
postgres="$(awk '$1 == "image:" && $2 ~ /^postgres:/ {print $2}' compose.release.yaml)"
mailpit="$(awk '$1 == "image:" && $2 ~ /^axllent\/mailpit:/ {print $2}' compose.release.yaml)"
[[ -n "$node" && -n "$jdk" && -n "$postgres" && -n "$mailpit" ]]
bash scripts/scan-images.sh "$output" \
  "frontend=$frontend" "backend=$backend" "postgres=$postgres" "mailpit=$mailpit" \
  "node-build=$node" "jdk-build=$jdk"
