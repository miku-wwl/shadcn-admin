import { randomBytes } from 'node:crypto'
import { readFile } from 'node:fs/promises'
import { expect, test } from 'playwright/test'
import { testAccount, writeApi } from './acceptance-api.mjs'

const adminEmail = process.env.ADMIN_EMAIL
const adminPassword = process.env.ADMIN_PASSWORD
const mailpit = process.env.MAILPIT_URL ?? 'http://127.0.0.1:8025'

function credentials() {
  const key = randomBytes(5).toString('hex')
  return {
    key,
    email: `e2e-${key}@example.invalid`,
    password: randomBytes(20).toString('hex') + 'q7',
  }
}

async function watch(page, allow = new Map()) {
  const errors = []
  await page
    .context()
    .route('https://fonts.googleapis.com/**', (route) =>
      route.fulfill({ status: 200, contentType: 'text/css', body: '' })
    )
  await page
    .context()
    .route('https://fonts.gstatic.com/**', (route) =>
      route.fulfill({ status: 204 })
    )
  const expected = (url, code) => {
    if (!url) return false
    const path = URL.parse(url)?.pathname
    return (
      (code === 401 && path === '/api/v1/auth/me') || allow.get(path) === code
    )
  }
  page.on('pageerror', (error) => errors.push(error.message))
  page.on('console', (message) => {
    if (message.type() !== 'error') return
    const code = Number(message.text().match(/\b([45][0-9]{2})\b/)?.[1])
    if (!expected(message.location().url, code)) errors.push(message.text())
  })
  page.on('requestfailed', (request) => {
    const error = request.failure()?.errorText
    if (error !== 'net::ERR_ABORTED')
      errors.push(`${request.method()} ${request.url()} ${error}`)
  })
  page.on('response', (response) => {
    if (
      response.status() >= 400 &&
      !expected(response.url(), response.status())
    ) {
      errors.push(
        `${response.request().method()} ${response.url()} ${response.status()}`
      )
    }
  })
  return errors
}

async function signIn(page, email, password) {
  await page.getByLabel('Email', { exact: true }).fill(email)
  await page.getByLabel('Password', { exact: true }).fill(password)
  await page.getByRole('button', { name: 'Sign in', exact: true }).click()
}

async function pick(dialog, field, option) {
  await dialog.getByRole('combobox', { name: field }).click()
  await dialog.page().getByRole('option', { name: option, exact: true }).click()
}

function row(page, value) {
  return page.getByRole('row').filter({ hasText: value })
}

async function selectTask(page, name) {
  await page.getByPlaceholder('Filter by title or ID...').fill(name)
  await expect(row(page, name)).toBeVisible()
  return row(page, name)
}

