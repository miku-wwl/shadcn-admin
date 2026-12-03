import { randomBytes } from 'node:crypto'
import { expect } from 'playwright/test'

export async function readApi(request, path) {
  const response = await request.get('/api/v1' + path)
  expect(response.status(), `GET ${path}`).toBe(200)
  return response.json()
}

export async function writeApi(request, method, path, data, status) {
  const { headerName, token } = await readApi(request, '/auth/csrf')
  const response = await request.fetch('/api/v1' + path, {
    method,
    data,
    headers: { [headerName]: token },
  })
  expect(response.status(), `${method} ${path}`).toBe(status)
  return status === 204 ? undefined : response.json()
}

export async function submitSignIn(page, email, password) {
  await page.getByLabel('Email', { exact: true }).fill(email)
  await page.getByLabel('Password', { exact: true }).fill(password)
  await page.getByRole('button', { name: 'Sign in', exact: true }).click()
}

export async function signIn(page, email, password) {
  await page.goto('/sign-in')
  await submitSignIn(page, email, password)
  await expect(
    page.getByRole('heading', { name: 'Dashboard', exact: true })
  ).toBeVisible({ timeout: 25_000 })
}

export function testAccount(prefix, role) {
  const username = `${prefix}-${randomBytes(5).toString('hex')}`
  return {
    firstName: 'Acceptance',
    lastName: 'Member',
    username,
    email: `${username}@example.invalid`,
    phoneNumber: '',
    password: randomBytes(24).toString('hex'),
    role,
  }
}
