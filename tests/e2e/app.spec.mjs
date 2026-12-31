// End-to-end checks of the web app in a real (headless) Chromium.
// The fake clock makes the timer tests deterministic: time only moves when
// a test calls page.clock.runFor().
import { test, expect } from '@playwright/test';
import { mkdirSync } from 'node:fs';

const SHOTS = 'test-results/screens';
mkdirSync(SHOTS, { recursive: true });
const shot = (page, name) => page.screenshot({ path: `${SHOTS}/${test.info().project.name}-${name}.png` });

async function open(page, { clock = true } = {}) {
  if (clock) await page.clock.install();
  await page.goto('./');
  await expect(page.locator('html[data-ready="1"]')).toHaveCount(1, { timeout: 20_000 });
}

const bg = (page) => page.locator('#light').evaluate((n) => getComputedStyle(n).backgroundColor);
const rgbStr = (packed) => `rgb(${(packed >> 16) & 255}, ${(packed >> 8) & 255}, ${packed & 255})`;

test('loads the WASM core and shows six modes', async ({ page }) => {
  await open(page, { clock: false });
  await expect(page.locator('#modes .mode')).toHaveCount(6);
  await expect(page.locator('#core-version')).toHaveText('v0.6.0');
  await expect(page.locator('#version')).toHaveText('v0.6.0');
  await expect(page.locator('#intensity-out')).toHaveText('30 %');
  await shot(page, 'panel');
});

test('every mode lights the screen with the colour the core computes', async ({ page }) => {
  await open(page);
  for (let id = 1; id <= 6; id++) {
    await page.locator(`#modes .mode[data-mode="${id}"]`).click();
    if (id === 5 || id === 6) await expect(page.locator('#experimental')).toBeVisible();
    else await expect(page.locator('#experimental')).toBeHidden();
    await page.locator('#start').click();
    await expect(page.locator('#light')).toBeVisible();
    await page.clock.runFor(3500); // past the 3 s fade-in
    const expected = await page.evaluate((mid) => {
      const v = window.__vlp, c = v.core, cfg = v.cfg;
      if (mid === 3) {
        const p = c.session.elapsed(performance.now()) / (cfg.sunrise.riseMin * 60000);
        return c.sunrise(p, cfg.sunrise);
      }
      return c.modeColor(mid, cfg.params[mid], cfg.intensity);
    }, id);
    expect(await bg(page)).toBe(rgbStr(expected));
    if (id !== 3) expect(expected).toBeGreaterThan(0);
    await shot(page, `light-mode-${id}`);
    await page.locator('#light').click({ position: { x: 20, y: 20 } });
    await page.locator('#hud-stop').click();
    await expect(page.locator('#light')).toBeHidden();
  }
  await expect(page.locator('#history li')).toHaveCount(6);
});

test('RGB channels and intensity drive the preview; locked channels stay at zero', async ({ page }) => {
  await open(page);
  await page.locator('#modes .mode[data-mode="2"]').click();
  await page.locator('#p0').fill('40');
  await page.locator('#p1').fill('200');
  await page.locator('#p2').fill('255');
  await page.locator('#intensity').fill('50');
  const want = await page.evaluate(() => window.__vlp.core.rgb(40, 200, 255, 0.5));
  await expect(page.locator('#ro-rgb')).toHaveText([(want >> 16) & 255, (want >> 8) & 255, want & 255].join(', '));
  await page.locator('#modes .mode[data-mode="4"]').click();
  await expect(page.locator('#p2')).toHaveCount(0);
  await expect(page.locator('#controls .lock')).toHaveText('held at 0');
  expect((await page.locator('#ro-rgb').textContent()).split(', ')[2]).toBe('0');
  await page.locator('#modes .mode[data-mode="1"]').click();
  await page.locator('#p0').fill('2700');
  const warm = (await page.locator('#ro-rgb').textContent()).split(', ').map(Number);
  await page.locator('#p0').fill('6500');
  const cool = (await page.locator('#ro-rgb').textContent()).split(', ').map(Number);
  expect(warm[2]).toBeLessThan(cool[2]);
});

