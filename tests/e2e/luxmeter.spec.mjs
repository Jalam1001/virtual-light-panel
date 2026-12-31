// v0.6.0 Lux Meter in a real (headless) Chromium. The browser's light sensor
// and a phone camera with exposure control need hardware, so these tests use
// test-only stand-ins (the same ones Pocket Lux Meter's web tests use); every
// lux value here is typed by the test, none is a measurement.
import { test, expect } from '@playwright/test';
import { mkdirSync } from 'node:fs';

const SHOTS = 'test-results/screens';
mkdirSync(SHOTS, { recursive: true });
const shot = (page, name) => page.screenshot({ path: `${SHOTS}/${test.info().project.name}-${name}.png`, fullPage: true });

// Test-only stand-in for AmbientLightSensor: emits the values the test pushes.
const SENSOR_STANDIN = () => {
  window.__standin = { sensors: [], push(v) { for (const s of this.sensors) s._emit(v); } };
  class AmbientLightSensor extends EventTarget {
    constructor() { super(); this.activated = false; this.illuminance = null; }
    start() { window.__standin.sensors.push(this); this.activated = true; setTimeout(() => this.dispatchEvent(new Event('activate')), 10); if (window.__standin.initial != null) setTimeout(() => this._emit(window.__standin.initial), 20); }
    stop() { const a = window.__standin.sensors; const i = a.indexOf(this); if (i >= 0) a.splice(i, 1); this.activated = false; }
    _emit(v) { this.illuminance = v; this.dispatchEvent(new Event('reading')); }
  }
  window.AmbientLightSensor = AmbientLightSensor;
  window.__standin.initial = 120;
};

// Test-only stand-in camera: a grey canvas stream with a phone camera's exposure controls.
const CAMERA_STANDIN = () => {
  const cv = document.createElement('canvas'); cv.width = 160; cv.height = 120;
  const g = cv.getContext('2d');
  window.__cam = { level: 118, settings: { exposureMode: 'continuous', exposureTime: 83, iso: 200 } };
  const paint = () => { const l = window.__cam.level; g.fillStyle = `rgb(${l},${l},${l})`; g.fillRect(0, 0, 160, 120); };
  paint(); setInterval(paint, 50);
  navigator.mediaDevices.getUserMedia = async () => {
    const stream = cv.captureStream(20);
    const t = stream.getVideoTracks()[0];
    Object.defineProperty(t, 'label', { value: 'stand-in back camera' });
    t.getCapabilities = () => ({ exposureMode: ['continuous', 'manual'], exposureTime: { min: 1, max: 10000, step: 1 }, iso: { min: 50, max: 3200, step: 1 } });
    t.getSettings = () => ({ ...window.__cam.settings });
    t.applyConstraints = async (c) => { const a = c.advanced[0]; for (const k of ['exposureMode', 'exposureTime', 'iso']) if (a[k] !== undefined) window.__cam.settings[k] = a[k]; };
    return stream;
  };
};

let pageErrors = [];
test.beforeEach(async ({ page }) => {
  pageErrors = [];
  page.on('pageerror', (e) => pageErrors.push(`${e.message}\n${e.stack || ''}`));
  page.on('console', (m) => { if (m.type() === 'error') pageErrors.push(`console: ${m.text()}`); });
});
test.afterEach(async () => { expect(pageErrors, 'page errors').toEqual([]); });

async function open(page, { sensor = false, camera = false, clock = false } = {}) {
  if (sensor) await page.addInitScript(SENSOR_STANDIN);
  if (camera) await page.addInitScript(CAMERA_STANDIN);
  if (clock) await page.clock.install();
  await page.goto('./');
  await expect(page.locator('html[data-ready="1"]')).toHaveCount(1, { timeout: 20_000 });
  await expect(page.locator('html[data-cal-ready="1"]')).toHaveCount(1, { timeout: 20_000 });
  await expect(page.locator('html[data-lux-ready="1"]')).toHaveCount(1, { timeout: 20_000 });
}
const tab = (page, t) => page.locator(`.tabs button[data-tab="${t}"]`).click();
const sub = (page, s) => page.locator(`#tab-luxmeter .subtabs button[data-sub="${s}"]`).click();

