# Architecture

The root Vite frontend talks to `/api/v1` through Nginx in Compose and through the Vite server proxy during development. React Hook Form and Zod handle forms, TanStack Query owns server data, and Zustand keeps the current user in memory. TanStack Table keeps sorting, filtering, pagination and faceting client-side using stable entity IDs.

```mermaid
flowchart LR
    Browser <-->|Same-origin SPA and API| Nginx
    Nginx <-->|/api/v1| SpringBoot[Spring Boot]
    SpringBoot <-->|JPA, JDBC, Flyway, sessions| PostgreSQL
    SpringBoot -->|Account email| SMTP[SMTP or local Mailpit]
```

## Application and storage

Spring MVC controllers accept request DTOs and delegate to transactional services in the auth, users, tasks, dashboard, chats, integrations, settings, notifications and audit packages. JPA maps the user and task entities. JdbcClient handles session-adjacent data, aggregations, settings and chat queries. Flyway owns the schema. Hibernate validates mappings at startup with Open Session in View disabled.

- `users` has a UUID primary key and case-insensitive database uniqueness for usernames and emails. User removal clears personal settings, credentials, tokens and integration preferences, and anonymizes the remaining row so audit and message references stay intact.
- User administration takes a PostgreSQL transaction advisory lock. Target rows are locked for changes, and each bulk request either commits every permitted change or rolls back. The transaction checks that at least one active superadmin with usable credentials remains.
- Tasks use a PostgreSQL sequence. Imports can reserve explicit IDs with the same transaction lock as generated IDs. CSV validation happens before writes.
- Chat membership is constrained by foreign keys. A unique key deduplicates direct chats. The server uses the authenticated sender ID and serves message history with an exclusive cursor. The browser polls active chats while visible.
- Settings are keyed by user and section. The verified email comes from the user's account, and the database requires the security-email flag on notification preferences. Integration toggles are keyed by user and catalog item.
- Revenue uses `numeric(14,2)` and `BigDecimal`. Reporting tables identify demo data, and queries select the configured data source. The demo runner seeds a date-anchored dataset once in one transaction. Separate development and production databases keep the datasets operationally distinct.

## Authentication and mail

Login verifies BCrypt and rotates the HTTP session ID. Spring Session JDBC stores the security context and CSRF secret. The browser keeps the CSRF header value in memory and binds protected requests to the account shown in the current tab. Settings and conversation membership are resolved using the session's user ID. Role, status, email and password changes invalidate sessions through the credential revision and JDBC revocation.

Verification codes have a 10-minute lifetime and five attempts per code. Reset links expire in 30 minutes and invitations in 48 hours. Only HMAC digests are stored. Rate counters are keyed by purpose and derived IP or account identifiers. Resend has a 60-second cooldown. Account mail is queued in process after the database transaction commits. An SMTP outage or process failure can interrupt delivery. Request a fresh code or link after the cooldown. Use a durable encrypted outbox if stronger delivery guarantees become a deployment requirement.

## Deployment and operations

The frontend and backend run as non-root containers. The database network has no public binding. Nginx forwards cookies and returns backend API status codes unchanged. The public proxy exposes safe health, readiness and liveness responses. Production disables Swagger. Actuator retains internal metrics, and Actuator management routes other than health are denied.

The default Compose database role owns its local database. For a managed production PostgreSQL cluster, configure a dedicated non-superuser database owner with schema migration access. Terminate TLS and set secure session cookies. Choose a trusted ingress and configure its client-IP forwarding before running a large deployment behind multiple proxy layers. The supplied Nginx uses its observed remote address for forwarding. Use a secret manager or protected environment file for deployment values.

Use separately backed up PostgreSQL data and migration review for upgrades. CI uses distinct ephemeral credentials for each Compose run and retains sanitized machine-readable test evidence and coverage. The release workflow verifies the image digests with a source-free Compose deployment. Checkout line endings are fixed to LF for cross-platform Prettier and Linux builds, with Windows command wrappers using CRLF. See the [security model](security.md).
