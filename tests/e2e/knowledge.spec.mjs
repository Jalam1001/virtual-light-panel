// v0.4.0 knowledge base and protocols in a real (headless) Chromium: the
// empty state, SYNTHETIC test data, search and filters, record links, the
// spectrum navigator, the graph, the protocol explorer and comparison, device
// feasibility, import validation, updates, backup and restore, offline use,
// deep links and the Light Panel's links. These tests use SYNTHETIC data with
// the bundled library switched off (the library file is answered empty), so
// that they test the tools, not the records. v0.5.0: the tests named
// "bundled" run on the real bundled dataset (data/knowledge/datasets/).
import { test, expect } from '@playwright/test';
import { mkdirSync, readFileSync } from 'node:fs';

const SHOTS = 'test-results/screens';
mkdirSync(SHOTS, { recursive: true });
const shot = (page, name) => page.screenshot({ path: `${SHOTS}/${test.info().project.name}-${name}.png`, fullPage: false });
const FX = 'tests/fixtures/knowledge/';

const LIB = JSON.parse(readFileSync('data/knowledge/library.json', 'utf8'));
const BIO = JSON.parse(readFileSync('data/knowledge/datasets/light-biology.json', 'utf8'));
const ORDER = ['publications', 'researchers', 'targets', 'mechanisms', 'objectives', 'conditions', 'effects', 'protocols', 'recommendations', 'contraindications', 'hardware'];
const BIO_COUNT = ORDER.reduce((n, t) => n + (BIO[t] || []).length, 0);

test.beforeEach(async ({ context }, info) => {
  if (!info.title.startsWith('bundled')) await context.route('**/data/sci/knowledge/library.json', (r) => r.fulfill({ json: { ...LIB, datasets: [] } }));
});

async function open(page, url = './') {
  await page.goto(url);
  await expect(page.locator('html[data-kb-ready="1"]')).toHaveCount(1, { timeout: 30_000 });
}
const tab = (page, t, sub) => page.locator(`.tabs button[data-tab="${t}"]`).click().then(() => (sub ? page.locator(`#tab-${t} .subtabs button[data-sub="${sub}"]`).click() : null));
async function loadDemo(page) {
  await tab(page, 'knowledge', 'data');
  await page.locator('#kb-load-demo').click();
  await expect(page.locator('#kb-demo-msg')).toContainText('SYNTHETIC test records');
}
async function chooseFile(page, sel, name, text) {
  await page.locator(sel).setInputFiles({ name, mimeType: 'application/json', buffer: Buffer.from(text) });
}

test('empty knowledge base: only the three principal objectives, no records invented', async ({ page }) => {
  await open(page);
  await tab(page, 'knowledge', 'browse');
  await expect(page.locator('#kb-banner')).toContainText('No scientific datasets are installed yet');
  await expect(page.locator('#kb-items li')).toHaveCount(3);
  await expect(page.locator('#kb-synthetic')).toBeHidden();
  await tab(page, 'protocols', 'protocols');
  await expect(page.locator('#p-count')).toHaveText('No protocol records in the installed datasets.');
  await shot(page, 'kb-empty');
});

test('SYNTHETIC data: labelled everywhere, searchable offline, with related-record navigation', async ({ page, context }) => {
  await open(page);
  await loadDemo(page);
  await expect(page.locator('#kb-synthetic')).toBeVisible();
  await tab(page, 'knowledge', 'browse');
  await expect(page.locator('#kb-items li')).toHaveCount(31);
  // Every listed record but the three built-in objectives carries a SYNTHETIC badge.
  await expect(page.locator('#kb-items li .badge.synthetic')).toHaveCount(28);
  await context.setOffline(true);
  await page.locator('#kb-q').fill('synthetic res');
  await expect(page.locator('#kb-items li')).toHaveCount(5);
  await page.locator('#kb-by button[data-type="researchers"]').click();
  await expect(page.locator('#kb-items li')).toHaveCount(2);
  await page.locator('#kb-by button[data-type=""]').click();
  await page.locator('#kb-q').fill('');
  await page.locator('#kb-system').selectOption('skin');
  await expect(page.locator('#kb-items li')).toHaveCount(5);
  await page.locator('#kb-system').selectOption('');
  await page.locator('#kb-items li[data-record="EFF-SYN-RED"] button').click();
  await expect(page.locator('#kb-detail .warn')).toContainText('SYNTHETIC test record');
  await expect(page.locator('#kb-detail h2')).toHaveText('SYNTHETIC red-light effect');
  await page.locator('#kb-detail a[href="#kb/PUB-SYN-A"]').click();
  await expect(page.locator('#kb-detail h2')).toContainText('SYNTHETIC publication A');
  await expect(page.locator('#kb-detail a[href="https://example.org/synthetic/publication-a"]')).toHaveText('Source');
  await page.getByRole('button', { name: 'References (BibTeX)' }).click();
  const bib = await page.evaluate(() => window.__vlp_lastDownload);
  expect(bib.text).toContain('note = {SYNTHETIC test record, not a real publication}');
  await page.getByRole('button', { name: 'Copy link' }).click();
  expect(await page.evaluate(() => window.__vlp_lastCopy)).toBe('https://jalam1001.github.io/virtual-light-panel/#kb/PUB-SYN-A');
  await shot(page, 'kb-detail');
  await context.setOffline(false);
});