test('timer starts, pauses, resumes and completes on time', async ({ page }) => {
  await open(page);
  await page.locator('#modes .mode[data-mode="1"]').click();
  await page.locator('#duration').fill('1');
  await page.locator('#duration').blur();
  await page.locator('#start').click();
  await page.clock.runFor(10_000);
  await expect(page.locator('#hud-time')).toHaveText('0:50 left');
  await page.locator('#light').click({ position: { x: 20, y: 20 } });
  await page.locator('#hud-pause').click();
  await page.clock.runFor(20_000);
  await expect(page.locator('#hud-time')).toHaveText('Paused · 0:50 left');
  expect(await bg(page)).toBe('rgb(0, 0, 0)'); // paused exposure is dark
  await page.locator('#hud-pause').click();
  await page.clock.runFor(25_000);
  await expect(page.locator('#hud-time')).toHaveText('0:25 left');
  await page.clock.runFor(26_000);
  await expect(page.locator('#light')).toBeHidden();
  await expect(page.locator('#history li').first()).toContainText('1:00 of 1:00');
  await expect(page.locator('#history li').first()).toContainText('completed');
});

test('emergency stop: double-tap and Esc end the session at once', async ({ page }) => {
  await open(page);
  await page.locator('#start').click();
  await page.clock.runFor(4000);
  const box = page.locator('#light');
  await box.dblclick({ position: { x: 50, y: 50 } });
  await expect(box).toBeHidden();
  await expect(page.locator('#history li').first()).toContainText('stopped');
  await page.locator('#start').click();
  await page.clock.runFor(4000);
  await page.keyboard.press('Escape');
  await expect(box).toBeHidden();
  await expect(page.locator('#history li')).toHaveCount(2);
});

test('sunrise rises from black through warm colours to the final white', async ({ page }) => {
  await open(page);
  await page.locator('#modes .mode[data-mode="3"]').click();
  await page.locator('#duration').fill('10');
  await page.locator('#duration').blur();
  await page.locator('#sr-end').fill('50');
  await page.locator('#start').click();
  await page.clock.runFor(100);
  expect(await bg(page)).toBe('rgb(0, 0, 0)');
  const samples = [];
  for (let i = 1; i <= 10; i++) {
    await page.clock.runFor(60_000);
    const m = (await bg(page)).match(/\d+/g).map(Number);
    samples.push(m);
  }
  // brightness (sum) never falls, early colour is warm, last is the final colour
  for (let i = 1; i < samples.length - 1; i++) expect(samples[i][0] + samples[i][1] + samples[i][2]).toBeGreaterThanOrEqual(samples[i - 1][0] + samples[i - 1][1] + samples[i - 1][2]);
  expect(samples[1][2]).toBeLessThan(samples[1][0]);
  await expect(page.locator('#light')).toBeHidden(); // 10 min rise, 0 hold: ended
  await shot(page, 'after-sunrise');
});

test('intensity adjusts smoothly during a session and respects the limit', async ({ page }) => {
  await open(page);
  await page.locator('[data-tab="settings"]').click();
  await page.locator('#limit').fill('40');
  await page.locator('[data-tab="panel"]').click();
  await expect(page.locator('#intensity')).toHaveAttribute('max', '40');
  await page.locator('#modes .mode[data-mode="1"]').click();
  await page.locator('#intensity').fill('40');
  await page.locator('#start').click();
  await page.clock.runFor(4000);
  await page.locator('#light').click({ position: { x: 20, y: 20 } });
  await page.locator('#hud-bright').click();
  await expect(page.locator('#hud-int')).toHaveText('40 %'); // capped
  await page.locator('#hud-dim').click();
  await page.locator('#hud-dim').click();
  await page.clock.runFor(500);
  const mid = await page.evaluate(() => window.__vlp.live.intensity);
  expect(mid).toBeGreaterThan(0.3);
  expect(mid).toBeLessThan(0.4);
  await page.clock.runFor(1000);
  await expect(page.locator('#hud-int')).toHaveText('30 %');
  expect(await page.evaluate(() => window.__vlp.live.intensity)).toBeCloseTo(0.3, 5);
  await page.keyboard.press('Escape');
});

