// v0.6.0: Lux Meter section of the web app. The measuring rules, camera
// estimate and CSV format come from Pocket Lux Meter's web app (the user's own
// project, github.com/Jalam1001/pocket-lux-meter, tested on his phone in its
// v0.2); the statistics run in this app's Rust core (core/src/lux.rs).
import { core, bindCore } from './lux/luxcore.js';
import * as csv from './lux/csv.js';
import { SampleBuffer } from './lux/samples.js';
import { drawGraph, clock } from './lux/graph.js';
import { probeSensor, startSensor, browserName } from './lux/sensor.js';
import { probeCamera, CameraMeter, formatExposure } from './lux/camera.js';
import * as store from './lux/store.js';

const $ = (id) => document.getElementById(id);
const now = () => performance.now() / 1000;
let APP_VERSION = '';
let hooks = {};

const S = {
  settings: store.loadSettings(),
  sensor: { state: 'checking', why: '' },
  camera: { checked: false, ok: null, why: '', caps: null, label: '' },
  measuring: false, stopFn: null, cam: null, camDiag: null,
  graph: new SampleBuffer(2048), origin: null,
  rec: null, rowsSinceSave: 0, readingsSinceRow: 0, tick: 0, fileStart: 0, started: 0,
  wakeLock: null, camInfo: null, message: '',
};

// ---------- formatting ----------
export function fmtLux(v) {
  if (!Number.isFinite(v)) return '–';
  const a = Math.abs(v);
  return a < 10 ? v.toFixed(2) : a < 1000 ? v.toFixed(1) : v.toFixed(0);
}
const camConstant = () => S.settings.camConstant || core.camDefault();
const factor = () => (S.settings.source === 'camera' ? 1 : S.settings.factor);
const sourceName = () => (S.settings.source === 'camera' ? 'camera_estimate' : 'light_sensor');
const longTime = (s) => {
  s = Math.max(0, Math.round(s));
  const h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60, r = s % 60;
  return h ? `${h} h ${m} min` : m ? `${m} min ${r} s` : `${r} s`;
};

// ---------- measuring (same rules as Pocket Lux Meter) ----------
async function start() {
  if (S.measuring) return;
  const src = S.settings.source;
  if (!src) { setMessage('Choose a source on the Source tab first.'); showSub('source'); return; }
  setMessage('');
  const t = now();
  if (S.origin === null) S.origin = t;
  try {
    if (src === 'sensor') {
      if (S.sensor.state !== 'available') { setMessage(S.sensor.why || 'The light sensor is not available.'); return; }
      S.stopFn = startSensor((lux) => onReading(lux), (why) => stop(why));
    } else {
      S.cam = new CameraMeter($('lx-video'), {
        constant: camConstant(),
        onReading: (lux) => onReading(lux),
        onStatus: (info) => { S.camInfo = info; renderCamStatus(); },
        onError: (why) => stop(why),
        onMode: (mode, reason) => {
          setMessage(`The camera would not keep a fixed exposure (${reason}), so the estimate now uses the exposure the camera chooses itself. This is rougher.`);
          if (S.rec) S.rec.meta.push(['camera_exposure', `automatic: ${reason}; lux_raw uses the exposure time and ISO the camera reported`]);
          render();
        },
      });
      $('lx-camview').hidden = false;
      await S.cam.start();
      S.camera = { ...S.camera, checked: true, ok: true, why: '', caps: S.cam.caps, label: S.cam.track ? S.cam.track.label : S.camera.label };
      S.stopFn = () => { if (S.cam) { S.camDiag = S.cam.diag.slice(); S.cam.stop(); } S.cam = null; };
    }
  } catch (e) {
    if (S.cam) { S.cam.stop(); S.cam = null; }
    $('lx-camview').hidden = true;
    if (src === 'camera') S.camera = { ...S.camera, checked: true, ok: false, why: e.code === 'nolock' ? e.message : cameraError(e) };
    setMessage(src === 'camera' ? S.camera.why : (e.message || String(e)));
    renderSource();
    return;
  }
  S.measuring = true;
  core.start();
  S.graph.markBreak();
  S.readingsSinceRow = 0;
  S.fileStart = now();
  if (S.settings.save) newRecording();
  S.tick = setInterval(onTick, S.settings.intervalMs);
  keepAwake(true);
  render(); renderSettingsLock();
}

