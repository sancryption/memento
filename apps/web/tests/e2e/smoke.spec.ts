import { test, expect } from '@playwright/test';

for (const width of [1280, 375, 320])
  test('synthetic account journeys at ' + width, async ({ page }) => {
    await page.setViewportSize({ width, height: 850 });
    await page.emulateMedia({ reducedMotion: 'reduce' });
    await page.addInitScript(() => {
      let score = 0;
      const observer = new PerformanceObserver((list) => {
        for (const entry of list.getEntries()) {
          const shift = entry as PerformanceEntry & { hadRecentInput: boolean; value: number };
          if (!shift.hadRecentInput) score += shift.value;
        }
      });
      observer.observe({ type: 'layout-shift', buffered: true });
      Object.defineProperty(window, 'observedShift', { get: () => score });
    });
    let account = 0;
    const writes: string[] = [];
    await page.route('**/v1/**', async (route) => {
      const req = route.request();
      const path = new URL(req.url()).pathname.slice(3);
      if (req.method() === 'POST') writes.push(path);
      if (path === '/auth/refresh') return route.fulfill({ status: 401, json: {} });
      if (path === '/auth/session')
        return route.fulfill({
          json: {
            userId: String(++account),
            accessToken: 'synthetic',
            expiresAt: new Date(Date.now() + 300000).toISOString(),
          },
        });
      if (path === '/auth/logout') return route.fulfill({ status: 204 });
      if (path === '/auth/sessions') return route.fulfill({ json: { data: [] } });
      if (path === '/devices')
        return route.fulfill({
          json: {
            data: [
              {
                platform: 'ANDROID',
                deviceId: 'synthetic',
                status: 'ACTIVE',
                availability: 'STALE',
                lastSeenAt: null,
                lastSyncSequence: '2',
              },
            ],
          },
        });
      if (path.endsWith('/keep-forever')) return route.fulfill({ status: 409, json: {} });
      const items =
        path === '/media' && account === 1
          ? [
              {
                itemId: 'accountA',
                state: 'ACTIVE',
                version: 1,
                byteSize: '12',
                locations: [{ deviceId: 'synthetic', availability: 'PERMISSION_REQUIRED' }],
              },
            ]
          : [];
      return route.fulfill({ json: { data: { items, nextCursor: null } } });
    });
    await page.goto('/');
    const button = (name: string) => page.getByRole('button', { name, exact: true });
    const go = async (name: string) => page.getByRole('link', { name, exact: true }).click();
    async function login() {
      await page.getByLabel('Email', { exact: true }).fill('test@example.invalid');
      await page.getByLabel('Password', { exact: true }).fill('synthetic-password');
      await button('Sign in').click();
    }
    await login();
    await expect(page.getByText(/Permission required/)).toBeVisible();
    if (width === 1280) {
      await page.evaluate(() => {
        document.documentElement.style.zoom = '2';
      });
      await expect(page.getByRole('heading', { name: 'Library' })).toBeVisible();
      expect(
        await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
      ).toBe(true);
      await page.evaluate(() => {
        document.documentElement.style.zoom = '';
      });
    }
    await page.context().setOffline(true);
    await expect(button('Keep Forever')).toBeDisabled();
    await page.context().setOffline(false);
    await expect(button('Keep Forever')).toBeEnabled();
    await button('Keep Forever').click();
    await expect(page.getByText(/Conflict/)).toBeVisible();
    await go('Timeline');
    await button('Next').click();
    await button('Today').click();
    await expect(page.getByRole('option', { selected: true })).toHaveCount(1);
    const first = page.getByRole('option').first();
    await first.focus();
    await page.keyboard.press('ArrowRight');
    await expect(page.getByRole('option').nth(1)).toHaveAttribute('aria-selected', 'true');
    await expect(page.getByRole('option').nth(1)).toBeFocused();
    await go('Devices');
    await expect(page.getByText(/No last-seen time reported/)).toBeVisible();
    await expect(page.getByText('Active · Stale')).toBeVisible();
    await go('Review');
    await expect(page.getByText('Review only · No files will change')).toBeVisible();
    await expect(page.getByRole('button', { name: /trash|delete|restore/ })).toHaveCount(0);
    await expect(page.locator('input[type=file]')).toHaveCount(0);
    await page.context().setOffline(true);
    await expect(page.getByText(/Changes cannot be queued/)).toBeVisible();
    await page.context().setOffline(false);
    await go('Settings');
    await button('Switch to dark theme').click();
    await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');
    const theme = page.getByRole('radiogroup', { name: 'Theme', exact: true });
    await theme.getByRole('radio', { name: 'Dark' }).focus();
    await page.keyboard.press('ArrowLeft');
    await expect(theme.getByRole('radio', { name: 'Light' })).toBeChecked();
    await page.keyboard.press('ArrowRight');
    await expect(theme.getByRole('radio', { name: 'Dark' })).toBeChecked();
    await page.locator('#switch-reduce-motion').click();
    await expect(page.locator('html')).toHaveAttribute('data-reduced-motion', 'true');
    await page.getByRole('link', { name: /Account & security/ }).click();
    await expect(page.getByText('No sessions reported.')).toBeVisible();
    expect(
      await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
    ).toBe(true);
    await button('Sign out').first().click();
    await login();
    await expect(page.getByText('No synchronized items.')).toBeVisible();
    await expect(page.getByText(/accountA/)).toHaveCount(0);
    const score = await page.evaluate(() => Reflect.get(window, 'observedShift'));
    test.info().annotations.push({ type: 'observed layout shift', description: String(score) });
    process.stdout.write('Observed layout shift at ' + width + ' = ' + score + '\n');
    expect(writes).toEqual([
      '/auth/refresh',
      '/auth/session',
      '/media/accountA/keep-forever',
      '/auth/logout',
      '/auth/session',
    ]);
  });

