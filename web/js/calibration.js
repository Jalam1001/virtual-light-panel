// Calibration and Experiments sections (v0.3.0): device profiles,
// measurement mode, the distance and brightness run, the optional AS7341
// sensor, the calibration dashboard, device comparison and import/export.
// The Android app has the same screens; both use the same model rules
// (model.js / Measurements.kt) and the same core.
import * as M from './model.js';
import * as E from './estimate.js';
import { lineChart, barChart, fmt, TARGET_COLORS, SLOTS } from './charts.js';
import { hex } from './core.js';

const $ = (s) => document.querySelector(s);
const el = (tag, props = {}, ...kids) => {
  const n = Object.assign(document.createElement(tag), props);
  kids.forEach((k) => k !== null && k !== undefined && n.append(k));
  return n;
};
const opt = (value, text, selected) => el('option', { value, textContent: text, selected: !!selected });
const pct = (v) => `${Math.round(v * 100)} %`;
const badge = (text, cls = '') => el('span', { className: `badge ${cls}`, textContent: text });

let core, store, appVersion, getLimit, calcText = { calculations: {}, status: {} };
let builtins = [];
let profiles = [];
let measurements = [];
let mc = null; // measurement-mode settings
let plan = null;
let form = null; // the reading form being filled
let sensor = { conn: null, packets: [], buf: '' };
const INSTRUMENT_NAMES = { 'lux-meter': 'Lux meter', radiometer: 'Radiometer (irradiance)', 'luminance-meter': 'Luminance meter', spectroradiometer: 'Spectroradiometer', as7341: 'AS7341 sensor', 'android-light-sensor': 'Phone or tablet light sensor', other: 'Other' };
const STATUS_NAMES = { pending: 'Calibration pending', collected: 'Measured, not validated', validated: 'Validated' };

export async function initCalibration(ctx) {
  ({ core, store, appVersion, limit: getLimit } = ctx);
  try { calcText = await (await fetch('data/sci/schemas/calc-status.json')).json(); } catch { /* texts fall back to codes */ }
  try { builtins = (await (await fetch('data/devices.json')).json()).map((d) => ({ ...M.normalizeProfile(d.profile), builtin: true })); } catch { builtins = []; }
  measurements = store.measurements().map((m) => M.normalizeMeasurement(m).m).filter(Boolean);
  loadProfiles();
  mc = Object.assign({
    profile_id: (profiles[0] || {}).id || '', target: 'white', rgb: [255, 255, 255], intensity: Math.min(getLimit(), 1), hw: null, duration_s: 30,
    distance_cm: 20, orientation: 'detector facing screen centre, normal incidence', angle_deg: 0,
    instrument: { type: 'lux-meter', make: '', model: '', serial: '', calibration_status: 'unknown', calibration_date: '', calibration_reference: '' },
  }, store.measureConfig() || {});
  plan = store.plan() ? M.normalizePlan(store.plan()) : null;
  wireSubtabs();
  wireMeasure();
  wireRun();
  wireProfiles();
  wireSensor();
  wireExperiments();
  wireEstimate();
  window.addEventListener('vlp:settings', renderAll);
  renderAll();
  $('#cal-loading').hidden = true;
  $('#m-start').disabled = false;
  document.documentElement.dataset.calReady = '1';
}

function loadProfiles() {
  const saved = store.profiles().map(M.normalizeProfile);
  const byId = new Map(builtins.map((p) => [p.id, p]));
  for (const p of saved) byId.set(p.id, { ...p, builtin: builtins.some((b) => b.id === p.id) });
  // A device referenced by a measurement but unknown here (imported) gets a placeholder.
  for (const m of measurements) if (m.profile_id && !byId.has(m.profile_id)) byId.set(m.profile_id, M.normalizeProfile({ id: m.profile_id, manufacturer: m.synthetic ? 'SYNTHETIC' : 'Imported', model: m.profile_id, role: m.synthetic ? 'Software test fixture only' : 'Imported device' }));
  profiles = [...byId.values()];
}

function saveProfiles() {
  store.saveProfiles(profiles.filter((p) => !p.builtin || isEdited(p)).map(({ builtin, ...p }) => p));
}
function isEdited(p) {
  const b = builtins.find((x) => x.id === p.id);
  return b && JSON.stringify({ ...b, builtin: true }) !== JSON.stringify({ ...p, builtin: true });
}
function saveMeasurements() {
  if (!store.saveMeasurements(measurements)) toast('Could not save: this browser\'s storage is full. Export and remove old measurements.');
}
const profileById = (id) => profiles.find((p) => p.id === id);
const profileName = (p) => (p ? `${p.manufacturer} ${p.model}${p.model_number ? ` (${p.model_number})` : ''}` : 'Unknown device');
function toast(msg) { const n = $('#mf-msg'); if (n) n.textContent = msg; }

function wireSubtabs() {
  document.querySelectorAll('.subtabs').forEach((nav) => {
    const section = nav.closest('.tab');
    nav.querySelectorAll('button').forEach((b) => b.addEventListener('click', () => {
      nav.querySelectorAll('button').forEach((x) => x.setAttribute('aria-selected', String(x === b)));
      section.querySelectorAll('.subsec').forEach((s) => { s.hidden = s.dataset.subsection !== b.dataset.sub; });
      renderAll();
    }));
  });
}

export function showSub(tab, sub) {
  const b = document.querySelector(`#tab-${tab} .subtabs button[data-sub="${sub}"]`);
  if (b) b.click();
}

function renderAll() {
  renderProfileSelects();
  renderMeasure();
  renderRun();
  renderProfiles();
  renderDashboard();
  renderMeasurementList();
  renderCompare();
  renderEstimate();
}

function renderProfileSelects() {
  const fill = (sel, value, withAll) => {
    const n = $(sel);
    if (!n) return;
    const keep = value ?? n.value;
    n.replaceChildren(...(withAll ? [opt('all', 'All devices')] : []), ...profiles.map((p) => opt(p.id, `${profileName(p)}${p.manufacturer === 'SYNTHETIC' ? ' · SYNTHETIC' : ''}`)));
    if ([...n.options].some((o) => o.value === keep)) n.value = keep;
  };
  fill('#m-profile', mc.profile_id);
  fill('#d-profile');
  fill('#x-profile', undefined, true);
  fill('#c-a');
  fill('#c-b');
  if ($('#c-b').value === $('#c-a').value && profiles.length > 1) $('#c-b').value = profiles.find((p) => p.id !== $('#c-a').value).id;
}

// ---------- measurement mode ----------

function saveMc() { store.saveMeasureConfig(mc); }

function targetId(key) { return M.targetByKey(key).id; }

