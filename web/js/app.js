import { loadCore, MODES, PROFILES, hex, unpack } from './core.js';
import { store } from './store.js';
import { initCalibration, useLuxInEstimate, openLuxMeasurement, __test as calTest } from './calibration.js';
import { initLuxMeter, __test as luxTest } from './luxmeter.js';
import { initKnowledge, modeKnowledge, __test as kbTest } from './kbui.js';

export const APP_VERSION = '0.6.0';

const $ = (s) => document.querySelector(s);
const el = (tag, props = {}, ...kids) => {
  const n = Object.assign(document.createElement(tag), props);
  kids.forEach((k) => n.append(k));
  return n;
};
const pct = (v) => `${Math.round(v * 100)} %`;
const fmtTime = (ms) => {
  const s = Math.max(0, Math.ceil(ms / 1000));
  const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), r = s % 60;
  return (h ? `${h}:${String(m).padStart(2, '0')}` : `${m}`) + `:${String(r).padStart(2, '0')}`;
};

const DESCRIPTIONS = {
  1: 'White light at an adjustable apparent colour temperature, for supplemental daytime light and circadian research. "Apparent" because the screen mixes three primaries: the colour matches, the spectrum is not daylight\'s and has not been measured.',
  2: 'Blue and cyan light for daytime alertness and circadian research. Each RGB channel is adjustable, including mixed whites.',
  3: 'A gradual rise from darkness through warm colours to white. Set the rise time, start and final intensity, final colour temperature and profile.',
  4: 'Warm, low-blue light for evenings. The blue channel is held at zero and green is capped so the colour stays amber.',
  5: 'Green light for experimental investigation of published green-light studies, including migraine and pain research.',
  6: 'Red light for investigating whether a consumer display can contribute anything to superficial photobiomodulation.',
};
const EXPERIMENTAL_TEXT = {
  5: 'This is not a validated treatment. Use it only to investigate the published research.',
  6: 'This is not equivalent to dedicated red-light therapy equipment; no optical measurement or biological evidence supports that yet. It is not an eye treatment: do not use it as a retinal red-light protocol.',
};

let core = null;
let settings = store.settings();
const cfg = Object.assign({
  mode: 1,
  params: {},
  intensity: 0.3,
  durationMin: 10,
  sunrise: { riseMin: 20, holdMin: 0, startI: 0, endI: 0.5, endCct: 5000, profile: 1 },
}, store.last() || {});

// ---------- configuration helpers ----------

function limit() {
  return Math.min(1, Math.max(0.1, settings.intensityLimit));
}

function params(mode = cfg.mode) {
  if (!cfg.params[mode]) cfg.params[mode] = [0, 1, 2].map((i) => core.modeDefault(mode, i));
  return cfg.params[mode].map((v, i) => core.modeClamp(mode, i, v));
}

function sanitize() {
  if (!MODES.some((m) => m.id === cfg.mode)) cfg.mode = 1;
  cfg.intensity = Math.min(limit(), Math.max(0, Number(cfg.intensity) || 0));
  const s = cfg.sunrise;
  s.startI = Math.min(limit(), Math.max(0, Number(s.startI) || 0));
  s.endI = Math.min(limit(), Math.max(0, Number(s.endI) || 0));
  s.riseMin = Math.min(180, Math.max(1, Math.round(Number(s.riseMin) || 20)));
  s.holdMin = Math.min(120, Math.max(0, Math.round(Number(s.holdMin) || 0)));
  s.endCct = core.modeClamp(3, 0, Number(s.endCct) || 5000);
  s.profile = [0, 1, 2].includes(Number(s.profile)) ? Number(s.profile) : 1;
  cfg.durationMin = Math.min(180, Math.max(1, Math.round(Number(cfg.durationMin) || 10)));
  for (const m of MODES) cfg.params[m.id] = params(m.id);
}

function totalMs() {
  if (cfg.mode === 3) return (cfg.sunrise.riseMin + cfg.sunrise.holdMin) * 60000;
  return cfg.durationMin * 60000;
}