function cameraError(e) {
  if (e.name === 'NotAllowedError') return 'Camera permission was not given.';
  if (e.name === 'NotFoundError') return 'No camera found.';
  return e.message || 'The camera could not be opened.';
}

function onReading(lux) {
  if (!S.measuring) return;
  core.reading(now(), lux);
  S.readingsSinceRow++;
  render();
}

function onTick() {
  if (!S.measuring) return;
  const t = now();
  if (core.hasValue()) {
    const f = factor();
    S.graph.add(t - S.origin, core.last() * f);
    if (S.rec) {
      S.rec.rows.push(csv.row(Date.now(), t - S.fileStart, core.last(), f, core.valueHours(t) * f, S.readingsSinceRow, sourceName()));
      if (++S.rowsSinceSave * S.settings.intervalMs >= 30000) saveRec();
    }
    S.readingsSinceRow = 0;
  }
  render();
}

function stop(message) {
  if (!S.measuring) { if (message) setMessage(message); return; }
  S.measuring = false;
  clearInterval(S.tick);
  core.stop(now());
  if (S.stopFn) S.stopFn();
  S.stopFn = null;
  $('lx-camview').hidden = true;
  if (S.rec) { saveRec(true); S.rec = null; }
  keepAwake(false);
  setMessage(typeof message === 'string' ? message : '');
  render(); renderSettingsLock();
}

function reset() {
  core.reset(now());
  S.graph.clear();
  S.origin = S.measuring ? now() : null;
  if (S.measuring && core.hasValue()) S.graph.add(0, core.last() * factor());
  render();
}

function newRecording() {
  const wall = Date.now();
  const b = browserName();
  const meta = [
    ['app', `Virtual Light Panel web app ${APP_VERSION}, Lux Meter`],
    ['started', csv.isoLocal(wall)],
    ['browser', b.name],
    ['source', sourceName()],
  ];
  if (S.settings.source === 'camera') {
    meta.push(['camera', S.camera.label || 'back camera']);
    meta.push(['camera_constant', String(camConstant())]);
    meta.push(['camera_calibrated', S.settings.camConstant ? 'yes' : 'no']);
    meta.push(['note', `camera_estimate: lux_raw = C x mean linear luminance / (exposure time x ISO); an estimate, ${S.settings.camConstant ? 'calibrated once by the user' : 'not calibrated'}`]);
  } else {
    meta.push(['browser_rounding', 'Chrome reports the light sensor rounded to the nearest 50 lx and only when it changes by more than 25 lx']);
    meta.push(['note', S.settings.factor === 1 ? 'uncalibrated sensor output; not a certified measurement' : 'lux_corrected = lux_raw x user calibration factor; accuracy depends on that calibration']);
  }
  meta.push(['recording_interval_s', String(S.settings.intervalMs / 1000)]);
  meta.push(['calibration_factor', String(factor())]);
  meta.push(['method', 'each row is the latest value at that moment; a value holds until the next reading. cumulative_lux_hours is the time integral of corrected lux since the last Reset']);
  S.rec = { id: `${wall}-${Math.random().toString(36).slice(2, 7)}`, started: wall, source: sourceName(), intervalMs: S.settings.intervalMs, meta, rows: [] };
  S.rowsSinceSave = 0;
}