function wireMeasure() {
  const box = $('#m-targets');
  for (const t of M.TARGETS) {
    const b = el('button', { type: 'button', className: 'chip-target' }, el('span', { className: 'dot' }), t.name);
    b.dataset.target = t.key;
    b.setAttribute('role', 'radio');
    b.addEventListener('click', () => { mc.target = t.key; saveMc(); renderMeasure(); });
    box.append(b);
  }
  $('#i-type').replaceChildren(...M.INSTRUMENT_TYPES.map((t) => opt(t, INSTRUMENT_NAMES[t])));
  const num = (sel, key, lo, hi, parse = Number) => $(sel).addEventListener('change', (e) => {
    const v = e.target.value === '' ? null : parse(e.target.value);
    mc[key] = v === null || !Number.isFinite(v) ? null : Math.min(hi, Math.max(lo, v));
    saveMc(); renderMeasure();
  });
  ['#m-r', '#m-g', '#m-b'].forEach((s, i) => $(s).addEventListener('change', (e) => { mc.rgb[i] = Math.min(255, Math.max(0, Math.round(Number(e.target.value) || 0))); saveMc(); renderMeasure(); }));
  $('#m-intensity').addEventListener('input', (e) => { mc.intensity = Math.min(getLimit(), Number(e.target.value) / 100); saveMc(); renderMeasure(); });
  num('#m-hw', 'hw', 0, 100, (v) => Math.round(Number(v)));
  num('#m-duration', 'duration_s', 5, 3600, (v) => Math.round(Number(v)));
  num('#m-distance', 'distance_cm', 0, 1000);
  num('#m-angle', 'angle_deg', -90, 90);
  $('#m-orientation').addEventListener('change', (e) => { mc.orientation = e.target.value.slice(0, 200); saveMc(); });
  $('#m-profile').addEventListener('change', (e) => { mc.profile_id = e.target.value; saveMc(); });
  document.querySelectorAll('#m-duration-chips button').forEach((b) => b.addEventListener('click', () => { mc.duration_s = Number(b.dataset.s); saveMc(); renderMeasure(); }));
  document.querySelectorAll('#m-distance-chips button').forEach((b) => b.addEventListener('click', () => { mc.distance_cm = Number(b.dataset.cm); saveMc(); renderMeasure(); }));
  for (const [sel, key] of [['#i-type', 'type'], ['#i-make', 'make'], ['#i-model', 'model'], ['#i-serial', 'serial'], ['#i-cal', 'calibration_status'], ['#i-cal-date', 'calibration_date'], ['#i-cal-ref', 'calibration_reference']]) {
    $(sel).addEventListener('change', (e) => {
      mc.instrument[key] = e.target.value;
      if (key === 'type' && (e.target.value === 'as7341' || e.target.value === 'android-light-sensor')) mc.instrument.calibration_status = 'uncalibrated';
      saveMc(); renderMeasure();
    });
  }
  $('#m-start').addEventListener('click', async () => {
    if (!mc.profile_id) return;
    const stim = currentStimulus();
    const res = await showLight(stim, `${M.targetByKey(stim.target).name} · ${Math.round(stim.software_intensity * 100)} %`);
    openForm({ stimulus: { ...stim, duration_s: Math.round(res.elapsed_s * 10) / 10 }, ended: res.how });
  });
  $('#m-entry').addEventListener('click', () => openForm({ stimulus: currentStimulus(), ended: 'no light shown by the app' }));
  $('#mf-add').addEventListener('click', () => addReadingRow({}));
  $('#mf-cancel').addEventListener('click', () => { form = null; $('#m-form').hidden = true; });
  $('#mf-save').addEventListener('click', saveForm);
  $('#mf-spectrum').addEventListener('change', async (e) => {
    const f = e.target.files[0];
    if (!f || !form) return;
    const sp = M.parseSpectrumCsv(await f.text());
    if (!sp) { $('#mf-spectrum-msg').textContent = 'Not a two-column wavelength, value CSV.'; form.spectrum = null; return; }
    core.buf.fill(0, sp.wavelength_nm); core.buf.fill(1, sp.values);
    const v = core.spd.validate();
    if (v !== 0) { $('#mf-spectrum-msg').textContent = 'Wavelengths must be strictly increasing numbers.'; form.spectrum = null; return; }
    form.spectrum = { ...sp, file: f.name };
    $('#mf-spectrum-msg').textContent = `${sp.wavelength_nm.length} points, ${sp.wavelength_nm[0]} to ${sp.wavelength_nm[sp.wavelength_nm.length - 1]} nm, largest step ${fmt(core.spd.maxStep(), 3)} nm${core.spd.coversCie() ? '' : ' (does not cover 380 to 780 nm at 5 nm: no melanopic quantities)'}.`;
  });
}

function currentStimulus() {
  const t = M.targetByKey(mc.target);
  return {
    target: t.key, rgb: t.rgb || [...mc.rgb], software_intensity: Math.min(getLimit(), mc.intensity),
    hardware_brightness: mc.hw === null || mc.hw === undefined ? null : mc.hw / 100, hardware_brightness_source: mc.hw === null || mc.hw === undefined ? 'unknown' : 'user-entered',
    duration_s: mc.duration_s, full_screen: true,
  };
}

function renderMeasure() {
  if (!mc) return;
  mc.intensity = Math.min(getLimit(), mc.intensity);
  document.querySelectorAll('#m-targets button').forEach((b) => {
    const t = M.targetByKey(b.dataset.target);
    b.setAttribute('aria-checked', String(b.dataset.target === mc.target));
    b.querySelector('.dot').style.background = hex(core.measureColor(t.id, t.rgb || mc.rgb, 1));
  });
  $('#m-custom').hidden = mc.target !== 'custom';
  ['#m-r', '#m-g', '#m-b'].forEach((s, i) => { $(s).value = mc.rgb[i]; });
  const inten = $('#m-intensity');
  inten.max = String(Math.round(getLimit() * 100));
  inten.value = String(Math.round(mc.intensity * 100));
  $('#m-intensity-out').textContent = pct(mc.intensity);
  $('#m-hw').value = mc.hw ?? '';
  $('#m-duration').value = mc.duration_s;
  $('#m-distance').value = mc.distance_cm ?? '';
  $('#m-orientation').value = mc.orientation || '';
  $('#m-angle').value = mc.angle_deg ?? '';
  const i = mc.instrument;
  $('#i-type').value = i.type; $('#i-make').value = i.make || ''; $('#i-model').value = i.model || ''; $('#i-serial').value = i.serial || '';
  $('#i-cal').value = i.calibration_status; $('#i-cal-date').value = i.calibration_date || ''; $('#i-cal-ref').value = i.calibration_reference || '';
  $('#i-cal').disabled = i.type === 'as7341' || i.type === 'android-light-sensor';
  const st = currentStimulus();
  const c = core.measureColor(targetId(st.target), st.rgb, st.software_intensity);
  $('#m-swatch').style.backgroundColor = hex(c);
  $('#m-swatch-note').textContent = `Pixel values ${st.rgb.join(', ')} at ${pct(st.software_intensity)} software intensity, shown as ${hex(c).toUpperCase()}. These are pixel requests, not wavelengths. Intensity is limited to ${pct(getLimit())} in Settings.`;
}

/** Shows the measurement light full screen. Resolves with how it ended and the time it was on. */
function showLight(stim, label) {
  return new Promise((resolve) => {
    const light = $('#mlight');
    const tid = targetId(stim.target);
    const full = core.measureColor(tid, stim.rgb, stim.software_intensity);
    const dur = Math.max(1, stim.duration_s) * 1000;
    const t0 = performance.now();
    let raf = 0, last = -1, lastTap = -Infinity, wake = null, done = false;
    light.style.backgroundColor = '#000';
    light.hidden = false;
    document.documentElement.classList.add('lit');
    light.focus();
    $('#mhud-what').textContent = label;
    const finish = (how) => {
      if (done) return;
      done = true;
      cancelAnimationFrame(raf);
      clearTimeout(hudTimer);
      light.style.backgroundColor = '#000';
      light.hidden = true;
      document.documentElement.classList.remove('lit');
      document.removeEventListener('keydown', onKey);
      light.removeEventListener('pointerup', onTap);
      try { wake && wake.release(); } catch { /* released */ }
      if (document.fullscreenElement) document.exitFullscreen().catch(() => {});
      resolve({ how, elapsed_s: Math.min(dur, performance.now() - t0) / 1000 });
    };
    const frame = () => {
      const t = performance.now() - t0;
      if (t >= dur) return finish('completed');
      const c = core.scale(full, Math.min(1, t / 3000));
      if (c !== last) { light.style.backgroundColor = hex(c); last = c; }
      $('#mhud-time').textContent = `${Math.ceil((dur - t) / 1000)} s left`;
      raf = requestAnimationFrame(frame);
    };
    const onKey = (e) => { if (e.key === 'Escape' || e.key === 's' || e.key === 'S') { e.preventDefault(); finish('stopped early'); } };
    // The controls fade after 3 s so the whole screen is one uniform colour; a tap brings them back.
    const hud = $('#mhud');
    let hudTimer = 0;
    const showHud = () => { hud.classList.remove('faded'); clearTimeout(hudTimer); hudTimer = setTimeout(() => hud.classList.add('faded'), 3000); };
    showHud();
    const onTap = (e) => { if (e.target.closest('button')) return; const now = performance.now(); if (now - lastTap < 350) finish('stopped early'); lastTap = now; showHud(); };
    document.addEventListener('keydown', onKey);
    light.addEventListener('pointerup', onTap);
    $('#mhud-stop').onclick = () => finish('stopped early');
    window.__vlp_mlight = { finish };
    raf = requestAnimationFrame(frame);
    if ('wakeLock' in navigator) navigator.wakeLock.request('screen').then((w) => { wake = w; }).catch(() => {});
    // Full screen can be granted after the light has already ended (a short
    // or stopped measurement); leave it again then, or the page stays hidden.
    if (light.requestFullscreen) light.requestFullscreen({ navigationUI: 'hide' }).then(() => { if (done && document.fullscreenElement) document.exitFullscreen().catch(() => {}); }).catch(() => {});
  });
}

const QUANTITY_UNITS = (q) => (M.QUANTITIES[q].units.length ? M.QUANTITIES[q].units : ['']);

