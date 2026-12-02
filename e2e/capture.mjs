import { mkdir } from 'node:fs/promises'
import { join } from 'node:path'
import { chromium } from 'playwright'
import { expect as playwrightExpect } from 'playwright/test'
import { readApi, writeApi } from './acceptance-api.mjs'

const directory = process.env.SCREENSHOT_DIR ?? 'docs/screenshots'
const expect = playwrightExpect.configure({ timeout: 25_000 })
const baseURL = process.env.APP_BASE_URL ?? 'http://127.0.0.1:8080'
const email = process.env.ADMIN_EMAIL
const password = process.env.ADMIN_PASSWORD
if (!email?.endsWith('@example.invalid') || !password) {
  throw new Error('Supply credentials for an isolated demo administrator.')
}
await mkdir(directory, { recursive: true })
const browser = await chromium.launch()
const capture = async (page, filename) => {
  await page.evaluate(() => document.fonts.ready)
  await page.screenshot({
    path: join(directory, `${filename}.png`),
    animations: 'disabled',
  })
}
try {
  const page = await browser.newPage({
    baseURL,
    viewport: { width: 1440, height: 960 },
    colorScheme: 'light',
  })
  await page.goto('/sign-in')
  await expect(
    page.getByRole('button', { name: 'Sign in', exact: true })
  ).toBeVisible()
  await capture(page, 'sign-in')
  await writeApi(page.request, 'POST', '/auth/login', { email, password }, 200)
  await page.goto('/')
  if (!(await readApi(page.request, '/dashboard/overview')).demo) {
    throw new Error('Capture requires the isolated demo profile.')
  }
  await expect(page.getByText(/Demo data\. Revenue/)).toBeVisible()
  await page.waitForFunction(() => {
    const bar = document.querySelector('.recharts-bar-rectangle')
    return bar instanceof SVGGraphicsElement && bar.getBBox().height > 100
  })
  await capture(page, 'dashboard')

  const views = [
    [
      '/users',
      'User List',
      page.getByText('Demo Member', { exact: false }).first(),
      'users',
    ],
    ['/tasks', 'Tasks', page.getByText(/Demo task/).first(), 'tasks'],
    [
      '/chats',
      'Inbox',
      page.getByText(/sample message was seeded/).first(),
      'chats',
    ],
    [
      '/apps',
      'App Integrations',
      page.getByRole('heading', { name: 'GitHub', exact: true }),
      'integrations',
    ],
    [
      '/settings',
      'Settings',
      page.getByRole('textbox', { name: 'Bio' }),
      'settings',
    ],
  ]
  for (const [route, heading, content, filename] of views) {
    await page.goto(route)
    await expect(
      page.getByRole('heading', { name: heading, exact: true })
    ).toBeVisible()
    await expect(content).toBeVisible()
    if (filename === 'chats') {
      await content.click()
      await expect(
        page.getByRole('textbox', { name: 'Chat Text Box' })
      ).toBeVisible()
      await expect(
        page.locator('.chat-box').getByText(/sample message was seeded/)
      ).toBeVisible()
    }
    await capture(page, filename)
  }
  await page.goto('/')
  await expect(page.getByText(/Demo data\. Revenue/)).toBeVisible()
  await page.getByRole('button', { name: 'Toggle theme' }).click()
  await page.getByRole('menuitem', { name: 'Dark', exact: true }).click()
  await expect(page.locator('html')).toHaveClass(/\bdark\b/)
  await capture(page, 'dashboard-dark')

  const mobile = await browser.newPage({
    baseURL,
    viewport: { width: 390, height: 844 },
    isMobile: true,
    hasTouch: true,
  })
  await writeApi(
    mobile.request,
    'POST',
    '/auth/login',
    { email, password },
    200
  )
  await mobile.goto('/chats')
  await mobile
    .getByText(/sample message was seeded/)
    .first()
    .click()
  await expect(
    mobile.getByRole('button', { name: 'Back to inbox' })
  ).toBeVisible()
  await expect(
    mobile.getByRole('textbox', { name: 'Chat Text Box' })
  ).toBeInViewport()
  await expect(
    mobile.locator('.chat-box').getByText(/sample message was seeded/)
  ).toBeInViewport()
  await capture(mobile, 'chats-mobile')
  await mobile.getByRole('button', { name: 'Back to inbox' }).click()
  await expect(mobile.getByRole('heading', { name: 'Inbox' })).toBeInViewport()
} finally {
  await browser.close()
}