async function saveRec(final) {
  const r = S.rec; if (!r) return;
  S.rowsSinceSave = 0;
  const t = now();
  r.summary = { seconds: Math.round(core.covered(t)), avg: core.average(t) * factor(), max: core.max() * factor(), rows: r.rows.length };
  if (final && !r.rows.length) { await store.deleteRecording(r.id).catch(() => {}); return; }
  try { await store.saveRecording({ ...r, rows: r.rows.slice() }); } catch (e) { setMessage(`Could not save the recording in this browser: ${e.message || e.name}`); }
  if (final) renderRecordings();
}

async function keepAwake(on) {
  try {
    if (on && S.settings.wake && navigator.wakeLock) S.wakeLock = await navigator.wakeLock.request('screen');
    else if (!on && S.wakeLock) { await S.wakeLock.release(); S.wakeLock = null; }
  } catch { S.wakeLock = null; }
}

// ---------- rendering ----------
function setMessage(m) { S.message = m || ''; const n = $('lx-msg'); n.textContent = S.message; n.hidden = !S.message; }

function showSub(sub) { document.querySelector(`#tab-luxmeter .subtabs button[data-sub="${sub}"]`)?.click(); }

function render() {
  const t = now(), f = factor(), src = S.settings.source;
  const has = core.hasValue();
  const shown = has ? core.last() * f : (!S.measuring && core.count() ? core.last() * f : NaN);
  $('lx-lux').textContent = Number.isFinite(shown) ? (src === 'camera' ? '≈ ' : '') + fmtLux(shown) : '–';
  const st = $('lx-state');
  st.textContent = S.measuring ? `Recording · ${longTime(core.covered(t))}` : core.count() ? 'Stopped' : 'Ready';
  st.classList.toggle('on', S.measuring);
  const ci = S.camInfo;
  $('lx-source').textContent = !src ? 'Choose a source on the Source tab'
    : src === 'sensor' ? 'Light sensor · readings in 50 lux steps'
    : `Camera estimate · ${ci && S.measuring && ci.exposureS > 0 ? `${ci.mode === 'auto' ? "camera's own exposure" : 'fixed exposure'} ${formatExposure(ci.exposureS)}, ISO ${Math.round(ci.iso)}` : 'back camera, fixed exposure'}`;
  $('lx-badge').textContent = src === 'camera' ? (S.settings.camConstant ? 'Estimate, calibrated once' : 'Estimate, not calibrated') : (S.settings.factor === 1 ? 'Not calibrated' : `Factor ×${S.settings.factor}`);
  const n = core.count() > 0 || core.covered(t) > 0;
  const pre = src === 'camera' ? '≈ ' : '';
  $('lx-min').textContent = n ? `${pre}${fmtLux(core.min() * f)} lx` : '–';
  $('lx-max').textContent = n ? `${pre}${fmtLux(core.max() * f)} lx` : '–';
  const avg = core.average(t);
  $('lx-avg').textContent = Number.isFinite(avg) ? `${pre}${fmtLux(avg * f)} lx` : '–';
  const vh = core.valueHours(t) * f;
  $('lx-hours').textContent = n ? `${pre}${vh < 100 ? vh.toFixed(2) : vh.toFixed(1)} lx·h` : '–';
  $('lx-time').textContent = longTime(core.covered(t));
  $('lx-count').textContent = `${core.count().toLocaleString('en-US')}${S.settings.intervalMs ? ` (shown every ${S.settings.intervalMs / 1000} s)` : ''}`;
  $('lx-start').disabled = S.measuring;
  $('lx-stop').disabled = !S.measuring;
  $('lx-use-estimate').disabled = !Number.isFinite(avg);
  $('lx-use-measure').disabled = !Number.isFinite(avg);
  const sensorOff = !['available', 'checking'].includes(S.sensor.state);
  const camNo = !navigator.mediaDevices || (S.camera.checked && S.camera.ok === false);
  $('lx-nosource').hidden = !(sensorOff && camNo);
  $('lx-calhint').hidden = !(src === 'camera' && !S.settings.camConstant);
  const end = S.origin === null ? 0 : (S.measuring ? t - S.origin : (S.graph.size() ? S.graph.time(S.graph.size() - 1) : 0));
  drawGraph($('lx-graph'), S.graph, end);
}