test('spectrum navigator and graph', async ({ page }) => {
  await open(page);
  await loadDemo(page);
  await tab(page, 'knowledge', 'spectrum');
  await expect(page.locator('#kb-spectrum .region')).toHaveCount(9);
  await page.locator('#kb-spectrum .region[data-region="UVB"]').click();
  await expect(page.locator('#kb-region-detail')).toContainText('Consumer displays emit nothing in this region');
  await expect(page.locator('#kb-region-detail li[data-record="PRO-SYN-UVB"]')).toHaveCount(1);
  await page.locator('#kb-spectrum .region[data-region="red"]').click();
  await expect(page.locator('#kb-region-detail li[data-record="EFF-SYN-RED"]')).toHaveCount(1);
  await shot(page, 'kb-spectrum');
  await tab(page, 'knowledge', 'graph');
  await page.locator('#g-center').selectOption('WL-630');
  await expect(page.locator('#g-view g.g-node')).not.toHaveCount(0);
  for (const id of ['REG-red', 'EFF-SYN-RED', 'PRO-SYN-RED', 'PUB-SYN-A', 'HW-SYN-DISPLAY']) await expect(page.locator(`#g-view g.g-node[data-node="${id}"]`)).toHaveCount(1);
  await page.locator('#g-groups button[data-group="publications"]').click();
  await expect(page.locator('#g-view g.g-node[data-node="PUB-SYN-A"]')).toHaveCount(0);
  await page.locator('#g-view g.g-node[data-node="EFF-SYN-RED"]').click();
  await expect(page.locator('#g-center')).toHaveValue('EFF-SYN-RED');
  await expect(page.locator('#g-view g.g-node.center')).toHaveCount(1);
  await shot(page, 'kb-graph');
});

test('protocol explorer keeps protocols, clinical protocols and recommendations apart; comparison sorts', async ({ page }) => {
  await open(page);
  await loadDemo(page);
  await tab(page, 'protocols', 'protocols');
  await expect(page.locator('#p-items li')).toHaveCount(9);
  await expect(page.locator('#p-items li[data-record="PRO-SYN-HIGH"] .badge.cat-clinical')).toHaveText('Established clinical protocol');
  await expect(page.locator('#p-items li[data-record="PRO-SYN-RED"] .badge.cat-experimental')).toHaveText('Published experimental conditions');
  await expect(page.locator('#p-items li[data-record="PRO-SYN-AMBER"] .badge.cat-unverified')).toHaveText('Unverified or incomplete');
  await expect(page.locator('#p-items li[data-record="PRO-SYN-OCULAR"]')).toContainText('High risk: never run from the app');
  await page.locator('#p-category').selectOption('unverified');
  await expect(page.locator('#p-items li')).toHaveCount(7);
  await page.locator('#p-category').selectOption('');
  for (const id of ['PRO-SYN-HIGH', 'PRO-SYN-RED', 'PRO-SYN-DERIVED']) await page.locator(`#p-items li[data-record="${id}"] input[type="checkbox"]`).check();
  await tab(page, 'protocols', 'compare');
  await expect(page.locator('#pc-table tbody tr')).toHaveCount(3);
  await page.locator('#pc-table th button', { hasText: 'Irradiance' }).click();
  await expect(page.locator('#pc-table tbody tr').first()).toContainText('SYNTHETIC protocol: red, met');
  await expect(page.locator('#pc-table tbody tr').nth(1)).toContainText('irradiance far above');
  await expect(page.locator('#pc-table tbody tr').last()).toContainText('irradiance derived'); // not reported: sorted last
  await shot(page, 'protocol-compare');
  await tab(page, 'protocols', 'recommendations');
  await expect(page.locator('#r-items li[data-record="REC-SYN-APPROVED"] .badge.cat-reviewed')).toHaveCount(1);
  await expect(page.locator('#r-items li[data-record="REC-SYN-DRAFT"] .badge.cat-not_approved')).toHaveCount(1);
  // No control anywhere in the protocol sections starts a light session.
  await expect(page.locator('#tab-protocols button', { hasText: /start|run session/i })).toHaveCount(0);
});

