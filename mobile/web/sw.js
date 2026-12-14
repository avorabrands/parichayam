// Minimal service worker so browsers treat the site as an installable app.
// It caches nothing on purpose: menu, prices and orders always come fresh from the server.
self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', (e) => e.waitUntil(self.clients.claim()));
self.addEventListener('fetch', () => {});
