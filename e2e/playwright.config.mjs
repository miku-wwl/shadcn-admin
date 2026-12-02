import { defineConfig } from 'playwright/test'

export default defineConfig({
  testDir: '.',
  testMatch:
    process.env.ACCEPTANCE_MODE === 'production'
      ? 'production.spec.mjs'
      : ['admin.spec.mjs', 'persistence.spec.mjs'],
  workers: 1,
  timeout: 120_000,
  expect: { timeout: 15_000 },
  reporter: process.env.ACCEPTANCE_EVIDENCE_DIR
    ? [['./evidence-reporter.mjs']]
    : [
        ['list'],
        ['html', { open: 'never', outputFolder: '../playwright-report' }],
      ],
  outputDir: '../test-results',
  use: {
    baseURL: process.env.APP_BASE_URL ?? 'http://127.0.0.1:8080',
    browserName: 'chromium',
    // Account flows use credentials and secret mail links.
    trace: 'off',
    screenshot: 'off',
    video: 'off',
    ignoreHTTPSErrors: process.env.ACCEPTANCE_MODE === 'production',
  },
})
