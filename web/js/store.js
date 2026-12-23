// Local persistence: presets, session history and settings live in this
// browser's localStorage only. Nothing leaves the device.

const KEYS = {
  presets: 'vlp.presets.v1', history: 'vlp.history.v1', settings: 'vlp.settings.v1', last: 'vlp.last.v1',
  // v0.3.0 calibration data
  profiles: 'vlp.profiles.v1', measurements: 'vlp.measurements.v1', plan: 'vlp.plan.v1', measure: 'vlp.measure.v1',
  // v0.4.0 imported knowledge datasets
  knowledge: 'vlp.knowledge.v1',
};
const HISTORY_LIMIT = 50;

function read(key, fallback) {
  try {
    const v = JSON.parse(localStorage.getItem(key));
    return v ?? fallback;
  } catch {
    return fallback;
  }
}

function write(key, value) {
  try {
    localStorage.setItem(key, JSON.stringify(value));
    return true;
  } catch {
    return false;
  }
}

export const DEFAULT_SETTINGS = { intensityLimit: 0.7, wakeLock: true };

export const store = {
  settings() {
    return { ...DEFAULT_SETTINGS, ...read(KEYS.settings, {}) };
  },
  saveSettings(s) {
    return write(KEYS.settings, s);
  },
  presets() {
    const p = read(KEYS.presets, []);
    return Array.isArray(p) ? p : [];
  },
  savePreset(preset) {
    const list = store.presets().filter((p) => p.name !== preset.name);
    list.push(preset);
    list.sort((a, b) => a.name.localeCompare(b.name));
    return write(KEYS.presets, list);
  },
  deletePreset(name) {
    return write(KEYS.presets, store.presets().filter((p) => p.name !== name));
  },
  history() {
    const h = read(KEYS.history, []);
    return Array.isArray(h) ? h : [];
  },
  addHistory(entry) {
    const h = [entry, ...store.history()].slice(0, HISTORY_LIMIT);
    return write(KEYS.history, h);
  },
  clearHistory() {
    return write(KEYS.history, []);
  },
  last() {
    return read(KEYS.last, null);
  },
  saveLast(config) {
    return write(KEYS.last, config);
  },
  // v0.3.0: device profiles the user added or edited, measurements, the
  // current characterisation plan and the measurement-mode settings.
  profiles() {
    const p = read(KEYS.profiles, []);
    return Array.isArray(p) ? p : [];
  },
  saveProfiles(list) {
    return write(KEYS.profiles, list);
  },
  measurements() {
    const m = read(KEYS.measurements, []);
    return Array.isArray(m) ? m : [];
  },
  saveMeasurements(list) {
    return write(KEYS.measurements, list);
  },
  plan() {
    return read(KEYS.plan, null);
  },
  savePlan(p) {
    return p ? write(KEYS.plan, p) : (localStorage.removeItem(KEYS.plan), true);
  },
  measureConfig() {
    return read(KEYS.measure, null);
  },
  saveMeasureConfig(c) {
    return write(KEYS.measure, c);
  },
  knowledge() {
    const k = read(KEYS.knowledge, []);
    return Array.isArray(k) ? k : [];
  },
  saveKnowledge(list) {
    return write(KEYS.knowledge, list);
  },
  clearAll() {
    Object.values(KEYS).forEach((k) => localStorage.removeItem(k));
  },
};
