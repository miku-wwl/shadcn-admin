# Round 2 acceptance evidence

Target distribution `v1.0.0`. Frontend upstream version `2.2.1`. The baseline is `b5efd327eddf59888649b6812bcdc89d2c28a7d5`. The release workflow records the exact candidate commit and image digests in the generated release manifest and acceptance attachment.

## Local execution

The implementation commit is `843da3d241ed5ceccffe1ce32ac436896427fc6c`. Local acceptance ran on Windows with Docker 29.9.3, Compose 5.7.0, Node 24.23.0, pnpm 12.23.0, Temurin 21.0.13.1 and Maven 3.9.16.

| Suite               | Passing tests | Line coverage | Branch coverage |
| ------------------- | ------------- | ------------- | --------------- |
| Vitest browser      | 134           | 36.30%        | 25.16%          |
| Java and PostgreSQL | 18            | 91.26%        | 65.64%          |

The local runtime scan reported zero Critical and High findings in the built frontend and backend images and zero npm production advisories. CycloneDX 1.7 output inventoried 71 frontend image components and 255 backend image components. The final release workflow rescans its own image digests.

## Reproduce

- Use Node.js 24 and pnpm 12.23.0. Run `pnpm install --frozen-lockfile`, `pnpm lint`, `pnpm format:check`, `pnpm test:browser:install`, `pnpm test:coverage` and `pnpm build`.
- Use Java 21 and Docker. Run `./mvnw -B -ntp clean verify` from `backend/`. On Windows use `pnpm.cmd` and `mvnw.cmd`.
- On a clean Linux runner execute `bash scripts/acceptance-stack.sh source demo` and `bash scripts/acceptance-stack.sh source production`. Both scripts use isolated Compose volumes and ephemeral credentials.
- CI generates runtime scans and CycloneDX SBOMs with checksum-pinned Trivy 0.77.0. It scans the actual runtimes and inventories PostgreSQL, Mailpit, Node build and JDK build images. The npm advisory scan uses the public registry against the frozen dependency graph.

## Evidence checks

| Check             | Evidence                                                                                                                                                                                                                                                                                                                                                                           |
| ----------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| Baseline          | Windows Node 24.23.0 and pnpm 12.23.0 completed lint, formatting, browser installation, 132 tests and build. Temurin Java 21.0.13.1 and Maven 3.9.16 ran 14 Testcontainers tests.                                                                                                                                                                                                  |
| Authorization     | Real cookie, HTTP role matrix, private chat membership, strict DTO fields and account-scoped settings. Covered by `AdminApiTest` and the browser tests.                                                                                                                                                                                                                            |
| Production        | An isolated HTTPS reverse proxy exercises actual login, Secure cookie, disabled Swagger, registration default, health exposure and no seeded records.                                                                                                                                                                                                                              |
| Restart           | Record-level comparisons cover selected users, task values, conversation membership and messages, five settings sections, integration options and audit IDs. Browser and member sessions are checked after restarting both PostgreSQL and the API. The check verifies the old bootstrap password stays invalid, deleted demo rows stay deleted and Flyway history stays unchanged. |
| API specification | Captured from running Spring Boot, canonicalized with a relative server URL and validated against the 49 method/path combinations in `scripts/openapi.mjs`. CI compares a fresh capture to the committed document.                                                                                                                                                                 |
| Evidence handling | CI uploads sanitized test counts and statuses, frontend and backend coverage, OpenAPI, image scans and SBOMs. The release bundle includes a manifest and checksums.                                                                                                                                                                                                                |

Coverage reports describe what the automated suites execute. The browser suite covers representative workflows. Scheduled cleanup, SMTP relay certificate failures, some exception branches and high-volume deployment patterns have less direct coverage. Production HTTPS acceptance uses isolated synthetic data and a temporary trust configuration. It does not establish a public deployment.

[Continuous Integration](https://github.com/miku-wwl/shadcn-admin/actions/workflows/ci.yml) · [Round 2 review](review-round-2.md)