function previewColor() {
  if (cfg.mode === 3) return core.sunrise(1, cfg.sunrise);
  return core.modeColor(cfg.mode, params(), cfg.intensity);
}

function persist() {
  store.saveLast(cfg);
}

// ---------- rendering the panel ----------

function renderModes() {
  const box = $('#modes');
  box.replaceChildren();
  for (const m of MODES) {
    const swatch = m.id === 3 ? core.sunrise(1, { ...cfg.sunrise, endI: 1 }) : core.modeColor(m.id, params(m.id), 1);
    const dot = el('span', { className: 'dot' });
    dot.style.background = m.id === 3 ? `linear-gradient(90deg, #000, ${hex(core.sunrise(0.35, { startI: 0, endI: 1, endCct: cfg.sunrise.endCct, profile: 0 }))}, ${hex(swatch)})` : hex(swatch);
    const b = el('button', { className: 'mode', type: 'button' }, el('span', { className: 'code', textContent: m.code }), el('span', { className: 'name', textContent: m.name }), dot);
    b.setAttribute('role', 'radio');
    b.setAttribute('aria-checked', String(m.id === cfg.mode));
    b.dataset.mode = m.id;
    b.addEventListener('click', () => {
      cfg.mode = m.id;
      persist();
      renderAll();
    });
    box.append(b);
  }
  $('#mode-desc').textContent = DESCRIPTIONS[cfg.mode];
  renderModeKnowledge();
  const exp = core.isExperimental(cfg.mode);
  $('#experimental').hidden = !exp;
  $('#experimental-text').textContent = EXPERIMENTAL_TEXT[cfg.mode] || '';
}

function slider({ id, label, min, max, step, value, fmt, onInput, disabled }) {
  const wrap = el('div');
  const out = el('output', { className: 'val', id: `${id}-out`, textContent: fmt(value) });
  const lab = el('label', { className: 'row', htmlFor: id }, el('span', { className: 'lbl', textContent: label }), out);
  const input = el('input', { type: 'range', id, min, max, step, value, disabled: !!disabled });
  input.addEventListener('input', () => {
    const v = Number(input.value);
    out.textContent = fmt(v);
    onInput(v);
  });
  wrap.append(lab, input);
  return wrap;
}

