// v0.6.0 front page (home/): loads, links to the web app and the APK, high
// contrast, no sideways scrolling, and does not replace the app's stored page.
import { test, expect } from '@playwright/test';
import { mkdirSync } from 'node:fs';

const SHOTS = 'test-results/screens';
mkdirSync(SHOTS, { recursive: true });

// Contrast of every visible text element against its effective background (WCAG formula).
const worstContrast = (page) => page.evaluate(() => {
  const parse = (c) => { const m = c.match(/[\d.]+/g); return m ? m.map(Number) : [0, 0, 0, 0]; };
  const lum = ([r, g, b]) => { const f = (v) => { v /= 255; return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4; }; return 0.2126 * f(r) + 0.7152 * f(g) + 0.0722 * f(b); };
  const bgOf = (el) => { for (let e = el; e; e = e.parentElement) { const s = getComputedStyle(e); const c = parse(s.backgroundColor); if (c.length === 3 || c[3] > 0.5) return c; if (s.backgroundImage !== 'none') return [13, 15, 18]; } return [13, 15, 18]; };
  const out = [];
  for (const el of document.querySelectorAll('body *')) {
    if (!el.offsetParent) continue;
    if (![...el.childNodes].some((n) => n.nodeType === 3 && n.textContent.trim())) continue;
    const s = getComputedStyle(el);
    const a = lum(parse(s.color)), b = lum(bgOf(el));
    out.push({ r: (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05), t: el.textContent.trim().slice(0, 40) });
  }
  return out.sort((x, y) => x.r - y.r).slice(0, 3);
});

test('front page: title, both buttons, the browser check, contrast at least 7:1, no sideways scrolling', async ({ page }) => {
  const errs = [];
  page.on('pageerror', (e) => errs.push(e.message));
  page.on('console', (m) => { if (m.type() === 'error') errs.push(m.text()); });
  const r = await page.goto('./home/');
  expect(r.ok()).toBe(true);
  await expect(page).toHaveTitle(/^Virtual Light Panel/);
  await expect(page.locator('h1')).toHaveText('Virtual Light Panel');
  await expect(page.locator('#open-app')).toHaveAttribute('href', '../');
  await expect(page.locator('#get-apk')).toHaveAttribute('href', 'https://github.com/Jalam1001/virtual-light-panel/releases/latest/download/virtual-light-panel.apk');
  await expect(page.locator('#new')).toContainText('A lux meter, in both apps');
  await expect(page.locator('#check')).toContainText('once you turn it on');
  const worst = await worstContrast(page);
  expect(worst[0].r, JSON.stringify(worst)).toBeGreaterThanOrEqual(7);
  expect(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1)).toBe(false);
  await page.screenshot({ path: `${SHOTS}/${test.info().project.name}-home.png`, fullPage: true });
  // The button opens the web app.
  await page.locator('#open-app').click();
  await expect(page.locator('html[data-ready="1"]')).toHaveCount(1, { timeout: 20_000 });
  await expect(page.locator('.tabs button[data-tab="luxmeter"]')).toHaveCount(1);
  expect(errs).toEqual([]);
});

test('visiting the front page does not replace the web app stored for offline use', async ({ page, context }) => {
  await page.goto('./');
  await expect(page.locator('html[data-ready="1"]')).toHaveCount(1, { timeout: 20_000 });
  await page.waitForFunction(() => navigator.serviceWorker && navigator.serviceWorker.controller, null, { timeout: 20_000 }).catch(() => {});
  await page.reload();
  await expect(page.locator('html[data-ready="1"]')).toHaveCount(1, { timeout: 20_000 });
  await page.goto('./home/');
  await expect(page.locator('h1')).toHaveText('Virtual Light Panel');
  const stored = await page.evaluate(async () => {
    const keys = await caches.keys();
    for (const k of keys) { const r = await (await caches.open(k)).match('index.html'); if (r) return (await r.text()).includes('data-tab="luxmeter"'); }
    return null;
  });
  expect(stored).not.toBe(false);
});