function renderCamStatus() {
  const ci = S.camInfo; if (!ci) return;
  const st = { adjusting: 'Adjusting exposure…', 'too-bright': 'Too bright for the camera: no estimate.', 'too-dark': 'Too dark for the camera: no estimate.', 'no-settings': 'The camera is not reporting its exposure: no estimate.', ok: 'Estimate running.' }[ci.state] || '';
  $('lx-camstat').textContent = `${st} ${ci.mode === 'auto' ? "Camera's own exposure" : 'Fixed exposure'} ${ci.exposureS > 0 ? formatExposure(ci.exposureS) : '?'}, ISO ${ci.iso > 0 ? Math.round(ci.iso) : '?'}, picture brightness ${(ci.y * 100).toFixed(1)} %${ci.clipped > 0 ? `, ${(ci.clipped * 100).toFixed(1)} % of pixels at full white` : ''}.`;
}

const SENSOR_LABEL = { checking: 'Checking…', available: 'Working', 'flag-off': 'Off in this browser', unsupported: 'Not in this browser', insecure: 'Needs a secure page', denied: 'Blocked for this site', 'no-hardware': 'No sensor reachable', error: 'Did not answer' };

function renderSource() {
  const se = S.sensor, ss = $('lx-sensor-state');
  const label = SENSOR_LABEL[se.state] || se.state;
  ss.textContent = label;
  ss.className = `lx-ostate ${se.state === 'available' ? 'ok' : se.state === 'checking' ? '' : 'no'}`;
  $('lx-sensor-steps').hidden = se.state !== 'flag-off';
  $('lx-sensor-why').textContent = se.why || '';
  const rs = document.querySelector('input[name="lx-src"][value="sensor"]'), rc = document.querySelector('input[name="lx-src"][value="camera"]');
  rs.disabled = se.state !== 'available' || S.measuring;
  const ca = S.camera, cs = $('lx-camera-state');
  const camNoApi = !navigator.mediaDevices;
  cs.textContent = camNoApi ? 'No camera access in this browser' : !ca.checked ? 'Not checked yet' : ca.ok ? 'Working · exposure lock works' : 'Not possible here';
  cs.className = `lx-ostate ${ca.checked && ca.ok ? 'ok' : (camNoApi || (ca.checked && !ca.ok)) ? 'no' : ''}`;
  $('lx-camera-why').textContent = camNoApi ? '' : ca.why || '';
  rc.disabled = camNoApi || (ca.checked && ca.ok === false) || S.measuring;
  rs.checked = S.settings.source === 'sensor';
  rc.checked = S.settings.source === 'camera';
  $('lx-opt-sensor').classList.toggle('sel', rs.checked);
  $('lx-opt-camera').classList.toggle('sel', rc.checked);
  $('lx-camcheck').disabled = camNoApi || S.measuring;
  const usable = (S.settings.source === 'sensor' && se.state === 'available') || (S.settings.source === 'camera' && !camNoApi && ca.ok !== false);
  const go = $('lx-gomeasure');
  go.hidden = !usable;
  go.textContent = S.measuring ? 'Measuring: show the reading' : 'Start measuring';
  $('lx-recheck').disabled = S.measuring;
  const b = browserName();
  $('lx-browserinfo').textContent = `${b.name}. Light sensor: ${label.toLowerCase()}. Camera: ${camNoApi ? 'no access' : !ca.checked ? 'not checked' : ca.ok && ca.caps ? `${ca.label}, exposure ${formatExposure(ca.caps.exposureTime.min / 10000)} to ${formatExposure(ca.caps.exposureTime.max / 10000)}, ISO ${ca.caps.iso.min} to ${ca.caps.iso.max}` : 'cannot fix the exposure'}.`;
  render();
}