function addReadingRow(r) {
  const row = el('div', { className: 'reading-row' });
  const q = el('select', { className: 'rq', ariaLabel: 'Quantity' }, ...Object.entries(M.QUANTITIES).map(([k, v]) => opt(k, v.name, k === (r.quantity || 'illuminance'))));
  const unit = el('input', { className: 'ru', type: 'text', maxLength: 20, value: r.unit || M.QUANTITIES[r.quantity || 'illuminance'].unit, ariaLabel: 'Unit' });
  unit.setAttribute('list', 'units-list');
  const values = el('input', { className: 'rv', type: 'text', inputMode: 'decimal', placeholder: r.repeats ? `${r.repeats} readings, separated by commas` : 'readings, separated by commas', ariaLabel: 'Readings', value: (r.values || []).join(', ') });
  const pv = r.provenance || 'measured';
  const prov = el('select', { className: 'rp', ariaLabel: 'Provenance' }, opt('measured', 'Measured', pv === 'measured'), opt('manufacturer', 'Manufacturer value', pv === 'manufacturer'), opt('estimated', 'Estimated', pv === 'estimated'));
  const unc = el('input', { className: 'runc', type: 'number', step: 'any', inputMode: 'decimal', placeholder: 'Uncertainty (±, optional)', ariaLabel: 'Standard uncertainty of one reading' });
  const del = el('button', { type: 'button', className: 'quiet', textContent: 'Remove' });
  del.addEventListener('click', () => row.remove());
  q.addEventListener('change', () => { unit.value = M.QUANTITIES[q.value].unit; });
  row.append(el('div', { className: 'two' }, q, unit), values, el('div', { className: 'two' }, prov, unc), del);
  $('#mf-rows').append(row);
  return row;
}

function openForm({ stimulus, ended, step = null, as7341 = null, instrument = null, prefill = null }) {
  form = { stimulus, step, as7341, spectrum: null, ended, instrument: instrument || { ...mc.instrument } };
  const p = profileById(mc.profile_id);
  const g = { distance_cm: step ? step.distance_cm : mc.distance_cm, orientation: mc.orientation, angle_deg: mc.angle_deg };
  form.geometry = g;
  $('#mf-summary').textContent = `${profileName(p)} · ${M.conditionsText({ stimulus, geometry: g })} · ${stimulus.duration_s ?? '—'} s · light ${ended} · ${M.instrumentName(form.instrument)} (${form.instrument.calibration_status})`;
  $('#mf-plan').hidden = !step;
  if (step) $('#mf-plan').textContent = `Run step ${step.index + 1} of ${step.total}. Enter ${plan.repeats} repeated readings.`;
  $('#mf-rows').replaceChildren();
  if (!as7341) addReadingRow(prefill ? prefill.row : step ? { quantity: plan.quantity, unit: plan.unit, repeats: plan.repeats } : { quantity: defaultQuantity(form.instrument.type) });
  $('#mf-as7341').hidden = !as7341;
  if (as7341) $('#mf-as7341').textContent = `AS7341 counts attached: ${as7341.packets} reading(s), gain ${core.as.gain(as7341.again)}×, ${fmt(core.as.integrationMs(as7341.atime, as7341.astep), 4)} ms${as7341.dark ? ', with a dark reading' : ', no dark reading (counts stay raw)'}. Relative units only.`;
  $('#mf-notes').value = prefill && prefill.notes ? prefill.notes : '';
  $('#mf-spectrum').value = '';
  $('#mf-spectrum-msg').textContent = '';
  $('#mf-msg').textContent = '';
  $('#m-form').hidden = false;
  showSub('calibration', 'measure');
  $('#m-form').scrollIntoView({ block: 'start' });
  const first = $('#mf-rows .rv');
  if (first) first.focus();
}

function defaultQuantity(type) {
  return { radiometer: 'irradiance', 'luminance-meter': 'luminance' }[type] || 'illuminance';
}

function parseValues(text) {
  return text.split(/[,;\s]+/).filter(Boolean).map((v) => Number(v.replace(',', '.')));
}

function saveForm() {
  if (!form) return;
  const readings = [];
  for (const row of document.querySelectorAll('#mf-rows .reading-row')) {
    const vals = parseValues(row.querySelector('.rv').value);
    if (!vals.length) continue;
    if (vals.some((v) => !Number.isFinite(v))) { toast('Readings must be numbers, separated by commas.'); return; }
    const unc = row.querySelector('.runc').value;
    readings.push({ quantity: row.querySelector('.rq').value, unit: row.querySelector('.ru').value.trim(), values: vals, provenance: row.querySelector('.rp').value, data_level: form.instrument.calibration_status === 'traceable' || form.instrument.calibration_status === 'factory' ? 'calibrated' : 'raw', uncertainty: unc === '' ? null : Number(unc), uncertainty_basis: unc === '' ? null : 'entered by the user' });
  }
  const spectrum = form.spectrum ? { kind: $('#mf-spectrum-kind').value, wavelength_nm: form.spectrum.wavelength_nm, values: form.spectrum.values, provenance: 'measured', data_level: 'raw', spectrometer_calibrated: $('#mf-spectrum-cal').checked } : null;
  if (!readings.length && !spectrum && !form.as7341) { toast('Enter at least one reading, attach a spectrum or sensor counts.'); return; }
  const num = (s) => ($(s).value === '' ? null : Number($(s).value));
  const now = new Date().toISOString();
  const { m, errors } = M.normalizeMeasurement({
    id: M.uid('m'), profile_id: mc.profile_id, created_at: now, synthetic: false, app: { platform: 'web', version: appVersion },
    stimulus: form.stimulus, geometry: form.geometry, instrument: form.instrument,
    environment: { measured_at: now, room: $('#mf-room').value, ambient_lux: num('#mf-ambient'), temperature_c: num('#mf-temp'), humidity_pct: num('#mf-hum') },
    readings, spectrum, as7341: form.as7341, notes: [$('#mf-notes').value, form.ended && form.ended !== 'completed' ? `Light ${form.ended}.` : ''].filter(Boolean).join(' '),
    entry: form.as7341 ? (sensor.conn ? `sensor-${sensor.conn.kind}` : 'file-import') : 'manual', source_file: form.spectrum ? form.spectrum.file : null,
  });
  if (errors.includes('no device profile')) { toast('Choose a device first.'); return; }
  measurements.unshift(m);
  saveMeasurements();
  if (form.step && plan) { plan.done[M.stepKey(form.step)] = m.id; store.savePlan(plan); }
  const wasStep = !!form.step;
  form = null;
  $('#m-form').hidden = true;
  renderAll();
  $('#mf-msg').textContent = 'Saved.';
  document.documentElement.dataset.lastSaved = m.id;
  if (wasStep) showSub('calibration', 'run');
}

// ---------- distance and brightness run ----------

let runDraft = { targets: ['white'], distances: [...M.DEFAULT_DISTANCES] };

function wireRun() {
  const tb = $('#r-targets');
  for (const t of M.TARGETS.filter((x) => x.key !== 'custom')) {
    const b = el('button', { type: 'button', textContent: t.name });
    b.dataset.target = t.key;
    b.addEventListener('click', () => { runDraft.targets = runDraft.targets.includes(t.key) ? runDraft.targets.filter((x) => x !== t.key) : [...runDraft.targets, t.key]; renderRun(); });
    tb.append(b);
  }
  $('#r-quantity').replaceChildren(...Object.entries(M.QUANTITIES).filter(([k]) => k !== 'other').map(([k, v]) => opt(k, v.name)));
  const units = () => { $('#r-unit').replaceChildren(...QUANTITY_UNITS($('#r-quantity').value).map((u) => opt(u, u))); };
  $('#r-quantity').addEventListener('change', units);
  units();
  $('#r-add-form').addEventListener('submit', (e) => {
    e.preventDefault();
    const d = Number($('#r-add-distance').value);
    if (Number.isFinite(d) && d > 0 && d <= 1000 && !runDraft.distances.includes(d)) runDraft.distances = [...runDraft.distances, d].sort((a, b) => a - b);
    $('#r-add-distance').value = '';
    renderRun();
  });
  $('#r-create').addEventListener('click', () => {
    const levels = parseValues($('#r-levels').value).filter((v) => Number.isFinite(v) && v > 0 && v <= 100).map((v) => Math.min(getLimit(), v / 100));
    plan = M.normalizePlan({ profile_id: mc.profile_id, targets: runDraft.targets, levels, level_kind: 'software', distances: runDraft.distances, repeats: $('#r-repeats').value, duration_s: $('#r-duration').value, quantity: $('#r-quantity').value, unit: $('#r-unit').value, orientation: mc.orientation, instrument: { ...mc.instrument } });
    store.savePlan(plan);
    renderRun();
  });
  $('#r-next').addEventListener('click', runNext);
  $('#r-discard').addEventListener('click', () => { plan = null; store.savePlan(null); renderRun(); });
}

