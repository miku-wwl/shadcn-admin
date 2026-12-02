import { execFile } from 'node:child_process'
import { randomBytes } from 'node:crypto'
import { promisify } from 'node:util'
import { expect, test } from 'playwright/test'
import { readApi, signIn, testAccount, writeApi } from './acceptance-api.mjs'

const exec = promisify(execFile)

test('business records and an authenticated browser survive a database and API restart', async ({
  page,
  playwright,
  baseURL,
}) => {
  test.skip(
    process.env.ACCEPTANCE_RESTART !== 'true',
    'Requires the isolated acceptance Compose project'
  )
  test.setTimeout(180_000)
  const project = process.env.COMPOSE_PROJECT_NAME
  if (project !== 'shadcn-r2' && !project?.startsWith('shadcn-r2-'))
    throw new Error('Use an isolated shadcn-r2-* Compose project')

  const compose = async (...args) => {
    const result = await exec(
      'docker',
      ['compose', '--profile', 'mail', ...args],
      {
        cwd: process.env.ACCEPTANCE_COMPOSE_DIR,
        timeout: 90_000,
      }
    )
    return result.stdout.trim()
  }
  const migrations = () =>
    compose(
      'exec',
      '-T',
      'postgres',
      'psql',
      '-U',
      'shadcn',
      '-d',
      'shadcn',
      '-Atc',
      'SELECT installed_rank, version, checksum, success, installed_on FROM flyway_schema_history ORDER BY installed_rank'
    )
  const email = process.env.ADMIN_EMAIL
  const original = process.env.ADMIN_PASSWORD
  await signIn(page, email, original)
  const admin = await readApi(page.request, '/auth/me')
  const account = testAccount('restart', 'manager')
  const user = await writeApi(page.request, 'POST', '/users', account, 201)
  const task = await writeApi(
    page.request,
    'POST',
    '/tasks',
    {
      title: 'Acceptance restart record',
      status: 'in progress',
      label: 'bug',
      priority: 'critical',
    },
    201
  )
  const chat = await writeApi(
    page.request,
    'POST',
    '/chats/conversations',
    { memberIds: [user.id] },
    201
  )
  const history = `/chats/conversations/${chat.id}/messages`
  const message = await writeApi(
    page.request,
    'POST',
    history,
    { content: 'Acceptance restart message' },
    201
  )
  expect(message.senderId).toBe(admin.id)

  const preferences = {
    profile: {
      username: admin.username,
      email: admin.email,
      bio: 'Restart acceptance profile.',
      urls: [{ value: 'https://example.invalid/acceptance' }],
    },
    account: { name: 'Acceptance Operator', dob: '1992-03-07', language: 'en' },
    appearance: { theme: 'dark', font: 'manrope' },
    notifications: { type: 'mentions', mobile: true, security_emails: true },
    display: { items: ['home', 'documents'] },
  }
  for (const [section, values] of Object.entries(preferences)) {
    await writeApi(page.request, 'PUT', `/settings/${section}`, values, 200)
  }
  await writeApi(
    page.request,
    'PATCH',
    '/integrations/github',
    { enabled: true },
    200
  )

  const demoTask = (await readApi(page.request, '/tasks')).find(
    (row) => row.demo
  )
  const demoUser = (await readApi(page.request, '/users')).find(
    (row) => row.demo
  )
  expect(Boolean(demoTask && demoUser)).toBe(true)
  await writeApi(
    page.request,
    'DELETE',
    `/tasks/${demoTask.id}`,
    undefined,
    204
  )
  await writeApi(
    page.request,
    'DELETE',
    `/users/${demoUser.id}`,
    { confirmation: demoUser.username },
    204
  )

  const member = await playwright.request.newContext({ baseURL })
  const previousCredential = await playwright.request.newContext({ baseURL })
  try {
    await writeApi(
      member,
      'POST',
      '/auth/login',
      { email: account.email, password: account.password },
      200
    )
    const replacement = randomBytes(24).toString('hex')
    await writeApi(
      page.request,
      'PATCH',
      `/users/${admin.id}`,
      { password: replacement },
      200
    )
    expect((await page.request.get('/api/v1/auth/me')).status()).toBe(401)
    await signIn(page, email, replacement)
    const snapshot = async () => {
      const audit = await readApi(page.request, '/audit-logs?limit=200')
      const events = audit.filter((event) =>
        [user.id, task.id, 'github'].includes(event.targetId)
      )
      const conversations = await readApi(page.request, '/chats/conversations')
      return {
        user: await readApi(page.request, `/users/${user.id}`),
        task: await readApi(page.request, `/tasks/${task.id}`),
        chat: conversations.find((row) => row.id === chat.id),
        history: await readApi(page.request, history),
        memberHistory: await readApi(member, history),
        preferences: await Promise.all(
          Object.keys(preferences).map((section) =>
            readApi(page.request, `/settings/${section}`)
          )
        ),
        integrations: await readApi(page.request, '/integrations'),
        audit: events,
      }
    }
    const originalState = await snapshot()
    expect(originalState.audit.map((event) => event.action)).toEqual(
      expect.arrayContaining([
        'task.create',
        'user.create',
        'integration.enable',
      ])
    )
    expect(originalState.memberHistory.messages).toContainEqual(message)
    const flyway = await migrations()
    expect(flyway).toMatch(/^1\|1\|.+\|t\|/)
    expect(flyway).toMatch(/\n2\|2\|.+\|t\|/)

    await compose('restart', 'postgres', 'backend')
    await compose('up', '-d', '--no-build', '--wait', '--wait-timeout', '105')
    expect(await snapshot()).toEqual(originalState)
    expect(await migrations()).toBe(flyway)
    expect(
      (await page.request.get(`/api/v1/tasks/${demoTask.id}`)).status()
    ).toBe(404)
    expect(
      (await page.request.get(`/api/v1/users/${demoUser.id}`)).status()
    ).toBe(404)
    await page.goto('/tasks')
    await expect(
      page.getByRole('heading', { name: 'Tasks', exact: true })
    ).toBeVisible()
    expect((await readApi(page.request, '/auth/me')).id).toBe(admin.id)
    await writeApi(
      previousCredential,
      'POST',
      '/auth/login',
      { email, password: original },
      401
    )
    await writeApi(
      previousCredential,
      'POST',
      '/auth/login',
      { email, password: replacement },
      200
    )
  } finally {
    await Promise.all([member.dispose(), previousCredential.dispose()])
  }
})