test('feasibility: validated synthetic device, unvalidated device, and real devices with no measurements', async ({ page }) => {
  await open(page);
  await loadDemo(page);
  await tab(page, 'protocols', 'feasibility');
  await page.locator('#f-load-devices').click();
  await page.locator('#f-protocol').selectOption('PRO-SYN-RED');
  await page.locator('#f-device').selectOption('synthetic-validated-panel');
  await expect(page.locator('#f-result')).toHaveAttribute('data-overall', 'achievable');
  await expect(page.locator('#f-result .warn')).toContainText('SYNTHETIC');
  await page.locator('#f-protocol').selectOption('PRO-SYN-HIGH');
  await expect(page.locator('#f-result')).toHaveAttribute('data-overall', 'not_achievable');
  await expect(page.locator('#f-result tr[data-kind="energy_density"] td').nth(3)).toHaveText('Not met');
  await page.locator('#f-protocol').selectOption('PRO-SYN-AREA');
  await expect(page.locator('#f-result')).toHaveAttribute('data-overall', 'partial');
  await page.locator('#f-protocol').selectOption('PRO-SYN-UVB');
  await expect(page.locator('#f-result')).toHaveAttribute('data-overall', 'not_achievable');
  await expect(page.locator('#f-result')).toContainText('A dedicated UVB source');
  await page.locator('#f-device').selectOption('synthetic-unvalidated-panel');
  await page.locator('#f-protocol').selectOption('PRO-SYN-RED');
  await expect(page.locator('#f-result')).toHaveAttribute('data-overall', 'insufficient');
  await expect(page.locator('#f-result')).toContainText('Missing calibration data');
  await page.locator('#f-device').selectOption('oneplus-8-pro');
  await expect(page.locator('#f-result')).toHaveAttribute('data-overall', 'insufficient');
  await expect(page.locator('#f-result tr[data-kind="irradiance"] td').nth(2)).toHaveText('Unavailable');
  await shot(page, 'feasibility');
});

test('import validation, update, backup and restore', async ({ page }) => {
  await open(page);
  await tab(page, 'knowledge', 'data');
  const cases = JSON.parse(readFileSync(`${FX}invalid-cases.json`, 'utf8')).cases;
  const zero = cases.find((c) => c.name === 'zero stored for an unknown value');
  await chooseFile(page, '#kb-file', 'bad.json', JSON.stringify(zero.dataset));
  await expect(page.locator('#kb-report')).toHaveAttribute('data-ok', 'false');
  await expect(page.locator('#kb-report li[data-code]').first()).toBeVisible();
  await chooseFile(page, '#kb-file', 'knowledge.synthetic.json', readFileSync(`${FX}knowledge.synthetic.json`, 'utf8'));
  await expect(page.locator('#kb-report')).toContainText('valid. New dataset');
  await page.locator('#kb-report button.primary').click();
  await expect(page.locator('#kb-datasets li[data-dataset="synthetic-demo"]')).toContainText('version 1.0.0');
  await chooseFile(page, '#kb-file', 'patch.synthetic.json', readFileSync(`${FX}patch.synthetic.json`, 'utf8'));
  await expect(page.locator('#kb-report')).toContainText('Update applied');
  await page.locator('#kb-report button.primary').click();
  await expect(page.locator('#kb-datasets li[data-dataset="synthetic-demo"]')).toContainText('version 1.1.0');
  await page.locator('#kb-backup').click();
  const backup = await page.evaluate(() => window.__vlp_lastDownload.text);
  expect(JSON.parse(backup).schema).toBe('vlp-knowledge-backup/1');
  // The library survives a reload (stored on the device), and a backup restores it.
  await page.reload();
  await expect(page.locator('html[data-kb-ready="1"]')).toHaveCount(1, { timeout: 30_000 });
  await tab(page, 'knowledge', 'data');
  await expect(page.locator('#kb-datasets li[data-dataset="synthetic-demo"]')).toContainText('version 1.1.0');
  page.on('dialog', (d) => d.accept());
  await page.locator('#kb-remove-demo').click();
  await expect(page.locator('#kb-datasets li[data-dataset="synthetic-demo"]')).toHaveCount(0);
  await chooseFile(page, '#kb-restore', 'backup.json', backup);
  await expect(page.locator('#kb-datasets li[data-dataset="synthetic-demo"]')).toContainText('version 1.1.0');
  await shot(page, 'kb-data');
});