function renderControls() {
  const box = $('#controls');
  box.replaceChildren();
  const m = cfg.mode;
  const p = params();
  const setP = (i) => (v) => {
    cfg.params[m][i] = core.modeClamp(m, i, v);
    persist();
    renderPreview();
    renderModes();
  };
  const chan = (i, name) => slider({ id: `p${i}`, label: name, min: core.modeMin(m, i), max: core.modeMax(m, i), step: 1, value: p[i], fmt: (v) => String(Math.round(v)), onInput: setP(i) });
  const locked = (name) => el('div', { className: 'row' }, el('span', { className: 'lbl', textContent: name }), el('span', { className: 'lock', textContent: 'held at 0' }));

  if (m === 1) {
    box.append(slider({ id: 'p0', label: 'Apparent colour temperature', min: core.modeMin(1, 0), max: core.modeMax(1, 0), step: 100, value: p[0], fmt: (v) => `${Math.round(v)} K`, onInput: setP(0) }));
  } else if (m === 2) {
    box.append(chan(0, 'Red'), chan(1, 'Green'), chan(2, 'Blue'));
  } else if (m === 4) {
    box.append(chan(0, 'Red'), chan(1, `Green (max ${core.modeMax(4, 1)})`), locked('Blue'));
  } else if (m === 5) {
    box.append(locked('Red'), chan(1, 'Green'), locked('Blue'));
  } else if (m === 6) {
    box.append(chan(0, 'Red'), locked('Green'), locked('Blue'));
  } else if (m === 3) {
    const s = cfg.sunrise;
    const upd = (k) => (v) => { s[k] = v; persist(); renderPreview(); renderModes(); };
    box.append(
      slider({ id: 'sr-start', label: 'Start intensity', min: 0, max: Math.round(limit() * 100), step: 1, value: Math.round(s.startI * 100), fmt: (v) => `${v} %`, onInput: (v) => upd('startI')(v / 100) }),
      slider({ id: 'sr-end', label: 'Final intensity', min: 0, max: Math.round(limit() * 100), step: 1, value: Math.round(s.endI * 100), fmt: (v) => `${v} %`, onInput: (v) => upd('endI')(v / 100) }),
      slider({ id: 'sr-cct', label: 'Final apparent colour temperature', min: core.modeMin(3, 0), max: core.modeMax(3, 0), step: 100, value: s.endCct, fmt: (v) => `${v} K`, onInput: upd('endCct') }),
    );
    const sel = el('select', { id: 'sr-profile', ariaLabel: 'Transition profile' });
    PROFILES.forEach((name, i) => sel.append(el('option', { value: i, textContent: { 0: 'Linear: steady rise', 1: 'Smooth: slow start and finish', 2: 'Gentle: very slow start, like dawn' }[i] })));
    sel.value = String(s.profile);
    sel.addEventListener('change', () => upd('profile')(Number(sel.value)));
    const hold = el('input', { type: 'number', id: 'sr-hold', min: 0, max: 120, step: 1, value: s.holdMin, inputMode: 'numeric' });
    hold.addEventListener('change', () => { s.holdMin = Math.min(120, Math.max(0, Math.round(Number(hold.value) || 0))); hold.value = s.holdMin; persist(); renderPreview(); });
    box.append(
      el('label', { className: 'row', htmlFor: 'sr-profile' }, el('span', { className: 'lbl', textContent: 'Transition profile' })), sel,
      el('label', { className: 'row', htmlFor: 'sr-hold' }, el('span', { className: 'lbl', textContent: 'Hold at final colour' }), el('span', { className: 'val' }, hold, ' min')),
    );
  }

  $('#common-controls').hidden = m === 3;
  const inten = $('#intensity');
  inten.max = String(Math.round(limit() * 100));
  inten.value = String(Math.round(cfg.intensity * 100));
  $('#intensity-out').textContent = pct(cfg.intensity);
  $('#limit-hint').textContent = `Limited to ${pct(limit())} in Settings. Starts at a conservative ${pct(core.defaultIntensity)}.`;
  $('#duration-label').textContent = m === 3 ? 'Rise time' : 'Duration';
  $('#duration').value = String(m === 3 ? cfg.sunrise.riseMin : cfg.durationMin);
}

function renderPreview() {
  const c = previewColor();
  $('#swatch').style.backgroundColor = hex(c);
  $('#ro-hex').textContent = hex(c).toUpperCase();
  $('#ro-rgb').textContent = unpack(c).join(', ');
  $('#ro-lum').textContent = `${(core.luminance(c) * 100).toFixed(1)} % of display white`;
  $('#start').textContent = `Start ${MODES.find((x) => x.id === cfg.mode).name.toLowerCase()} · ${fmtTime(totalMs())}`;
}

function renderPresets() {
  const list = $('#presets');
  const items = store.presets();
  list.replaceChildren();
  $('#presets-empty').hidden = items.length > 0;
  for (const pr of items) {
    const mode = MODES.find((m) => m.id === pr.mode);
    const sw = el('span', { className: 'sw' });
    sw.style.background = hex(pr.mode === 3 ? core.sunrise(1, pr.sunrise) : core.modeColor(pr.mode, pr.params, pr.intensity));
    const detail = pr.mode === 3 ? `${pr.sunrise.riseMin} min rise to ${Math.round(pr.sunrise.endI * 100)} %` : `${Math.round(pr.intensity * 100)} % · ${pr.durationMin} min`;
    const load = el('button', { type: 'button', textContent: 'Load' });
    load.addEventListener('click', () => applyPreset(pr));
    const del = el('button', { type: 'button', textContent: 'Delete', className: 'quiet' });
    del.style.marginTop = '0';
    del.addEventListener('click', () => { store.deletePreset(pr.name); renderPresets(); });
    const li = el('li', {}, sw, el('div', { className: 'grow' }, el('div', { className: 't', textContent: pr.name }), el('div', { className: 'm', textContent: `${mode ? mode.code + ' ' + mode.name : '?'} · ${detail}` })), load, del);
    li.dataset.preset = pr.name;
    list.append(li);
  }
}

