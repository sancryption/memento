import { test, expect } from '@playwright/test';

test('home shell renders control-plane disclaimer', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Memento' })).toBeVisible();
  const disclaimer = page.getByRole('paragraph').filter({
    hasText: 'This web app is the synchronized metadata control plane for Memento.',
  });
  await expect(disclaimer).toBeVisible();
  await expect(disclaimer).toContainText(
    'It does not monitor local filesystems, store local-only media, or delete files when items expire.',
  );
});
