import { defineConfig, devices } from '@playwright/test';

const localPort = process.env.PLAYWRIGHT_LOCAL_PORT;
if (
  localPort &&
  (!/^\d{1,5}$/.test(localPort) ||
    Number(localPort) < 1024 ||
    Number(localPort) > 65535 ||
    process.env.PLAYWRIGHT_BASE_URL)
) {
  throw new Error('Use a local port from 1024 to 65535 without PLAYWRIGHT_BASE_URL');
}

export default defineConfig({
  testDir: './tests/e2e',
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  reporter: 'list',
  use: {
    baseURL: process.env.PLAYWRIGHT_BASE_URL ?? 'http://localhost:3000',
    trace: 'off',
    // Preserve the approved local authentication origin when port 3000 is occupied.
    ...(localPort
      ? {
          launchOptions: {
            args: [`--host-resolver-rules=MAP localhost:3000 127.0.0.1:${localPort}`],
          },
        }
      : {}),
    ...(process.env.PLAYWRIGHT_CHANNEL ? { channel: process.env.PLAYWRIGHT_CHANNEL } : {}),
  },
  ...(process.env.PLAYWRIGHT_BASE_URL
    ? {}
    : {
        webServer: {
          command: localPort ? `pnpm exec next start -H 127.0.0.1 -p ${localPort}` : 'pnpm start',
          url: `http://127.0.0.1:${localPort ?? '3000'}`,
          timeout: 90000,
        },
      }),
  projects: [
    {
      name: 'chromium',
      use: { ...devices['Desktop Chrome'] },
    },
  ],
});