function applyPreset(pr) {
  if (!MODES.some((m) => m.id === pr.mode)) return;
  cfg.mode = pr.mode;
  cfg.params[pr.mode] = (pr.params || []).slice(0, 3);
  cfg.intensity = pr.intensity;
  cfg.durationMin = pr.durationMin;
  if (pr.mode === 3 && pr.sunrise) cfg.sunrise = { ...cfg.sunrise, ...pr.sunrise };
  sanitize();
  persist();
  renderAll();
}

function renderHistory() {
  const h = store.history();
  const list = $('#history');
  list.replaceChildren();
  $('#history-empty').hidden = h.length > 0;
  $('#clear-history').hidden = h.length === 0;
  for (const e of h.slice(0, 20)) {
    const mode = MODES.find((m) => m.id === e.mode);
    const when = new Date(e.startedAt);
    const sw = el('span', { className: 'sw' });
    sw.style.background = e.color || '#000';
    list.append(el('li', {}, sw, el('div', { className: 'grow' },
      el('div', { className: 't', textContent: `${mode ? mode.code + ' ' + mode.name : '?'} · ${fmtTime(e.elapsedMs)} of ${fmtTime(e.plannedMs)}` }),
      el('div', { className: 'm', textContent: `${when.toLocaleString()} · ${e.end}` }))));
  }
}

function renderAll() {
  renderModes();
  renderControls();
  renderPreview();
  renderPresets();
  renderHistory();
}

// ---------- illumination session ----------

let live = null;

async function startSession() {
  if (live) return;
  sanitize();
  persist();
  const light = $('#light');
  live = {
    mode: cfg.mode,
    params: params(),
    sunrise: { ...cfg.sunrise },
    riseMs: cfg.sunrise.riseMin * 60000,
    intensity: cfg.intensity,
    rampFrom: cfg.intensity,
    rampTarget: cfg.intensity,
    rampStart: 0,
    resumedAt: null,
    startedAt: new Date().toISOString(),
    painted: -1,
    lastTap: -Infinity,
    wasFullscreen: false,
    wakeLock: null,
  };
  const now = performance.now();
  live.plannedMs = core.session.start(totalMs(), now);
  light.style.backgroundColor = '#000';
  light.hidden = false;
  document.documentElement.classList.add('lit');
  light.focus();
  $('#hud-mode').textContent = `${MODES.find((m) => m.id === live.mode).code} ${MODES.find((m) => m.id === live.mode).name}`;
  $('#hud-dim').hidden = $('#hud-bright').hidden = $('#hud-int').hidden = live.mode === 3;
  updateHud(now);
  showHud();
  live.raf = requestAnimationFrame(frame);
  requestWakeLock();
  const session = live;
  try {
    if (light.requestFullscreen) {
      await light.requestFullscreen({ navigationUI: 'hide' });
      if (live === session) live.wasFullscreen = !!document.fullscreenElement;
      else if (document.fullscreenElement) document.exitFullscreen().catch(() => {});
    }
  } catch { /* full screen refused: the overlay still covers the page */ }
}

async function requestWakeLock() {
  if (!live || !settings.wakeLock || !('wakeLock' in navigator)) return;
  try {
    live.wakeLock = await navigator.wakeLock.request('screen');
  } catch { /* not allowed here; session continues */ }
}

