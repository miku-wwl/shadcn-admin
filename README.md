# Shadcn Admin

Shadcn Admin is an administration platform with the original React and Shadcn UI dashboard, a Spring Boot REST API, and PostgreSQL. It includes account administration, task tracking, private chat, user preferences, and audit history. The frontend retains the original routes, responsive layouts, RTL, and theme controls.

![Shadcn Admin dashboard](public/images/shadcn-admin.png)

```mermaid
flowchart LR
    Browser -->|Same-origin HTTPS or local HTTP| Nginx
    Nginx -->|Static Vite build| Browser
    Nginx -->|/api/v1| SpringBoot[Spring Boot]
    SpringBoot -->|JPA, JDBC, Flyway, sessions| PostgreSQL
    SpringBoot -->|Account email| SMTP[SMTP or local Mailpit]
```

## Stack and repository

| Location                                | Purpose                                                                                           |
| --------------------------------------- | ------------------------------------------------------------------------------------------------- |
| `src/`                                  | React 19, TypeScript, Vite, Tailwind, Shadcn UI, TanStack Router, Query and Table                 |
| `backend/`                              | Java 21, Spring Boot 4.0.10, Spring Security, Spring Session JDBC, JPA, OpenAPI and Maven Wrapper |
| `backend/src/main/resources/db/`        | PostgreSQL 17.11 Flyway migrations and optional demo seed                                         |
| `Dockerfile`, `compose.yaml`, `deploy/` | Frontend and backend container builds, PostgreSQL, Mailpit and Nginx                              |
| `e2e/`, `.github/workflows/ci.yml`      | Playwright workflows and GitHub Actions checks                                                    |

[Architecture and deployment details](docs/architecture.md) · [API routes and data contracts](docs/api.md)

## Docker quick start

Install Docker Engine or Docker Desktop with the Compose plugin. The repository pins Node.js and pnpm for frontend development and Java 21 with Maven Wrapper for backend development. Docker supplies those tools when building the images.

```bash
git clone https://github.com/miku-wwl/shadcn-admin.git
cd shadcn-admin
cp .env.example .env
```

On Windows PowerShell, use `Copy-Item .env.example .env` and `notepad .env`. Supply your administrator email, a strong password, a unique PostgreSQL password, and a separate random token secret in `.env` before running Compose. Generate 24-byte or 32-byte hexadecimal values with `openssl rand -hex 24` or `openssl rand -hex 32` where available. Use a password manager on Windows if OpenSSL is unavailable. The administrator password requires at least 16 characters, eight distinct characters, and a maximum of 72 UTF-8 bytes.

```bash
docker compose config --quiet
docker compose up -d --build --wait
docker compose ps
curl --fail http://127.0.0.1:8080/actuator/health/readiness
```

