# API

All business paths below are relative to `/api/v1`. The API uses JSON with camelCase keys, except the existing notification preferences contract. Timestamps are UTC ISO-8601 and birthdays use `YYYY-MM-DD`. Successful creations return 201, most writes with no response body return 204, and reads and updates return 200. Validation, authorization, conflicts and throttling use Problem Details with a `requestId` and field `errors` where applicable.

## Endpoints

| Feature            | Methods and paths                                                                                                                          |
| ------------------ | ------------------------------------------------------------------------------------------------------------------------------------------ |
| Session            | GET `/auth/csrf`, POST `/auth/login`, GET `/auth/me`, POST `/auth/logout`                                                                  |
| Email and password | POST `/auth/register`, `/auth/otp/verify`, `/auth/otp/resend`, `/auth/forgot-password`, `/auth/reset-password`, `/auth/invitations/accept` |
| Users              | GET and POST `/users`, GET, PATCH and DELETE `/users/{id}`                                                                                 |
| User actions       | POST `/users/invitations`, `/users/bulk-status`, `/users/bulk-delete`, `/users/bulk-invite`                                                |
| Tasks              | GET and POST `/tasks`, GET, PATCH and DELETE `/tasks/{id}`                                                                                 |
| Task actions       | POST `/tasks/bulk-update`, `/tasks/bulk-delete`, `/tasks/import`, GET `/tasks/export`                                                      |
| Dashboard          | GET `/dashboard/overview`, `/dashboard/analytics`, `/dashboard/report`                                                                     |
| Chats              | GET `/chats/contacts`, GET and POST `/chats/conversations`, GET and POST `/chats/conversations/{id}/messages`                              |
| Integrations       | GET `/integrations`, PATCH `/integrations/{id}`                                                                                            |
| Settings           | GET and PUT `/settings/profile`, `/settings/account`, `/settings/appearance`, `/settings/notifications`, `/settings/display`               |
| Audit              | GET `/audit-logs` with optional exclusive `before` and `limit`                                                                             |

## Request contracts

- Keep the cookie returned by `GET /auth/csrf` and send the returned token under `headerName` on POST, PUT, PATCH and DELETE. Obtain a new token after login or logout. Login and registration take `email` and `password`. OTP verification takes `email` and `otp`. Reset and invitation acceptance take `token` and `password`. Account requests use a generic 204 where possible and never return email codes or link tokens.
- The browser client sends an optional `X-Expected-Account` on protected requests. A mismatch returns 401 without revoking the current account's session. See the [authorization matrix](security.md#authorization-matrix) for the roles required by each endpoint.
- User deletion takes a JSON `confirmation` equal to the current username. Bulk deletion requires `ids` and `confirmation: "DELETE"`. Bulk requests take one to 100 distinct IDs. Invitations take `email`, `role` and optional `message`. Bulk invitation is available for pending, non-demo accounts without a password. A blank password in a user PATCH preserves the stored password.
- Users and tasks return complete datasets up to 5,000 records, followed by an explicit 409 if the bound is exceeded. To scale beyond that bound, add cursor and filter parameters with a total/facet response and enable manual pagination, sorting and filtering in TanStack Table.
- Task imports use multipart field `file` with up to 2 MB, 500 records and UTF-8 or UTF-8 BOM. Required headers are `title,status,label,priority`, with an optional `id` column. Leave `id` blank for a sequence-assigned ID. IDs use `TASK-` followed by 1–10 digits without leading zeros. The import reports invalid rows and commits atomically. Export accepts a comma-separated `ids` list of up to 100 or exports the entire bounded dataset. Potential spreadsheet formula prefixes are escaped on export.
- Task statuses are `backlog`, `todo`, `in progress`, `done` and `canceled`. Labels are `bug`, `feature` and `documentation`. Priorities are `low`, `medium`, `high` and `critical`.
- Chat creation takes `memberIds` with one to 20 distinct contacts, and message creation takes `content`. The server supplies the timestamp and sender. History returns up to 50 messages by default, with a maximum `limit` of 100 and a `nextBefore` cursor for older results. An unknown conversation or a nonmember request returns 404.
- Integration updates take `enabled`. Only admins and superadmins can view or write their own integration preferences. External connectivity remains `not_configured`.

## Dashboard ranges and metrics

Use optional `from` (inclusive) and `to` (exclusive) UTC dates. Overview and the CSV report default to the current and previous 11 calendar months through today. Analytics defaults to the last 42 days through today. Revenue sums sale amounts in USD. Sales count those records. Subscriptions count subscriptions active at the selected period end. Active Now counts distinct eligible users with unexpired sessions accessed during the previous five minutes. Analytics sums the available daily visitor buckets. Bounce rate divides total bounces by sessions, and average session duration divides recorded seconds by sessions. Referrers and devices display recorded session counts.

For the committed description see [OpenAPI JSON](openapi.json). With development OpenAPI enabled, fetch it from the running application and canonicalize it. Production disables Swagger and the generator endpoint.

```bash
curl --fail http://127.0.0.1:8080/v3/api-docs -o openapi.raw.json
node scripts/openapi.mjs openapi.raw.json docs/openapi.json
```