function currentColor(now) {
  const s = core.session;
  let c;
  if (live.mode === 3) {
    const p = Math.min(1, s.elapsed(now) / live.riseMs);
    c = core.sunrise(p, live.sunrise);
  } else {
    const t = Math.min(1, (now - live.rampStart) / 1000);
    live.intensity = live.rampFrom + (live.rampTarget - live.rampFrom) * t;
    c = core.modeColor(live.mode, live.params, live.intensity);
  }
  let k = s.envelope(now);
  if (s.state(now) === 'paused') k = 0;
  else if (live.resumedAt !== null) k *= Math.min(1, (now - live.resumedAt) / 1000);
  return core.scale(c, k);
}

function frame() {
  if (!live) return;
  const now = performance.now();
  const st = core.session.state(now);
  if (st === 'completed') return endSession('completed');
  const c = currentColor(now);
  if (c !== live.painted) {
    $('#light').style.backgroundColor = hex(c);
    live.painted = c;
  }
  updateHud(now);
  live.raf = requestAnimationFrame(frame);
}

function updateHud(now) {
  const s = core.session;
  const st = s.state(now);
  $('#hud-time').textContent = `${st === 'paused' ? 'Paused · ' : ''}${fmtTime(s.remaining(now))} left`;
  $('#hud-pause').textContent = st === 'paused' ? 'Resume' : 'Pause';
  $('#hud-int').textContent = pct(live.rampTarget);
}

let hudTimer = 0;
function showHud() {
  $('#hud').hidden = false;
  $('#light').classList.add('show-cursor');
  clearTimeout(hudTimer);
  hudTimer = setTimeout(() => {
    if (live && core.session.state(performance.now()) === 'running') {
      $('#hud').hidden = true;
      $('#light').classList.remove('show-cursor');
    }
  }, 5000);
}

function togglePause() {
  if (!live) return;
  const now = performance.now();
  if (core.session.state(now) === 'paused') {
    if (core.session.resume(now)) live.resumedAt = now;
  } else {
    core.session.pause(now);
  }
  updateHud(now);
  showHud();
}

function nudge(delta) {
  if (!live || live.mode === 3) return;
  const now = performance.now();
  live.rampFrom = live.intensity;
  live.rampTarget = Math.min(limit(), Math.max(0, Math.round((live.rampTarget + delta) * 100) / 100));
  live.rampStart = now;
  updateHud(now);
  showHud();
}

function endSession(how) {
  if (!live) return;
  const now = performance.now();
  if (how !== 'completed') core.session.stop(now);
  const elapsed = core.session.elapsed(now);
  cancelAnimationFrame(live.raf);
  const light = $('#light');
  light.style.backgroundColor = '#000';
  light.hidden = true;
  document.documentElement.classList.remove('lit');
  $('#hud').hidden = true;
  clearTimeout(hudTimer);
  const ended = live;
  live = null;
  try { ended.wakeLock && ended.wakeLock.release(); } catch { /* already released */ }
  if (document.fullscreenElement) document.exitFullscreen().catch(() => {});
  const color = ended.mode === 3 ? core.sunrise(1, ended.sunrise) : core.modeColor(ended.mode, ended.params, ended.rampTarget);
  store.addHistory({ mode: ended.mode, startedAt: ended.startedAt, plannedMs: ended.plannedMs, elapsedMs: elapsed, end: how, intensity: ended.rampTarget, color: hex(color) });
  renderHistory();
  window.dispatchEvent(new CustomEvent('vlp:session-end', { detail: { how, elapsed } }));
}

function wireLight() {
  const light = $('#light');
  light.addEventListener('pointerup', (e) => {
    if (e.target.closest('button')) return;
    const t = performance.now();
    if (live && t - live.lastTap < 350) return endSession('stopped');
    if (live) live.lastTap = t;
    showHud();
  });
  $('#hud-stop').addEventListener('click', () => endSession('stopped'));
  $('#hud-pause').addEventListener('click', togglePause);
  $('#hud-dim').addEventListener('click', () => nudge(-0.05));
  $('#hud-bright').addEventListener('click', () => nudge(0.05));
  document.addEventListener('keydown', (e) => {
    if (!live) return;
    if (e.key === 'Escape' || e.key === 's' || e.key === 'S') { e.preventDefault(); endSession('stopped'); }
    else if (e.key === ' ') { e.preventDefault(); togglePause(); }
    else if (e.key === 'ArrowUp' || e.key === '+') nudge(0.05);
    else if (e.key === 'ArrowDown' || e.key === '-') nudge(-0.05);
  });
  document.addEventListener('fullscreenchange', () => {
    if (live && live.wasFullscreen && !document.fullscreenElement) endSession('stopped (left full screen)');
  });
  document.addEventListener('visibilitychange', () => {
    if (!live) return;
    const now = performance.now();
    if (document.hidden) {
      if (core.session.state(now) === 'running') core.session.pause(now);
    } else {
      requestWakeLock();
      updateHud(now);
      showHud();
    }
  });
}

