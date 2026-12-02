#!/usr/bin/env bash
set -euo pipefail

output="${1:?Supply evidence directory}"
mkdir -p "$output"
for scope in all production; do
  flags=()
  if [[ "$scope" == production ]]; then flags=(--prod); fi
  raw="$(mktemp)"
  # pnpm exits nonzero for both findings and registry errors.
  pnpm audit "${flags[@]}" --registry=https://registry.npmjs.org --json > "$raw" || true
  jq -e '.metadata.vulnerabilities and (.error | not)' "$raw" >/dev/null
  jq '{
    totals:.metadata.vulnerabilities,
    findings:[.advisories[]? | {id:.github_advisory_id, package:.module_name,
      severity, fixedVersion:.patched_versions, source:.url,
      installed:[.findings[] | {version, paths}]}]
  }' "$raw" > "$output/pnpm-$scope.json"
  rm -f -- "$raw"
done
jq -e '.totals.high == 0 and .totals.critical == 0' "$output/pnpm-production.json" >/dev/null
# The retained advisory is restricted to the route generator's trusted build inputs.
jq -e 'all(.findings[] | select(.severity == "high" or .severity == "critical");
  .id == "GHSA-mrhx-c7xc-m3w5" and .package == "zod" and
  all(.installed[]; .version == "3.25.76" and
    all(.paths[]; startswith(".>@tanstack/router-plugin>"))))' "$output/pnpm-all.json" >/dev/null
