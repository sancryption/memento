import { test, expect } from '@playwright/test';

test('home shell renders control-plane disclaimer', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Memento' })).toBeVisible();
  await expect(page.getByText(/metadata control plane/i)).toBeVisible();
});
