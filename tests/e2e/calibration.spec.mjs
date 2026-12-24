// v0.3.0 calibration workflow in a real (headless) Chromium: device profiles,
// measurement mode, the distance and brightness run, synthetic fixtures, the
// dashboard, comparison, import and export, and the sensor log import.
// Every measured number here is either typed by the test or comes from the
// SYNTHETIC fixtures; none is a device measurement.
import { test, expect } from '@playwright/test';
import { readFileSync, mkdirSync } from 'node:fs';

const SHOTS = 'test-results/screens';
mkdirSync(SHOTS, { recursive: true });
const shot = (page, name) => page.screenshot({ path: `${SHOTS}/${test.info().project.name}-${name}.png`, fullPage: true });
const fixture = (f) => readFileSync(new URL(`../fixtures/synthetic/${f}`, import.meta.url));

async function open(page, { clock = true } = {}) {
  if (clock) await page.clock.install();
  await page.goto('./');
  await expect(page.locator('html[data-ready="1"]')).toHaveCount(1, { timeout: 20_000 });
  await expect(page.locator('html[data-cal-ready="1"]')).toHaveCount(1, { timeout: 20_000 });
}
// Any uncaught page error fails the test with its message.
let pageErrors = [];
test.beforeEach(async ({ page }) => {
  pageErrors = [];
  page.on('pageerror', (e) => pageErrors.push(`${e.message}\n${e.stack || ''}`));
  page.on('console', (m) => { if (m.type() === 'error') pageErrors.push(`console: ${m.text()}`); });
});
test.afterEach(async ({ page }, info) => {
  if (info.status !== info.expectedStatus) {
    const msg = await page.locator('#mf-msg').textContent().catch(() => '');
    console.log(`[debug ${info.title}] mf-msg="${msg}" errors=${JSON.stringify(pageErrors)}`);
  }
  expect(pageErrors, 'page errors').toEqual([]);
});

const tab = (page, t) => page.locator(`.tabs button[data-tab="${t}"]`).click();
const sub = (page, t, s) => page.locator(`#tab-${t} .subtabs button[data-sub="${s}"]`).click();
async function raiseLimit(page) {
  await tab(page, 'settings');
  await page.locator('#limit').fill('100');
}
async function loadFixtures(page) {
  await tab(page, 'experiments');
  await sub(page, 'experiments', 'files');
  await page.locator('#f-fixtures').click();
  await expect(page.locator('#f-msg')).toContainText('18 SYNTHETIC fixture measurement(s) loaded');
}

test('device profiles: the four test devices, every optical value unavailable, calibration pending', async ({ page }) => {
  await open(page, { clock: false });
  await tab(page, 'calibration');
  await expect(page.locator('#browser-limit')).toContainText('cannot read or set your screen\'s hardware brightness');
  await sub(page, 'calibration', 'profiles');
  const items = page.locator('#p-list li');
  await expect(items).toHaveCount(4);
  await expect(items.first()).toContainText('SM-X210');
  for (let i = 0; i < 4; i++) await expect(items.nth(i).locator('.badge')).toHaveText('Calibration pending');
  await items.first().getByRole('button', { name: 'Open' }).click();
  await expect(page.locator('#p-editor')).toBeVisible();
  for (const s of await page.locator('#p-fields .fp').all()) await expect(s).toHaveValue('unavailable');
  // A manufacturer value needs its source.
  await page.locator('#p-fields .pfield[data-key="technology"] .fv').fill('LCD');
  await page.locator('#p-fields .pfield[data-key="technology"] .fp').selectOption('manufacturer');
  await page.locator('#p-save').click();
  await expect(page.locator('#p-msg')).toContainText('needs both the value and its source');
  // Validated is refused without genuine measurements.
  await page.locator('#p-fields .pfield[data-key="technology"] .fp').selectOption('unavailable');
  await page.locator('#p-fields .pfield[data-key="technology"] .fv').fill('');
  await page.locator('#p-cal-status').selectOption('validated');
  await page.locator('#p-cal-by').fill('Test');
  await page.locator('#p-cal-at').fill('2026-12-23');
  await page.locator('#p-cal-method').fill('Test');
  await page.locator('#p-save').click();
  await expect(page.locator('#p-msg')).toContainText('Validated needs genuine measurements');
  await shot(page, 'cal-profiles');
});