test('administrator and cashier use the same-origin API from the original pages', async ({
  page,
  browser,
  baseURL,
}) => {
  expect(
    adminEmail && adminPassword,
    'Supply the Compose administrator email and password through environment variables'
  ).toBeTruthy()
  const errors = await watch(page)
  const cashier = credentials()
  const cashierUsername = `cashier-${cashier.key}`
  const task = `Workflow task ${cashier.key}`
  const imported = `Imported, ${cashier.key}`

  await test.step('authenticate and restore the session after refreshing a protected page', async () => {
    await page.goto('/tasks')
    await expect(page).toHaveURL(/\/sign-in\?/)
    await signIn(page, adminEmail, adminPassword)
    await expect(page).toHaveURL(/\/tasks\/?$/)
    await expect(
      page.getByRole('heading', { name: 'Tasks', exact: true })
    ).toBeVisible()
    await page.reload()
    await expect(
      page.getByRole('button', { name: 'Create', exact: true })
    ).toBeVisible()
    const session = (await page.context().cookies()).find(
      ({ name }) => name === 'ADMIN_SESSION'
    )
    expect(session?.httpOnly).toBe(true)
    expect(session?.sameSite).toBe('Lax')
    expect(
      await page.evaluate(() => document.cookie.includes('ADMIN_SESSION'))
    ).toBe(false)
  })

  await test.step('create, edit, bulk update and delete a task', async () => {
    await page.getByRole('button', { name: 'Create', exact: true }).click()
    const drawer = page.getByRole('dialog', { name: 'Create Task' })
    await drawer.getByPlaceholder('Enter a title').fill(task)
    await drawer.getByRole('combobox').click()
    await page.getByRole('option', { name: 'Todo', exact: true }).click()
    await drawer.getByText('Feature', { exact: true }).click()
    await drawer.getByText('Critical', { exact: true }).click()
    await drawer.getByRole('button', { name: 'Save changes' }).click()
    await expect(drawer).toBeHidden()
    const created = await selectTask(page, task)
    await expect(created).toContainText('Critical')
    await created.getByRole('button', { name: 'Open menu' }).click()
    await page.getByRole('menuitem', { name: 'Edit', exact: true }).click()
    const editor = page.getByRole('dialog', { name: 'Update Task' })
    const edited = task + ' edited'
    await editor.getByPlaceholder('Enter a title').fill(edited)
    await editor.getByRole('button', { name: 'Save changes' }).click()
    const item = await selectTask(page, edited)
    await item.getByRole('checkbox', { name: 'Select row' }).click()
    await page.getByRole('button', { name: 'Update status' }).click()
    await page.getByRole('menuitem', { name: 'Done', exact: true }).click()
    await expect(item).toContainText('Done')
    await item.getByRole('button', { name: 'Open menu' }).click()
    await page.getByRole('menuitem', { name: 'Delete', exact: true }).click()
    await page
      .getByRole('alertdialog')
      .getByRole('button', { name: 'Delete', exact: true })
      .click()
    await expect(item).toHaveCount(0)
  })

  await test.step('import quoted CSV and download the selected task', async () => {
    await page.getByRole('button', { name: 'Import', exact: true }).click()
    const dialog = page.getByRole('dialog', { name: 'Import Tasks' })
    await dialog.getByLabel('File').setInputFiles({
      name: 'tasks.csv',
      mimeType: 'text/csv',
      buffer: Buffer.from(
        `\uFEFFtitle,status,label,priority\r\n"${imported}",todo,bug,critical\r\n`
      ),
    })
    await dialog.getByRole('button', { name: 'Import', exact: true }).click()
    await expect(dialog).toBeHidden()
    const item = await selectTask(page, imported)
    await item.getByRole('checkbox', { name: 'Select row' }).click()
    const saving = page.waitForEvent('download')
    await page.getByRole('button', { name: 'Export tasks' }).click()
    const file = await saving
    expect(file.suggestedFilename()).toBe('tasks.csv')
    expect(await readFile(await file.path(), 'utf8')).toContain(`"${imported}"`)
  })

  await test.step('create and edit the lower-privileged account', async () => {
    await page.getByRole('link', { name: 'Users', exact: true }).click()
    await page.getByRole('button', { name: 'Add User' }).click()
    const dialog = page.getByRole('dialog', { name: 'Add New User' })
    await dialog.getByLabel('First Name', { exact: true }).fill('E2E')
    await dialog.getByLabel('Last Name', { exact: true }).fill(cashier.key)
    await dialog.getByLabel('Username', { exact: true }).fill(cashierUsername)
    await dialog.getByLabel('Email', { exact: true }).fill(cashier.email)
    await dialog.getByLabel('Phone Number', { exact: true }).fill('+1 555 0199')
    await pick(dialog, 'Role', 'Cashier')
    await dialog.getByLabel('Password', { exact: true }).fill(cashier.password)
    await dialog
      .getByLabel('Confirm Password', { exact: true })
      .fill(cashier.password)
    await dialog.getByRole('button', { name: 'Save changes' }).click()
    await expect(dialog).toBeHidden()
    await page.getByPlaceholder('Filter users...').fill(cashierUsername)
    const userRow = row(page, cashierUsername)
    await expect(userRow).toBeVisible()
    await userRow.getByRole('button', { name: 'Open menu' }).click()
    await page.getByRole('menuitem', { name: 'Edit' }).click()
    const editor = page.getByRole('dialog', { name: 'Edit User' })
    await editor.getByLabel('First Name', { exact: true }).fill('Cashier')
    await editor.getByRole('button', { name: 'Save changes' }).click()
    await expect(userRow).toContainText(`Cashier ${cashier.key}`)
  })

  const cashierContext = await browser.newContext({ baseURL })
  try {
    const lower = await cashierContext.newPage()
    const lowerErrors = await watch(lower)
    await test.step('enforce role restrictions and retain cashier task reads', async () => {
      await lower.goto('/sign-in-2')
      await signIn(lower, cashier.email, cashier.password)
      await expect(
        lower.getByRole('heading', { name: 'Dashboard' })
      ).toBeVisible()
      await lower.goto('/tasks')
      await expect(
        lower.getByRole('heading', { name: 'Tasks', exact: true })
      ).toBeVisible()
      await expect(
        lower.getByRole('button', { name: 'Create', exact: true })
      ).toHaveCount(0)
      await expect(
        lower.getByRole('button', { name: 'Import', exact: true })
      ).toHaveCount(0)
      await selectTask(lower, imported)
      await lower.goto('/users')
      await expect(lower).toHaveURL(/\/403$/)
      expect((await cashierContext.request.get('/api/v1/users')).status()).toBe(
        403
      )
      expect(
        (await cashierContext.request.get('/api/v1/integrations')).status()
      ).toBe(403)
    })

    await test.step('start a private chat, send a message and read it as the other member', async () => {
      await page.getByRole('link', { name: 'Chats', exact: true }).click()
      await page.getByRole('button', { name: 'New conversation' }).click()
      const dialog = page.getByRole('dialog', { name: 'New message' })
      await dialog.getByPlaceholder('Search people...').fill(cashierUsername)
      await dialog
        .getByRole('option', { name: new RegExp(cashierUsername) })
        .click()
      await dialog.getByRole('button', { name: 'Chat', exact: true }).click()
      const text = `Persisted chat message ${cashier.key}`
      await page.getByRole('textbox', { name: 'Chat Text Box' }).fill(text)
      await page
        .getByRole('button', { name: 'Send message', exact: true })
        .click()
      await expect(
        page.locator('.chat-box').filter({ hasText: text })
      ).toBeVisible()
      await lower.goto('/chats')
      await lower.getByRole('button').filter({ hasText: text }).click()
      await expect(
        lower.locator('.chat-box').filter({ hasText: text })
      ).toBeVisible()
    })
    expect(lowerErrors).toEqual([])
  } finally {
    await cashierContext.close()
  }

  await test.step('save profile and integration preferences and reload them', async () => {
    await page.goto('/settings')
    const bio = `Profile saved by Playwright ${cashier.key}`
    await page.getByLabel('Bio').fill(bio)
    await page.getByRole('button', { name: 'Update profile' }).click()
    await expect(page.getByText('Profile saved', { exact: true })).toBeVisible()
    await page.reload()
    await expect(page.getByLabel('Bio')).toHaveValue(bio)
    await page.getByRole('link', { name: 'Apps', exact: true }).click()
    const github = page.getByRole('listitem').filter({
      has: page.getByRole('heading', { name: 'GitHub', exact: true }),
    })
    const isEnabled = await github
      .getByRole('button')
      .getAttribute('aria-pressed')
    await github.getByRole('button').click()
    await expect(github.getByRole('button')).toHaveAttribute(
      'aria-pressed',
      isEnabled === 'true' ? 'false' : 'true'
    )
    await page.reload()
    await expect(github.getByRole('button')).toHaveAttribute(
      'aria-pressed',
      isEnabled === 'true' ? 'false' : 'true'
    )
    await expect(
      github.getByText('External connection: Not configured')
    ).toBeVisible()
  })

  await test.step('view overview and analytics and download the dashboard report', async () => {
    await page.goto('/')
    await expect(page.getByText('Total Revenue', { exact: true })).toBeVisible()
    await expect(page.getByText(/Demo data\. Revenue/)).toBeVisible()
    await page.getByRole('tab', { name: 'Analytics' }).click()
    await expect(
      page.getByText('Traffic Overview', { exact: true })
    ).toBeVisible()
    await expect(page.getByText('Referrers', { exact: true })).toBeVisible()
    const saving = page.waitForEvent('download')
    await page.getByRole('button', { name: 'Download' }).click()
    const file = await saving
    expect(file.suggestedFilename()).toBe('dashboard-report.csv')
    expect(await readFile(await file.path(), 'utf8')).toContain('revenue (USD)')
  })

  await test.step('sign out and redirect protected routes', async () => {
    await page.getByRole('button', { name: 'Account menu' }).click()
    await page.getByRole('menuitem', { name: /sign out/i }).click()
    await page
      .getByRole('alertdialog')
      .getByRole('button', { name: 'Sign out', exact: true })
      .click()
    await expect(page).toHaveURL(/\/sign-in\?/)
    await page.goto('/tasks')
    await expect(page).toHaveURL(/\/sign-in\?/)
  })
  expect(errors).toEqual([])
})

