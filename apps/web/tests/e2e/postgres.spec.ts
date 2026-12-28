import { test, expect } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { startFixture } from '../../../../services/api/tests/web-fixture.mjs';

test('disposable PostgreSQL account, verification, reset, rotation and revocation', async ({
  page,
}) => {
  const fixture = await startFixture();
  const email = randomUUID() + '@example.invalid';
  const password = randomUUID();
  const click = (name: string) => page.getByRole('button', { name, exact: true }).click();
  const fill = (name: string, value: string) => page.getByLabel(name, { exact: true }).fill(value);
  try {
    await page.route('http://localhost:3001/v1/**', (route) => {
      const url = new URL(route.request().url());
      url.port = String(fixture.port);
      return route.continue({ url: url.href });
    });
    await page.goto('http://localhost:3000/auth');
    await click('Register');
    await fill('Email', email);
    await fill('New password (12 or more characters)', password);
    await click('Register');
    await expect(page.getByRole('heading', { name: 'Verify email' })).toBeVisible();
    await fill('One-time code', fixture.takeCode());
    await click('Verify email');
    await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
    await click('Forgot password');
    await fill('Email', email);
    await click('Forgot password');
    await expect(page.getByRole('heading', { name: 'Reset password' })).toBeVisible();
    await fill('One-time code', fixture.takeCode());
    const replacement = randomUUID();
    await fill('New password (12 or more characters)', replacement);
    await click('Reset password');
    await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
    await fill('Email', email);
    await fill('Password', replacement);
    await click('Sign in');
    await expect(page.getByText('No synchronized items.')).toBeVisible();
    const cookie = async () =>
      (await page.context().cookies()).find((c) => c.name === 'memento_refresh');
    const before = await cookie();
    expect(Boolean(before?.secure && before.httpOnly && before.sameSite === 'Strict')).toBe(true);
    await page.reload();
    await expect(page.getByText('No synchronized items.')).toBeVisible();
    expect((await cookie())?.value !== before?.value).toBe(true);
    await fixture.expireSessions(email);
    await page.reload();
    await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
    await expect(page.getByText('No synchronized items.')).toHaveCount(0);
    await fill('Email', email);
    await fill('Password', replacement);
    await click('Sign in');
    await expect(page.getByText('No synchronized items.')).toBeVisible();
    await page.getByRole('link', { name: 'Settings' }).click();
    await page.getByRole('link', { name: 'Account & security' }).click();
    await fill('Current password', replacement);
    await click('Revoke session');
    await expect(page.getByText('Session expired or revoked. Sign in again.')).toBeVisible();
  } finally {
    await fixture.close();
  }
});