test('measurement mode: full-screen colour from the core, then readings are saved with provenance', async ({ page }) => {
  await open(page);
  await raiseLimit(page);
  await tab(page, 'calibration');
  await page.locator('#m-profile').selectOption('samsung-galaxy-tab-a9-plus');
  await page.locator('#m-targets button[data-target="red"]').click();
  await page.locator('#m-intensity').fill('80');
  await page.locator('#m-hw').fill('50');
  await page.locator('#m-hw').dispatchEvent('change');
  await page.locator('#m-duration').fill('10');
  await page.locator('#m-duration').dispatchEvent('change');
  await page.locator('#m-distance-chips button[data-cm="20"]').click();
  await page.locator('#i-type').selectOption('lux-meter');
  await page.locator('#i-make').fill('Test');
  await page.locator('#i-make').dispatchEvent('change');
  await page.locator('#i-model').fill('LX-1');
  await page.locator('#i-model').dispatchEvent('change');
  await page.locator('#i-cal').selectOption('factory');
  await shot(page, 'cal-measure');
  await page.locator('#m-start').click();
  await expect(page.locator('#mlight')).toBeVisible();
  await page.clock.runFor(3500);
  const want = await page.evaluate(() => window.__vlp.core.measureColor(1, [255, 0, 0], 0.8));
  const bg = await page.locator('#mlight').evaluate((n) => getComputedStyle(n).backgroundColor);
  expect(bg).toBe(`rgb(${(want >> 16) & 255}, ${(want >> 8) & 255}, ${want & 255})`);
  await page.clock.runFor(7000);
  await expect(page.locator('#mlight')).toBeHidden();
  await expect(page.locator('#m-form')).toBeVisible();
  await expect(page.locator('#mf-summary')).toContainText('Red · intensity 80 % · brightness 50 % · 20 cm');
  await expect.poll(() => page.evaluate(() => !!document.fullscreenElement)).toBe(false);
  await page.locator('#mf-rows .rv').first().fill('101.2, 100.8, 101.5');
  await expect(page.locator('#mf-rows .rv').first()).toHaveValue('101.2, 100.8, 101.5');
  await page.locator('#mf-room').fill('dark room');
  await page.locator('#mf-save').click();
  await expect(page.locator('#m-form')).toBeHidden();
  const m = await page.evaluate(() => window.__vlp.cal.measurements[0]);
  expect(m.synthetic).toBe(false);
  expect(m.profile_id).toBe('samsung-galaxy-tab-a9-plus');
  expect(m.stimulus).toMatchObject({ target: 'red', software_intensity: 0.8, hardware_brightness: 0.5, hardware_brightness_source: 'user-entered' });
  expect(m.geometry.distance_cm).toBe(20);
  expect(m.readings[0]).toMatchObject({ quantity: 'illuminance', unit: 'lx', values: [101.2, 100.8, 101.5], provenance: 'measured', data_level: 'calibrated' });
  expect(m.instrument).toMatchObject({ type: 'lux-meter', make: 'Test', model: 'LX-1', calibration_status: 'factory' });
  // The dashboard now shows collected, not validated, data for that device.
  await tab(page, 'experiments');
  await page.locator('#d-profile').selectOption('samsung-galaxy-tab-a9-plus');
  await expect(page.locator('#d-status .badge')).toHaveText('Measured, not validated');
  await expect(page.locator('#d-rep table tr')).toHaveCount(2);
  await sub(page, 'experiments', 'measurements');
  await page.locator(`#x-items li[data-measurement="${m.id}"] button`).click();
  await expect(page.locator('#x-detail tr[data-calc="1"]')).toContainText('Needs a measured irradiance');
  await expect(page.locator('#x-detail tr[data-calc="5"]')).toContainText('Needs a measured spectrum');
  await shot(page, 'cal-detail');
});