test('Lux Meter is its own section between Calibration and Experiments, with Measure, Source, Recordings and Settings', async ({ page }) => {
  await open(page);
  await expect(page.locator('.tabs button')).toHaveText(['Knowledge Base', 'Protocols', 'Light Panel', 'Calibration', 'Lux Meter', 'Experiments', 'Settings']);
  await tab(page, 'luxmeter');
  await expect(page.locator('#tab-luxmeter .subtabs button')).toHaveText(['Measure', 'Source', 'Recordings', 'Settings']);
  await expect(page.locator('#lx-lux')).toHaveText('–');
  await expect(page.locator('#lx-badge')).toHaveText('Not calibrated');
  await expect(page.locator('#lx-use-estimate')).toBeDisabled();
  await expect(page.locator('#lx-use-measure')).toBeDisabled();
  // Chromium without the setting: the sensor is off and the three steps are shown.
  await sub(page, 'source');
  await expect(page.locator('#lx-sensor-state')).toHaveText('Off in this browser');
  await expect(page.locator('#lx-sensor-steps')).toBeVisible();
  await expect(page.locator('#lx-sensor-steps')).toContainText('Generic Sensor Extra Classes');
  await expect(page.locator('#lx-camera-state')).toHaveText('Not checked yet');
  const overflow = await page.evaluate(() => document.documentElement.scrollWidth > innerWidth + 1);
  expect(overflow, 'no sideways scrolling').toBe(false);
  await shot(page, 'lux-source-off');
  // Start without a source points to the Source tab.
  await sub(page, 'measure');
  await page.locator('#lx-start').click();
  await expect(page.locator('#lx-msg')).toContainText('Choose a source on the Source tab first.');
});

test('light sensor: live lux, time-weighted average, minimum, maximum, lux-hours, recording and CSV', async ({ page }) => {
  await open(page, { sensor: true, clock: true });
  await tab(page, 'luxmeter');
  await sub(page, 'source');
  await expect(page.locator('#lx-sensor-state')).toHaveText('Working');
  await expect(page.locator('input[name="lx-src"][value="sensor"]')).toBeChecked();
  await expect(page.locator('#lx-gomeasure')).toBeVisible();
  await page.locator('#lx-gomeasure').click();
  await page.clock.runFor(100);
  await expect(page.locator('#lx-lux')).toHaveText('120.0');
  await expect(page.locator('#lx-state')).toContainText('Recording');
  await page.clock.runFor(30_000);
  await page.evaluate(() => window.__standin.push(400));
  await page.clock.runFor(10_000);
  await expect(page.locator('#lx-lux')).toHaveText('400.0');
  await page.locator('#lx-stop').click();
  await expect(page.locator('#lx-state')).toHaveText('Stopped');
  await expect(page.locator('#lx-min')).toHaveText('120.0 lx');
  await expect(page.locator('#lx-max')).toHaveText('400.0 lx');
  // (120 lx × 30 s + 400 lx × 10 s) / 40 s = 190 lx (the first reading came a few ms after Start).
  const avg = parseFloat(await page.locator('#lx-avg').textContent());
  expect(Math.abs(avg - 190)).toBeLessThan(0.5);
  const lxh = parseFloat(await page.locator('#lx-hours').textContent());
  expect(Math.abs(lxh - 7600 / 3600)).toBeLessThan(0.01);
  await expect(page.locator('#lx-count')).toContainText('2');
  await expect(page.locator('#lx-use-estimate')).toBeEnabled();
  await shot(page, 'lux-measure-sensor');
  // The session is saved and downloads as Pocket Lux Meter's CSV.
  await sub(page, 'recordings');
  await expect(page.locator('#lx-reclist .lx-rec')).toHaveCount(1);
  await expect(page.locator('#lx-reclist .lx-rec .m')).toContainText('Light sensor');
  const dl = page.waitForEvent('download');
  await page.locator('#lx-reclist .lx-rec button', { hasText: 'Download' }).click();
  const file = await dl;
  expect(file.suggestedFilename()).toMatch(/^LuxMeter_\d{8}_\d{6}\.csv$/);
  const text = await (await import('node:fs')).promises.readFile(await file.path(), 'utf8');
  expect(text).toContain('timestamp_local,unix_time_ms,elapsed_s,lux_raw,calibration_factor,lux_corrected,cumulative_lux_hours,readings_in_interval,source');
  expect(text).toContain('# app: Virtual Light Panel web app 0.6.0, Lux Meter');
  expect(text).toMatch(/,light_sensor\n/);
  await shot(page, 'lux-recordings');
  // Delete asks first; dismissing keeps it.
  page.once('dialog', (d) => d.dismiss());
  await page.locator('#lx-reclist .lx-rec button', { hasText: 'Delete' }).click();
  await expect(page.locator('#lx-reclist .lx-rec')).toHaveCount(1);
  page.once('dialog', (d) => d.accept());
  await page.locator('#lx-delall').click();
  await expect(page.locator('#lx-reclist .lx-rec')).toHaveCount(0);
});

