// Lux Meter recordings in IndexedDB (this browser only) and its settings in
// localStorage, kept apart from the rest of the app's stored data.
const DB = "vlp-lux-meter", STORE = "recordings";
let dbp = null;
function db() {
  if (!dbp) dbp = new Promise((res, rej) => {
    const r = indexedDB.open(DB, 1);
    r.onupgradeneeded = () => r.result.createObjectStore(STORE, { keyPath: "id" });
    r.onsuccess = () => res(r.result);
    r.onerror = () => rej(r.error);
  });
  return dbp;
}
async function tx(mode, fn) {
  const d = await db();
  return new Promise((res, rej) => {
    const t = d.transaction(STORE, mode);
    const out = fn(t.objectStore(STORE));
    t.oncomplete = () => res(out && "result" in out ? out.result : undefined);
    t.onerror = () => rej(t.error);
    t.onabort = () => rej(t.error || new Error("aborted"));
  });
}
export const saveRecording = (rec) => tx("readwrite", (s) => s.put(rec));
export const deleteRecording = (id) => tx("readwrite", (s) => s.delete(id));
export const clearRecordings = () => tx("readwrite", (s) => s.clear());
export const allRecordings = async () => ((await tx("readonly", (s) => s.getAll())) || []).sort((a, b) => b.started - a.started);

const KEY = "vlp.lux.settings.v1";
export const DEFAULTS = { intervalMs: 1000, save: true, wake: true, factor: 1.0, source: null, camConstant: null };
export function loadSettings() {
  try { return { ...DEFAULTS, ...JSON.parse(localStorage.getItem(KEY) || "{}") }; } catch { return { ...DEFAULTS }; }
}
export function saveSettings(s) { try { localStorage.setItem(KEY, JSON.stringify(s)); } catch { /* storage off */ } }