test('deep link opens a record; the Light Panel links to the knowledge for its mode; embed mode', async ({ page }) => {
  await open(page);
  await loadDemo(page);
  await page.goto('./#kb/EFF-SYN-RED');
  await expect(page.locator('html[data-kb-ready="1"]')).toHaveCount(1, { timeout: 30_000 });
  await expect(page.locator('#kb-detail h2')).toHaveText('SYNTHETIC red-light effect');
  await page.locator('.tabs button[data-tab="panel"]').click();
  await page.locator('#modes .mode[data-mode="6"]').click();
  await expect(page.locator('#mode-kb')).toContainText('3 linked knowledge records');
  await expect(page.locator('#mode-kb')).toContainText('1 reviewed recommendation');
  await expect(page.locator('#light')).toBeHidden();
  await page.locator('#mode-kb a').click();
  await expect(page.locator('#tab-knowledge')).toBeVisible();
  await expect(page.locator('#kb-items li')).toHaveCount(3);
  await expect(page.locator('#light')).toBeHidden(); // reading a record never starts a session
  await open(page, './?embed=knowledge');
  await expect(page.locator('header.top')).toBeHidden();
  await expect(page.locator('#tab-knowledge')).toBeVisible();
});

// ---------- v0.5.0: the bundled scientific dataset ----------

test('bundled dataset: banner, search, a publication with its source link, nothing synthetic', async ({ page, context }) => {
  await open(page);
  await tab(page, 'knowledge', 'browse');
  await expect(page.locator('#kb-banner')).toContainText(`${BIO_COUNT} scientific records from 1 dataset`);
  await expect(page.locator('#kb-banner')).toContainText('have not had a scientific review yet');
  await expect(page.locator('#kb-synthetic')).toBeHidden();
  await expect(page.locator('#kb-count')).toHaveText(`${BIO_COUNT + 3} records (first 200 shown; narrow the search).`);
  await expect(page.locator('#kb-items li')).toHaveCount(Math.min(200, BIO_COUNT + 3));
  await expect(page.locator('#kb-items li .badge.synthetic')).toHaveCount(0);
  await context.setOffline(true);
  await page.locator('#kb-q').fill('migraine green');
  await expect(page.locator('#kb-items li[data-record="PUB-MARTIN2021CEPH"]')).toHaveCount(1);
  await page.locator('#kb-q').fill('');
  await page.goto('./#kb/PUB-BROWN2022');
  await expect(page.locator('html[data-kb-ready="1"]')).toHaveCount(1, { timeout: 30_000 });
  await expect(page.locator('#kb-detail h2')).toContainText('Recommendations for daytime, evening, and nighttime indoor light exposure');
  await expect(page.locator('#kb-detail a[href="https://doi.org/10.1371/journal.pbio.3001571"]')).toHaveCount(1);
  await shot(page, 'bundled-publication');
});

test('bundled dataset: spectrum navigator and graph show real records', async ({ page }) => {
  await open(page);
  await tab(page, 'knowledge', 'spectrum');
  await page.locator('#kb-spectrum .region[data-region="green"]').click();
  await expect(page.locator('#kb-region-detail li[data-record="EFF-MARTIN2021CEPH-1"]')).toHaveCount(1);
  await page.locator('#kb-spectrum .region[data-region="UVB"]').click();
  await expect(page.locator('#kb-region-detail')).toContainText('Consumer displays emit nothing in this region');
  await expect(page.locator('#kb-region-detail li[data-record="PUB-MACLAUGHLIN1982"]')).toHaveCount(1);
  await shot(page, 'bundled-spectrum');
  await tab(page, 'knowledge', 'graph');
  await page.locator('#g-center').selectOption('RES-JEFFERY');
  await expect(page.locator('#g-view g.g-node[data-node="PUB-SHINHMAR2021"]')).toHaveCount(1);
  await expect(page.locator('#g-view g.g-node.center')).toHaveCount(1);
  await shot(page, 'bundled-graph');
});