test('links: the average goes to Estimate for melanopic EDI, or into the Measure reading form; Estimate opens the lux meter', async ({ page }) => {
  await open(page, { sensor: true, clock: true });
  await tab(page, 'luxmeter');
  await page.locator('#lx-start').click();
  await page.clock.runFor(5_000);
  await page.locator('#lx-stop').click();
  await page.locator('#lx-use-estimate').click();
  await expect(page.locator('#tab-calibration')).toBeVisible();
  await expect(page.locator('#tab-calibration .subtabs button[data-sub="estimate"]')).toHaveAttribute('aria-selected', 'true');
  await expect(page.locator('#e-lux')).toHaveValue('120');
  await expect(page.locator('#e-from-lux')).toContainText('From Lux Meter: average of 5 s');
  await expect(page.locator('#e-out')).toContainText('120 lx (not calibrated)');
  await shot(page, 'lux-to-estimate');
  // Typing a new value removes the "from Lux Meter" line.
  await page.locator('#e-lux').fill('80');
  await expect(page.locator('#e-from-lux')).toBeHidden();
  await page.locator('#e-open-lux').click();
  await expect(page.locator('#tab-luxmeter')).toBeVisible();
  // Save as a measurement: the existing reading form, filled in, saved only on Save.
  const before = await page.evaluate(() => window.__vlp.cal.measurements.length);
  await page.locator('#lx-use-measure').click();
  await expect(page.locator('#m-form')).toBeVisible();
  await expect(page.locator('#mf-rows .rq')).toHaveValue('illuminance');
  await expect(page.locator('#mf-rows .rv')).toHaveValue('120');
  await expect(page.locator('#mf-rows .rp')).toHaveValue('measured');
  await expect(page.locator('#mf-notes')).toHaveValue('Lux Meter, average of 5 s.');
  await expect(page.locator('#mf-summary')).toContainText('measured with the Lux Meter');
  await expect(page.locator('#mf-summary')).toContainText('(uncalibrated)');
  await shot(page, 'lux-to-measure-form');
  expect(await page.evaluate(() => window.__vlp.cal.measurements.length)).toBe(before);
  await page.locator('#mf-save').click();
  await expect.poll(() => page.evaluate(() => window.__vlp.cal.measurements.length)).toBe(before + 1);
  const m = await page.evaluate(() => window.__vlp.cal.measurements[0]);
  expect(m.instrument.type).toBe('android-light-sensor');
  expect(m.instrument.calibration_status).toBe('uncalibrated');
  expect(m.readings[0].values).toEqual([120]);
});