// ---------- other sections ----------

/** v0.4.0: what the knowledge base holds for the selected mode. Nothing is started from it. */
function renderModeKnowledge() {
  const n = $('#mode-kb');
  if (!n) return;
  const k = modeKnowledge(`L.0${cfg.mode}`);
  n.replaceChildren();
  if (!k) return;
  if (!k.all.length) { n.textContent = 'No knowledge records are linked to this mode yet.'; return; }
  const a = el('a', { href: '#', textContent: `${k.all.length} linked knowledge record${k.all.length === 1 ? '' : 's'}` });
  a.addEventListener('click', (e) => { e.preventDefault(); k.open(); });
  n.append(a, ` · ${k.reviewed} reviewed recommendation${k.reviewed === 1 ? '' : 's'}${k.synthetic ? ' · includes SYNTHETIC test records' : ''}. Records are for reading; no protocol is started from them.`);
}

function wireTabs() {
  document.querySelectorAll('.tabs button').forEach((b) => b.addEventListener('click', () => {
    document.querySelectorAll('.tabs button').forEach((x) => x.setAttribute('aria-selected', String(x === b)));
    document.querySelectorAll('.tab').forEach((t) => { t.hidden = t.dataset.section !== b.dataset.tab; });
    b.scrollIntoView({ block: 'nearest', inline: 'center' });
  }));
  const sel = document.querySelector('.tabs button[aria-selected="true"]');
  if (sel) sel.parentElement.scrollLeft = sel.offsetLeft - (sel.parentElement.clientWidth - sel.offsetWidth) / 2;
}

function wireSettings() {
  const lim = $('#limit');
  lim.value = String(Math.round(limit() * 100));
  $('#limit-out').textContent = pct(limit());
  lim.addEventListener('input', () => {
    settings.intensityLimit = Number(lim.value) / 100;
    store.saveSettings(settings);
    $('#limit-out').textContent = pct(limit());
    sanitize();
    persist();
    renderAll();
    window.dispatchEvent(new Event('vlp:settings'));
  });
  const wl = $('#wakelock');
  wl.checked = !!settings.wakeLock;
  wl.addEventListener('change', () => { settings.wakeLock = wl.checked; store.saveSettings(settings); });
  $('#reset-all').addEventListener('click', () => {
    if (!confirm('Erase all presets, history and settings stored on this device?')) return;
    store.clearAll();
    location.reload();
  });
}

function wirePanel() {
  $('#intensity').addEventListener('input', (e) => {
    cfg.intensity = Math.min(limit(), Number(e.target.value) / 100);
    $('#intensity-out').textContent = pct(cfg.intensity);
    persist();
    renderPreview();
  });
  const dur = $('#duration');
  const setDur = (v) => {
    v = Math.min(180, Math.max(1, Math.round(Number(v) || 1)));
    if (cfg.mode === 3) cfg.sunrise.riseMin = v; else cfg.durationMin = v;
    dur.value = String(v);
    persist();
    renderPreview();
  };
  dur.addEventListener('change', () => setDur(dur.value));
  document.querySelectorAll('#duration-chips button').forEach((b) => b.addEventListener('click', () => setDur(b.dataset.min)));
  $('#start').addEventListener('click', startSession);
  $('#preset-form').addEventListener('submit', (e) => {
    e.preventDefault();
    const name = $('#preset-name').value.trim();
    if (!name) return;
    sanitize();
    store.savePreset({ name, mode: cfg.mode, params: params(), intensity: cfg.intensity, durationMin: cfg.durationMin, sunrise: { ...cfg.sunrise } });
    $('#preset-name').value = '';
    renderPresets();
  });
  $('#clear-history').addEventListener('click', () => { store.clearHistory(); renderHistory(); });
}