function renderSettingsLock() {
  for (const id of ['lx-interval', 'lx-save', 'lx-wake', 'lx-factor', 'lx-applyf', 'lx-resetf']) $(id).disabled = S.measuring;
  $('lx-lockmsg').hidden = !S.measuring;
  renderSource();
}

function renderSettings() {
  const sel = $('lx-interval');
  sel.replaceChildren(...core.intervals().map((ms) => Object.assign(document.createElement('option'), { value: String(ms), textContent: `${ms / 1000} s` })));
  sel.value = String(S.settings.intervalMs);
  $('lx-save').value = S.settings.save ? '1' : '0';
  $('lx-wake').value = S.settings.wake ? '1' : '0';
  $('lx-factor').value = String(S.settings.factor);
  $('lx-calstat').textContent = S.settings.camConstant
    ? `Status: calibrated (constant ${S.settings.camConstant.toFixed(0)}, default ${core.camDefault()})`
    : `Status: not calibrated (default constant ${core.camDefault()})`;
  renderDetails();
}

function renderDetails() {
  const b = browserName(), c = S.camera;
  const items = [
    ['Browser', b.name], ['Secure page', window.isSecureContext ? 'yes' : 'no'],
    ['Light sensor', S.sensor.state + (S.sensor.why ? `: ${S.sensor.why}` : '')],
    ['Sensor rounding', 'Chrome: nearest 50 lx, new value only after a change of more than 25 lx'],
    ['Camera', !navigator.mediaDevices ? 'no access' : !c.checked ? 'not checked' : c.ok ? c.label : 'cannot fix exposure'],
  ];
  if (c.ok && c.caps) {
    items.push(['Exposure range', `${formatExposure(c.caps.exposureTime.min / 10000)} to ${formatExposure(c.caps.exposureTime.max / 10000)}`]);
    items.push(['ISO range', `${c.caps.iso.min} to ${c.caps.iso.max}`]);
  }
  const dg = (S.cam && S.cam.diag) || S.camDiag;
  if (dg && dg.length) items.push(['Camera log', dg.join(' | ')]);
  items.push(['Camera constant', String(camConstant())], ['Wake lock', navigator.wakeLock ? 'available' : 'not available']);
  const dl = document.createElement('dl'); dl.className = 'readout';
  for (const [k, v] of items) dl.append(Object.assign(document.createElement('dt'), { textContent: k }), Object.assign(document.createElement('dd'), { textContent: v }));
  $('lx-details').replaceChildren(dl);
}

