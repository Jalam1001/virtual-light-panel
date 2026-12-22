// Local persistence: presets, session history and settings live in this
// browser's localStorage only. Nothing leaves the device.

const KEYS = { presets: 'vlp.presets.v1', history: 'vlp.history.v1', settings: 'vlp.settings.v1', last: 'vlp.last.v1' };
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
  clearAll() {
    Object.values(KEYS).forEach((k) => localStorage.removeItem(k));
  },
};
