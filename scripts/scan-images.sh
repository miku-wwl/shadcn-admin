#!/usr/bin/env bash
set -euo pipefail

output="${1:?Supply evidence directory}"
frontend="${2:?Supply frontend image}"
backend="${3:?Supply backend image}"
root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
node="$(awk '$1 == "FROM" && $4 == "frontend-deps" {print $2}' "$root/Dockerfile")"
jdk="$(awk '$1 == "FROM" && $4 == "backend-build" {print $2}' "$root/Dockerfile")"
postgres="$(awk '$1 == "image:" && $2 ~ /^postgres:/ {print $2}' "$root/compose.release.yaml")"
mailpit="$(awk '$1 == "image:" && $2 ~ /^axllent\/mailpit:/ {print $2}' "$root/compose.release.yaml")"
[[ -n "$node" && -n "$jdk" && -n "$postgres" && -n "$mailpit" ]]

mkdir -p "$output"
cache="${TRIVY_CACHE_DIR:-$HOME/.cache/trivy}"
trivy image --download-db-only --no-progress --quiet
trivy image --download-java-db-only --no-progress --quiet
cp "$cache/db/metadata.json" "$output/trivy-db.json"
cp "$cache/java-db/metadata.json" "$output/trivy-java-db.json"

failed=0
raw="$(mktemp)"
trap 'rm -f -- "$raw"' EXIT
for image in "frontend=$frontend" "backend=$backend" "postgres=$postgres" "mailpit=$mailpit" \
  "node-build=$node" "jdk-build=$jdk"; do
  name="${image%%=*}"
  ref="${image#*=}"
  trivy image --skip-db-update --skip-java-db-update --no-progress --quiet --timeout 10m \
    --scanners vuln --pkg-types os,library --format json --output "$raw" "$ref"
  jq -e '.SchemaVersion and .Metadata and (.Results | length > 0)' "$raw" >/dev/null
  jq --arg ref "$ref" '{
    image:$ref, imageId:.Metadata.ImageID, platform:.Metadata.ImageConfig.architecture,
    digestReferences:.Metadata.RepoDigests,
    results:[.Results[] | {type:.Type, class:.Class,
      findings:[.Vulnerabilities[]? | {id:.VulnerabilityID, package:.PkgName,
        version:.InstalledVersion, fixedVersion:.FixedVersion, severity:.Severity,
        status:.Status, source:.PrimaryURL}]}]
  }' "$raw" > "$output/$name-vulnerabilities.json"
  if [[ "$name" == frontend || "$name" == backend ]]; then
    trivy image --skip-db-update --skip-java-db-update --no-progress --quiet --timeout 10m \
      --format cyclonedx --output "$output/$name-sbom.cdx.json" "$ref"
    jq -e --arg ref "$ref" '.bomFormat == "CycloneDX" and .specVersion and
      (.components | length > 0) and (.metadata.component.name == $ref or
        any(.metadata.component.properties[]?; .value == $ref))' \
      "$output/$name-sbom.cdx.json" >/dev/null
    if [[ "$name" == backend ]]; then
      jq -e 'any(.components[]; (.purl // "") | startswith("pkg:maven/"))' \
        "$output/$name-sbom.cdx.json" >/dev/null
    fi
    if jq -e 'any(.results[].findings[]; .severity == "CRITICAL" or .severity == "HIGH")' \
      "$output/$name-vulnerabilities.json" >/dev/null; then
      echo "$name contains Critical or High runtime findings. See the archived scan." >&2
      failed=1
    fi
  fi
  if [[ "$name" == postgres || "$name" == mailpit ]]; then
    if jq -e 'any(.results[].findings[];
      (.severity == "CRITICAL" or .severity == "HIGH") and
      (.package | test("^postgresql(-(client-)?[0-9]+)?$|^github\\.com/axllent/mailpit$")))' \
      "$output/$name-vulnerabilities.json" >/dev/null; then
      echo "$name contains a Critical or High service-package finding." >&2
      failed=1
    fi
  fi
done
exit "$failed"
