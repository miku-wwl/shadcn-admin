#!/usr/bin/env bash
set -euo pipefail

[[ "${TAG:?}" =~ ^v(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$ ]]
[[ "${CI_RUN:?}" =~ ^[1-9][0-9]*$ ]]
[[ "${GITHUB_REPOSITORY:?}" == miku-wwl/shadcn-admin ]]
[[ "${GITHUB_REF:?}" == refs/heads/main ]]
[[ "$(git rev-parse HEAD)" == "${GITHUB_SHA:?}" ]]
[[ "$(git ls-remote origin refs/heads/main | cut -f1)" == "$GITHUB_SHA" ]]
tag_ref="$(git ls-remote origin "refs/tags/$TAG")"
[[ -z "$tag_ref" ]]
release_tags="$(gh api --paginate "repos/$GITHUB_REPOSITORY/releases" --jq '.[].tag_name')"
if grep -Fxq "$TAG" <<< "$release_tags"; then
  echo "Release tag $TAG already exists." >&2
  exit 1
fi
gh run view "$CI_RUN" --repo "$GITHUB_REPOSITORY" \
  --json headSha,headBranch,workflowName,status,conclusion,event |
  jq -e --arg sha "$GITHUB_SHA" '.headSha == $sha and .headBranch == "main" and
    .workflowName == "Continuous Integration" and .status == "completed" and
    .conclusion == "success" and (.event == "workflow_dispatch" or .event == "push")' >/dev/null