function nextStep() {
  if (!plan) return null;
  const steps = M.planSteps(plan);
  const i = steps.findIndex((s) => !plan.done[M.stepKey(s)]);
  return i < 0 ? null : { ...steps[i], index: i, total: steps.length };
}

async function runNext() {
  const step = nextStep();
  if (!step) return;
  mc.profile_id = plan.profile_id;
  const t = M.targetByKey(step.target);
  const stim = { target: t.key, rgb: t.rgb, software_intensity: Math.min(getLimit(), step.level), hardware_brightness: mc.hw === null || mc.hw === undefined ? null : mc.hw / 100, hardware_brightness_source: mc.hw === null || mc.hw === undefined ? 'unknown' : 'user-entered', duration_s: plan.duration_s, full_screen: true };
  const res = await showLight(stim, `Step ${step.index + 1} of ${step.total}: ${t.name} · ${Math.round(step.level * 100)} % · ${step.distance_cm} cm`);
  openForm({ stimulus: { ...stim, duration_s: Math.round(res.elapsed_s * 10) / 10 }, ended: res.how, step, instrument: { ...plan.instrument } });
}

function renderRun() {
  document.querySelectorAll('#r-targets button').forEach((b) => b.setAttribute('aria-pressed', String(runDraft.targets.includes(b.dataset.target))));
  const db = $('#r-distances');
  db.replaceChildren(...runDraft.distances.map((d) => {
    const b = el('button', { type: 'button', textContent: `${d} cm ×`, title: 'Remove' });
    b.dataset.cm = d;
    b.addEventListener('click', () => { runDraft.distances = runDraft.distances.filter((x) => x !== d); renderRun(); });
    return b;
  }));
  $('#r-create').disabled = !runDraft.targets.length || !runDraft.distances.length;
  $('#r-run').hidden = !plan;
  if (!plan) return;
  const steps = M.planSteps(plan);
  const done = steps.filter((s) => plan.done[M.stepKey(s)]).length;
  const p = profileById(plan.profile_id);
  $('#r-progress').textContent = `${profileName(p)}: ${done} of ${steps.length} steps measured · ${plan.repeats} readings of ${M.QUANTITIES[plan.quantity].name.toLowerCase()} (${plan.unit}) per step · ${plan.duration_s} s light · ${M.instrumentName(plan.instrument)}`;
  $('#r-next').disabled = done === steps.length;
  $('#r-next').textContent = done === steps.length ? 'All steps measured' : 'Measure the next step';
  $('#r-steps').replaceChildren(...steps.map((s) => el('li', { className: plan.done[M.stepKey(s)] ? 'done' : '', textContent: `${M.targetByKey(s.target).name} · ${Math.round(s.level * 100)} % · ${s.distance_cm} cm${plan.done[M.stepKey(s)] ? ' · measured' : ''}` })));
}

// ---------- device profiles ----------

let editing = null;

function wireProfiles() {
  $('#p-add').addEventListener('submit', (e) => {
    e.preventDefault();
    const make = $('#p-add-make').value.trim(), model = $('#p-add-model').value.trim();
    if (!make || !model) return;
    let id = M.slug(`${make} ${model}`) || M.uid('dev');
    while (profileById(id)) id += '-2';
    profiles.push(M.normalizeProfile({ id, manufacturer: make, model, kind: $('#p-add-kind').value, role: 'Added by the user' }));
    saveProfiles();
    $('#p-add-make').value = ''; $('#p-add-model').value = '';
    editing = id;
    renderAll();
  });
  $('#p-save').addEventListener('click', saveProfileEdit);
  $('#p-delete').addEventListener('click', () => {
    const p = profileById(editing);
    if (!p || p.builtin) return;
    if (measurements.some((m) => m.profile_id === p.id)) { $('#p-msg').textContent = 'This device has measurements. Delete them first (Experiments, Measurements).'; return; }
    profiles = profiles.filter((x) => x.id !== p.id);
    saveProfiles();
    editing = null;
    renderAll();
  });
}

function provenanceSelect(value) {
  return el('select', { className: 'fp', ariaLabel: 'Provenance' }, ...M.PROVENANCE.map((k) => opt(k, { measured: 'Measured', manufacturer: 'Manufacturer-specified', estimated: 'Estimated', unavailable: 'Unavailable' }[k], k === value)));
}

function renderProfiles() {
  const list = $('#p-list');
  list.replaceChildren(...profiles.map((p) => {
    const st = M.profileStatus(p, measurements);
    const li = el('li', {},
      el('div', { className: 'grow' }, el('div', { className: 't', textContent: profileName(p) }),
        el('div', { className: 'm', textContent: `${p.role || p.kind} · ${st.genuine} measurement(s)${st.synthetic ? ` · ${st.synthetic} synthetic` : ''}` })),
      badge(STATUS_NAMES[st.status], st.status), el('button', { type: 'button', textContent: 'Open', onclick: () => { editing = p.id; renderProfiles(); $('#p-editor').scrollIntoView({ block: 'start' }); } }));
    li.dataset.profile = p.id;
    return li;
  }));
  const p = profileById(editing);
  $('#p-editor').hidden = !p;
  if (!p) return;
  $('#p-editor-title').textContent = profileName(p);
  const st = M.profileStatus(p, measurements);
  $('#p-status').replaceChildren(badge(STATUS_NAMES[st.status], st.status), el('span', { className: 'hint', textContent: ` ${st.genuine} genuine measurement(s), ${st.synthetic} synthetic (not counted).` }));
  const rows = [...M.PROFILE_DISPLAY_FIELDS.map(([k, label]) => ['display', k, label]), ['brightness_control', null, 'Brightness control']];
  $('#p-fields').replaceChildren(...rows.map(([grp, k, label]) => {
    const v = k ? p[grp][k] : p[grp];
    const row = el('div', { className: 'pfield' });
    row.dataset.group = grp; if (k) row.dataset.key = k;
    row.append(el('div', { className: 'lbl', textContent: `${label}${v.unit && v.unit !== 'text' ? ` (${v.unit})` : ''}` }),
      el('div', { className: 'two' }, el('input', { className: 'fv', type: 'text', maxLength: 80, value: v.value ?? '', placeholder: 'value', ariaLabel: `${label} value` }), provenanceSelect(v.provenance)),
      el('input', { className: 'fs', type: 'text', maxLength: 300, value: v.source || '', placeholder: 'Source: document or instrument, and date', ariaLabel: `${label} source` }));
    return row;
  }));
  $('#p-cal-status').value = p.calibration.status;
  $('#p-cal-by').value = p.calibration.validated_by || ''; $('#p-cal-at').value = p.calibration.validated_at || ''; $('#p-cal-method').value = p.calibration.method || '';
  $('#p-notes').value = p.notes || '';
  $('#p-delete').hidden = p.builtin;
  $('#p-msg').textContent = '';
}

function saveProfileEdit() {
  const p = profileById(editing);
  if (!p) return;
  const next = JSON.parse(JSON.stringify(p));
  for (const row of document.querySelectorAll('#p-fields .pfield')) {
    const prov = row.querySelector('.fp').value, raw = row.querySelector('.fv').value.trim(), source = row.querySelector('.fs').value.trim();
    const target = row.dataset.key ? next[row.dataset.group][row.dataset.key] : next[row.dataset.group];
    if (prov !== 'unavailable' && (!raw || !source)) { $('#p-msg').textContent = 'A value other than Unavailable needs both the value and its source.'; return; }
    const numeric = target.unit !== 'text' && target.unit !== 'px' && raw !== '' && Number.isFinite(Number(raw));
    Object.assign(target, { value: prov === 'unavailable' ? null : (numeric ? Number(raw) : raw), provenance: prov });
    if (prov === 'unavailable') delete target.source; else target.source = source;
  }
  const status = $('#p-cal-status').value;
  const st = M.profileStatus(p, measurements);
  if (status === 'validated' && (!st.genuine || !$('#p-cal-by').value.trim() || !$('#p-cal-method').value.trim() || !$('#p-cal-at').value.trim())) {
    $('#p-msg').textContent = 'Validated needs genuine measurements, who validated it, the date and the method.'; return;
  }
  next.calibration = { ...next.calibration, status, validated_by: $('#p-cal-by').value.trim() || null, validated_at: $('#p-cal-at').value.trim() || null, method: $('#p-cal-method').value.trim() || null };
  next.notes = $('#p-notes').value;
  Object.assign(p, M.normalizeProfile(next), { builtin: p.builtin });
  saveProfiles();
  renderAll();
  $('#p-msg').textContent = 'Saved.';
}