test('loading, retry, stale session and keyboard navigation', async ({ page }) => {
  let count = 0;
  let release!: () => void;
  const delayed = new Promise<void>((resolve) => {
    release = resolve;
  });
  await page.route('**/v1/**', async (route) => {
    const path = new URL(route.request().url()).pathname;
    if (path === '/v1/auth/refresh')
      return route.fulfill({
        json: {
          userId: 'test',
          accessToken: 'synthetic',
          expiresAt: new Date(Date.now() + 300000).toISOString(),
        },
      });
    if (path === '/v1/auth/sessions') return route.fulfill({ json: { data: [] } });
    if (path === '/v1/media' && count++ === 0) {
      await delayed;
      return route.fulfill({ status: 503, json: {} });
    }
    return route.fulfill({ status: 401, json: {} });
  });
  await page.goto('/dashboard');
  await expect(page.getByText(/^Loading/)).toBeVisible();
  await page.keyboard.press('Tab');
  await expect(page.locator('.skip-link')).toBeFocused();
  release();
  await expect(page.getByText(/Data unavailable/)).toBeVisible();
  await page.getByRole('button', { name: 'Retry' }).click();
  await expect(page.getByText(/Session expired or revoked/)).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Library' })).toHaveCount(0);
});

test('sign in stays readable during submission and recovers after failure', async ({ page }) => {
  let release!: () => void;
  const pending = new Promise<void>((resolve) => {
    release = resolve;
  });
  await page.route('**/v1/auth/refresh', (route) => route.abort());
  await page.route('**/v1/auth/session', async (route) => {
    await pending;
    await route.fulfill({ status: 503, json: {} });
  });
  await page.goto('/auth');
  await expect(page.getByText(/local API is running/)).toBeVisible();
  const submit = page.getByRole('button', { name: 'Sign in', exact: true });
  await expect(submit).toBeEnabled();
  await expect(submit).toHaveCSS('background-color', 'rgb(25, 25, 23)');
  await page.getByLabel('Email', { exact: true }).fill('test@example.invalid');
  await page.getByLabel('Password', { exact: true }).fill('test-only-password');
  await submit.click();
  try {
    await expect(submit).toBeDisabled();
    await expect(submit).toHaveCSS('color', 'rgb(96, 94, 86)');
    await expect(submit).toHaveCSS('background-color', 'rgb(218, 216, 207)');
    await expect(submit).toHaveCSS('opacity', '1');
  } finally {
    release();
  }
  await expect(submit).toBeEnabled();
});
