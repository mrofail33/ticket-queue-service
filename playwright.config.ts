import { defineConfig, devices } from '@playwright/test';

const BASE_URL = process.env.BASE_URL ?? 'http://127.0.0.1:8080';

export default defineConfig({
  testDir: './e2e/tests',
  // Newman API checks run here, after the app is up and before any browser test.
  globalSetup: './e2e/global-setup.ts',
  // Every test truncates the one shared database, so tests must not overlap.
  fullyParallel: false,
  workers: 1,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 2 : 0,
  reporter: process.env.CI
    ? [['github'], ['html', { open: 'never' }]]
    : [['list'], ['html', { open: 'never' }]],
  use: {
    baseURL: BASE_URL,
    trace: 'on-first-retry',
    screenshot: 'only-on-failure',
    video: 'retain-on-failure',
  },
  projects: [
    {
      name: 'chromium',
      use: {
        ...devices['Desktop Chrome'],
        // Optional: point at an already-installed Chromium instead of `npx playwright install`.
        launchOptions: { executablePath: process.env.CHROMIUM_PATH || undefined },
      },
    },
  ],
  // CI starts the jar itself (see .github/workflows/ci.yml). Locally, Playwright boots the app.
  webServer: process.env.CI
    ? undefined
    : {
        command: 'mvn -q spring-boot:run',
        url: `${BASE_URL}/actuator/health`,
        // Never reuse an IDE-started app: it would run the SLA check once a minute, not every second.
        reuseExistingServer: false,
        timeout: 180_000,
        env: {
          TICKETS_SLACHECKCRON: '* * * * * *',
          DATABASE_URL: process.env.DATABASE_URL ?? 'jdbc:postgresql://localhost:5432/tickets_e2e',
          DATABASE_USER: process.env.DATABASE_USER ?? 'postgres',
          DATABASE_PASSWORD: process.env.DATABASE_PASSWORD ?? 'postgres',
        },
      },
});