test('measurement light ends at once on Esc and is recorded as stopped early', async ({ page }) => {
  await open(page);
  await tab(page, 'calibration');
  await page.locator('#m-targets button[data-target="custom"]').click();
  await page.locator('#m-r').fill('10'); await page.locator('#m-r').dispatchEvent('change');
  await page.locator('#m-g').fill('200'); await page.locator('#m-g').dispatchEvent('change');
  await page.locator('#m-b').fill('40'); await page.locator('#m-b').dispatchEvent('change');
  await page.locator('#m-start').click();
  await expect(page.locator('#mlight')).toBeVisible();
  await page.clock.runFor(1000);
  await page.keyboard.press('Escape');
  await expect(page.locator('#mlight')).toBeHidden();
  await expect(page.locator('#mf-summary')).toContainText('RGB 10, 200, 40');
  await expect(page.locator('#mf-summary')).toContainText('stopped early');
});

test('distance and brightness run: five PRD distances, one step at a time', async ({ page }) => {
  await open(page);
  await raiseLimit(page);
  await tab(page, 'calibration');
  await sub(page, 'calibration', 'run');
  await expect(page.locator('#r-distances button')).toHaveText(['5 cm ×', '10 cm ×', '20 cm ×', '30 cm ×', '50 cm ×']);
  await page.locator('#r-add-distance').fill('75');
  await page.locator('#r-add-form button').click();
  await page.locator('#r-levels').fill('50, 100');
  await page.locator('#r-duration').fill('5');
  await page.locator('#r-create').click();
  await expect(page.locator('#r-steps li')).toHaveCount(12);
  await expect(page.locator('#r-progress')).toContainText('0 of 12 steps');
  await page.locator('#r-next').click();
  await expect(page.locator('#mlight')).toBeVisible();
  await page.clock.runFor(6000);
  await expect(page.locator('#m-form')).toBeVisible();
  await expect(page.locator('#mf-plan')).toContainText('Run step 1 of 12');
  await expect.poll(() => page.evaluate(() => !!document.fullscreenElement)).toBe(false);
  await page.locator('#mf-rows .rv').first().fill('300, 301, 299');
  await expect(page.locator('#mf-rows .rv').first()).toHaveValue('300, 301, 299');
  await page.locator('#mf-save').click();
  await expect(page.locator('#r-progress')).toContainText('1 of 12 steps');
  await expect(page.locator('#r-steps li.done')).toHaveCount(1);
  const m = await page.evaluate(() => window.__vlp.cal.measurements[0]);
  expect(m.stimulus.software_intensity).toBe(0.5);
  expect(m.geometry.distance_cm).toBe(5);
  await shot(page, 'cal-run');
});