// ---------- sensor ----------

const NUS = { service: '6e400001-b5a3-f393-e0a9-e50e24dcca9e', rx: '6e400002-b5a3-f393-e0a9-e50e24dcca9e', tx: '6e400003-b5a3-f393-e0a9-e50e24dcca9e' };

function wireSensor() {
  const sup = [['USB serial (Web Serial)', 'serial' in navigator], ['Bluetooth Low Energy (Web Bluetooth)', 'bluetooth' in navigator], ['Sensor log file import', true]];
  $('#s-support').replaceChildren(...sup.map(([k, ok]) => el('div', {}, el('dt', { textContent: k }), el('dd', { textContent: ok ? 'Supported in this browser' : 'Not supported in this browser' }))));
  $('#s-serial').disabled = !('serial' in navigator);
  $('#s-ble').disabled = !('bluetooth' in navigator);
  $('#s-gain').replaceChildren(...Array.from({ length: 11 }, (_, g) => opt(g, `${core.as.gain(g)}×`, g === 4)));
  const tint = () => { $('#s-tint').textContent = `Integration time ${fmt(core.as.integrationMs(Number($('#s-atime').value), Number($('#s-astep').value)), 4)} ms; full scale ${core.as.fullScale(Number($('#s-atime').value), Number($('#s-astep').value))} counts.`; };
  ['#s-atime', '#s-astep'].forEach((s) => $(s).addEventListener('input', tint));
  tint();
  $('#s-serial').addEventListener('click', connectSerial);
  $('#s-ble').addEventListener('click', connectBle);
  $('#s-apply').addEventListener('click', () => send(`SET ${$('#s-gain').value} ${$('#s-atime').value} ${$('#s-astep').value}`));
  $('#s-dark').addEventListener('click', () => send('DARK'));
  $('#s-clear').addEventListener('click', () => { sensor.packets = []; renderSensor(); });
  $('#s-file').addEventListener('change', async (e) => {
    const f = e.target.files[0];
    if (!f) return;
    const r = M.importFile(await f.text(), f.name);
    if (r.kind !== 'sensor') { $('#s-status').textContent = 'No sensor packets in that file.'; return; }
    sensor.packets = r.packets;
    $('#s-status').textContent = `Read ${r.packets.length} packet(s) from ${f.name}${r.rejected ? `; ${r.rejected} rejected` : ''}.`;
    renderSensor();
  });
  $('#s-use').addEventListener('click', () => {
    const a = M.as7341FromPackets(sensor.packets);
    if (!a) return;
    openForm({ stimulus: currentStimulus(), ended: 'measured with the sensor', as7341: a, instrument: { type: 'as7341', make: 'ams OSRAM', model: 'AS7341', serial: '', calibration_status: 'uncalibrated' } });
  });
}

function onLine(line) {
  const r = M.parseSensorPackets(line);
  if (r.packets.length) { sensor.packets.push(...r.packets); if (sensor.packets.length > 200) sensor.packets.splice(0, sensor.packets.length - 200); renderSensor(); }
}
function feed(text) {
  sensor.buf += text;
  let i;
  while ((i = sensor.buf.indexOf('\n')) >= 0) { onLine(sensor.buf.slice(0, i)); sensor.buf = sensor.buf.slice(i + 1); }
  if (sensor.buf.length > 4096) sensor.buf = '';
}

async function connectSerial() {
  try {
    const port = await navigator.serial.requestPort();
    await port.open({ baudRate: 115200 });
    const writer = port.writable.getWriter();
    sensor.conn = { kind: 'usb', write: (s) => writer.write(new TextEncoder().encode(s + '\n')) };
    $('#s-status').textContent = 'Connected over USB.';
    $('#s-apply').disabled = $('#s-dark').disabled = false;
    const reader = port.readable.pipeThrough(new TextDecoderStream()).getReader();
    for (;;) { const { value, done } = await reader.read(); if (done) break; feed(value); }
  } catch (e) { $('#s-status').textContent = `USB connection ended: ${e.message}`; }
}

async function connectBle() {
  try {
    const dev = await navigator.bluetooth.requestDevice({ filters: [{ services: [NUS.service] }] });
    const srv = await (await dev.gatt.connect()).getPrimaryService(NUS.service);
    const tx = await srv.getCharacteristic(NUS.tx), rx = await srv.getCharacteristic(NUS.rx);
    tx.addEventListener('characteristicvaluechanged', (e) => feed(new TextDecoder().decode(e.target.value)));
    await tx.startNotifications();
    sensor.conn = { kind: 'ble', write: (s) => rx.writeValue(new TextEncoder().encode(s + '\n')) };
    $('#s-status').textContent = `Connected over Bluetooth to ${dev.name || 'the sensor'}.`;
    $('#s-apply').disabled = $('#s-dark').disabled = false;
    dev.addEventListener('gattserverdisconnected', () => { sensor.conn = null; $('#s-status').textContent = 'Bluetooth disconnected.'; $('#s-apply').disabled = $('#s-dark').disabled = true; });
  } catch (e) { $('#s-status').textContent = `Bluetooth: ${e.message}`; }
}

function send(cmd) {
  if (sensor.conn) Promise.resolve(sensor.conn.write(cmd)).catch((e) => { $('#s-status').textContent = `Send failed: ${e.message}`; });
}

function renderSensor() {
  const a = M.as7341FromPackets(sensor.packets);
  $('#s-use').disabled = !a;
  if (!a) { barChart($('#s-chart'), { bars: [], yLabel: 'Counts', empty: 'No light readings yet.' }); return; }
  const m = { as7341: a };
  const ch = M.as7341Processed(core, m);
  const basic = ch.every((c) => c.basic !== null);
  barChart($('#s-chart'), {
    bars: ch.map((c, i) => ({ label: c.channel, value: basic ? c.basic : c.raw_mean, err: basic ? (c.raw_sd === null ? null : c.raw_sd / (c.gain * c.integration_ms)) : c.raw_sd, color: SLOTS[i % SLOTS.length], note: `${c.centre_nm ? `about ${c.centre_nm} nm, ` : ''}${c.saturated ? 'SATURATED, ' : ''}n = ${c.n}` })),
    yLabel: basic ? 'Basic counts (relative)' : 'Raw counts (relative)',
    note: `${a.packets} light reading(s)${a.dark ? ', dark-corrected' : ', no dark reading yet'}. Relative units, not spectral irradiance. Channel centres are nominal filter centres.`,
  });
}

// ---------- experiments: dashboard ----------

function wireExperiments() {
  for (const s of ['#d-profile', '#d-quantity', '#d-bright-distance', '#d-dist-level', '#d-spec-m', '#x-profile', '#x-kind', '#c-a', '#c-b', '#c-q']) $(s).addEventListener('change', () => { if (s === '#d-profile') { $('#d-spec-m').value = ''; } renderAll(); });
  const q = Object.entries(M.QUANTITIES).filter(([k]) => k !== 'other');
  $('#d-quantity').replaceChildren(...q.map(([k, v]) => opt(k, v.name)));
  $('#c-q').replaceChildren(...q.map(([k, v]) => opt(k, v.name)));
  $('#f-import').addEventListener('change', importChosen);
  $('#f-json').addEventListener('click', () => download(`vlp-measurements-${stamp()}.json`, M.exportJson(measurements, profiles, appVersion), 'application/json'));
  $('#f-csv').addEventListener('click', () => download(`vlp-measurements-${stamp()}.csv`, M.exportCsv(measurements), 'text/csv'));
  $('#f-fixtures').addEventListener('click', loadFixtures);
  $('#f-clear-fixtures').addEventListener('click', () => {
    measurements = measurements.filter((m) => !m.synthetic);
    profiles = profiles.filter((p) => p.manufacturer !== 'SYNTHETIC');
    saveMeasurements(); saveProfiles(); renderAll();
    $('#f-msg').textContent = 'Synthetic fixtures removed.';
  });
}

