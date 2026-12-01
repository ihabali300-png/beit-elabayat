/* بيت العبايات: network-first for own files (updates show on refresh), cache fallback offline. */
const CACHE = 'abayat-v20';
self.addEventListener('install', e => { self.skipWaiting(); e.waitUntil(caches.open(CACHE).then(c => c.addAll(['./', 'index.html', 'manifest.json', 'icon-192.png', 'icon-512.png']).catch(() => {}))); });
self.addEventListener('activate', e => e.waitUntil(caches.keys().then(ks => Promise.all(ks.filter(k => k !== CACHE).map(k => caches.delete(k)))).then(() => self.clients.claim())));
self.addEventListener('fetch', e => {
  const req = e.request; if (req.method !== 'GET') return;
  const u = new URL(req.url);
  if (u.hostname.includes('script.google')) return;
  const same = u.origin === location.origin;
  e.respondWith(fetch(same ? new Request(req, { cache: 'no-cache' }) : req).then(res => { if (res && (res.ok || res.type === 'opaque') && !u.pathname.endsWith('version.json')) { const cp = res.clone(); caches.open(CACHE).then(c => c.put(req, cp)); } return res; })
    .catch(() => caches.match(req, { ignoreSearch: true })));
});