async function emailText(request, email, subject) {
  const url = new URL('/api/v1/search', mailpit)
  url.searchParams.set('query', `to:${email}`)
  let id
  await expect
    .poll(
      async () => {
        const response = await request.get(url.toString())
        expect(response.ok()).toBeTruthy()
        const { messages } = await response.json()
        id = messages.find(({ Subject }) => Subject === subject)?.ID
        return id ?? ''
      },
      { timeout: 15_000 }
    )
    .not.toBe('')
  const response = await request.get(
    new URL(`/api/v1/message/${id}`, mailpit).toString()
  )
  expect(response.ok()).toBeTruthy()
  return (await response.json()).Text
}

async function submitAccountForm(page, buttonName, endpoint) {
  const [response] = await Promise.all([
    page.waitForResponse(
      (reply) =>
        reply.request().method() === 'POST' &&
        new URL(reply.url()).pathname === `/api/v1/auth/${endpoint}`,
      { timeout: 25_000 }
    ),
    page.getByRole('button', { name: buttonName, exact: true }).click(),
  ])
  // Log only the status of an unexpected auth response.
  if (response.status() !== 204) {
    process.stdout.write(
      `Account form ${endpoint} returned ${response.status()}\n`
    )
  }
  expect(response.status()).toBe(204)
}