test('synthetic fixtures: labelled everywhere, plots and reference calculations', async ({ page }) => {
  await open(page, { clock: false });
  await loadFixtures(page);
  await sub(page, 'experiments', 'dashboard');
  await page.locator('#d-profile').selectOption('synthetic-test-device');
  await expect(page.locator('#d-status')).toContainText('SYNTHETIC test fixtures');
  await expect(page.locator('#d-status .badge')).toHaveText('Calibration pending');
  // "Each brightness setting separately" gives one series per brightness, so 20 cm points at other settings are not joined.
  await page.locator('#d-dist-level').selectOption('any');
  await expect(page.locator('#d-dist .legend')).toContainText('brightness 100 %');
  await expect(page.locator('#d-dist .legend')).toContainText('brightness 25 %');
  await page.locator('#d-dist-level').selectOption('1');
  await expect(page.locator('#d-dist svg circle:not(.hit)')).toHaveCount(11);
  await expect(page.locator('#d-dist .legend')).toContainText('SYNTHETIC');
  await expect(page.locator('#d-fit')).toContainText('Inverse square would be distance^-2');
  await expect(page.locator('#d-bright svg circle:not(.hit)').first()).toBeVisible();
  await page.locator('#d-spec-m').selectOption('fx-as7341');
  await expect(page.locator('#d-spec svg rect')).toHaveCount(10);
  await expect(page.locator('#d-spec')).toContainText('not spectral irradiance');
  await shot(page, 'dashboard-synthetic');
  await sub(page, 'experiments', 'measurements');
  await page.locator('#x-items li[data-measurement="fx-radiometer"] button').click();
  await expect(page.locator('#x-detail .warn')).toContainText('SYNTHETIC TEST FIXTURE');
  await expect(page.locator('#x-detail tr[data-calc="1"]')).toContainText('0.0303 J/cm²');
  await expect(page.locator('#x-detail tr[data-calc="1"]')).toContainText('from SYNTHETIC input');
  await page.locator('#x-items li[data-measurement="fx-absolute-spectrum"] button').click();
  await expect(page.locator('#x-detail tr[data-calc="4"]')).toContainText('0.011 mW/cm²');
  await expect(page.locator('#x-detail tr[data-calc="5"]')).toContainText('132.22 lx (from SYNTHETIC input)');
  await page.locator('#x-items li[data-measurement="fx-uncalibrated-irradiance"] button').click();
  await expect(page.locator('#x-detail tr[data-calc="1"]')).toContainText('no calibration on record');
  await shot(page, 'detail-synthetic');
  // Fixtures never touch the real test devices.
  const real = await page.evaluate(() => window.__vlp.cal.measurements.filter((m) => m.profile_id !== 'synthetic-test-device').length);
  expect(real).toBe(0);
  await sub(page, 'experiments', 'files');
  await page.locator('#f-clear-fixtures').click();
  expect(await page.evaluate(() => window.__vlp.cal.measurements.length)).toBe(0);
});

test('export CSV and JSON, import them back, and compare under equivalent conditions', async ({ page }) => {
  await open(page, { clock: false });
  await loadFixtures(page);
  await page.locator('#f-csv').click();
  const csv = await page.evaluate(() => window.__vlp_lastDownload);
  expect(csv.name).toMatch(/\.csv$/);
  expect(csv.text.split('\r\n')[0]).toContain('measurement_id,profile_id,synthetic');
  await page.locator('#f-json').click();
  const json = await page.evaluate(() => window.__vlp_lastDownload.text);
  // A second synthetic device with 10 % more light under the same conditions.
  const o = JSON.parse(json);
  o.profiles = [];
  o.measurements = o.measurements.filter((m) => m.readings.length).map((m) => ({ ...m, id: `${m.id}-b`, profile_id: 'synthetic-test-device-b', readings: m.readings.map((r) => ({ ...r, values: r.values.map((v) => v * 1.1) })) }));
  await page.locator('#f-import').setInputFiles({ name: 'b.json', mimeType: 'application/json', buffer: Buffer.from(JSON.stringify(o)) });
  await expect(page.locator('#f-msg')).toContainText(`${o.measurements.length} measurement(s) added`);
  await sub(page, 'experiments', 'compare');
  await page.locator('#c-a').selectOption('synthetic-test-device-b');
  await page.locator('#c-b').selectOption('synthetic-test-device');
  await page.locator('#c-q').selectOption('illuminance');
  await expect(page.locator('#c-results tr').nth(1)).toContainText('1.1');
  await expect(page.locator('#c-results')).toContainText('SYNTHETIC');
  await page.locator('#c-b').selectOption('samsung-galaxy-tab-a9-plus');
  await expect(page.locator('#c-none')).toContainText('not taken under equivalent conditions');
  await shot(page, 'compare');
  // CSV import into a fresh browser.
  await page.evaluate(() => { localStorage.clear(); });
  await page.reload();
  await expect(page.locator('html[data-cal-ready="1"]')).toHaveCount(1, { timeout: 20_000 });
  await tab(page, 'experiments');
  await sub(page, 'experiments', 'files');
  await page.locator('#f-import').setInputFiles({ name: 'm.csv', mimeType: 'text/csv', buffer: Buffer.from(csv.text) });
  await expect(page.locator('#f-msg')).toContainText('16 measurement(s) added');
});

