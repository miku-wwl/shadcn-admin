"""Package verified evidence and a source-free Docker deployment."""

import hashlib
import json
import os
import re
import shutil
import xml.etree.ElementTree as ET
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

tag = os.environ["TAG"]
version = tag.removeprefix("v")
source = os.environ["GITHUB_SHA"]
repository = os.environ["GITHUB_REPOSITORY"]
ci_id = os.environ["CI_RUN"]
release_run = os.environ["GITHUB_RUN_ID"]
ci_url = f"https://github.com/{repository}/actions/runs/{ci_id}"
release_run_url = f"https://github.com/{repository}/actions/runs/{release_run}"
refs = {service: os.environ[f"SHADCN_{service.upper()}_IMAGE"] for service in ("frontend", "backend")}
evidence = Path("acceptance/release")
ci = Path("acceptance/ci")
assets = Path("acceptance/assets")
assets.mkdir(parents=True, exist_ok=False)
prefix = f"shadcn-admin-{tag}"


def read_json(path):
    return json.loads(Path(path).read_text(encoding="utf-8"))


def put(name, body):
    (assets / name).write_text(body, encoding="utf-8", newline="\n")


for service, ref in refs.items():
    if not re.fullmatch(rf"ghcr\.io/{re.escape(repository)}-{service}@sha256:[0-9a-f]{{64}}", ref):
        raise SystemExit(f"Invalid {service} image evidence.")

for mode in ("demo", "production"):
    deployed = read_json(evidence / f"images-{mode}.json")
    if (
        deployed["result"] != "passed" or deployed["health"] != "UP"
        or deployed["sourceRevision"] != source or deployed["postgresHostPort"]
        or any(deployed[service] != ref for service, ref in refs.items())
    ):
        raise SystemExit(f"Image deployment evidence disagrees for {mode}.")


def junit(filename):
    totals = ET.parse(filename).getroot().attrib
    if any(int(totals[key]) for key in ("failures", "errors", "skipped")):
        raise SystemExit("Prerequisite JUnit results include a failed or skipped test.")
    return int(totals["tests"])


def playwright(mode):
    results = read_json(evidence / f"playwright-{mode}.json")
    if results["status"] != "passed" or not results["tests"] or any(
        test["status"] != "passed" for test in results["tests"]
    ):
        raise SystemExit(f"Incomplete Playwright results for {mode}.")
    return len(results["tests"])


frontend_tests = junit(ci / "frontend-evidence/frontend-junit.xml")
backend_tests = junit(ci / "backend-evidence/backend-junit.xml")
demo_tests, production_tests = [playwright(mode) for mode in ("demo", "production")]
frontend_coverage = read_json(ci / "frontend-evidence/frontend-coverage.json")["total"]
backend_counters = {
    counter.get("type"): (int(counter.get("covered")), int(counter.get("missed")))
    for counter in ET.parse(ci / "backend-evidence/backend-coverage.xml").getroot().findall("counter")
}


def backend_pct(kind):
    covered, missed = backend_counters[kind]
    return 100 * covered / (covered + missed)


audits = {
    scope: read_json(ci / f"supply-chain-evidence/pnpm-{scope}.json")
    for scope in ("production", "all")
}
vulnerability_report = {
    "scanner": "Trivy 0.77.0",
    "database": read_json(evidence / "trivy-db.json"),
    "javaDatabase": read_json(evidence / "trivy-java-db.json"),
    "images": [read_json(path) for path in sorted(evidence.glob("*-vulnerabilities.json"))],
    "npmAudit": audits,
}
if len(vulnerability_report["images"]) != 6:
    raise SystemExit("Expected six image scan reports.")
for service, ref in refs.items():
    scan = next(item for item in vulnerability_report["images"] if item["image"] == ref)
    if any(finding["severity"] in ("HIGH", "CRITICAL")
           for result in scan["results"] for finding in result["findings"]):
        raise SystemExit(f"{service} contains a severe runtime finding.")
    sbom = evidence / f"{service}-sbom.cdx.json"
    bom = read_json(sbom)
    if bom["bomFormat"] != "CycloneDX" or not bom["components"]:
        raise SystemExit(f"{service} SBOM is incomplete.")
    shutil.copyfile(sbom, assets / f"{prefix}-{service}-sbom.cdx.json")

put(f"{prefix}-vulnerability-report.json", json.dumps(vulnerability_report, indent=2) + "\n")
shutil.copyfile("docs/review-round-2.md", assets / f"{prefix}-review-report.md")
shutil.copyfile(evidence / "openapi.json", assets / f"{prefix}-openapi.json")