function wireNetwork() {
  const upd = () => {
    const n = $('#net-state');
    n.textContent = navigator.onLine ? 'online' : 'offline';
    n.classList.toggle('offline', !navigator.onLine);
  };
  addEventListener('online', upd);
  addEventListener('offline', upd);
  upd();
}

async function registerServiceWorker() {
  if (!('serviceWorker' in navigator)) return;
  try {
    await navigator.serviceWorker.register('sw.js');
  } catch { /* offline support unavailable (e.g. file://) */ }
  // If a newer version is live, drop the stored copy once and reload.
  if (navigator.onLine && !sessionStorage.getItem('vlp.reloaded')) {
    try {
      const v = await (await fetch('version.json', { cache: 'no-store' })).json();
      if (v.version && v.version !== APP_VERSION) {
        sessionStorage.setItem('vlp.reloaded', '1');
        const keys = await caches.keys();
        await Promise.all(keys.map((k) => caches.delete(k)));
        const reg = await navigator.serviceWorker.getRegistration();
        if (reg) await reg.update();
        location.reload();
      }
    } catch { /* offline or no version file */ }
  }
}

async function boot() {
  $('#version').textContent = `v${APP_VERSION}`;
  $('#about-version').textContent = `v${APP_VERSION}`;
  wireTabs();
  wireNetwork();
  wireSettings();
  try {
    core = await loadCore('core/vlp_core.wasm');
  } catch (e) {
    $('#loading').hidden = true;
    const err = $('#core-error');
    err.hidden = false;
    err.textContent = `The light engine could not load (${e.message}). Reload the page; if this keeps happening, this browser may not support WebAssembly.`;
    return;
  }
  $('#core-version').textContent = `v${core.version}`;
  if (!store.last()) cfg.intensity = core.defaultIntensity;
  sanitize();
  wirePanel();
  wireLight();
  renderAll();
  initCalibration({ core, store, appVersion: APP_VERSION, limit }).catch((e) => { console.error(e); const n = $('#cal-loading'); if (n) n.textContent = `Calibration could not start: ${e.message}`; });
  initLuxMeter({ core, appVersion: APP_VERSION, useInEstimate: useLuxInEstimate, saveAsMeasurement: openLuxMeasurement })
    .catch((e) => { console.error(e); const n = $('#lx-msg'); if (n) { n.textContent = `The Lux Meter could not start: ${e.message}`; n.hidden = false; } });
  initKnowledge({ core, store, appVersion: APP_VERSION, onChange: () => renderModeKnowledge() })
    .then(() => {
      renderModeKnowledge();
      // Embedding (for example in the Human Vitality monograph): ?embed=knowledge or ?embed=protocols shows that section without the app's header.
      const embed = new URLSearchParams(location.search).get('embed');
      if (embed && ['knowledge', 'protocols', 'panel', 'calibration', 'luxmeter', 'experiments'].includes(embed)) {
        document.body.classList.add('embed');
        document.querySelector(`.tabs button[data-tab="${embed}"]`)?.click();
      }
      document.documentElement.dataset.kbReady = '1';
    })
    .catch((e) => { console.error(e); const n = $('#kb-banner'); if (n) n.textContent = `The knowledge base could not start: ${e.message}`; });
  $('#loading').hidden = true;
  $('#start').disabled = false;
  document.documentElement.dataset.ready = '1';
  registerServiceWorker();
}

// Exposed for automated tests only.
window.__vlp = { cfg, get core() { return core; }, get live() { return live; }, endSession, togglePause, nudge, cal: calTest, kb: kbTest, lux: luxTest };

boot();