test('bundled dataset: protocols are published conditions, recommendations are not guidance, high-risk records flagged', async ({ page }) => {
  await open(page);
  await tab(page, 'protocols', 'protocols');
  await expect(page.locator('#p-count')).toHaveText(`${BIO.protocols.length} protocol records.`);
  await expect(page.locator('#p-items li[data-record="PRO-ZADIK2019-1"] .badge.cat-experimental')).toHaveText('Published experimental conditions');
  await expect(page.locator('#p-items li[data-record="PRO-SHINHMAR2021-1"]')).toContainText('High risk: never run from the app');
  await expect(page.locator('#p-items li[data-record="PRO-LIU2014-1"]')).toContainText('High risk: never run from the app');
  await shot(page, 'bundled-protocols');
  await tab(page, 'protocols', 'recommendations');
  await expect(page.locator('#r-count')).toHaveText(`${BIO.recommendations.length} recommendation records; 0 reviewed as guidance.`);
  await expect(page.locator('#r-items li[data-record="REC-MEL-EVENING"] .badge.cat-not_approved')).toHaveCount(1);
  await expect(page.locator('#tab-protocols button', { hasText: /start|run session/i })).toHaveCount(0);
});

test('bundled dataset: feasibility on uncalibrated devices is never a conclusion; UV is not achievable on a display', async ({ page }) => {
  await open(page);
  await tab(page, 'protocols', 'feasibility');
  await page.locator('#f-device').selectOption('samsung-galaxy-tab-a9-plus');
  await page.locator('#f-protocol').selectOption('PRO-POWNER2024-1');
  await expect(page.locator('#f-result')).toHaveAttribute('data-overall', 'insufficient');
  await page.locator('#f-protocol').selectOption('REC-MEL-EVENING');
  await expect(page.locator('#f-result')).not.toHaveAttribute('data-overall', 'achievable');
  await page.locator('#f-protocol').selectOption('PRO-BUONANNO2020-1'); // 222 nm far-UVC: no display emits it
  await expect(page.locator('#f-result')).toHaveAttribute('data-overall', 'not_achievable');
  await page.locator('#f-protocol').selectOption('PRO-LIU2014-1'); // 320-410 nm reaches into violet, so the answer needs measurements
  await expect(page.locator('#f-result')).toHaveAttribute('data-overall', 'insufficient');
  await shot(page, 'bundled-feasibility');
});

test('bundled dataset: the green mode links to its records and starts nothing', async ({ page }) => {
  await open(page);
  await page.locator('.tabs button[data-tab="panel"]').click();
  await page.locator('#modes .mode[data-mode="5"]').click();
  await expect(page.locator('#mode-kb')).toContainText('linked knowledge records');
  await expect(page.locator('#light')).toBeHidden();
  await page.locator('#mode-kb a').click();
  await expect(page.locator('#tab-knowledge')).toBeVisible();
  await expect(page.locator('#kb-items li[data-record="EFF-MARTIN2021CEPH-1"]')).toHaveCount(1);
  await expect(page.locator('#light')).toBeHidden();
});

test('bundled dataset: real applications are listed by hardware, not as guidance, and a display never reaches UV', async ({ page }) => {
  const APPS = BIO.recommendations.filter((r) => (r.tags || []).includes('application')).map((r) => r.id);
  expect(APPS.length).toBe(12);
  await open(page);
  await tab(page, 'protocols', 'recommendations');
  await expect(page.locator('#ra-items li')).toHaveCount(APPS.length);
  for (const id of APPS) await expect(page.locator(`#ra-items li[data-record="${id}"] .badge.cat-not_approved`)).toHaveCount(1);
  await expect(page.locator('#r-items li[data-record="REC-APP-GREEN-PAIN"]')).toHaveCount(0);
  await shot(page, 'bundled-applications');
  await page.goto('./#kb/REC-APP-GREEN-PAIN');
  await expect(page.locator('html[data-kb-ready="1"]')).toHaveCount(1, { timeout: 30_000 });
  await expect(page.locator('#kb-detail h2')).toContainText('green light for migraine');
  await expect(page.locator('#kb-detail')).toContainText('A longer session does not make up for too little light.');
  await expect(page.locator('#kb-detail')).toContainText('525');
  await tab(page, 'protocols', 'feasibility');
  await page.locator('#f-device').selectOption('samsung-galaxy-tab-a9-plus');
  await page.locator('#f-protocol').selectOption('REC-APP-VITAMIN-D');
  await expect(page.locator('#f-result')).toHaveAttribute('data-overall', 'not_achievable');
  await page.locator('#f-protocol').selectOption('REC-APP-GREEN-PAIN');
  await expect(page.locator('#f-result')).not.toHaveAttribute('data-overall', 'achievable');
});

// ---------- v0.5.1: field states, completeness, channels, arms, hardware assessment ----------

