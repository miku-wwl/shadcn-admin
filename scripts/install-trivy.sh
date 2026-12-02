#!/usr/bin/env bash
set -euo pipefail

destination="${1:?Supply the destination directory}"
version=0.77.0
archive="trivy_${version}_Linux-64bit.tar.gz"
sha=c9504e6ff8184b91e8e7266c84ad8538f76347f1e5488e07cb083855883cd9a6
mkdir -p "$destination"
curl --silent --show-error --fail --location --retry 3 \
  "https://github.com/aquasecurity/trivy/releases/download/v$version/$archive" -o "$destination/$archive"
(
  cd "$destination"
  printf '%s  %s\n' "$sha" "$archive" | sha256sum --check --strict
  tar -xzf "$archive" trivy
)
"$destination/trivy" --version
