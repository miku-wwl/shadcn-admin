import assert from 'node:assert/strict'
import { readFileSync, writeFileSync } from 'node:fs'

const [source, destination] = process.argv.slice(2)
const document = JSON.parse(readFileSync(source, 'utf8'))
assert.match(document.openapi, /^3\./)
assert.equal(document.info.title, 'Shadcn Admin API')

const expected = {
  'auth/csrf': 'get',
  'auth/login': 'post',
  'auth/me': 'get',
  'auth/logout': 'post',
  'auth/register': 'post',
  'auth/otp/verify': 'post',
  'auth/otp/resend': 'post',
  'auth/forgot-password': 'post',
  'auth/reset-password': 'post',
  'auth/invitations/accept': 'post',
  users: 'get post',
  'users/{id}': 'delete get patch',
  'users/invitations': 'post',
  'users/bulk-status': 'post',
  'users/bulk-delete': 'post',
  'users/bulk-invite': 'post',
  tasks: 'get post',
  'tasks/{id}': 'delete get patch',
  'tasks/bulk-update': 'post',
  'tasks/bulk-delete': 'post',
  'tasks/import': 'post',
  'tasks/export': 'get',
  'dashboard/overview': 'get',
  'dashboard/analytics': 'get',
  'dashboard/report': 'get',
  'chats/contacts': 'get',
  'chats/conversations': 'get post',
  'chats/conversations/{id}/messages': 'get post',
  integrations: 'get',
  'integrations/{id}': 'patch',
  'settings/profile': 'get put',
  'settings/account': 'get put',
  'settings/appearance': 'get put',
  'settings/notifications': 'get put',
  'settings/display': 'get put',
  'audit-logs': 'get',
}

assert.deepEqual(
  Object.fromEntries(
    Object.entries(document.paths).map(([path, methods]) => {
      assert.ok(
        path.startsWith('/api/v1/'),
        `Unexpected route in OpenAPI: ${path}`
      )
      for (const operation of Object.values(methods)) {
        assert.ok(operation.operationId && operation.responses)
      }
      return [
        path.slice('/api/v1/'.length),
        Object.keys(methods).sort().join(' '),
      ]
    })
  ),
  expected
)

// The application reports the request origin. Keep the artifact portable.
document.servers = [{ url: '/' }]
function canonical(value) {
  if (Array.isArray(value)) return value.map(canonical)
  if (value === null || typeof value !== 'object') return value
  return Object.fromEntries(
    Object.keys(value)
      .sort()
      .map((key) => [key, canonical(value[key])])
  )
}
writeFileSync(destination, JSON.stringify(canonical(document), null, 2) + '\n')
console.log(
  `Validated ${Object.values(expected).flatMap((verbs) => verbs.split(' ')).length} OpenAPI operations.`
)