test('settings: interval choices, calibration factor checked and applied, locked while measuring', async ({ page }) => {
  await open(page, { sensor: true, clock: true });
  await tab(page, 'luxmeter');
  await sub(page, 'settings');
  await expect(page.locator('#lx-interval option')).toHaveText(['0.25 s', '0.5 s', '1 s', '2 s', '5 s', '10 s', '30 s', '60 s']);
  await expect(page.locator('#lx-interval')).toHaveValue('1000');
  await page.locator('#lx-factor').fill('0');
  await page.locator('#lx-applyf').click();
  await expect(page.locator('#lx-msg')).toContainText('from 0.01 to 100');
  await page.locator('#lx-factor').fill('2');
  await page.locator('#lx-applyf').click();
  await expect(page.locator('#lx-msg')).toBeHidden();
  await shot(page, 'lux-settings');
  await sub(page, 'measure');
  await expect(page.locator('#lx-badge')).toHaveText('Factor ×2');
  await page.locator('#lx-start').click();
  await page.clock.runFor(100);
  await expect(page.locator('#lx-lux')).toHaveText('240.0');
  await sub(page, 'settings');
  await expect(page.locator('#lx-interval')).toBeDisabled();
  await expect(page.locator('#lx-lockmsg')).toBeVisible();
  await sub(page, 'measure');
  await page.locator('#lx-stop').click();
  await sub(page, 'settings');
  await page.locator('#lx-resetf').click();
  await expect(page.locator('#lx-factor')).toHaveValue('1');
  // Settings survive a reload.
  await page.locator('#lx-interval').selectOption('250');
  await page.reload();
  await expect(page.locator('html[data-lux-ready="1"]')).toHaveCount(1, { timeout: 20_000 });
  await expect(page.locator('#lx-interval')).toHaveValue('250');
});

test('camera estimate: fixed exposure, labelled estimate, calibrated against one reading', async ({ page }) => {
  await open(page, { camera: true });
  await tab(page, 'luxmeter');
  await sub(page, 'source');
  await page.locator('#lx-camcheck').click();
  await expect(page.locator('#lx-camera-state')).toHaveText('Working · exposure lock works', { timeout: 10_000 });
  await expect(page.locator('input[name="lx-src"][value="camera"]')).toBeChecked();
  await page.locator('#lx-gomeasure').click();
  await expect(page.locator('#lx-camview')).toBeVisible();
  await expect(page.locator('#lx-lux')).toHaveText(/^≈ \d/, { timeout: 15_000 });
  await expect(page.locator('#lx-badge')).toHaveText('Estimate, not calibrated');
  await expect(page.locator('#lx-source')).toContainText('Camera estimate');
  await expect(page.locator('#lx-calhint')).toBeVisible();
  await shot(page, 'lux-measure-camera');
  await sub(page, 'settings');
  await page.locator('#lx-refl').fill('500');
  await page.locator('#lx-calib').click();
  await expect(page.locator('#lx-calstat')).toContainText('Status: calibrated');
  await sub(page, 'measure');
  await expect(page.locator('#lx-badge')).toHaveText('Estimate, calibrated once');
  await page.locator('#lx-stop').click();
  await expect(page.locator('#lx-camview')).toBeHidden();
  // A camera reading goes into the form as an estimate.
  await page.locator('#lx-use-measure').click();
  await expect(page.locator('#mf-rows .rp')).toHaveValue('estimated');
  await expect(page.locator('#mf-notes')).toHaveValue(/camera estimate/);
});

test('earlier light sensor button in Estimate still works on its own (version integrity)', async ({ page }) => {
  await open(page, { sensor: true });
  await tab(page, 'calibration');
  await page.locator('#tab-calibration .subtabs button[data-sub="estimate"]').click();
  await expect(page.locator('#e-sensor')).toBeVisible();
  await page.locator('#e-sensor').click();
  await expect(page.locator('#e-lux')).toHaveValue('120');
  await expect(page.locator('#e-open-lux')).toBeVisible();
});
