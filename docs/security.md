# Security model

The API uses same-origin session authentication. Spring Security checks BCrypt hashes with cost 12. New passwords require 12 Unicode characters and at most 72 UTF-8 bytes. The bootstrap password has a higher minimum and is used on the first database initialization. Invalid sign-in responses use the same message for unknown, inactive and unverified accounts. Demo accounts have no usable credentials.

Spring Session stores session state in PostgreSQL. Login changes the session ID, explicitly saves the security context and invalidates the old CSRF token. Sessions expire after 30 minutes of inactivity. Logout invalidates the current session. Password, role, status and email changes revoke existing sessions and advance the account's authorization version. Critical writes check the current version inside their database transaction. The browser keeps account and CSRF state in memory. Tabs on the same origin receive sign-in and sign-out notifications, and protected requests carry the expected account ID so a stale screen cannot act under a changed cookie.

Unsafe methods, including login and logout, require the session's CSRF header. The frontend retries once after an explicit CSRF rejection and retains the expected account. Other failed mutations require a new user action. The auth and API responses carry cache controls from Spring Security. The proxy serves the SPA and API on one origin.

## Authorization matrix

All protected operations require a current session. The matrix lists HTTP groups and the role constraints exercised by the regression suite.

| Endpoint group                                        | Superadmin                          | Admin                                  | Manager      | Cashier      |
| ----------------------------------------------------- | ----------------------------------- | -------------------------------------- | ------------ | ------------ |
| `GET /auth/me`, `POST /auth/logout`, dashboard        | Own session                         | Own session                            | Own session  | Own session  |
| Users list and detail                                 | Read                                | Read                                   | Read         | 403          |
| User creation, edit, delete, invites and bulk actions | All roles within account invariants | Manager and cashier targets and grants | 403          | 403          |
| Task list, detail and export                          | Read                                | Read                                   | Read         | Read         |
| Task create, edit, delete, import and bulk actions    | Write                               | Write                                  | Write        | 403          |
| Chat contacts and conversation creation               | Allowed                             | Allowed                                | Allowed      | Allowed      |
| Chat history and send                                 | Members only                        | Members only                           | Members only | Members only |
| Settings                                              | Own account                         | Own account                            | Own account  | Own account  |
| Integration list and update                           | Own preferences                     | Own preferences                        | 403          | 403          |
| Audit list                                            | Read                                | Read                                   | 403          | 403          |

Admins cannot administer peer admins or superadmins. Administrators cannot delete themselves. A transaction advisory lock and a fresh authorization check protect the last enabled superadmin. Unauthorized bulk requests roll back together. Chat messages use the server-resolved sender and a membership foreign key. Nonmembers receive 404 for conversation access.

## Account email and throttling

Signup, when enabled, creates an unverified cashier. OTPs expire after 10 minutes and allow five attempts. Reset links expire after 30 minutes and invitation links after 48 hours. The database stores purpose-bound HMAC digests. Tokens are replaced and consumed under the account row lock. Reset and invitation links keep the token in the browser fragment. Account and IP buckets expire in one minute, and old counters are pruned every five minutes. Nginx also limits CSRF requests per observed client address.

Email delivery is queued after commit. Its bounded in-process queue and SMTP timeouts limit outstanding work. Delivery can fail during an SMTP outage or process shutdown. The application records a generic delivery error, and the user can request a fresh challenge after the cooldown. Set `SMTP_STARTTLS=true` for a production relay with STARTTLS and a valid certificate. Mailpit is a loopback development fixture.

## Production deployment

Use the production profile with an HTTPS `APP_PUBLIC_URL`, a dedicated database, a protected environment file or secret manager and an SMTP relay. The production profile forces Secure cookies, disables Swagger, and rejects a demo-seeded database. Cookies are HttpOnly with SameSite=Lax. Registration defaults to disabled. Expose health, readiness and liveness through Nginx. The proxy hides other Actuator paths. Terminate HTTPS at the edge and apply HSTS there.

Keep Spring Boot and PostgreSQL on private networks. The source and release recipes bind the frontend and optional Mailpit to loopback. Nginx replaces forwarded client headers before passing traffic to Spring. Set `TRUSTED_PROXY_CIDR` to the exact ingress address or narrow subnet only when direct client access to Nginx is blocked and the ingress replaces `X-Forwarded-For` with its observed client address. Use a unique per-instance token key and keep shared environments out of the backend network. The default Compose database role initializes the cluster. In a managed deployment use a dedicated database owner without cluster-wide superuser privileges.

Audit entries contain account IDs, operation, target, result, time and a generated request ID. Nginx access logs use the request path without query parameters. Back up PostgreSQL to protected storage and define retention and access controls for audit history and backup media.

## Verification and residual risks

The review uses OWASP ASVS and API Security Top 10 for guidance. Verification covers real HTTP authorization, CSRF, session lifecycle, account isolation, demo and HTTPS production profiles, email challenge consumption and representative concurrent writes. CI archives summaries and coverage while omitting raw traces, SMTP messages and full request payloads.

Trivy scans the frontend and backend runtime images by image reference and generates CycloneDX SBOMs. The release gate requires zero Critical and High findings in both application runtime image reports and the npm production dependency report. The complete npm, database, Mailpit and build-image reports remain visible for applicability review and operator maintenance. The frontend SBOM inventories the Nginx image packages. The separate frozen-lockfile audit inventories JavaScript dependencies bundled into static assets.

See the [v1.0.0 review findings](https://github.com/miku-wwl/shadcn-admin/releases/download/v1.0.0/shadcn-admin-v1.0.0-review-report.md), [OWASP ASVS](https://github.com/OWASP/ASVS/) and the [OWASP API Security Top 10](https://api-security.owasp.org/editions/2023/en/0x00-header/).
