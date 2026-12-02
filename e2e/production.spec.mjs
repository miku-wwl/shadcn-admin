import { expect, test } from 'playwright/test'
import { readApi, signIn, testAccount, writeApi } from './acceptance-api.mjs'

test('production profile serves real HTTPS authentication without demo data or developer endpoints', async ({
  page,
  playwright,
  baseURL,
}) => {
  expect(new URL(baseURL).protocol).toBe('https:')
  const anonymous = await playwright.request.newContext({
    baseURL,
    ignoreHTTPSErrors: true,
  })
  const member = await playwright.request.newContext({
    baseURL,
    ignoreHTTPSErrors: true,
  })
  try {
    for (const path of [
      '/actuator/health',
      '/actuator/health/liveness',
      '/actuator/health/readiness',
    ]) {
      const result = await anonymous.get(path)
      expect(result.status()).toBe(200)
      expect(await result.json()).toMatchObject({ status: 'UP' })
    }
    expect((await anonymous.get('/actuator/metrics')).status()).toBe(404)
    expect((await anonymous.get('/v3/api-docs')).status()).toBe(401)
    expect((await anonymous.get('/swagger-ui/index.html')).status()).toBe(401)
    const response = await anonymous.get('/healthz')
    expect(response.headers()['content-security-policy']).toContain(
      "script-src 'self'"
    )
    expect(response.headers()['referrer-policy']).toBe('no-referrer')
    await writeApi(
      anonymous,
      'POST',
      '/auth/register',
      {
        email: 'registration@example.invalid',
        password: testAccount('unused', 'cashier').password,
      },
      403
    )
    expect((await anonymous.get('/api/v1/auth/me')).status()).toBe(401)

    await signIn(page, process.env.ADMIN_EMAIL, process.env.ADMIN_PASSWORD)
    const cookies = await page.context().cookies()
    const session = cookies.find((value) => value.name === 'ADMIN_SESSION')
    expect(
      Boolean(session?.secure && session.httpOnly && session.sameSite === 'Lax')
    ).toBe(true)
    expect((await page.request.get('/v3/api-docs')).status()).toBe(403)
    expect((await page.request.get('/actuator/env')).status()).toBe(404)

    const people = await readApi(page.request, '/users')
    expect(people).toHaveLength(1)
    expect(people[0]).toMatchObject({ role: 'superadmin', demo: false })
    expect(await readApi(page.request, '/tasks')).toEqual([])
    expect(await readApi(page.request, '/chats/conversations')).toEqual([])
    expect(await readApi(page.request, '/dashboard/overview')).toMatchObject({
      demo: false,
      sales: 0,
      revenue: 0,
      subscriptions: 0,
      recentSales: [],
    })
    expect(await readApi(page.request, '/dashboard/analytics')).toMatchObject({
      demo: false,
      clicks: 0,
      uniqueVisitors: 0,
      bounceRate: null,
      traffic: [],
    })
    expect(
      (await readApi(page.request, '/integrations')).every(
        (row) => !row.enabled && row.connectionStatus === 'not_configured'
      )
    ).toBe(true)
    const cashier = testAccount('production-cashier', 'cashier')
    await writeApi(page.request, 'POST', '/users', cashier, 201)
    await writeApi(
      member,
      'POST',
      '/auth/login',
      { email: cashier.email, password: cashier.password },
      200
    )
    expect((await member.get('/api/v1/users')).status()).toBe(403)
    expect((await member.get('/api/v1/audit-logs')).status()).toBe(403)
    expect(await readApi(member, '/tasks')).toEqual([])
    const task = {
      title: 'Production acceptance',
      status: 'todo',
      label: 'feature',
      priority: 'low',
    }
    await writeApi(member, 'POST', '/tasks', task, 403)
    const noToken = await page.request.post('/api/v1/tasks', { data: task })
    expect(noToken.status()).toBe(403)
    expect(await readApi(page.request, '/tasks')).toEqual([])
    const created = await writeApi(page.request, 'POST', '/tasks', task, 201)
    expect(await readApi(member, `/tasks/${created.id}`)).toMatchObject(task)
    await writeApi(
      page.request,
      'DELETE',
      `/tasks/${created.id}`,
      undefined,
      204
    )
    expect(await readApi(member, '/tasks')).toEqual([])
  } finally {
    await Promise.all([anonymous.dispose(), member.dispose()])
  }
})