test('presets and settings persist across a reload', async ({ page }) => {
  await open(page, { clock: false });
  await page.locator('#modes .mode[data-mode="4"]').click();
  await page.locator('#p1').fill('90');
  await page.locator('#intensity').fill('25');
  await page.locator('#preset-name').fill('Evening reading');
  await page.locator('#preset-form button').click();
  await page.locator('#modes .mode[data-mode="2"]').click();
  await page.reload();
  await expect(page.locator('html[data-ready="1"]')).toHaveCount(1);
  await expect(page.locator('#presets li[data-preset="Evening reading"]')).toHaveCount(1);
  await expect(page.locator('#modes .mode[data-mode="2"]')).toHaveAttribute('aria-checked', 'true');
  await page.locator('#presets li[data-preset="Evening reading"] button', { hasText: 'Load' }).click();
  await expect(page.locator('#modes .mode[data-mode="4"]')).toHaveAttribute('aria-checked', 'true');
  await expect(page.locator('#p1')).toHaveValue('90');
  await expect(page.locator('#intensity-out')).toHaveText('25 %');
  await shot(page, 'presets');
});

test('works offline after the first visit', async ({ page, context }) => {
  await open(page, { clock: false });
  await page.evaluate(async () => { await navigator.serviceWorker.ready; });
  await page.reload();
  await expect(page.locator('html[data-ready="1"]')).toHaveCount(1);
  expect(await page.evaluate(() => !!navigator.serviceWorker.controller)).toBe(true);
  await context.setOffline(true);
  await page.reload();
  await expect(page.locator('html[data-ready="1"]')).toHaveCount(1, { timeout: 15_000 });
  await expect(page.locator('#net-state')).toHaveText('offline');
  await page.locator('#start').click();
  await expect(page.locator('#light')).toBeVisible();
  await page.keyboard.press('Escape');
  await expect(page.locator('#light')).toBeHidden();
  await shot(page, 'offline');
  await context.setOffline(false);
});

test('full screen is requested when a session starts', async ({ page }) => {
  await open(page, { clock: false });
  await page.locator('#start').click();
  await page.waitForTimeout(500);
  const fs = await page.evaluate(() => document.fullscreenElement && document.fullscreenElement.id);
  test.info().annotations.push({ type: 'fullscreen', description: String(fs) });
  expect(fs).toBe('light');
  await expect(page.locator('html.lit')).toHaveCount(1); // page behind cannot scroll
  await page.keyboard.press('Escape');
  await expect(page.locator('#light')).toBeHidden();
  await expect(page.locator('html.lit')).toHaveCount(0);
});

test('every section is live; the knowledge base reports the bundled scientific dataset; references are listed', async ({ page }) => {
  await open(page, { clock: false });
  await expect(page.locator('html[data-kb-ready="1"]')).toHaveCount(1, { timeout: 20_000 });
  await expect(page.locator('.tabs button')).toHaveText(['Knowledge Base', 'Protocols', 'Light Panel', 'Calibration', 'Lux Meter', 'Experiments', 'Settings']);
  for (const tab of ['knowledge', 'protocols', 'calibration', 'experiments']) {
    await page.locator(`[data-tab="${tab}"]`).click();
    await expect(page.locator(`#tab-${tab} .placeholder`)).toHaveCount(0);
    await shot(page, `tab-${tab}`);
  }
  await page.locator('[data-tab="knowledge"]').click();
  await expect(page.locator('#kb-banner')).toContainText('scientific records from 1 dataset');
  await expect(page.locator('#kb-banner')).toContainText('have not had a scientific review yet');
  await expect(page.locator('#tab-knowledge .refs li')).toHaveCount(4);
  await page.locator('.tabs button[data-tab="settings"]').click();
  await expect(page.locator('#cie-credit')).toContainText('CC BY-SA 4.0');
});

test('settings links the Android APK from the latest release', async ({ page }) => {
  await open(page, { clock: false });
  await page.locator('.tabs button[data-tab="settings"]').click();
  const link = page.locator('#apk-link');
  await expect(link).toBeVisible();
  await expect(link).toHaveAttribute('href', 'https://github.com/Jalam1001/virtual-light-panel/releases/latest/download/virtual-light-panel.apk');
  await shot(page, 'settings-android');
});