async function renderRecordings() {
  let list = [];
  const box = $('lx-reclist');
  try { list = await store.allRecordings(); } catch (e) { box.textContent = `Recordings are not available in this browser: ${e.message || e.name}`; return; }
  if (!list.length) { box.innerHTML = '<p class="hint">No recordings yet.</p>'; return; }
  box.replaceChildren(...list.map((r) => {
    const d = new Date(r.started);
    const li = document.createElement('div'); li.className = 'lx-rec';
    const title = d.toLocaleString('en-US', { month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' });
    const sm = r.summary || {};
    const est = r.source === 'camera_estimate' ? '≈ ' : '';
    const b = Object.assign(document.createElement('div'), { className: 't', textContent: title });
    const m = Object.assign(document.createElement('div'), { className: 'm', textContent: `${r.source === 'camera_estimate' ? 'Camera estimate' : 'Light sensor'} · ${longTime(sm.seconds || 0)} · avg ${est}${fmtLux(sm.avg)} lx${Number.isFinite(sm.max) ? ` · max ${est}${fmtLux(sm.max)} lx` : ''}` });
    const dl = Object.assign(document.createElement('button'), { textContent: 'Download' });
    dl.setAttribute('aria-label', `Download CSV of ${title}`);
    dl.onclick = () => download(r);
    const del = Object.assign(document.createElement('button'), { className: 'danger', textContent: 'Delete' });
    del.setAttribute('aria-label', `Delete ${title}`);
    del.onclick = async () => { if (confirm('Delete this recording? It cannot be brought back.')) { await store.deleteRecording(r.id); renderRecordings(); } };
    const btns = Object.assign(document.createElement('div'), { className: 'lx-recbtns' });
    btns.append(dl, del);
    li.append(b, m, btns);
    return li;
  }));
}

function download(r) {
  const blob = new Blob([csv.file(r)], { type: 'text/csv' });
  const a = document.createElement('a');
  a.href = URL.createObjectURL(blob);
  a.download = csv.fileName(r.started);
  document.body.append(a); a.click(); a.remove();
  setTimeout(() => URL.revokeObjectURL(a.href), 10000);
}

// ---------- links to the rest of the app ----------
function reading() {
  const t = now();
  const avg = core.average(t) * factor();
  if (!Number.isFinite(avg)) return null;
  return { lux: Math.round(avg * 10) / 10, seconds: core.covered(t), source: S.settings.source };
}

function useInEstimate() {
  const r = reading(); if (!r) return;
  hooks.useInEstimate?.(r.lux, `From Lux Meter: average of ${longTime(r.seconds)}${r.source === 'camera' ? ' (camera estimate)' : ''}`);
}

function saveAsMeasurement() {
  const r = reading(); if (!r) return;
  const camera = r.source === 'camera';
  hooks.saveAsMeasurement?.({
    value: r.lux,
    provenance: camera ? 'estimated' : 'measured',
    instrument: camera
      ? { type: 'other', make: '', model: 'camera estimate (Lux Meter)', serial: '', calibration_status: 'uncalibrated' }
      : { type: 'android-light-sensor', make: '', model: 'light sensor read by the browser (Lux Meter)', serial: '', calibration_status: 'uncalibrated' },
    notes: `Lux Meter, average of ${longTime(r.seconds)}${camera ? ', camera estimate' : ''}.`,
  });
}

// ---------- events ----------
function bind() {
  $('lx-start').onclick = start;
  $('lx-gomeasure').onclick = () => { showSub('measure'); if (!S.measuring) start(); };
  $('lx-stop').onclick = () => stop();
  $('lx-reset').onclick = reset;
  $('lx-use-estimate').onclick = useInEstimate;
  $('lx-use-measure').onclick = saveAsMeasurement;
  document.querySelectorAll('input[name="lx-src"]').forEach((r) => r.addEventListener('change', () => {
    if (S.measuring) return;
    S.settings.source = r.value; store.saveSettings(S.settings);
    if (r.value === 'camera' && !S.camera.checked) checkCamera();
    reset(); renderSource();
  }));
  $('lx-recheck').onclick = checkSensor;
  $('lx-camcheck').onclick = checkCamera;
  $('lx-interval').onchange = (e) => { S.settings.intervalMs = Number(e.target.value); store.saveSettings(S.settings); render(); };
  $('lx-save').onchange = (e) => { S.settings.save = e.target.value === '1'; store.saveSettings(S.settings); };
  $('lx-wake').onchange = (e) => { S.settings.wake = e.target.value === '1'; store.saveSettings(S.settings); };
  $('lx-applyf').onclick = () => {
    const v = Number(String($('lx-factor').value).replace(',', '.'));
    if (!core.factorValid(v)) { setMessage('The calibration factor must be a number from 0.01 to 100.'); $('lx-factor').value = String(S.settings.factor); return; }
    S.settings.factor = v; store.saveSettings(S.settings); setMessage(''); renderSettings(); render();
  };
  $('lx-resetf').onclick = () => { S.settings.factor = 1.0; store.saveSettings(S.settings); renderSettings(); render(); };
  $('lx-calib').onclick = () => {
    const ref = Number(String($('lx-refl').value).replace(',', '.'));
    if (!(S.measuring && S.settings.source === 'camera' && core.hasValue())) { $('lx-calstat').textContent = 'Start a camera estimate on the Measure tab first, then calibrate.'; return; }
    if (!(ref > 0)) { $('lx-calstat').textContent = 'Type the reference reading in lux, a number above 0.'; return; }
    const c = core.camCalibrate(camConstant(), core.last(), ref);
    if (!Number.isFinite(c)) { $('lx-calstat').textContent = 'Calibration failed: no usable estimate yet.'; return; }
    S.settings.camConstant = c; store.saveSettings(S.settings);
    if (S.cam) S.cam.constant = c;
    renderSettings();
    $('lx-calstat').textContent += '. New readings use it; press Reset on the Measure tab for fresh statistics.';
  };
  $('lx-calreset').onclick = () => { S.settings.camConstant = null; store.saveSettings(S.settings); if (S.cam) S.cam.constant = core.camDefault(); renderSettings(); render(); };
  $('lx-dlall').onclick = async () => { const l = await store.allRecordings(); l.forEach((r, i) => setTimeout(() => download(r), i * 400)); };
  $('lx-delall').onclick = async () => { if (confirm('Delete all Lux Meter recordings in this browser? They cannot be brought back.')) { await store.clearRecordings(); renderRecordings(); } };
  document.querySelectorAll('#tab-luxmeter .subtabs button').forEach((b) => b.addEventListener('click', () => setTimeout(() => {
    if (b.dataset.sub === 'recordings') renderRecordings();
    if (b.dataset.sub === 'settings') renderSettings();
    render();
  }, 0)));
  document.querySelector('.tabs button[data-tab="luxmeter"]')?.addEventListener('click', () => setTimeout(render, 0));
  document.addEventListener('visibilitychange', () => {
    if (document.hidden && S.measuring) stop('Measuring stopped because the page was hidden or the screen was locked. The browser stops the sensor and camera then.');
  });
  addEventListener('resize', () => render());
  addEventListener('pagehide', () => { if (S.measuring) stop(); });
}

async function checkSensor() {
  S.sensor = { state: 'checking', why: '' }; renderSource();
  S.sensor = await probeSensor();
  if (!S.settings.source && S.sensor.state === 'available') { S.settings.source = 'sensor'; store.saveSettings(S.settings); }
  if (S.settings.source === 'sensor' && S.sensor.state !== 'available') { S.settings.source = null; store.saveSettings(S.settings); }
  renderSource();
}

async function checkCamera() {
  $('lx-camera-state').textContent = 'Checking…';
  const r = await probeCamera();
  S.camera = { checked: true, ok: r.ok, why: r.why, caps: r.caps || null, label: r.label || '' };
  if (!r.ok && S.settings.source === 'camera') { S.settings.source = null; store.saveSettings(S.settings); }
  if (r.ok && !S.settings.source) { S.settings.source = 'camera'; store.saveSettings(S.settings); }
  renderSource();
}

/** Starts the Lux Meter section. hooks: useInEstimate(lux, text), saveAsMeasurement({...}). */
export async function initLuxMeter({ core: vlpCore, appVersion, useInEstimate: u, saveAsMeasurement: s }) {
  APP_VERSION = appVersion;
  hooks = { useInEstimate: u, saveAsMeasurement: s };
  bindCore(vlpCore);
  core.clear();
  if (!core.intervals().includes(S.settings.intervalMs)) S.settings.intervalMs = 1000;
  if (!core.factorValid(S.settings.factor)) S.settings.factor = 1.0;
  bind();
  renderSettings();
  if (!navigator.mediaDevices && S.settings.source === 'camera') { S.settings.source = null; store.saveSettings(S.settings); }
  renderSource();
  await checkSensor();
  document.documentElement.dataset.luxReady = '1';
}

// Exposed for automated tests only.
export const __test = { S, core, start, stop, reset, onReading, onTick, reading, fmtLux };