async function loadFeatures(page) {
  await loadDemo(page);
  await chooseFile(page, '#kb-file', 'features.synthetic.json', readFileSync(`${FX}features.synthetic.json`, 'utf8'));
  await expect(page.locator('#kb-report')).toContainText('valid. New dataset');
  await page.locator('#kb-report button.primary').click();
  await expect(page.locator('#kb-datasets li[data-dataset="synthetic-features"]')).toHaveCount(1);
}
async function openRec(page, id) {
  await page.evaluate((x) => { location.hash = `#kb/${x}`; }, id);
  await expect(page.locator('#kb-detail')).toHaveAttribute('data-record', id);
}
const noSideScroll = async (page, sel) => {
  const r = await page.evaluate((s) => { const d = document.documentElement; const n = document.querySelector(s); return { doc: d.scrollWidth - d.clientWidth, el: n ? n.scrollWidth - n.clientWidth : 0, wraps: [...(n ? n.querySelectorAll('.table-wrap') : [])].map((w) => w.scrollWidth - w.clientWidth) }; }, sel);
  expect(r.doc, 'page scrolls sideways').toBeLessThanOrEqual(0);
  expect(r.el, `${sel} scrolls sideways`).toBeLessThanOrEqual(0);
  for (const w of r.wraps) expect(w, 'a table scrolls sideways').toBeLessThanOrEqual(0);
};

test('v0.5.1 record details: field states, completeness by kind of study, channels and arms', async ({ page }) => {
  await open(page);
  await loadFeatures(page);
  await openRec(page, 'PRO-SYN-BLUERED');
  const d = page.locator('#kb-detail');
  await expect(d.locator('.completeness')).toHaveAttribute('data-kind', 'complete');
  await expect(d.locator('.completeness')).toContainText('Red or near-infrared on tissue');
  await expect(d.locator('tr[data-field="wavelength"] td')).toHaveAttribute('data-state', 'not_applicable');
  await expect(d.locator('tr[data-field="wavelength"] td')).toContainText('two discrete channels');
  await expect(d.locator('tr[data-field="irradiance"] td')).toHaveAttribute('data-state', 'reported');
  await expect(d.locator('tr[data-field="irradiance"] td')).toContainText('measured at SYNTHETIC skin surface');
  await expect(d.locator('tr[data-field="area"] td')).toHaveAttribute('data-state', 'not_reported');
  await expect(d.locator('.struct-field[data-field="channels"]')).toContainText('SYNTHETIC blue: 450 nm');
  await expect(d.locator('.struct-field[data-field="channels"]')).toContainText('SYNTHETIC red: 630 nm');
  await expect(d.locator('.struct-field[data-field="arms"]')).toContainText('SYNTHETIC sham arm (placebo, n = 20)');
  await openRec(page, 'PRO-SYN-NARROW');
  await expect(d.locator('.completeness')).toHaveAttribute('data-kind', 'insufficient');
  await expect(d.locator('.completeness li[data-group="amount"]')).toHaveAttribute('data-satisfied', 'false');
  await expect(d.locator('tr[data-field="irradiance"] td')).toHaveAttribute('data-state', 'source_inaccessible');
  await expect(d.locator('tr[data-field="irradiance"] td a')).toHaveAttribute('href', 'https://example.org/synthetic/table-3');
  await expect(d.locator('.badge.cat-unverified')).toHaveCount(1);
  await openRec(page, 'PRO-SYN-670');
  await expect(d.locator('tr[data-field="energy_density"] td')).toHaveAttribute('data-state', 'conflicting');
  await expect(d.locator('tr[data-field="energy_density"] td')).toContainText('as printed: SYNTHETIC 24 mJ/cm2');
  await openRec(page, 'PRO-SYN-REVIEW');
  await expect(d.locator('.completeness')).toHaveAttribute('data-kind', 'summary');
  await expect(d.locator('.badge.cat-summary')).toHaveCount(1);
  await openRec(page, 'EFF-SYN-DETAIL');
  await expect(d).toContainText('SYNTHETIC sham light');
  await expect(d).toContainText('SYNTHETIC mild warmth');
  await expect(d).toContainText('SYNTHETIC 95% CI 1 to 5');
  await openRec(page, 'PRO-SYN-BLUERED');
  await d.locator('button', { hasText: 'Export summary' }).click();
  const md = await page.evaluate(() => window.__vlp_lastDownload.text);
  expect(md).toContain('completeness: Red or near-infrared on tissue (photobiomodulation): complete');
  expect(md).toContain('wavelength: Not applicable');
  await shot(page, 'v051-record');
});