test('sensor log import: AS7341 counts, dark correction, attached to a measurement', async ({ page }) => {
  await open(page, { clock: false });
  await tab(page, 'calibration');
  await sub(page, 'calibration', 'sensor');
  await expect(page.locator('#s-support')).toContainText('Sensor log file import');
  await page.locator('#s-file').setInputFiles({ name: 'log.jsonl', mimeType: 'text/plain', buffer: fixture('sensor-packets.synthetic.jsonl') });
  await expect(page.locator('#s-status')).toContainText('Read 4 packet(s)');
  await expect(page.locator('#s-status')).toContainText('1 rejected');
  await expect(page.locator('#s-chart svg rect')).toHaveCount(10);
  await expect(page.locator('#s-chart')).toContainText('dark-corrected');
  await page.locator('#s-use').click();
  await expect(page.locator('#mf-as7341')).toContainText('3 reading(s)');
  await page.locator('#mf-save').click();
  const m = await page.evaluate(() => window.__vlp.cal.measurements[0]);
  expect(m.instrument.type).toBe('as7341');
  expect(m.instrument.calibration_status).toBe('uncalibrated');
  expect(m.as7341.counts.F2).toEqual([1830, 1842, 1821]);
  expect(m.as7341.dark.F2).toBe(13);
  await shot(page, 'sensor');
});

test('estimate without an instrument: labelled as not calibrated, range from the core, verdicts, explanation and equipment links', async ({ page }) => {
  const FX = JSON.parse(readFileSync(new URL('../fixtures/estimate-expected.json', import.meta.url), 'utf8'));
  const exp = (src, lux) => FX.cases.find((c) => c.source === src && c.lux === lux).result;
  await open(page, { clock: false });
  await tab(page, 'calibration');
  await sub(page, 'calibration', 'estimate');
  await expect(page.locator('#e-label')).toContainText('Estimate, not calibrated');
  await expect(page.locator('#e-out')).toContainText('Estimated melanopic EDI');
  await expect(page.locator('#e-levels li[data-level="day"]')).toHaveAttribute('data-verdict', 'unknown');
  await page.locator('#e-lux').fill('120');
  const w = exp('white', 120);
  await expect(page.locator('#e-out')).toHaveAttribute('data-edi', String(w.edi.n));
  for (const l of w.levels) await expect(page.locator(`#e-levels li[data-level="${l.key}"]`)).toHaveAttribute('data-verdict', l.verdict);
  await page.locator('#e-source').selectOption('daylight');
  await expect(page.locator('#e-out')).toHaveAttribute('data-edi', '120');
  await expect(page.locator('#e-out')).toContainText('D65 by definition');
  await page.locator('#e-source').selectOption('custom');
  for (const q of ['#e-r', '#e-g', '#e-b']) await page.locator(q).fill('0');
  await expect(page.locator('#e-out')).toContainText('unavailable (black)');
  await page.locator('#e-source').selectOption('red');
  await page.locator('#e-lux').fill('5');
  for (const l of exp('red', 5).levels) await expect(page.locator(`#e-levels li[data-level="${l.key}"]`)).toHaveAttribute('data-verdict', l.verdict);
  await expect(page.locator('#e-explain')).toContainText('What would calibrate it');
  await expect(page.locator('#e-explain a[href="https://www.uprtek.com/en/product/spectrometers/mk350s-premium"]')).toHaveCount(1);
  await expect(page.locator('#e-explain a[href="https://www.adafruit.com/products/4698"]')).toHaveCount(1);
  await expect(page.locator('#e-explain')).toContainText('Prices were not checked');
  // Nothing is stored as a measurement.
  expect(await page.evaluate(() => Object.keys(localStorage).filter((k) => /measure/i.test(k)).map((k) => localStorage.getItem(k)).join(''))).not.toContain('estimate');
  await shot(page, 'estimate');
});