Open [the application](http://localhost:8080) and sign in with the credentials you supplied. On Windows, use [the IPv4 loopback address](http://127.0.0.1:8080) if localhost resolves to IPv6 first. Set `APP_PUBLIC_URL=http://127.0.0.1:8080` in that case so the email links use the same address. The bootstrap account is created on the first initialization of the database. Subsequent starts retain the account and its current password.

### Environment variables

| Variables                                                                                             | Configuration                                                                                  |
| ----------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------- |
| `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`                                                   | Database identity and required password                                                        |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD`                                                                       | First administrator credentials                                                                |
| `APP_TOKEN_SECRET`                                                                                    | Required high-entropy key of at least 32 characters for account challenges and rate-limit keys |
| `APP_PORT`, `APP_PUBLIC_URL`                                                                          | Loopback web port and the public origin used in account email links                            |
| `SESSION_COOKIE_SECURE`, `SPRING_PROFILES_ACTIVE`                                                     | Secure transport setting and `demo` or `production` profile                                    |
| `REGISTRATION_ENABLED`, `OPENAPI_ENABLED`                                                             | Public signup and API documentation switches, both disabled by default                         |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_FROM`, `SMTP_AUTH`, `SMTP_STARTTLS`, `SMTP_USERNAME`, `SMTP_PASSWORD` | SMTP delivery and transport settings                                                           |
| `MAILPIT_PORT`                                                                                        | Local Mailpit web port                                                                         |

### Demo and production

Set `SPRING_PROFILES_ACTIVE=demo` in `.env` and start a separate Compose project for seed data. Add `REGISTRATION_ENABLED=true` if you want to test signup. Stop a default stack first if it already uses port 8080.

```bash
docker compose -p shadcn-demo --profile mail up -d --build --wait
```

[Mailpit](http://127.0.0.1:8025) receives local verification codes, invitations and reset links. Demo mode seeds 500 example directory records, 100 example tasks, chats and a year of dashboard data. Demo users have no sign-in password. The dashboard labels its synthetic revenue, sales and traffic.

For production, use `SPRING_PROFILES_ACTIVE=production`, set `APP_PUBLIC_URL` to the HTTPS origin, keep `SESSION_COOKIE_SECURE=true`, and configure a real SMTP relay and sender. Terminate TLS at a trusted reverse proxy in front of the loopback frontend. The production profile enforces secure cookies and disables Swagger. Use a separate PostgreSQL database or Compose project for production. The dashboard displays zero or unavailable commerce and traffic metrics until those tables receive real data through a future ingestion adapter.

The integration cards save each administrator's enabled preferences. Their external connection status is **Not configured**. GitHub and Facebook sign-in, chat attachments and calls, billing, and mobile push delivery are unavailable.

## Develop the frontend on Windows

Use Node.js 24 and the pinned package manager. The npm command installs pnpm itself once. The project dependency installation uses the frozen pnpm lockfile.

```powershell
node.exe --version
npm.cmd install --global --allow-scripts=pnpm pnpm@12.23.0
$pnpmPrefix = (npm.cmd prefix -g).Trim()
$env:Path = "$pnpmPrefix;$env:Path"
pnpm.cmd --version
pnpm.cmd install --frozen-lockfile
$env:APP_PUBLIC_URL = 'http://localhost:5173'
docker compose -f compose.yaml -f compose.dev.yaml --profile mail up -d --build --wait backend mailpit
pnpm.cmd dev
```

Open [Vite](http://localhost:5173). The development override publishes the backend only on loopback. Vite uses `http://127.0.0.1:8081` for `/api`. Set `VITE_API_PROXY_TARGET` to change the backend origin and `BACKEND_DEV_PORT` to change the loopback binding.

On Linux or macOS, use `npm install --global --allow-scripts=pnpm pnpm@12.23.0` and `pnpm` with the same project commands. For a local Java backend on Linux or macOS, install `unzip` for Maven Wrapper's checksum-pinned archive. Set `JAVA_HOME`, the database variables and administrator variables above, then run `cd backend && ./mvnw spring-boot:run`. The `DATABASE_URL` value is a PostgreSQL JDBC URL and `SERVER_PORT` defaults to 8081. For local HTTP set `SESSION_COOKIE_SECURE=false`.

Enable `OPENAPI_ENABLED=true` for development Compose to open [Swagger UI](http://localhost:8080/swagger-ui/index.html) or [OpenAPI JSON](http://localhost:8080/v3/api-docs). The backend dev override also exposes [Swagger on loopback](http://localhost:8081/swagger-ui/index.html).

## Authentication and roles

Spring Security validates BCrypt passwords and gives the browser an HttpOnly SameSite=Lax cookie. The PostgreSQL-backed session expires after 30 minutes of inactivity. The frontend restores the current user through `/auth/me` and acquires a CSRF token before a write. Logout invalidates the session. Role, status, password and email changes revoke existing sessions and are revalidated on protected requests.

| Capability                                             | Superadmin          | Admin                 | Manager | Cashier |
| ------------------------------------------------------ | ------------------- | --------------------- | ------- | ------- |
| Dashboard, own settings, member chats                  | Yes                 | Yes                   | Yes     | Yes     |
| Read tasks and export CSV                              | Yes                 | Yes                   | Yes     | Yes     |
| Write, import and bulk edit tasks                      | Yes                 | Yes                   | Yes     |         |
| Read the user directory                                | Yes                 | Yes                   | Yes     |         |
| Create and manage users                                | All permitted roles | Managers and cashiers |         |         |
| Manage own integration preferences and read audit logs | Yes                 | Yes                   |         |         |

Users with pending, inactive or suspended accounts cannot sign in. The last active superadmin is protected by a database transaction lock. When enabled, public registration assigns cashier privileges after email verification. Invitation links preserve the role granted by the inviter.

## Tests and CI

```bash
pnpm install --frozen-lockfile
pnpm lint
pnpm format:check
pnpm test:browser:install
pnpm test
pnpm build

cd backend
./mvnw -B clean verify
cd ..
```

Use `pnpm.cmd` and `mvnw.cmd` in PowerShell. Testcontainers uses the local Docker Engine and clean PostgreSQL databases. For the full-stack browser tests, start a local demo stack with Mailpit and signup enabled. Export the same test `ADMIN_EMAIL` and `ADMIN_PASSWORD` to the shell, then run `pnpm test:e2e`. The tests create records. Use an isolated development database. They use `APP_BASE_URL` and `MAILPIT_URL` when the ports differ from the defaults.

[Continuous Integration](https://github.com/miku-wwl/shadcn-admin/actions/workflows/ci.yml) runs frontend quality checks, PostgreSQL-backed tests, and Docker builds with Playwright and a database restart check.

## Persistence and troubleshooting

Flyway applies numbered migrations before Hibernate validates the schema. The `postgres_data` volume stores business data, sessions and audit logs across container restarts and rebuilds. Use `docker compose stop` to stop the stack. Back up the database before schema upgrades or changes to volume configuration.

- For a startup failure, check `docker compose ps` and `docker compose logs backend postgres`. A missing required value is reported by `docker compose config --quiet`.
- For a local sign-in that returns to the login screen, check the app origin and the Secure cookie setting. Use HTTPS with secure cookies in production and the documented local HTTP setting for development.
- If verification or invitation email is missing, check the SMTP relay or Mailpit and the backend delivery log. Request a fresh link or code after the resend interval.
- Users and tasks return up to 5,000 complete rows for the existing client-side tables. A larger dataset returns an explicit conflict. See the [API notes](docs/api.md) for the path to server-side pagination.

<details>
<summary>Customized Components (click to expand)</summary>

This project uses Shadcn UI components, but some have been slightly modified for better RTL (Right-to-Left) support and other improvements. These customized components differ from the original Shadcn UI versions.

If you want to update components using the Shadcn CLI (e.g., `npx shadcn@latest add <component>`), it's generally safe for non-customized components. For the listed customized ones, you may need to manually merge changes to preserve the project's modifications and avoid overwriting RTL support or other updates.

> If you don't require RTL support, you can safely update the 'RTL Updated Components' via the Shadcn CLI, as these changes are primarily for RTL compatibility. The 'Modified Components' may have other customizations to consider.

### Modified Components

- scroll-area
- sonner
- separator

### RTL Updated Components

- alert-dialog
- calendar
- command
- dialog
- dropdown-menu
- select
- table
- sheet
- sidebar
- switch

**Notes:**

- **Modified Components**: These have general updates, potentially including RTL adjustments.
- **RTL Updated Components**: These have specific changes for RTL language support (e.g., layout, positioning).
- For implementation details, check the source files in `src/components/ui/`.
- All other Shadcn UI components in the project are standard and can be safely updated via the CLI.

</details>

## Sponsoring this project ❤️

If you find this project helpful or use this in your own work, consider [sponsoring me](https://github.com/sponsors/satnaing) to support development and maintenance. You can [buy me a coffee](https://buymeacoffee.com/satnaing) as well. Don’t worry, every penny helps. Thank you! 🙏

For questions or sponsorship inquiries, feel free to reach out at [satnaingdev@gmail.com](mailto:satnaingdev@gmail.com).

### Current Sponsors

<table>
  <tr>
    <td align="center" width="140">
      <a href="https://www.shadcnblocks.com/admin-dashboard">
        <picture>
          <source media="(prefers-color-scheme: dark)" srcset=".github/assets/sponsors/shadcnblocks-white.svg">
          <img src=".github/assets/sponsors/shadcnblocks.svg" alt="" height="64">
        </picture>
        <br>
        <b>Shadcnblocks</b>
      </a>
    </td>
    <td align="center" width="140">
      <a href="mailto:satnaingdev@gmail.com?subject=shadcn-admin%20sponsorship">Your logo here</a>
    </td>
  </tr>
</table>

## Attribution and license

The original [Shadcn Admin frontend](https://github.com/satnaing/shadcn-admin) was created by [@satnaing](https://github.com/satnaing). See the [MIT license](LICENSE) and existing upstream notices.