test('v0.5.1 study-specific hardware assessment: displays are compatible only with validated measurements', async ({ page }) => {
  await open(page);
  await loadFeatures(page);
  await tab(page, 'protocols', 'recommendations');
  await openRec(page, 'REC-SYN-APP');
  const d = page.locator('#kb-detail');
  await expect(d.locator('.hw-assessment h3')).toHaveText('Study-specific hardware assessment');
  // No synthetic device measurements loaded: nothing is physically compatible.
  await expect(d.locator('.hw-group[data-class="physically_compatible"]')).toHaveCount(0);
  await expect(d.locator('.hw-group[data-class="candidate_unverified"] li[data-hardware="HW-SYN-UNCAL"]')).toContainText('Measurement pending');
  await expect(d.locator('.hw-group[data-class="partial_or_incompatible"] li[data-hardware="HW-SYN-NIR"]')).toContainText('850 nm cannot match a 670 nm requirement');
  await expect(d.locator('.hw-group[data-class="clinical_only"] li[data-hardware="HW-SYN-UV"]')).toHaveCount(1);
  // With the validated synthetic panel's measurements, only that display becomes compatible.
  await tab(page, 'protocols', 'feasibility');
  await page.locator('#f-load-devices').click();
  await openRec(page, 'REC-SYN-APP');
  await expect(d.locator('.hw-group[data-class="physically_compatible"] li')).toHaveCount(1);
  await expect(d.locator('.hw-group[data-class="physically_compatible"] li[data-hardware="HW-SYN-DISPLAY"]')).toHaveCount(1);
  await expect(d.locator('.hw-group[data-class="candidate_unverified"] li[data-hardware="HW-SYN-RED-ONLY"]')).toContainText('Measurement pending');
  await shot(page, 'v051-hardware');
});

test('v0.5.1 feasibility judges each channel, and summaries and melanopic EDI are never achievable', async ({ page }) => {
  await open(page);
  await loadFeatures(page);
  await tab(page, 'protocols', 'feasibility');
  await page.locator('#f-load-devices').click();
  await page.locator('#f-device').selectOption('synthetic-validated-panel');
  await page.locator('#f-protocol').selectOption('PRO-SYN-BLUERED');
  await expect(page.locator('#f-result')).toHaveAttribute('data-overall', 'achievable');
  await expect(page.locator('#f-result tr[data-channel]')).toHaveCount(2);
  await expect(page.locator('#f-result tr[data-channel="SYNTHETIC blue"] td').nth(3)).toHaveText('Met');
  await page.locator('#f-protocol').selectOption('PRO-SYN-670');
  await expect(page.locator('#f-result tr[data-kind="wavelength"] td').nth(3)).toHaveText('Not met');
  await page.locator('#f-protocol').selectOption('PRO-SYN-REVIEW');
  await expect(page.locator('#f-result')).toHaveAttribute('data-overall', 'insufficient');
  await expect(page.locator('#f-result .feas-notes')).toContainText('Study-level summary');
  await page.locator('#f-protocol').selectOption('PRO-SYN-BROADBAND');
  await expect(page.locator('#f-result')).not.toHaveAttribute('data-overall', 'achievable');
  await expect(page.locator('#f-result .feas-notes')).toContainText('Melanopic EDI');
  await page.locator('#f-protocol').selectOption('PRO-SYN-UVDOSE');
  await expect(page.locator('#f-result .feas-notes')).toContainText('Read-only');
  await tab(page, 'protocols', 'protocols');
  await page.locator('#p-category').selectOption('summary');
  await expect(page.locator('#p-items li')).toHaveCount(1);
  await expect(page.locator('#p-items li[data-record="PRO-SYN-REVIEW"]')).toHaveCount(1);
  await page.locator('#p-category').selectOption('');
});

test('v0.5.1 phone width: record details and feasibility read without sideways scrolling', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await open(page);
  await loadFeatures(page);
  await tab(page, 'knowledge', 'browse');
  for (const id of ['PRO-SYN-BLUERED', 'PRO-SYN-NARROW', 'REC-SYN-APP', 'EFF-SYN-DETAIL']) {
    await openRec(page, id);
    await noSideScroll(page, '#kb-detail');
  }
  await tab(page, 'protocols', 'feasibility');
  await page.locator('#f-load-devices').click();
  await page.locator('#f-protocol').selectOption('PRO-SYN-BLUERED');
  await expect(page.locator('#f-result tr[data-channel]')).toHaveCount(2);
  await noSideScroll(page, '#f-result');
  await shot(page, 'v051-phone');
});

