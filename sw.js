/* ExamPro service worker: offline cache for the hub and all HTML study pages.
   Bump CACHE_VERSION to force every device to re-download everything. */
const CACHE_VERSION = 'v3';
const CACHE = 'exampro-' + CACHE_VERSION;

const CORE = ['./', 'index.html', 'exams.json', 'manifest.json'];
// External files some pages need (cached so they still render offline)
const EXTRA = ['https://cdn.tailwindcss.com'];
const CROSS_ORIGIN_OK = ['cdn.tailwindcss.com', 'fonts.googleapis.com', 'fonts.gstatic.com'];

async function precache() {
  const cache = await caches.open(CACHE);

  // Core files first (fresh from network, bypassing the HTTP cache)
  await Promise.allSettled(CORE.map(async u => {
    const res = await fetch(new Request(u, { cache: 'reload' }));
    if (res.ok) await cache.put(u, res);
  }));

  // Every HTML resource listed in exams.json (PDFs / external links skipped)
  try {
    const res = await fetch('exams.json', { cache: 'reload' });
    const data = await res.json();
    const urls = new Set();
    (data.exams || []).forEach(exam => {
      const lists = [];
      (exam.sections || []).forEach(s => {
        lists.push(s.resources || []);
        // routine slots may also carry links in future
      });
      lists.push(exam.resources || []);
      lists.flat().flatMap(r => (r && r.items) || [r]).forEach(r => {
        if (r && r.type === 'html' && r.url) urls.add(r.url);
      });
    });
    await Promise.allSettled([...urls].map(async u => {
      const res = await fetch(new Request(u, { cache: 'reload' }));
      if (res.ok) await cache.put(u, res);
    }));
  } catch (_) { /* offline during install: runtime caching will fill in later */ }

  await Promise.allSettled(EXTRA.map(async u => {
    const res = await fetch(new Request(u, { mode: 'no-cors' }));
    await cache.put(u, res);
  }));
}

self.addEventListener('install', e => {
  e.waitUntil(precache().then(() => self.skipWaiting()));
});

self.addEventListener('activate', e => {
  e.waitUntil((async () => {
    const keys = await caches.keys();
    await Promise.all(keys.filter(k => k.startsWith('exampro-') && k !== CACHE).map(k => caches.delete(k)));
    await self.clients.claim();
  })());
});

// Stale-while-revalidate: answer from cache instantly, refresh in the background.
self.addEventListener('fetch', e => {
  const req = e.request;
  if (req.method !== 'GET') return;

  const url = new URL(req.url);
  const sameOrigin = url.origin === self.location.origin;
  if (!sameOrigin && !CROSS_ORIGIN_OK.includes(url.hostname)) return;
  if (sameOrigin && url.pathname.toLowerCase().endsWith('.pdf')) return;
  if (req.headers.has('range')) return;

  e.respondWith((async () => {
    const cache = await caches.open(CACHE);
    const cached = await cache.match(req, { ignoreSearch: sameOrigin });

    const network = fetch(sameOrigin ? new Request(req, { cache: 'no-cache' }) : req).then(res => {
      if (res && (res.ok || res.type === 'opaque')) cache.put(req, res.clone());
      return res;
    }).catch(() => null);

    if (cached) {
      e.waitUntil(network);
      return cached;
    }
    const res = await network;
    if (res) return res;
    if (req.mode === 'navigate') {
      const home = await cache.match('index.html');
      if (home) return home;
    }
    return new Response('Offline and not cached yet.', { status: 503, headers: { 'Content-Type': 'text/plain' } });
  })());
});