const stamp = () => new Date().toISOString().slice(0, 19).replace(/[-:T]/g, '');
function download(name, text, type) {
  const a = el('a', { href: URL.createObjectURL(new Blob([text], { type })), download: name });
  document.body.append(a); a.click(); a.remove();
  setTimeout(() => URL.revokeObjectURL(a.href), 5000);
  window.__vlp_lastDownload = { name, text };
}

function merge(result) {
  let added = 0, skipped = 0;
  for (const p of result.profiles || []) if (!profileById(p.id)) { profiles.push(p); }
  for (const m of result.measurements) {
    if (measurements.some((x) => x.id === m.id)) { skipped++; continue; }
    measurements.unshift(m); added++;
  }
  loadProfilesKeep();
  saveMeasurements(); saveProfiles();
  return { added, skipped };
}
function loadProfilesKeep() {
  for (const m of measurements) if (m.profile_id && !profileById(m.profile_id)) profiles.push(M.normalizeProfile({ id: m.profile_id, manufacturer: m.synthetic ? 'SYNTHETIC' : 'Imported', model: m.profile_id, role: m.synthetic ? 'Software test fixture only' : 'Imported device' }));
}

async function importChosen(e) {
  const f = e.target.files[0];
  if (!f) return;
  const r = M.importFile(await f.text(), f.name);
  const msg = $('#f-msg');
  if (r.kind === 'measurements' || r.kind === 'profile') {
    const { added, skipped } = merge(r);
    msg.textContent = `${f.name}: ${added} measurement(s) added${skipped ? `, ${skipped} already here` : ''}${r.profiles.length ? `, ${r.profiles.length} profile(s)` : ''}${r.problems.length ? `. Notes: ${r.problems.slice(0, 3).join('; ')}` : ''}.`;
  } else if (r.kind === 'sensor') {
    sensor.packets = r.packets; renderSensor();
    msg.textContent = `${f.name}: ${r.packets.length} sensor packet(s). Open Calibration, Sensor to attach them to a measurement.`;
  } else if (r.kind === 'spectrum') {
    msg.textContent = `${f.name} is a spectrum. Attach it to a measurement under Calibration, Measure.`;
  } else msg.textContent = `${f.name}: ${r.problems.join(' ')}`;
  e.target.value = '';
  renderAll();
}

async function loadFixtures() {
  const r = M.importFile(await (await fetch('data/fixtures/measurements.synthetic.json')).text(), 'measurements.synthetic.json');
  const { added } = merge(r);
  $('#f-msg').textContent = `${added} SYNTHETIC fixture measurement(s) loaded on the fictional "Synthetic test device".`;
  renderAll();
}

function statusText(code) { return calcText.status[String(code)] || `Unavailable (code ${code})`; }
function calcName(code) { return (calcText.calculations[String(code)] || {}).name || `Calculation ${code}`; }

function renderDashboard() {
  const pid = $('#d-profile').value;
  const p = profileById(pid);
  if (!p) return;
  const mine = measurements.filter((m) => m.profile_id === pid);
  const st = M.profileStatus(p, measurements);
  const missing = M.missingParameters(p, measurements);
  const syn = mine.some((m) => m.synthetic);
  $('#d-status').replaceChildren(
    el('div', { className: 'status-line' }, badge(STATUS_NAMES[st.status], st.status), el('span', { textContent: ` ${st.genuine} genuine measurement(s) · ${st.synthetic} synthetic fixture(s), not counted` })),
    syn ? el('p', { className: 'warn small', textContent: 'This dashboard includes SYNTHETIC test fixtures. They are made-up numbers for testing, not measurements of any device.' }) : null,
  );
  const quantity = $('#d-quantity').value || 'illuminance';
  const unit = quantity === 'irradiance' ? 'mW/cm2' : M.QUANTITIES[quantity].unit;
  const distances = [...new Set(mine.map((m) => m.geometry.distance_cm).filter((d) => d !== null))].sort((a, b) => a - b);
  fillKeep('#d-bright-distance', distances.map((d) => [String(d), `at ${d} cm`]));
  const levels = [...new Set(mine.map((m) => m.stimulus.hardware_brightness).filter((v) => v !== null))].sort((a, b) => a - b);
  fillKeep('#d-dist-level', [['any', 'each brightness setting separately'], ...levels.map((v) => [String(v), `brightness ${Math.round(v * 100)} %`])]);
  // The longest series of each light keeps the light's own colour; any other series of that light takes the categorical slots in order.
  const colorAll = (list) => {
    const main = new Map();
    list.forEach((s, i) => { const j = main.get(s.target); if (j === undefined || s.points.length > list[j].points.length) main.set(s.target, i); });
    let k = 0;
    return list.map((s, i) => ({ ...s, color: (main.get(s.target) === i && TARGET_COLORS[s.target]) || SLOTS[k++ % SLOTS.length] }));
  };
  const bd = Number($('#d-bright-distance').value);
  const bSeries = distances.length ? colorAll(M.responseSeries(core, mine, { quantity, x: 'brightness', fixed: { distance_cm: bd } })) : [];
  lineChart($('#d-bright'), { series: bSeries, xLabel: 'Hardware brightness setting', xUnit: '%', yLabel: M.QUANTITIES[quantity].name, yUnit: unit, empty: 'No measurements with a recorded brightness setting yet.', note: 'Points are means of the repeated readings; bars are ±1 SD. Lines join measured points only.' });
  const lv = $('#d-dist-level').value;
  let dSeries;
  if (lv && lv !== 'any') dSeries = M.responseSeries(core, mine, { quantity, x: 'distance', fixed: { hardware_brightness: Number(lv) } });
  else {
    // One series per light, instrument and brightness setting, so points at one distance but different brightness are not joined.
    const groups = [...new Set(mine.map((m) => m.stimulus.hardware_brightness))].sort((a, b) => (a ?? -1) - (b ?? -1));
    dSeries = groups.flatMap((g) => M.responseSeries(core, mine.filter((m) => m.stimulus.hardware_brightness === g), { quantity, x: 'distance' })
      .map((x) => (groups.length > 1 ? { ...x, name: `${x.name} · ${g === null ? 'brightness not recorded' : `brightness ${Math.round(g * 100)} %`}` } : x)));
  }
  dSeries = colorAll(dSeries);
  lineChart($('#d-dist'), { series: dSeries, xLabel: 'Measurement distance', xUnit: 'cm', yLabel: M.QUANTITIES[quantity].name, yUnit: unit, empty: 'No measurements at recorded distances yet.', note: 'No inverse-square law is assumed: a display is an extended source. Lines join measured points only.' });
  const fits = dSeries.map((s) => [s, M.distanceExponent(core, s.points)]).filter(([, f]) => f);
  $('#d-fit').textContent = fits.length ? `Fitted from the measured points only (descriptive, not a model): ${fits.map(([s, f]) => `${s.name}: falls as distance^${fmt(f.slope, 3)} (R² ${fmt(f.r2, 3)}, ${f.n} points)`).join('; ')}. Inverse square would be distance^-2.` : 'A falloff exponent is shown once a series has three or more distances.';
  // Spectral channels.
  const spec = mine.filter((m) => m.as7341 || m.spectrum);
  fillKeep('#d-spec-m', spec.map((m) => [m.id, `${new Date(m.created_at).toLocaleString()} · ${M.conditionsText(m)}${m.synthetic ? ' · SYNTHETIC' : ''}`]));
  const sm = spec.find((m) => m.id === $('#d-spec-m').value);
  if (!sm) barChart($('#d-spec'), { bars: [], yLabel: '', empty: 'No measurement with a spectrum or AS7341 counts yet.' });
  else if (sm.as7341) {
    const ch = M.as7341Processed(core, sm);
    const basic = ch.every((c) => c.basic !== null);
    barChart($('#d-spec'), { bars: ch.map((c, i) => ({ label: c.channel, value: basic ? c.basic : c.raw_mean, color: SLOTS[i % SLOTS.length], note: `${c.centre_nm ? `about ${c.centre_nm} nm, ` : ''}${c.saturated ? 'SATURATED, ' : ''}n = ${c.n}` })), yLabel: basic ? 'Basic counts (relative)' : 'Raw counts (relative)', note: `AS7341 ${basic ? 'dark-corrected basic counts' : 'raw counts (no dark reading)'}. Relative units; not spectral irradiance.${sm.synthetic ? ' SYNTHETIC fixture.' : ''}` });
  } else {
    const sp = sm.spectrum;
    lineChart($('#d-spec'), { series: [{ name: `${sp.kind} spectrum`, synthetic: sm.synthetic, color: SLOTS[0], points: sp.wavelength_nm.map((x, i) => ({ x, y: sp.values[i] })) }], xLabel: 'Wavelength', xUnit: 'nm', yLabel: sp.kind === 'absolute' ? 'Spectral irradiance' : 'Relative value', yUnit: sp.kind === 'absolute' ? 'W/(m² nm)' : '', note: sp.spectrometer_calibrated ? 'From a spectrometer with a recorded calibration.' : 'Spectrometer calibration not recorded: spectral calculations stay unavailable.' });
  }
  // Repeatability.
  const repRows = mine.flatMap((m) => M.repeatability(core, m).map((s) => ({ m, s }))).filter(({ s }) => s.n >= 1);
  const tbl = el('table', { className: 'data' }, el('tr', {}, ...['Conditions', 'Quantity', 'n', 'Mean', 'SD', 'CV', '95 % CI ±'].map((h) => el('th', { textContent: h }))));
  for (const { m, s } of repRows.slice(0, 60)) tbl.append(el('tr', { className: m.synthetic ? 'synthetic' : '' }, ...[`${M.conditionsText(m)}${m.synthetic ? ' · SYNTHETIC' : ''}`, `${M.QUANTITIES[s.quantity].name} (${s.unit})`, s.n, fmt(s.mean, 5), fmt(s.sd, 3), s.cv === null ? '—' : `${fmt(s.cv, 3)} %`, fmt(s.ci95, 3)].map((v) => el('td', { textContent: v }))));
  $('#d-rep').replaceChildren(repRows.length ? tbl : el('p', { className: 'hint', textContent: 'No readings yet. Statistics need at least two repeated readings.' }), el('p', { className: 'hint', textContent: 'Sample SD (n − 1); CV = SD ÷ mean; 95 % CI from Student\'s t. A single reading shows no spread.' }));
  // Parameters and provenance.
  const pv = [...M.PROFILE_DISPLAY_FIELDS.map(([k, l]) => [l, p.display[k]]), ['Brightness control', p.brightness_control], ...M.PROFILE_OPTICAL_FIELDS.map(([k, l]) => [l, p.optical[k]])];
  const pt = el('table', { className: 'data' }, el('tr', {}, ...['Parameter', 'Value', 'Provenance', 'Source'].map((h) => el('th', { textContent: h }))));
  for (const [l, v] of pv) pt.append(el('tr', {}, el('td', { textContent: l }), el('td', { textContent: v.value === null ? '—' : `${v.value} ${v.unit !== 'text' ? v.unit : ''}` }), el('td', {}, badge({ measured: 'Measured', manufacturer: 'Manufacturer', estimated: 'Estimated', unavailable: 'Unavailable' }[v.provenance], v.provenance)), el('td', { textContent: v.source || '' })));
  const instruments = [...new Map(mine.map((m) => [M.instrumentName(m.instrument), m.instrument])).values()];
  $('#d-params').replaceChildren(
    el('h3', { textContent: 'Still missing' }), el('ul', { className: 'missing' }, ...missing.map((x) => el('li', { textContent: x }))),
    el('h3', { textContent: 'Profile values' }), pt,
    el('h3', { textContent: 'Instruments used' }),
    instruments.length ? el('ul', {}, ...instruments.map((i) => el('li', { textContent: `${M.instrumentName(i)} · ${INSTRUMENT_NAMES[i.type]} · calibration ${i.calibration_status}${i.calibration_date ? ` (${i.calibration_date})` : ''}${i.calibration_reference ? ` · ${i.calibration_reference}` : ''}` }))) : el('p', { className: 'hint', textContent: 'None yet.' }),
  );
}