test('bundled dataset: record details show a state for every parameter and a completeness panel', async ({ page }) => {
  await open(page);
  await tab(page, 'knowledge', 'browse');
  const pro = BIO.protocols[0].id;
  await openRec(page, pro);
  await expect(page.locator('#kb-detail .completeness')).toHaveCount(1);
  const rows = page.locator('#kb-detail tr[data-field="duration"] td[data-state]');
  await expect(rows).toHaveCount(1);
  const states = await page.locator('#kb-detail td[data-state]').evaluateAll((ns) => ns.map((n) => n.dataset.state));
  expect(states.length).toBeGreaterThanOrEqual(16);
  for (const s of states) expect(['reported', 'derived', 'conflicting', 'not_applicable', 'not_reported', 'source_inaccessible', 'unclassified', 'absent']).toContain(s);
});

// ---------- v0.5.2: spectral interactions, exposure sources, contested mechanisms ----------

test('v0.5.2 record details: interactions and exposure-source applicability (SYNTHETIC)', async ({ page }) => {
  await open(page);
  await loadFeatures(page);
  await openRec(page, 'EFF-SYN-DETAIL');
  const d = page.locator('#kb-detail');
  await expect(d.locator('.struct-field[data-field="complementary_with"]')).toContainText('SYNTHETIC null result');
  await expect(d.locator('.struct-field[data-field="antagonistic_to"]')).toContainText('opposite direction');
  await expect(d.locator('.struct-field[data-field="additive_with"]')).toContainText('larger than either alone');
  const src = d.locator('.struct-field[data-field="exposure_sources"]');
  await expect(src).toContainText('Electronic display (phone, tablet, monitor): Covers part of this exposure only');
  await expect(src).toContainText('Dedicated red-light device: Used in the cited study');
  await expect(src).toContainText('Dedicated near-infrared device: Cannot emit this spectral region');
  await openRec(page, 'MEC-SYN-CONTESTED');
  await expect(d).toContainText('contested');
  await expect(d).toContainText('SYNTHETIC alternative mechanism');
  await shot(page, 'v052-interactions');
});

test('bundled dataset: wavelength-specific mitochondrial effects and their interactions', async ({ page }) => {
  await open(page);
  await page.goto('./#kb/EFF-SANDERSON2018-1');
  await expect(page.locator('html[data-kb-ready="1"]')).toHaveCount(1, { timeout: 30_000 });
  const d = page.locator('#kb-detail');
  await expect(d.locator('h2')).toContainText('750 nm');
  await expect(d.locator('tr[data-field="wavelength"] td')).toContainText('750 nm');
  await expect(d.locator('.struct-field[data-field="antagonistic_to"]')).toContainText('810 nm');
  await expect(d.locator('.struct-field[data-field="additive_with"]')).toContainText('950 nm');
  await expect(d.locator('.struct-field[data-field="exposure_sources"]')).toContainText('Cannot emit this spectral region');
  await expect(d).toContainText('Cellular or laboratory study');
  await shot(page, 'bundled-wavelength-specific');
  await page.goto('./#kb/EFF-ALBARRACIN2011-1');
  await expect(d.locator('.struct-field[data-field="complementary_with"]')).toContainText('white fluorescent light');
  await page.goto('./#kb/MEC-CCO-PHOTOACCEPTOR');
  await expect(d).toContainText('contested');
  await expect(d).toContainText('Quirk');
  await shot(page, 'bundled-contested-mechanism');
});

test('bundled dataset: the letter and its references are searchable and linked', async ({ page }) => {
  await open(page);
  await tab(page, 'knowledge', 'browse');
  await page.locator('#kb-q').fill('daylighting infra');
  await expect(page.locator('#kb-items li[data-record="PUB-VETO2020"]')).toHaveCount(1);
  await page.locator('#kb-q').fill('');
  await page.goto('./#kb/PUB-VETO2020');
  await expect(page.locator('#kb-detail a[href="https://doi.org/10.1177/1477153519887520"]')).toHaveCount(1);
  await expect(page.locator('#kb-detail')).toContainText('Hypothesis or theoretical proposal');
  await tab(page, 'knowledge', 'graph');
  await page.locator('#g-center').selectOption('MEC-COX-WAVELENGTH-MODULATION');
  await expect(page.locator('#g-view g.g-node[data-node="PUB-SANDERSON2018"]')).toHaveCount(1);
  await shot(page, 'bundled-veto-graph');
});