image_refs = {}
compose = Path("compose.release.yaml").read_text(encoding="utf-8")
for service, ref in refs.items():
    image, digest = ref.split("@", 1)
    stable = f"{image}:{version}"
    pinned = f"{stable}@{digest}"
    compose, replacements = re.subn(rf"\$\{{SHADCN_{service.upper()}_IMAGE:-[^}}]+}}", pinned, compose)
    if replacements != 1:
        raise SystemExit(f"Cannot pin {service} in the deployment file.")
    image_refs[service] = {"tag": stable, "digest": digest, "pinned": pinned}

instructions = f"""# Shadcn Admin {tag}

Install Docker with Docker Compose v2 or later. Extract the ZIP into an empty
directory, copy `.env.example` to `.env`, and fill in `POSTGRES_PASSWORD`,
`ADMIN_EMAIL`, `ADMIN_PASSWORD` and `APP_TOKEN_SECRET`. Choose an HTTPS origin
and configure SMTP for a production deployment. See the
[repository setup guide](https://github.com/{repository}/blob/{source}/README.md).

```sh
docker compose -f compose.release.yaml pull
docker compose -f compose.release.yaml up -d --wait
```

The local application listens on http://127.0.0.1:8080. Set `APP_PUBLIC_URL` to
the browser origin. PostgreSQL retains data and sessions in the project volume.
Back up that volume before upgrades. Choose a separate project for demo data.
The verified image platform is `linux/amd64`.
"""
with ZipFile(assets / f"{prefix}-deployment.zip", "w", compression=ZIP_DEFLATED) as deployment:
    deployment.writestr("compose.release.yaml", compose)
    deployment.writestr("DEPLOYMENT.md", instructions)
    for file in (".env.example", "LICENSE"):
        deployment.write(file, arcname=file)

stats = (
    f"- Frontend: {frontend_tests} tests, {frontend_coverage['lines']['pct']}% line and "
    f"{frontend_coverage['branches']['pct']}% branch coverage.\n"
    f"- Backend: {backend_tests} tests, {backend_pct('LINE'):.2f}% line and "
    f"{backend_pct('BRANCH'):.2f}% branch coverage.\n"
    f"- Image-only Playwright: {demo_tests} demo tests and {production_tests} HTTPS production tests.\n"
    "- Both application runtime image scans reported zero Critical or High findings. See the separate companion and build-image results.\n"
)
put(
    f"{prefix}-acceptance-report.md",
    f"# Release acceptance for {tag}\n\nRevision `{source}`. The published images were pulled by digest "
    f"and tested through isolated Compose projects. The production check used a real TLS listener and "
    f"a dedicated temporary database. [Source CI]({ci_url}) · [Release workflow]({release_run_url})\n\n"
    f"{stats}\n{Path('docs/acceptance-report.md').read_text(encoding='utf-8')}",
)

manifest_name = f"{prefix}-release-manifest.json"
manifest = {
    "version": tag,
    "sourceRevision": source,
    "platforms": ["linux/amd64"],
    "images": image_refs,
    "prerequisiteCiRun": ci_url,
    "releaseWorkflowRun": release_run_url,
    "attachments": sorted([path.name for path in assets.iterdir()] + [manifest_name, "SHA256SUMS"]),
}
put(manifest_name, json.dumps(manifest, indent=2) + "\n")
put("SHA256SUMS", "".join(
    f"{hashlib.sha256(path.read_bytes()).hexdigest()}  {path.name}\n"
    for path in sorted(assets.iterdir())
))
release_image_list = "".join(f"- `{item['pinned']}`\n" for item in image_refs.values())
Path("acceptance/release-notes.md").write_text(
    f"""This fork packages the Shadcn Admin React interface and a Java 21 / Spring Boot API
with PostgreSQL. Account administration, tasks and CSV, private chat, settings and
audit history use the real database. Authentication uses BCrypt, database-backed
sessions, CSRF protection and role-based access checks.

## Deploy

Extract [the deployment ZIP](https://github.com/{repository}/releases/download/{tag}/{prefix}-deployment.zip),
fill in the environment values described in its `DEPLOYMENT.md`, then run:

```sh
docker compose -f compose.release.yaml pull
docker compose -f compose.release.yaml up -d --wait
```

The tested platform is `linux/amd64`.

{release_image_list}
For a source build, use the [setup guide](https://github.com/{repository}/blob/{source}/README.md)
and `docker compose up -d --build --wait`. Back up PostgreSQL before upgrading.
Keep the original project and volume names to reuse the existing database.

## Verification

{stats}
See the review, SBOMs, scan report and acceptance report in the attachments.
Commerce and traffic data are synthetic in demo mode. Production requires TLS,
SMTP and a real data ingestion integration for commerce and traffic metrics.
Third-party connection status remains unconfigured. OAuth, billing and mobile
push delivery are unavailable.

The original frontend is [Shadcn Admin by satnaing](https://github.com/satnaing/shadcn-admin).
This fork is distributed under the MIT license.
""",
    encoding="utf-8",
)