function fillKeep(sel, pairs) {
  const n = $(sel);
  const keep = n.value;
  n.replaceChildren(...pairs.map(([v, t]) => opt(v, t)));
  if (pairs.some(([v]) => v === keep)) n.value = keep;
}

// ---------- experiments: measurement list and detail ----------

function renderMeasurementList() {
  const pid = $('#x-profile').value || 'all';
  const kind = $('#x-kind').value;
  const list = measurements.filter((m) => (pid === 'all' || m.profile_id === pid) && (kind === 'all' || (kind === 'synthetic') === m.synthetic));
  $('#x-count').textContent = `${list.length} measurement(s) shown · ${measurements.length} stored in this browser`;
  $('#x-items').replaceChildren(...list.slice(0, 300).map((m) => {
    const r = m.readings.map((x) => `${M.QUANTITIES[x.quantity].name} ${fmt(core.stats(x.values).mean, 4)} ${x.unit}${x.values.length > 1 ? ` (n ${x.values.length})` : ''}`).join(' · ') || (m.spectrum ? `${m.spectrum.kind} spectrum` : m.as7341 ? 'AS7341 counts' : '');
    const sw = el('span', { className: 'sw' });
    sw.style.background = hex(core.measureColor(targetId(m.stimulus.target), m.stimulus.rgb, 1));
    const li = el('li', {}, sw, el('div', { className: 'grow' }, el('div', { className: 't', textContent: `${profileName(profileById(m.profile_id))} · ${M.conditionsText(m)}` }), el('div', { className: 'm', textContent: `${new Date(m.created_at).toLocaleString()} · ${r}` })),
      m.synthetic ? badge('SYNTHETIC', 'synthetic') : null, el('button', { type: 'button', textContent: 'Open', onclick: () => renderDetail(m.id) }));
    li.dataset.measurement = m.id;
    return li;
  }));
}

function renderDetail(id) {
  const m = measurements.find((x) => x.id === id);
  const box = $('#x-detail');
  if (!m) { box.hidden = true; return; }
  box.hidden = false;
  const calcs = M.calculations(core, m);
  const rows = M.repeatability(core, m);
  const kv = (k, v) => el('div', {}, el('dt', { textContent: k }), el('dd', { textContent: v }));
  const s = m.stimulus, g = m.geometry, i = m.instrument, e = m.environment;
  box.replaceChildren(
    el('h2', { textContent: 'Measurement' }),
    m.synthetic ? el('p', { className: 'warn small', textContent: 'SYNTHETIC TEST FIXTURE. Made-up numbers for software testing; not a measurement of any device.' }) : null,
    el('dl', { className: 'readout' },
      kv('Device', profileName(profileById(m.profile_id))), kv('Light', `${M.targetByKey(s.target).name}, pixel values ${s.rgb.join(', ')} (not a wavelength)`),
      kv('Software intensity', pct(s.software_intensity)), kv('Hardware brightness', s.hardware_brightness === null ? 'not recorded' : `${pct(s.hardware_brightness)} (${s.hardware_brightness_source === 'android-window' ? 'set by the Android app' : 'entered by the user'})`),
      kv('Light duration', s.duration_s === null ? '—' : `${s.duration_s} s`), kv('Distance', g.distance_cm === null ? 'not recorded' : `${g.distance_cm} cm`), kv('Orientation', [g.orientation, g.angle_deg !== null ? `${g.angle_deg}°` : ''].filter(Boolean).join(', ') || '—'),
      kv('Instrument', `${M.instrumentName(i)} · ${INSTRUMENT_NAMES[i.type]}`), kv('Instrument calibration', `${i.calibration_status}${i.calibration_date ? `, ${i.calibration_date}` : ''}${i.calibration_reference ? `, ${i.calibration_reference}` : ''}`),
      kv('Measured', e.measured_at ? new Date(e.measured_at).toLocaleString() : '—'), kv('Environment', [e.room, e.ambient_lux !== null ? `background ${e.ambient_lux} lx` : '', e.temperature_c !== null ? `${e.temperature_c} °C` : '', e.humidity_pct !== null ? `${e.humidity_pct} % RH` : ''].filter(Boolean).join(' · ') || '—'),
      kv('Provenance', `${m.entry}${m.source_file ? `, ${m.source_file}` : ''} · ${m.app.platform} ${m.app.version}`)),
    el('h3', { textContent: 'Readings' }),
    el('table', { className: 'data' }, el('tr', {}, ...['Quantity', 'Values', 'Provenance', 'Data level', 'Mean', 'SD', 'CV', '95 % CI ±'].map((h) => el('th', { textContent: h }))),
      ...m.readings.map((r, k) => el('tr', {}, ...[`${M.QUANTITIES[r.quantity].name} (${r.unit})`, r.values.join(', '), r.provenance, r.data_level, fmt(rows[k].mean, 5), fmt(rows[k].sd, 3), rows[k].cv === null ? '—' : `${fmt(rows[k].cv, 3)} %`, fmt(rows[k].ci95, 3)].map((v) => el('td', { textContent: v }))))),
    el('h3', { textContent: 'Derived calculations' }),
    el('table', { className: 'data calcs' }, el('tr', {}, ...['Calculation', 'Result', 'Basis or reason'].map((h) => el('th', { textContent: h }))),
      ...calcs.map((c) => { const tr = el('tr', { className: c.status === 0 ? 'ok' : 'na' }, el('td', { textContent: calcName(c.calc) }), el('td', { textContent: c.status === 0 ? `${fmt(c.value, 5)} ${c.unit}${c.synthetic_input ? ' (from SYNTHETIC input)' : ''}` : 'Unavailable' }), el('td', { textContent: c.status === 0 ? `Derived: ${c.detail}` : statusText(c.status) })); tr.dataset.calc = c.calc; tr.dataset.status = c.status; return tr; })),
    m.notes ? el('p', { className: 'desc', textContent: `Notes: ${m.notes}` }) : null,
    el('div', { className: 'actions' }, el('button', { type: 'button', className: 'quiet danger-text', textContent: 'Delete this measurement', onclick: () => { if (!confirm('Delete this measurement?')) return; measurements = measurements.filter((x) => x.id !== id); saveMeasurements(); box.hidden = true; renderAll(); } })),
  );
  box.scrollIntoView({ block: 'start' });
}