test('verifies email and resets a password through local SMTP and the browser', async ({
  page,
  request,
}) => {
  const errors = await watch(page)
  const account = credentials()
  await test.step('submit browser registration', async () => {
    await page.goto('/sign-up')
    await page.getByLabel('Email', { exact: true }).fill(account.email)
    await page.getByLabel('Password', { exact: true }).fill(account.password)
    await page
      .getByLabel('Confirm Password', { exact: true })
      .fill(account.password)
    await submitAccountForm(page, 'Create Account', 'register')
    await expect(page).toHaveURL(/\/otp$/)
  })
  const otp = await test.step('receive the verification email', async () => {
    const code = (
      await emailText(request, account.email, 'Verify your Shadcn Admin email')
    ).match(/Your verification code is ([0-9]{6})\./)?.[1]
    expect(Boolean(code)).toBe(true)
    return code
  })
  await test.step('verify the email through the browser', async () => {
    const verification = page.getByLabel('One-Time Password')
    await expect(verification).toBeVisible()
    await page.getByLabel('Email', { exact: true }).fill(account.email)
    await verification.fill(otp)
    await submitAccountForm(page, 'Verify', 'otp/verify')
    await expect(page).toHaveURL(/\/sign-in$/)
  })
  await test.step('request a password reset', async () => {
    await page.getByRole('link', { name: 'Forgot password?' }).click()
    // The router keeps the sign-in form mounted while loading the next route.
    await expect(
      page.getByRole('button', { name: 'Continue', exact: true })
    ).toBeVisible()
    await page.getByLabel('Email', { exact: true }).fill(account.email)
    await submitAccountForm(page, 'Continue', 'forgot-password')
  })
  const reset =
    await test.step('receive the password reset email', async () => {
      const link = (
        await emailText(
          request,
          account.email,
          'Reset your Shadcn Admin password'
        )
      ).match(/\/reset-password#token=[A-Za-z0-9_-]{43}/)?.[0]
      expect(Boolean(link)).toBe(true)
      return link
    })
  const changed = credentials().password
  await test.step('set the new password and sign in', async () => {
    await page.goto(reset)
    await page.getByLabel('New password', { exact: true }).fill(changed)
    await page.getByLabel('Confirm password', { exact: true }).fill(changed)
    await submitAccountForm(page, 'Set password', 'reset-password')
    await expect(page).toHaveURL(/\/sign-in$/)
    await signIn(page, account.email, changed)
    await expect(page.getByRole('heading', { name: 'Dashboard' })).toBeVisible()
    expect(errors).toEqual([])
  })
})

test('an administrator can send and accept an invitation through Mailpit', async ({
  page,
  request,
}) => {
  const errors = await watch(page)
  const invitee = credentials()
  await page.goto('/sign-in')
  await signIn(page, adminEmail, adminPassword)
  await expect(page.getByRole('heading', { name: 'Dashboard' })).toBeVisible()
  await page.getByRole('link', { name: 'Users', exact: true }).click()
  await page.getByRole('button', { name: 'Invite User', exact: true }).click()
  const dialog = page.getByRole('dialog', { name: 'Invite User' })
  await dialog.getByLabel('Email', { exact: true }).fill(invitee.email)
  await pick(dialog, 'Role', 'Manager')
  await dialog
    .getByLabel('Description (optional)')
    .fill('Welcome to the acceptance test.')
  await dialog.getByRole('button', { name: 'Invite', exact: true }).click()
  await expect(dialog).toBeHidden()

  const email = await emailText(
    request,
    invitee.email,
    'Your Shadcn Admin invitation'
  )
  expect(
    email.includes('as manager'),
    'Invitation retains the assigned role'
  ).toBe(true)
  const acceptance = email.match(
    /\/accept-invitation#token=[A-Za-z0-9_-]{43}/
  )?.[0]
  expect(acceptance).toBeTruthy()
  await page.goto(acceptance)
  await page.getByLabel('New password', { exact: true }).fill(invitee.password)
  await page
    .getByLabel('Confirm password', { exact: true })
    .fill(invitee.password)
  await page.getByRole('button', { name: 'Set password' }).click()
  await expect(page).toHaveURL(/\/sign-in$/)
  await signIn(page, invitee.email, invitee.password)
  await expect(page.getByRole('heading', { name: 'Dashboard' })).toBeVisible()
  const response = await page.context().request.get('/api/v1/auth/me')
  expect(response.ok()).toBe(true)
  expect((await response.json()).role).toBe('manager')
  expect(errors).toEqual([])
})

test('signing into a different account clears the other tab’s authenticated view', async ({
  page,
  context,
}) => {
  await page.goto('/sign-in')
  await signIn(page, adminEmail, adminPassword)
  await page.getByRole('link', { name: 'Users', exact: true }).click()
  await expect(page.getByRole('button', { name: 'Add User' })).toBeVisible()
  const account = testAccount('other-tab', 'cashier')
  await writeApi(page.request, 'POST', '/users', account, 201)

  const other = await context.newPage()
  await other.goto('/sign-in')
  await signIn(other, account.email, account.password)
  await expect(
    other.getByRole('heading', { name: 'Dashboard', exact: true })
  ).toBeVisible()
  await expect(page).toHaveURL(/\/sign-in\?/)
  await expect(page.getByRole('button', { name: 'Add User' })).toHaveCount(0)
  expect((await other.request.get('/api/v1/users')).status()).toBe(403)
})
