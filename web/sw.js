// Offline support. Every file the app needs is stored on install; the page
// and version.json are fetched from the network first when online so an
// update is seen, and everything falls back to the stored copy offline.
const VERSION = '0.6.0';
const CACHE = `vlp-${VERSION}`;
const FILES = [
  './',
  'index.html',
  'css/app.css',
  'js/app.js',
  'js/core.js',
  'js/store.js',
  'js/model.js',
  'js/charts.js',
  'js/calibration.js',
  'js/estimate.js',
  'js/knowledge.js',
  'js/kbui.js',
  'js/luxmeter.js',
  'js/lux/luxcore.js',
  'js/lux/csv.js',
  'js/lux/samples.js',
  'js/lux/graph.js',
  'js/lux/sensor.js',
  'js/lux/camera.js',
  'js/lux/store.js',
  'data/sci/schemas/knowledge/spec.json',
  'data/sci/schemas/knowledge/messages.json',
  'data/sci/knowledge/library.json',
  'data/sci/knowledge/datasets/light-biology.json',
  'data/sci/templates/dataset.template.json',
  'data/sci/templates/patch.template.json',
  'data/sci/templates/publications.template.json',
  'data/sci/templates/researchers.template.json',
  'data/sci/templates/targets.template.json',
  'data/sci/templates/mechanisms.template.json',
  'data/sci/templates/objectives.template.json',
  'data/sci/templates/conditions.template.json',
  'data/sci/templates/effects.template.json',
  'data/sci/templates/protocols.template.json',
  'data/sci/templates/recommendations.template.json',
  'data/sci/templates/contraindications.template.json',
  'data/sci/templates/hardware.template.json',
  'data/fixtures/knowledge.synthetic.json',
  'data/fixtures/devices.synthetic.json',
  'core/vlp_core.wasm',
  'data/devices.json',
  'data/sci/schemas/calc-status.json',
  'data/fixtures/measurements.synthetic.json',
  'manifest.webmanifest',
  'version.json',
  'icons/icon.svg',
  'icons/icon-192.png',
  'icons/icon-512.png',
];

self.addEventListener('install', (e) => {
  e.waitUntil(caches.open(CACHE).then((c) => c.addAll(FILES.map((f) => new Request(f, { cache: 'reload' })))).then(() => self.skipWaiting()));
});

self.addEventListener('activate', (e) => {
  e.waitUntil(caches.keys().then((keys) => Promise.all(keys.filter((k) => k !== CACHE).map((k) => caches.delete(k)))).then(() => self.clients.claim()));
});

self.addEventListener('fetch', (e) => {
  const req = e.request;
  if (req.method !== 'GET' || new URL(req.url).origin !== self.location.origin) return;
  const url = new URL(req.url);
  // v0.6.0: the front page (home/) is its own page; only the app's own page is stored as index.html.
  const root = new URL('./', self.registration.scope).pathname;
  const appPage = url.pathname === root || url.pathname === `${root}index.html`;
  const nav = req.mode === 'navigate';
  if (nav && !appPage) {
    e.respondWith(fetch(req).then((res) => {
      if (res.ok) { const copy = res.clone(); caches.open(CACHE).then((c) => c.put(req, copy)); }
      return res;
    }).catch(() => caches.match(req, { ignoreSearch: true })));
    return;
  }
  const networkFirst = nav || url.pathname.endsWith('/version.json') || url.pathname.endsWith('/index.html');
  if (networkFirst) {
    e.respondWith(
      fetch(req).then((res) => {
        if (res.ok) {
          const copy = res.clone();
          caches.open(CACHE).then((c) => c.put(nav ? 'index.html' : req, copy));
        }
        return res;
      }).catch(() => caches.match(nav ? 'index.html' : req, { ignoreSearch: true })),
    );
    return;
  }
  e.respondWith(caches.match(req, { ignoreSearch: true }).then((hit) => hit || fetch(req)));
});