// ---------- experiments: comparison ----------

function renderCompare() {
  const a = $('#c-a').value, b = $('#c-b').value, q = $('#c-q').value || 'illuminance';
  const host = $('#c-table');
  if (!a || !b || a === b) { host.replaceChildren(el('p', { className: 'hint', textContent: 'Choose two different devices.' })); $('#c-chart').replaceChildren(); return; }
  const ma = measurements.filter((m) => m.profile_id === a && m.readings.some((r) => r.quantity === q));
  const mb = measurements.filter((m) => m.profile_id === b && m.readings.some((r) => r.quantity === q));
  const pairs = [];
  for (const x of ma) for (const y of mb) if (M.conditionsMatch(x, y)) pairs.push([x, y, M.compareMeasurements(core, x, y, q)]);
  if (!pairs.length) {
    host.replaceChildren(el('p', { className: 'desc', id: 'c-none', textContent: `No equivalent conditions yet: ${statusText(12)} ${ma.length} and ${mb.length} measurement(s) of ${M.QUANTITIES[q].name.toLowerCase()} were found.` }));
  } else {
    const t = el('table', { className: 'data', id: 'c-results' }, el('tr', {}, ...['Conditions', profileName(profileById(a)), profileName(profileById(b)), 'Ratio', 'Difference'].map((h) => el('th', { textContent: h }))));
    for (const [x, , c] of pairs) {
      const syn = x.synthetic || pairs.some(([, y]) => y.synthetic);
      t.append(el('tr', {}, ...[`${M.conditionsText(x)}${syn ? ' · SYNTHETIC' : ''}`, c.status === 0 ? `${fmt(c.a, 5)} ${c.unit}` : '—', c.status === 0 ? `${fmt(c.b, 5)} ${c.unit}` : '—',
        c.status === 0 ? `${fmt(c.ratio, 4)}${c.uRatio !== null ? ` ± ${fmt(c.uRatio, 2)}` : ' (uncertainty unknown)'}` : statusText(c.status), c.status === 0 ? `${fmt(c.percent, 3)} %` : ''].map((v) => el('td', { textContent: v }))));
    }
    host.replaceChildren(t);
  }
  const series = [a, b].map((pid, i) => {
    const s = M.responseSeries(core, measurements.filter((m) => m.profile_id === pid && m.stimulus.target === 'white'), { quantity: q, x: 'distance' });
    return { name: `${profileName(profileById(pid))} · white`, color: SLOTS[i + 1], synthetic: s.some((z) => z.synthetic), points: s.flatMap((z) => z.points) };
  }).filter((s) => s.points.length);
  lineChart($('#c-chart'), { series, xLabel: 'Measurement distance', xUnit: 'cm', yLabel: M.QUANTITIES[q].name, yUnit: q === 'irradiance' ? 'mW/cm2' : M.QUANTITIES[q].unit, empty: 'No white-light distance measurements for these devices yet.', note: 'White light against distance for both devices, all brightness settings; use the table for like-for-like comparison.' });
}

// Exposed for automated tests only.

// ---------- v0.5.0: estimate without an instrument ----------
// v0.6.0: links from the Lux Meter.
/** Puts a Lux Meter average into Estimate without an instrument and opens it. */
export function useLuxInEstimate(lux, text) {
  document.querySelector('.tabs button[data-tab="calibration"]')?.click();
  showSub('calibration', 'estimate');
  $('#e-lux').value = String(lux);
  const n = $('#e-from-lux'); n.textContent = text; n.hidden = false;
  renderEstimate();
  $('#e-lux').scrollIntoView({ block: 'center' });
}

/** Opens the Measure reading form with a Lux Meter reading filled in (nothing is saved until Save). */
export function openLuxMeasurement({ value, provenance, instrument, notes }) {
  document.querySelector('.tabs button[data-tab="calibration"]')?.click();
  openForm({ stimulus: currentStimulus(), ended: 'measured with the Lux Meter', instrument, prefill: { row: { quantity: 'illuminance', unit: 'lx', values: [value], provenance }, notes } });
}

function wireEstimate() {
  $('#e-open-lux').addEventListener('click', () => document.querySelector('.tabs button[data-tab="luxmeter"]')?.click());
  $('#e-lux').addEventListener('input', () => { $('#e-from-lux').hidden = true; });
  const sel = $('#e-source');
  sel.replaceChildren(...E.SOURCES.map((x) => el('option', { value: x.key, textContent: x.name })));
  ['#e-source', '#e-r', '#e-g', '#e-b', '#e-lux'].forEach((q) => $(q).addEventListener('input', renderEstimate));
  // The Generic Sensor API is off by default in most browsers; offer it only where it exists.
  if ('AmbientLightSensor' in window) {
    const b = $('#e-sensor'); b.hidden = false;
    b.addEventListener('click', () => {
      try {
        const s = new window.AmbientLightSensor();
        s.addEventListener('reading', () => { $('#e-lux').value = String(Math.round(s.illuminance * 10) / 10); $('#e-from-lux').hidden = true; s.stop(); renderEstimate(); });
        s.addEventListener('error', () => { $('#e-sensor-note').textContent = 'This browser would not give the light sensor reading. Type the lux instead.'; });
        s.start();
      } catch { $('#e-sensor-note').textContent = 'This browser would not give the light sensor reading. Type the lux instead.'; }
    });
  }
}

function renderEstimate() {
  const key = $('#e-source').value || 'white';
  const src = E.SOURCES.find((x) => x.key === key);
  $('#e-custom').hidden = key !== 'custom';
  const rgb = key === 'custom' ? ['#e-r', '#e-g', '#e-b'].map((q) => Number($(q).value)) : src.rgb;
  const luxText = $('#e-lux').value.trim();
  const r = E.estimate(E.sourceDer(core, key, rgb), luxText === '' ? null : Number(luxText));
  const rows = [];
  const add = (k, v) => rows.push(el('dt', { textContent: k }), el('dd', { textContent: v }));
  add('Melanopic DER (factor)', r.der ? `${E.fmt(r.der.n)} (range ${E.fmt(r.der.lo)} to ${E.fmt(r.der.hi)})${key === 'daylight' ? ', D65 by definition; real daylight varies' : ', modelled'}` : 'unavailable (black)');
  add('Illuminance you entered', r.lux === null ? 'not entered' : `${E.fmt(r.lux)} lx (not calibrated)`);
  add('Estimated melanopic EDI', r.edi ? `${E.fmt(r.edi.n)} lx (range ${E.fmt(r.edi.lo)} to ${E.fmt(r.edi.hi)} lx)` : 'unavailable');
  $('#e-out').replaceChildren(...rows);
  $('#e-out').dataset.edi = r.edi ? String(r.edi.n) : '';
  $('#e-levels').replaceChildren(...E.LEVELS.map((l, i) => {
    const li = el('li', { textContent: `${l.name}: ${E.VERDICT_TEXT[r.levels[i].verdict]}` });
    li.dataset.level = l.key; li.dataset.verdict = r.levels[i].verdict;
    return li;
  }));
}

export const __test = { get measurements() { return measurements; }, get profiles() { return profiles; }, get plan() { return plan; }, openForm, renderDetail };
