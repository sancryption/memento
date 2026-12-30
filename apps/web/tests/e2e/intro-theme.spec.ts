import { test, expect } from '@playwright/test';

async function stubSession(page: import('@playwright/test').Page) {
  await page.route('**/v1/**', async (route) => {
    const path = new URL(route.request().url()).pathname.slice(3);
    if (path === '/auth/refresh') {
      return route.fulfill({
        json: {
          userId: 'intro-visual-test',
          accessToken: 'synthetic',
          expiresAt: new Date(Date.now() + 300_000).toISOString(),
        },
      });
    }
    if (path === '/auth/sessions' || path === '/devices') {
      return route.fulfill({ json: { data: [] } });
    }
    if (path === '/media') {
      return route.fulfill({ json: { data: { items: [], nextCursor: null } } });
    }
    return route.fulfill({ json: { data: [] } });
  });
}

for (const vp of [
  { name: 'desktop', width: 1440, height: 900 },
  { name: 'mobile', width: 390, height: 844 },
]) {
  test(`intro wave, warm dark theme, and hourglass logo at ${vp.name}`, async ({ page }) => {
    await page.setViewportSize({ width: vp.width, height: vp.height });
    await stubSession(page);
    await page.goto('/dashboard');
    await page.getByRole('button', { name: 'Replay opening sequence' }).click();

    const dialog = page.getByRole('dialog', { name: 'Memento opening sequence' });
    await expect(dialog).toBeVisible();
    await expect(dialog.getByRole('img', { name: 'Memento logo' })).toBeVisible();

    const wave = dialog.locator('.opening-wave');
    await wave.evaluate((el) => Promise.all(el.getAnimations().map((animation) => animation.finished)));
    const panel = await dialog.locator('.opening-panel').boundingBox();
    expect(panel!.x).toBe(0);
    expect(panel!.width).toBe(vp.width);
    expect(panel!.y + panel!.height).toBeCloseTo(vp.height);
    const waveHeight = panel!.height;
    const button = dialog.getByRole('button', { name: 'Open Library' });
    await expect(button).toHaveCSS('opacity', '1');
    const bounds = await button.boundingBox();
    expect(bounds!.y).toBeGreaterThan(panel!.y + waveHeight * 0.32);
    expect(bounds!.y + bounds!.height).toBeLessThan(vp.height - 16);
    expect(waveHeight).toBeGreaterThanOrEqual(184);
    expect(waveHeight).toBeLessThanOrEqual(200);

    const lightWaveFill = await wave.locator('path').evaluate((el) => getComputedStyle(el).fill);
    expect(lightWaveFill).toBe('rgb(34, 34, 32)');

    const imgsLoaded = await dialog.locator('.opening-hourglass img').evaluateAll((els) =>
      els.every((img) => img instanceof HTMLImageElement && img.complete && img.naturalWidth > 0),
    );
    expect(imgsLoaded).toBe(true);

    // Toggle dark theme and reopen intro overlay
    await page.getByRole('button', { name: 'Skip' }).click();
    await expect(dialog).toBeHidden();
    await page.getByRole('button', { name: 'Switch to dark theme' }).click();
    await expect(page.locator('html')).toHaveAttribute('data-theme', 'dark');

    await page.getByRole('button', { name: 'Replay opening sequence' }).click();
    await expect(dialog).toBeVisible();

    const darkBg = await dialog.evaluate((el) => getComputedStyle(el).backgroundColor);
    const darkWaveFill = await wave.locator('path').evaluate((el) => getComputedStyle(el).fill);
    const btnBg = await dialog
      .getByRole('button', { name: 'Open Library' })
      .evaluate((el) => getComputedStyle(el).backgroundColor);
    const btnColor = await dialog
      .getByRole('button', { name: 'Open Library' })
      .evaluate((el) => getComputedStyle(el).color);

    expect(darkBg).toBe('rgb(20, 20, 18)');
    expect(darkWaveFill).toBe('rgb(246, 245, 239)');
    await expect(dialog).not.toContainText('Placeholder');
    await expect(button).toHaveCSS('border', '2px solid rgb(242, 213, 64)');
    expect(btnBg).toBe('rgb(242, 213, 64)');
    expect(btnColor).toBe('rgb(25, 25, 23)');

    // No overflow inside overlay
    const overflow = await dialog.evaluate((el) => ({
      sx: el.scrollWidth - el.clientWidth,
      sy: el.scrollHeight - el.clientHeight,
    }));
    expect(overflow.sx).toBeLessThanOrEqual(1);
    expect(overflow.sy).toBeLessThanOrEqual(1);

    const logo = dialog.locator('.opening-hourglass');
    await expect(logo.locator('.opening-hourglass-frame')).toHaveCSS(
      'mask-image', /memento-logo-frame\.png/,
    );
    const samples = await logo.evaluate((el) => {
      const animations = el.getAnimations({ subtree: true });
      const drop = el.querySelector('.opening-hourglass-droplet')!;
      const sand = el.querySelector('.opening-hourglass-sand-bottom')!;
      return [0.16, 0.47, 0.59, 1].map((phase) => {
        for (const animation of animations) {
          animation.pause();
          animation.currentTime = Number(animation.effect!.getTiming().duration) * phase;
        }
        const style = getComputedStyle(drop);
        return {
          y: new DOMMatrix(style.transform).m42,
          opacity: Number(style.opacity),
          rise: new DOMMatrix(getComputedStyle(sand).transform).m22,
        };
      });
    });
    const [start, landing, peak, reset] = samples;
    expect(start.opacity).toBe(1);
    expect(landing.opacity).toBe(1);
    expect(landing.y - start.y).toBeGreaterThan(9);
    expect(peak.opacity).toBe(0);
    expect(peak.rise).toBeGreaterThan(1.15);
    expect(reset.rise).toBe(1);

    // Open Library dismisses overlay cleanly
    await page.getByRole('button', { name: 'Open Library' }).click();
    await expect(dialog).toBeHidden();
  });
}

test('intro hourglass logo stays static under reduced motion', async ({ page }) => {
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await stubSession(page);
  await page.goto('/dashboard');
  await page.getByRole('button', { name: 'Replay opening sequence' }).click();

  const dialog = page.getByRole('dialog', { name: 'Memento opening sequence' });
  await expect(dialog).toBeVisible();

  const motion = await dialog.evaluate(() => {
    const drop = getComputedStyle(document.querySelector('.opening-hourglass-droplet')!);
    const mound = getComputedStyle(document.querySelector('.opening-hourglass-sand-bottom')!);
    return {
      dropAnim: drop.animationName,
      dropOpacity: drop.opacity,
      dropTransform: drop.transform,
      moundAnim: mound.animationName,
      moundTransform: mound.transform,
    };
  });

  expect(motion.dropAnim).toBe('none');
  expect(motion.dropOpacity).toBe('1');
  expect(motion.dropTransform).toBe('none');
  expect(motion.moundAnim).toBe('none');
  expect(motion.moundTransform).toBe('none');
});
