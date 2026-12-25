const prefix = 'dtk-schedule-shell-';
const cacheName = `${prefix}__VERSION__`;
const shell = self.APP_SHELL;
const shellURLs = new Set(shell.map(path => new URL(path, self.registration.scope).href));
const teacherCache = 'dtk-schedule-teachers-v1';

self.addEventListener('install', event => {
  event.waitUntil(caches.open(cacheName).then(cache => cache.addAll(shell)));
});

self.addEventListener('activate', event => {
  event.waitUntil(caches.keys().then(keys => Promise.all(keys
    .filter(key => key.startsWith(prefix) && key !== cacheName)
    .map(key => caches.delete(key)))).then(() => self.clients.claim()));
});

self.addEventListener('fetch', event => {
  if (event.request.method !== 'GET' || new URL(event.request.url).origin !== self.location.origin) return;
  const path = event.request.url.slice(self.registration.scope.length);
  if (event.request.mode === 'navigate') {
    event.respondWith(caches.open(cacheName).then(async cache => (await cache.match('./')) ?? fetch(event.request)));
  } else if (shellURLs.has(event.request.url)) {
    event.respondWith(caches.open(cacheName).then(async cache => (await cache.match(event.request)) ?? fetch(event.request)));
  } else if (event.request.url.startsWith(self.registration.scope) &&
      /^(teachers\.json|teacher-days\/\d{4}-\d{2}-\d{2}\.json)$/.test(path)) {
    event.respondWith(caches.open(teacherCache).then(async cache => {
      try {
        const response = await fetch(event.request);
        if (response.ok) await cache.put(event.request, response.clone());
        return response;
      } catch {
        return (await cache.match(event.request)) ?? Response.error();
      }
    }));
  }
});
