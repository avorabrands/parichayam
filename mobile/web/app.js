// Parichayam Restaurant — ordering web app (for iPhone and any browser).
// Uses the same Firebase backend as the Android app: menu and settings from Firestore,
// prices/orders through Cloud Functions (the server re-prices every order).
import { initializeApp } from 'https://www.gstatic.com/firebasejs/13.5.0/firebase-app.js';
import {
  getAuth, onAuthStateChanged, RecaptchaVerifier, signInWithPhoneNumber, GoogleAuthProvider, signInWithPopup, signOut,
} from 'https://www.gstatic.com/firebasejs/13.5.0/firebase-auth.js';
import {
  getFirestore, collection, doc, onSnapshot, query, orderBy, where, limit, setDoc, addDoc, deleteDoc, getDoc, serverTimestamp,
} from 'https://www.gstatic.com/firebasejs/13.5.0/firebase-firestore.js';
import { getFunctions, httpsCallable } from 'https://www.gstatic.com/firebasejs/13.5.0/firebase-functions.js';
import { firebaseConfig } from './firebase-config.js';

const app = initializeApp(firebaseConfig);
const auth = getAuth(app);
const db = getFirestore(app);
const fns = getFunctions(app, 'asia-south1');
const call = (name, data) => httpsCallable(fns, name)(data).then((r) => r.data);

const R = {
  address: 'Angallu, Near MITS College, Madanapalle, Andhra Pradesh',
  phone1: '9347209229', phone2: '6281665773', whatsapp: '919347209229',
};
const GROUPS = [
  ['cb', 'Combos & Meal Deals'], ['nvb', 'Non-Veg Biryani'], ['vb', 'Veg Biryani'], ['sc', 'Snacks Combo'], ['st', 'Non-Veg Starters'], ['vst', 'Veg Starters'],
  ['nvn', 'Non-Veg Noodles'], ['vn', 'Veg Noodles'], ['ff', 'Fast Food'], ['fr', 'Fried Rice'], ['sp', 'Soups'],
  ['rm', 'Regular Milkshakes'], ['dm', 'Double Milkshakes'], ['ds', 'Desserts'], ['bv', 'Beverages'],
];
const STATUS = {
  AWAITING_PAYMENT: 'Waiting for payment', PLACED: 'Order placed', CONFIRMED: 'Confirmed', PREPARING: 'Preparing',
  READY: 'Ready for pickup', OUT_FOR_DELIVERY: 'Out for delivery', COMPLETED: 'Completed', CANCELLED: 'Cancelled',
};

// ------------------------------------------------------------------ state
const S = {
  menu: null, settings: {}, user: undefined, profile: null, profileLoaded: false, addresses: [], orders: null,
  filter: 'all', search: '', best: false, sort: 'rec', quote: null, quoteKey: '', placing: false, coupons: [],
  banners: [
    { title: 'Born to Biryani', subtitle: 'Dum cooked to perfection · Free delivery across Angallu', image: '/app/brand-hero.jpg', action: 'menu' },
    { title: 'Book a party or table', subtitle: 'Private party hall · Garden dining', image: '/app/brand-spread.jpg', action: 'booking' },
  ],
};
// Banner photos chosen in the Android app may point at files bundled in the app: use the website's copies.
const webImg = (u) => String(u || '').replace('file:///android_asset/menu/', '/app/menu/')
  .replace('file:///android_asset/brand/hero.jpg', '/app/brand-hero.jpg').replace('file:///android_asset/brand/spread.png', '/app/brand-spread.jpg');
const store = {
  get(k, d) { try { return JSON.parse(localStorage.getItem('pc.' + k)) ?? d; } catch { return d; } },
  set(k, v) { localStorage.setItem('pc.' + k, JSON.stringify(v)); },
};
let cart = store.get('cart', []); // [{id, qty, note}]
let checkout = store.get('checkout', { type: 'DELIVERY', addressId: null, pickup: 'ASAP', coupon: '', instructions: '' });
const saveCart = () => { store.set('cart', cart); renderChrome(); };
const saveCheckout = () => store.set('checkout', checkout);

// ------------------------------------------------------------------ helpers
const $ = (s, el = document) => el.querySelector(s);
const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const rs = (n) => '₹' + Number(n || 0).toLocaleString('en-IN');
const view = () => $('#view');
const ms = (t) => (t && typeof t.toMillis === 'function' ? t.toMillis() : Number(t) || 0);
const fmtTime = (t) => new Date(ms(t)).toLocaleString('en-IN', { day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit' });
const time12 = (hhmm) => { const [h, m] = String(hhmm).split(':').map(Number); return `${((h + 11) % 12) + 1}:${String(m).padStart(2, '0')} ${h < 12 ? 'AM' : 'PM'}`; };
const normMobile = (v) => { let d = String(v || '').replace(/\D/g, ''); if (d.length === 12 && d.startsWith('91')) d = d.slice(2); if (d.length === 11 && d.startsWith('0')) d = d.slice(1); return /^[6-9]\d{9}$/.test(d) ? d : null; };
const imgOf = (it) => it.imageUrl || `/app/menu/${it.id}.jpg`;
const item = (id) => (S.menu || []).find((m) => m.id === id);
const cartCount = () => cart.reduce((n, l) => n + l.qty, 0);
const cartSubtotal = () => cart.reduce((n, l) => n + (item(l.id)?.price || 0) * l.qty, 0);
const contactPhone = () => (auth.currentUser?.phoneNumber ? auth.currentUser.phoneNumber.replace('+91', '') : S.profile?.mobile || '');
const needsProfile = () => !!S.user && S.profileLoaded && (!S.profile?.name || !contactPhone());

function toast(msg) {
  const t = $('#toast'); t.textContent = msg; t.hidden = false;
  clearTimeout(toast.t); toast.t = setTimeout(() => (t.hidden = true), 3200);
}
function errText(e) {
  const m = e?.message || String(e);
  if (/network|unavailable|failed to fetch/i.test(m)) return 'No internet connection. Please try again.';
  if (e?.code === 'auth/invalid-verification-code') return 'That code is not correct. Please check the SMS.';
  if (e?.code === 'auth/code-expired') return 'That code has expired. Send a new one.';
  if (e?.code === 'auth/too-many-requests') return 'Too many attempts. Please wait a few minutes and try again.';
  if (e?.code === 'auth/invalid-phone-number') return 'Enter a valid 10-digit mobile number.';
  if (e?.code === 'auth/popup-closed-by-user' || e?.code === 'auth/cancelled-popup-request') return 'Google sign-in was closed.';
  return m.replace(/^Firebase:\s*/, '').replace(/\s*\(.*\)\.?$/, '');
}
function isOpenNow() {
  const s = S.settings; if (!s.openTime || !s.closeTime) return true;
  const hm = (x) => { const [h, m] = x.split(':').map(Number); return h * 60 + m; };
  const ist = new Date(Date.now() + 330 * 60000); const now = ist.getUTCHours() * 60 + ist.getUTCMinutes();
  const o = hm(s.openTime), c = hm(s.closeTime);
  return o <= c ? now >= o && now < c : now >= o || now < c;
}

// ------------------------------------------------------------------ data
onSnapshot(query(collection(db, 'menu_items'), orderBy('sortOrder')), (s) => {
  S.menu = s.docs.map((d) => ({ id: d.id, ...d.data() })).filter((m) => m.name);
  cart = cart.filter((l) => item(l.id)); saveCart(); route();
}, () => { S.menu = []; route(); });
onSnapshot(query(collection(db, 'coupons'), where('public', '==', true), where('active', '==', true)), (s) => {
  const now = Date.now();
  S.coupons = s.docs.map((d) => ({ code: d.id, ...d.data() })).filter((c) => !c.expiresAt || ms(c.expiresAt) > now);
  if (['home', 'menu'].includes(cur.name)) route();
}, () => {});
onSnapshot(doc(db, 'app_settings', 'home'), (s) => {
  const list = (s.data()?.banners || []).filter((b) => b && b.title).map((b) => ({ ...b, image: webImg(b.image) || '/app/brand-hero.jpg' }));
  if (list.length) S.banners = list;
  if (['home', 'menu'].includes(cur.name)) route();
}, () => {});
onSnapshot(doc(db, 'app_settings', 'delivery'), (s) => { S.settings = s.data() || {}; if (['home', 'menu', 'cart'].includes(cur.name)) route(); });

let unsubs = [];
onAuthStateChanged(auth, (u) => {
  unsubs.forEach((f) => f()); unsubs = [];
  S.user = u; S.profile = null; S.profileLoaded = false; S.addresses = []; S.orders = null;
  if (u) {
    unsubs.push(onSnapshot(doc(db, 'users', u.uid), { includeMetadataChanges: true }, (s) => {
      if (!s.exists() && s.metadata.fromCache) return; // wait for the server before saying "no profile"
      S.profile = s.exists() ? s.data() : null; S.profileLoaded = true; route();
    }));
    unsubs.push(onSnapshot(collection(db, 'users', u.uid, 'addresses'), (s) => {
      S.addresses = s.docs.map((d) => ({ id: d.id, ...d.data() })); if (['cart', 'profile', 'addresses'].includes(cur.name)) route();
    }));
    unsubs.push(onSnapshot(query(collection(db, 'orders'), where('userId', '==', u.uid), orderBy('createdAt', 'desc'), limit(30)), (s) => {
      S.orders = s.docs.map((d) => ({ id: d.id, ...d.data() })).filter((o) => o.status !== 'AWAITING_PAYMENT');
      if (['orders', 'order', 'home'].includes(cur.name)) route();
    }, () => { S.orders = []; route(); }));
  }
  route();
});

// ------------------------------------------------------------------ router
let cur = { name: 'home', arg: null };
function parse() {
  const [, name = '', arg = null] = (location.hash || '#/').split('/');
  return { name: name || 'home', arg: arg && decodeURIComponent(arg) };
}
window.addEventListener('hashchange', () => { window.scrollTo(0, 0); route(); });
$('#back').addEventListener('click', () => (history.length > 1 ? history.back() : (location.hash = '#/')));

function route() {
  cur = parse();
  // A logged-in customer must finish their profile (name, and a mobile number for Google logins) before ordering.
  if (needsProfile() && !['profile-edit', 'login'].includes(cur.name)) { location.replace('#/profile-edit/required'); return; }
  const pages = { home: pMenu, menu: pMenu, cart: pCart, login: pLogin, orders: pOrders, order: pOrder, profile: pProfile, 'profile-edit': pProfileEdit, addresses: pAddresses, 'address-new': pAddressNew };
  if (cur.name !== 'order') stopTrack();
  // Wait for Firebase to restore the login before showing pages that need it (a direct link would otherwise bounce to login).
  if (S.user === undefined && ['profile-edit', 'addresses', 'address-new', 'order', 'login'].includes(cur.name)) { view().innerHTML = spinner(); renderChrome(); return; }
  view().classList.toggle('wide', ['home', 'menu'].includes(cur.name) || !pages[cur.name]);
  (pages[cur.name] || pMenu)();
  renderChrome();
}
function setTitle(title) {
  const t = $('#title'), back = $('#back');
  if (!title) {
    back.hidden = true;
    t.innerHTML = '<img src="/app/icon-192.png" alt="" width="34" height="34"><div><strong>Parichayam</strong><small>Restaurant · Angallu</small></div>';
  } else { back.hidden = false; t.innerHTML = `<h1>${esc(title)}</h1>`; }
}
function renderChrome() {
  const n = cartCount();
  const badge = $('#cart-badge'); badge.hidden = !n; badge.textContent = n;
  const tab = { home: 'home', menu: 'menu', cart: 'cart', orders: 'orders', order: 'orders', profile: 'profile', 'profile-edit': 'profile', addresses: 'profile', 'address-new': 'profile', login: 'profile' }[cur.name] || 'home';
  document.querySelectorAll('.tabs a').forEach((a) => a.classList.toggle('on', a.dataset.tab === tab));
  const bar = $('#cartbar');
  bar.hidden = !(n && ['home', 'menu'].includes(cur.name));
  $('#cartbar-count').textContent = `${n} item${n === 1 ? '' : 's'}`;
  $('#cartbar-total').textContent = rs(cartSubtotal());
}
const spinner = () => '<div class="spinner"></div>';

// ------------------------------------------------------------------ menu
function stepperHtml(id, qty, inline = false) {
  return `<div class="stepper${inline ? ' inline' : ''}"><button data-dec="${esc(id)}" aria-label="Remove one">−</button><span>${qty}</span><button data-inc="${esc(id)}" aria-label="Add one">+</button></div>`;
}
const ribbonOf = (it) => (it.chefFavourite ? "Chef's pick" : it.popular ? 'Bestseller' : '');
function addHtml(it) {
  const line = cart.find((l) => l.id === it.id);
  if (it.available === false) return '<button class="add" disabled>Sold out</button>';
  return line ? stepperHtml(it.id, line.qty) : `<button class="add" data-add="${esc(it.id)}">Add</button>`;
}
function itemHtml(it, cls = '') {
  const rib = ribbonOf(it);
  return `<div class="item${it.available === false ? ' off' : ''}${cls ? ' ' + cls : ''}">
    <div class="pic"><img loading="lazy" src="${esc(imgOf(it))}" alt="" onerror="this.style.visibility='hidden'">${rib ? `<span class="ribbon">${rib}</span>` : ''}</div>
    <div class="info"><h3><span class="veg${it.veg ? '' : ' nv'}" title="${it.veg ? 'Veg' : 'Non-veg'}"></span>${esc(it.name)}</h3>
      <p>${esc(it.description || it.offer || (GROUPS.find(([c]) => c === it.group) || [, ''])[1])}</p>
      ${it.offer && it.description ? `<div class="offer">${esc(it.offer)}</div>` : ''}
      <div class="foot"><span class="price">${rs(it.price)}</span>${addHtml(it)}</div></div></div>`;
}
const stripe = (title, sub = '', action = '') => `<div class="stripe"><h2>${title}</h2><i></i>${action}</div>${sub ? `<p class="stripe-sub">${sub}</p>` : ''}`;
function bindQty(root) {
  root.querySelectorAll('[data-add]').forEach((b) => b.addEventListener('click', () => { cart.push({ id: b.dataset.add, qty: 1, note: '' }); saveCart(); route(); }));
  root.querySelectorAll('[data-inc]').forEach((b) => b.addEventListener('click', () => { const l = cart.find((x) => x.id === b.dataset.inc); if (l && l.qty < 20) l.qty++; saveCart(); route(); }));
  root.querySelectorAll('[data-dec]').forEach((b) => b.addEventListener('click', () => {
    const l = cart.find((x) => x.id === b.dataset.dec); if (!l) return;
    l.qty--; if (l.qty <= 0) cart = cart.filter((x) => x !== l); saveCart(); route();
  }));
}
// ------------------------------------------------------------------ add to home screen
// Chrome/Edge on Android and computers offer a one-tap install (beforeinstallprompt). iPhone browsers don't,
// so there we show the Share › Add to Home Screen steps. Hidden once the site runs from the Home Screen.
let installEvt = null;
window.addEventListener('beforeinstallprompt', (e) => { e.preventDefault(); installEvt = e; if (['home', 'profile'].includes(cur.name)) route(); });
window.addEventListener('appinstalled', () => { installEvt = null; store.set('installed', true); toast('Parichayam is on your Home Screen'); route(); });
if ('serviceWorker' in navigator) navigator.serviceWorker.register('/app/sw.js', { scope: '/app/' }).catch(() => {});
const UA = navigator.userAgent;
const isIOS = /iphone|ipad|ipod/i.test(UA) || (navigator.platform === 'MacIntel' && navigator.maxTouchPoints > 1 && !/android/i.test(UA));
const isAndroid = /android/i.test(UA);
const isStandalone = () => window.navigator.standalone || matchMedia('(display-mode: standalone)').matches;
function installSteps() {
  if (isIOS) {
    const where = /CriOS|EdgiOS|FxiOS/.test(UA) ? 'the Share button <b>⬆︎</b> at the top right (next to the address bar)' : 'the Share button <b>⬆︎</b> at the bottom of Safari';
    return `Tap ${where}, scroll down and tap <b>Add to Home Screen</b>, then <b>Add</b>.`;
  }
  if (isAndroid) return 'Tap the <b>⋮</b> menu at the top right of Chrome, then <b>Add to Home screen</b> (or <b>Install app</b>), then <b>Install</b>.';
  return 'In Chrome or Edge, click the install icon at the right end of the address bar.';
}
function canOfferInstall() { return !isStandalone() && (installEvt || isIOS || isAndroid); }
function installHint() {
  if (!canOfferInstall()) return '';
  const hiddenAt = store.get('hideInstallAt', 0);
  if (Date.now() - hiddenAt < 3 * 86400000) return ''; // closed recently: show again after 3 days
  return `<div class="install" id="install"><img src="/app/icon-192.png" alt="" width="44" height="44">
    <div><b>Add Parichayam to your Home Screen</b><br><span class="small">Opens like an app, one tap to order.</span>
      ${installEvt ? '' : `<div class="small" style="margin-top:6px">${installSteps()}</div>`}</div>
    <button class="x" aria-label="Close">×</button>
    ${installEvt ? '<button class="btn" id="doinstall" style="grid-column:1/-1">Add to Home Screen</button>' : ''}</div>`;
}
async function doInstall() {
  if (!installEvt) return;
  installEvt.prompt();
  const r = await installEvt.userChoice.catch(() => null);
  if (r?.outcome === 'accepted') installEvt = null;
  route();
}
function bindInstall() {
  $('#install .x')?.addEventListener('click', () => { store.set('hideInstallAt', Date.now()); $('#install').remove(); });
  view().querySelectorAll('#doinstall, #doinstall2').forEach((b) => b.addEventListener('click', doInstall));
}
// Offer banners: swipe, or they move on by themselves every 5 seconds.
let bannerTimer = null;
function bindBanners() {
  clearInterval(bannerTimer);
  const el = $('#banners'); if (!el) return;
  const dots = [...view().querySelectorAll('.dots i')];
  const at = () => Math.round(el.scrollLeft / el.clientWidth);
  el.addEventListener('scroll', () => dots.forEach((d, i) => d.classList.toggle('on', i === at())), { passive: true });
  if (S.banners.length > 1) bannerTimer = setInterval(() => {
    if (!document.body.contains(el)) { clearInterval(bannerTimer); return; }
    el.scrollTo({ left: ((at() + 1) % S.banners.length) * el.clientWidth, behavior: 'smooth' });
  }, 5000);
  el.querySelectorAll('[data-b]').forEach((btn) => btn.addEventListener('click', () => {
    const a = S.banners[+btn.dataset.b]?.action || 'menu';
    if (a === 'booking') { location.href = `https://wa.me/${R.whatsapp}?text=${encodeURIComponent('Hi, I would like to book a table / party at Parichayam.')}`; return; }
    S.filter = a === 'combos' ? 'cb' : a.startsWith('cat/') ? a.slice(4) : 'all';
    location.hash = '#/menu';
  }));
}
// "Reorder": put a past order's dishes back in the cart (skipping any that are sold out now).
function reorder(o) {
  const lines = (o.items || []).filter((l) => { const m = item(l.id); return m && m.available !== false; });
  if (!lines.length) { toast('These dishes are not available right now'); return; }
  cart = lines.map((l) => ({ id: l.id, qty: Math.min(20, l.qty), note: l.note || '' }));
  saveCart();
  if (lines.length < (o.items || []).length) toast('Some dishes are sold out today and were left out');
  location.hash = '#/cart';
}
function bindReorder(root) {
  root.querySelectorAll('[data-reorder]').forEach((b) => b.addEventListener('click', (e) => {
    e.preventDefault(); e.stopPropagation();
    const o = (S.orders || []).find((x) => x.id === b.dataset.reorder) || (orderLive?.data?.id === b.dataset.reorder ? orderLive.data : null);
    if (o) reorder(o);
  }));
}
function pMenu() {
  setTitle(null);
  if (!S.menu) { view().innerHTML = spinner(); return; }
  const open = isOpenNow();
  const s = S.settings;
  const q = S.search.trim().toLowerCase();
  const list = S.menu.filter((m) => (S.filter === 'all' || (S.filter === 'veg' ? m.veg : S.filter === 'nonveg' ? !m.veg : m.group === S.filter))
    && (!q || m.name.toLowerCase().includes(q)) && (!S.best || m.popular || m.chefFavourite));
  if (S.sort === 'low') list.sort((a, b) => a.price - b.price);
  if (S.sort === 'high') list.sort((a, b) => b.price - a.price);
  // Veg / non-veg mark for a category when all its dishes are one kind.
  const dietOf = (code) => { const l = S.menu.filter((m) => m.group === code); return !l.length ? '' : l.every((m) => m.veg) ? 'v' : l.every((m) => !m.veg) ? 'n' : ''; };
  const mark = (d) => (d ? `<span class="veg${d === 'n' ? ' nv' : ''}"></span>` : '');
  const groups = GROUPS.map(([code, label]) => [label, list.filter((m) => m.group === code)]).filter(([, l]) => l.length);
  const others = list.filter((m) => !GROUPS.some(([c]) => c === m.group));
  if (others.length) groups.push(['More', others]);
  const combos = S.menu.filter((m) => m.group === 'cb');
  // Home tab: offers, tiles, deals and photo rows. Menu tab: search, filters and the full list.
  const home = cur.name !== 'menu';
  const last = (S.orders || []).find((o) => o.status === 'COMPLETED');
  const pic = (id) => imgOf(item(id) || { id });
  // One tile per category that has dishes (cut-out pictures where we have them), plus Pure Veg and Full Menu.
  const SHORT = { cb: 'Combos', rm: 'Milkshakes', dm: 'Double Shakes' };
  const CUT = ['nvb', 'vb', 'st', 'vst', 'nvn', 'vn', 'ff', 'rm', 'dm', 'veg', 'all'];
  const tileImg = (code, list) => (CUT.includes(code) ? `/app/tile-${code}.png?v=3` : imgOf(list.find((m) => m.imageUrl) || list[0]));
  const tiles = GROUPS.map(([c, l]) => [SHORT[c] || l, S.menu.filter((m) => m.group === c), c]).filter(([, l]) => l.length)
    .map(([label, l, c]) => [label, tileImg(c, l), c]);
  if (S.menu.some((m) => m.veg)) tiles.push(['Pure Veg', tileImg('veg', S.menu.filter((m) => m.veg)), 'veg']);
  tiles.push(['Full Menu', tileImg('all', S.menu), 'all']);
  const avail = S.menu.filter((m) => m.available !== false);
  const biry = avail.filter((m) => ['nvb', 'vb'].includes(m.group) && m.popular);
  const rows = [
    ['Combo cravings', 'All your favourites, together', combos, 'cb'],
    ['Biryani bestsellers', 'Slow dum-cooked, loved across Angallu', biry.length ? biry : avail.filter((m) => m.group === 'nvb').slice(0, 6), 'nvb'],
    ["Chef's favourites", 'Picked by our kitchen', avail.filter((m) => m.chefFavourite && !biry.includes(m)), 'all'],
    ['Fast food favourites', 'Fried rice, schezwan rice and more', avail.filter((m) => m.group === 'ff').slice(0, 8), 'ff'],
    ['Starters to share', 'Hot, spicy and made to order', avail.filter((m) => ['st', 'vst'].includes(m.group)).sort((a, b) => (b.popular ? 1 : 0) - (a.popular ? 1 : 0)).slice(0, 8), 'st'],
    ['Noodles corner', 'Hakka, schezwan and more', avail.filter((m) => ['nvn', 'vn'].includes(m.group)).slice(0, 8), 'nvn'],
    ['Sip &amp; chill', 'Thick shakes to finish', avail.filter((m) => ['rm', 'dm'].includes(m.group)).sort((a, b) => (b.popular ? 1 : 0) - (a.popular ? 1 : 0)).slice(0, 8), 'rm'],
  ].filter(([, , l]) => l.length);
  const diet = [['all', 'All', ''], ['veg', 'Veg only', 'v'], ['nonveg', 'Non-veg only', 'n']];
  const cats = GROUPS.filter(([c]) => S.menu.some((m) => m.group === c));
  // "Open now" line + search: pinned under the header on Home and Menu (on Menu the filters and tabs are pinned with them).
  const searchHtml = `<div class="status"><span class="dot${open ? '' : ' closed'}"></span>${open ? `Open now${s.closeTime ? ' · till ' + time12(s.closeTime) : ''}` : `Closed now${s.openTime ? ' · opens ' + time12(s.openTime) : ''}`}</div>
    <input class="search" id="search" type="search" placeholder="Search biryani, lollipop, oreo…" value="${esc(home ? '' : S.search)}">`;
  view().innerHTML = `${installHint()}
    ${home ? `<div class="stickybar">${searchHtml}</div>${stripe("Today's offers")}
    <div class="banners" id="banners">${S.banners.map((b, i) => `<button class="banner" data-b="${i}" style="background-image:url('${esc(b.image)}')">
      <div><h2>${esc(b.title)}</h2>${b.subtitle ? `<p>${esc(b.subtitle)}</p>` : ''}<span class="pill">${b.action === 'booking' ? 'Book now' : 'Order now'}</span></div></button>`).join('')}</div>
    ${S.banners.length > 1 ? `<div class="dots">${S.banners.map((_, i) => `<i class="${i ? '' : 'on'}"></i>`).join('')}</div>` : ''}
    ${stripe("What's your craving?")}
    <div class="tiles">${tiles.map(([label, img, f], i) => `<button class="tile t${i % 7}${i < 2 ? ' big' : ''}${i >= 2 && i === tiles.length - 1 && (tiles.length - 2) % 3 === 1 ? ' full' : ''}" data-f="${f}" data-jump="1">${f === 'veg' ? mark('v') : mark(dietOf(f))}<b>${label}</b><img src="${esc(img)}" alt="" loading="lazy" onerror="this.style.visibility='hidden'"></button>`).join('')}</div>
    ${last ? `${stripe('Repeat the treat?')}<div class="repeat"><img src="${esc(pic(last.items?.[0]?.id))}" alt="" onerror="this.style.visibility='hidden'">
      <div><b>${esc(last.items?.[0]?.name || '')}${(last.items || []).length > 1 ? ` + ${last.items.length - 1} more` : ''}</b>
      <p>${esc((last.items || []).map((i) => `${i.name} × ${i.qty}`).join(', '))}</p>
      <div class="foot"><span>${rs(last.total)}</span><button class="btn gold" data-reorder="${esc(last.id)}">Reorder</button></div></div></div>` : ''}
    ${S.coupons.length ? `${stripe('Steal the deal')}<div class="hscroll">${S.coupons.map((c) => `<div class="deal">
      <div class="deal-top"><b>${c.type === 'FLAT' ? 'Save ' + rs(c.value) : esc(c.value) + '% off'}</b><span>${esc(c.code)}</span></div>
      <div class="deal-bot"><span class="muted small">${esc(c.description || (c.minOrder ? 'On orders above ' + rs(c.minOrder) : 'On any order'))}</span>
      ${checkout.coupon === c.code ? '<b class="ok">Applied ✓</b>' : `<button class="btn line" data-coupon="${esc(c.code)}">Apply</button>`}</div></div>`).join('')}</div>` : ''}
    ${rows.map(([t, sub, l, f]) => `${stripe(t, sub, `<button class="link" data-f="${f}" data-jump="1">See all</button>`)}<div class="hscroll">${l.map((m) => itemHtml(m, 'wide')).join('')}</div>`).join('')}
    <a class="btn line" href="#/menu" data-f="all" style="margin-top:22px">Browse full menu</a>` : `
    <div class="stickybar">${searchHtml}<div class="chips">${diet.map(([k, l, d]) => `<button class="chip${S.filter === k ? ' on' : ''}" data-f="${k}">${mark(d)}${l}</button>`).join('')}
      <button class="chip${S.best ? ' on' : ''}" id="best">★ Bestseller</button>
      <select class="chip" id="sort" aria-label="Sort"><option value="rec">Recommended</option><option value="low">Price: low to high</option><option value="high">Price: high to low</option></select></div>
    <div class="cattabs"><button class="${S.filter === 'all' ? 'on' : ''}" data-f="all">★ Recommended</button>${cats.map(([k, l]) => `<button class="${S.filter === k ? 'on' : ''}" data-f="${S.filter === k ? 'all' : k}">${mark(dietOf(k))}${l}</button>`).join('')}</div></div>
    ${S.sort !== 'rec' || q ? (list.length ? `<div class="grid">${list.map((m) => itemHtml(m)).join('')}</div>` : '<div class="empty">No dishes match your search.</div>')
      : groups.length ? groups.map(([label, l], i) => `<h2 class="group-title" id="g${i}">${esc(label)}</h2><div class="grid">${l.map((m) => itemHtml(m)).join('')}</div>`).join('') : '<div class="empty">No dishes match.</div>'}
    ${S.sort === 'rec' && !q && groups.length > 1 ? `<button class="menu-fab" id="menufab">☰ MENU</button>
      <div class="menu-pop" id="menupop" hidden>${groups.map(([label, l], i) => `<button data-g="${i}"><span>${esc(label)}</span><b>${l.length}</b></button>`).join('')}</div>` : ''}`}
    <p class="muted small" style="text-align:center;margin-top:24px">${esc(R.address)}<br>Call <a href="tel:${R.phone1}">${R.phone1}</a> · <a href="tel:${R.phone2}">${R.phone2}</a></p>`;
  const se = $('#search');
  se.addEventListener('input', () => {
    S.search = se.value; const pos = se.selectionStart;
    if (home) { S.filter = 'all'; location.hash = '#/menu'; return; }
    pMenu(); const n = $('#search'); n.focus(); n.setSelectionRange(pos, pos);
  });
  if (!home && S.search) { se.focus(); se.setSelectionRange(S.search.length, S.search.length); }
  view().querySelectorAll('[data-f]').forEach((b) => b.addEventListener('click', () => {
    S.filter = b.dataset.f;
    if (b.dataset.jump || cur.name !== 'menu') location.hash = '#/menu'; else pMenu();
  }));
  view().querySelectorAll('[data-coupon]').forEach((b) => b.addEventListener('click', () => {
    checkout.coupon = b.dataset.coupon; saveCheckout(); S.quote = null; S.quoteKey = '';
    toast(`Coupon ${b.dataset.coupon} will be applied at checkout`); pMenu();
  }));
  $('#best')?.addEventListener('click', () => { S.best = !S.best; pMenu(); });
  const so = $('#sort'); if (so) { so.value = S.sort; so.addEventListener('change', () => { S.sort = so.value; pMenu(); }); }
  // Floating MENU button: jump to a category heading.
  const pop = $('#menupop');
  $('#menufab')?.addEventListener('click', (e) => { e.stopPropagation(); pop.hidden = !pop.hidden; });
  pop?.querySelectorAll('[data-g]').forEach((b) => b.addEventListener('click', () => {
    pop.hidden = true; const h = $('#g' + b.dataset.g); if (h) window.scrollTo({ top: h.getBoundingClientRect().top + scrollY - ($('.stickybar')?.offsetHeight || 0) - ($('.top')?.offsetHeight || 60) - 8, behavior: 'smooth' });
  }));
  document.addEventListener('click', () => { if (pop) pop.hidden = true; }, { once: true });
  document.documentElement.style.setProperty('--hdr', ($('.top')?.offsetHeight || 60) + 'px');
  // Craving tiles: pictures drop in from above, one after another, when the grid scrolls into view.
  const tilesEl = $('.tiles');
  if (tilesEl) {
    tilesEl.querySelectorAll('.tile img').forEach((im, i) => im.style.setProperty('--d', `${i * 70}ms`));
    if ('IntersectionObserver' in window) {
      const io = new IntersectionObserver((es) => es.forEach((e) => { if (e.isIntersecting) { tilesEl.classList.add('drop'); io.disconnect(); } }), { threshold: 0.35 });
      io.observe(tilesEl);
    } else tilesEl.classList.add('drop');
  }
  bindBanners();
  bindReorder(view());
  bindInstall();
  bindQty(view());
}

// ------------------------------------------------------------------ cart & checkout
async function refreshQuote() {
  if (!cart.length) return;
  const addr = checkout.type === 'DELIVERY' ? S.addresses.find((a) => a.id === checkout.addressId) : null;
  const key = JSON.stringify([cart.map((l) => [l.id, l.qty]), checkout.type, checkout.coupon, addr && [addr.lat, addr.lng]]);
  if (key === S.quoteKey) return;
  S.quoteKey = key;
  try {
    const q = await call('quoteOrder', {
      items: cart.map((l) => ({ id: l.id, qty: l.qty })), orderType: checkout.type, couponCode: checkout.coupon || null,
      address: addr ? { label: addr.label, name: addr.name, phone: addr.phone, line: addr.line, hostel: addr.hostel || '', landmark: addr.landmark || '', lat: addr.lat ?? null, lng: addr.lng ?? null } : null,
    });
    if (S.quoteKey === key) { S.quote = q; if (cur.name === 'cart') pCart(); }
  } catch (e) { if (S.quoteKey === key) { S.quote = { error: errText(e) }; if (cur.name === 'cart') pCart(); } }
}
function pickupSlots() {
  const s = S.settings; const slots = [];
  const ist = new Date(Date.now() + 330 * 60000); let t = ist.getUTCHours() * 60 + ist.getUTCMinutes() + 45;
  t = Math.ceil(t / 30) * 30;
  const close = s.closeTime ? Number(s.closeTime.split(':')[0]) * 60 + Number(s.closeTime.split(':')[1]) : 23 * 60;
  for (; t <= close - 15 && slots.length < 12; t += 30) slots.push(`${String(Math.floor(t / 60) % 24).padStart(2, '0')}:${String(t % 60).padStart(2, '0')}`);
  return slots;
}
function pCart() {
  setTitle('Your cart');
  if (!cart.length) {
    view().innerHTML = `<div class="empty"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"><path d="M6 6h15l-2 8H8L6 3H3"/></svg><h2>Your cart is empty</h2><p>Add some biryani to get started.</p><a class="btn" href="#/menu">Browse the menu</a></div>`;
    return;
  }
  const s = S.settings;
  if (checkout.type === 'DELIVERY' && s.deliveryEnabled === false && s.takeawayEnabled !== false) checkout.type = 'TAKEAWAY';
  if (checkout.type === 'TAKEAWAY' && s.takeawayEnabled === false && s.deliveryEnabled !== false) checkout.type = 'DELIVERY';
  if (checkout.type === 'DELIVERY' && !S.addresses.find((a) => a.id === checkout.addressId)) checkout.addressId = S.addresses[0]?.id || null;
  saveCheckout();
  refreshQuote();
  const q = S.quote && !S.quote.error ? S.quote : null;
  const lines = cart.map((l) => { const it = item(l.id); return it ? `
    <div class="row"><div><span class="veg${it.veg ? '' : ' nv'}"></span> <b>${esc(it.name)}</b><div class="muted small">${rs(it.price)} each</div></div>
      <div style="text-align:right">${stepperHtml(l.id, l.qty, true)}<div class="small" style="margin-top:4px">${rs(it.price * l.qty)}</div></div></div>` : ''; }).join('');
  const addr = S.addresses.find((a) => a.id === checkout.addressId);
  const slots = pickupSlots();
  const open = isOpenNow();
  let block = '';
  if (!S.user) block = 'Log in to place your order.';
  else if (!open) block = `We're closed right now.${s.openTime ? ' Ordering opens at ' + time12(s.openTime) + '.' : ''}`;
  else if (checkout.type === 'DELIVERY' && !addr) block = 'Add a delivery address.';
  else if (checkout.type === 'DELIVERY' && addr && (addr.lat == null)) block = 'This address has no location. Add a new address with "Use my current location".';
  else if (q && q.unavailable?.length) block = `No longer available: ${q.unavailable.join(', ')}. Please remove it.`;
  else if (q && checkout.type === 'DELIVERY' && q.deliveryAvailable === false) block = q.deliveryMessage || 'Delivery is not available to this address. You can choose takeaway.';
  else if (q && checkout.type === 'DELIVERY' && q.minOrderShortfall > 0) block = `Add items worth ${rs(q.minOrderShortfall)} more for delivery.`;
  else if (s.codEnabled === false) block = 'Ordering on the website is paused right now. Please call us to order.';

  view().innerHTML = `
    <div class="card">${lines}
      <label class="field"><span>Cooking instructions (optional)</span><textarea id="instr" rows="2" maxlength="300" placeholder="Less spicy, extra raita…">${esc(checkout.instructions)}</textarea></label></div>
    <div class="seg">
      <button data-type="DELIVERY" class="${checkout.type === 'DELIVERY' ? 'on' : ''}" ${s.deliveryEnabled === false ? 'disabled' : ''}><strong>🛵 Delivery</strong><small>${s.deliveryEnabled === false ? 'Paused now' : 'Free across Angallu'}</small></button>
      <button data-type="TAKEAWAY" class="${checkout.type === 'TAKEAWAY' ? 'on' : ''}" ${s.takeawayEnabled === false ? 'disabled' : ''}><strong>🛍️ Takeaway</strong><small>${s.takeawayEnabled === false ? 'Paused now' : 'Pick up hot'}</small></button>
    </div>
    ${checkout.type === 'DELIVERY' ? `<div class="card"><h2>Deliver to</h2>
        ${S.user ? (S.addresses.length ? S.addresses.map((a) => `<button class="addr${a.id === checkout.addressId ? ' on' : ''}" data-addr="${esc(a.id)}"><span>📍</span><span class="grow"><b>${esc(a.label || 'Home')}</b><br><span class="small">${esc([a.hostel, a.line, a.landmark].filter(Boolean).join(', '))}</span></span></button>`).join('') : '<p class="muted">No saved address yet.</p>')
          + '<a class="link-btn" href="#/address-new/cart">+ Add new address</a>' : '<p class="muted">Log in to add your address.</p>'}</div>`
      : `<div class="card"><h2>Pickup</h2><p class="muted small">${esc(R.address)}</p>
        <div class="pills"><button class="pill${checkout.pickup === 'ASAP' ? ' on' : ''}" data-pick="ASAP">As soon as ready</button>${slots.map((t) => `<button class="pill${checkout.pickup === t ? ' on' : ''}" data-pick="${t}">${time12(t)}</button>`).join('')}</div>
        <p class="muted small" style="margin-bottom:0">At the counter, tell your name or the pickup code we show after you order.</p></div>`}
    <div class="card"><h2>Coupon</h2><div style="display:flex;gap:8px"><input type="text" id="coupon" placeholder="Enter code" value="${esc(checkout.coupon)}" autocapitalize="characters"><button class="btn line" style="width:auto;margin:0;padding:0 16px" id="apply">Apply</button></div>
      ${q && checkout.coupon ? (q.couponApplied ? `<p class="ok">Coupon ${esc(q.couponApplied)} applied.</p>` : `<p class="err">${esc(q.couponMessage || 'This coupon cannot be applied.')}</p>`) : ''}</div>
    <div class="card"><h2>Bill details</h2>
      <div class="row"><span>Item total</span><span>${rs(q ? q.subtotal : cartSubtotal())}</span></div>
      ${q && q.discount ? `<div class="row ok"><span>Coupon discount</span><span>− ${rs(q.discount)}</span></div>` : ''}
      ${checkout.type === 'DELIVERY' ? `<div class="row"><span>Delivery</span><span>${q ? (q.deliveryFee ? rs(q.deliveryFee) : 'Free') : '…'}</span></div>` : ''}
      <div class="row total"><span>To pay</span><span>${q ? rs(q.total) : '…'}</span></div>
      ${q?.etaMinutes ? `<p class="muted small">Estimated time: about ${q.etaMinutes} minutes</p>` : ''}
      ${S.quote?.error ? `<p class="err">${esc(S.quote.error)}</p>` : ''}</div>
    ${S.user ? `<div class="card"><h2>Your details</h2><p style="margin:0"><b>${esc(S.profile?.name || '')}</b> · +91 ${esc(contactPhone())}</p><a class="link-btn" href="#/profile-edit">Edit</a></div>
      <div class="card"><h2>Payment</h2><p style="margin:0">💵 ${checkout.type === 'DELIVERY' ? 'Cash / UPI on delivery' : 'Pay at pickup (cash or UPI)'}</p></div>` : ''}
    ${block ? `<p class="err" style="text-align:center">${esc(block)}</p>` : ''}
    ${S.user ? `<button class="btn" id="place" ${block || !q || S.placing ? 'disabled' : ''}>${S.placing ? 'Placing order…' : `Place order${q ? ' · ' + rs(q.total) : ''}`}</button>`
      : '<a class="btn" href="#/login/cart">Log in to order</a>'}`;

  bindQty(view());
  $('#instr').addEventListener('change', (e) => { checkout.instructions = e.target.value; saveCheckout(); });
  view().querySelectorAll('[data-type]').forEach((b) => b.addEventListener('click', () => { checkout.type = b.dataset.type; saveCheckout(); S.quote = null; pCart(); }));
  view().querySelectorAll('[data-addr]').forEach((b) => b.addEventListener('click', () => { checkout.addressId = b.dataset.addr; saveCheckout(); S.quote = null; pCart(); }));
  view().querySelectorAll('[data-pick]').forEach((b) => b.addEventListener('click', () => { checkout.pickup = b.dataset.pick; saveCheckout(); pCart(); }));
  $('#apply').addEventListener('click', () => { checkout.coupon = $('#coupon').value.trim().toUpperCase(); saveCheckout(); S.quote = null; S.quoteKey = ''; pCart(); });
  $('#place')?.addEventListener('click', placeOrder);
}
async function placeOrder() {
  if (S.placing) return;
  S.placing = true; pCart();
  const addr = checkout.type === 'DELIVERY' ? S.addresses.find((a) => a.id === checkout.addressId) : null;
  checkout.key = checkout.key || (crypto.randomUUID ? crypto.randomUUID() : String(Date.now()) + Math.random().toString(36).slice(2));
  saveCheckout();
  try {
    const r = await call('placeOrder', {
      items: cart.map((l) => ({ id: l.id, qty: l.qty, note: l.note || '' })),
      orderType: checkout.type, couponCode: checkout.coupon || null, instructions: checkout.instructions || '',
      customerName: S.profile?.name || '', phone: contactPhone(),
      address: addr ? { label: addr.label, name: addr.name, phone: addr.phone, line: addr.line, hostel: addr.hostel || '', landmark: addr.landmark || '', lat: addr.lat ?? null, lng: addr.lng ?? null } : null,
      pickupTime: checkout.type === 'TAKEAWAY' && checkout.pickup !== 'ASAP' ? checkout.pickup : null,
      paymentMethod: 'COD', idempotencyKey: checkout.key,
    });
    cart = []; saveCart();
    checkout.key = null; checkout.coupon = ''; checkout.instructions = ''; saveCheckout();
    S.quote = null; S.quoteKey = ''; S.placing = false;
    location.hash = `#/order/${encodeURIComponent(r.orderId)}`;
  } catch (e) { S.placing = false; toast(errText(e)); pCart(); }
}

// ------------------------------------------------------------------ login
let confirmation = null;
function pLogin() {
  setTitle('Log in');
  const next = cur.arg || 'profile';
  if (S.user && !needsProfile()) { location.replace(next === 'cart' ? '#/cart' : '#/profile'); return; }
  view().innerHTML = `
    <div class="card"><h2>Welcome to Parichayam</h2><p class="muted">Log in to order, track your food and save addresses.</p>
      <div id="step1"><label class="field"><span>Mobile number</span><div class="prefix"><b>+91</b><input type="tel" id="phone" inputmode="numeric" maxlength="10" placeholder="10-digit number" autocomplete="tel-national"></div></label>
        <button class="btn" id="send">Send OTP</button></div>
      <div id="step2" hidden><p>Enter the 6-digit code sent to <b id="sentto"></b></p>
        <input type="text" class="otp" id="code" inputmode="numeric" maxlength="6" autocomplete="one-time-code" placeholder="••••••">
        <button class="btn" id="verify">Verify &amp; continue</button><button class="link-btn" id="change">Change number</button></div>
      <p class="err" id="lerr"></p>
      <div class="or">or</div>
      <button class="btn line" id="google">Continue with Google</button>
      <p class="muted small">By continuing you agree to our <a href="/terms">Terms</a> and <a href="/privacy-policy">Privacy Policy</a>.
        This site is protected by reCAPTCHA and the Google <a href="https://policies.google.com/privacy" target="_blank" rel="noopener">Privacy Policy</a> and <a href="https://policies.google.com/terms" target="_blank" rel="noopener">Terms of Service</a> apply.</p></div>`;
  const err = (m) => ($('#lerr').textContent = m || '');
  $('#send').addEventListener('click', async () => {
    const n = normMobile($('#phone').value); if (!n) return err('Enter a valid 10-digit mobile number.');
    err(''); $('#send').disabled = true; $('#send').textContent = 'Sending…';
    try {
      window.recaptchaVerifier ??= new RecaptchaVerifier(auth, 'recaptcha', { size: 'invisible' });
      confirmation = await signInWithPhoneNumber(auth, '+91' + n, window.recaptchaVerifier);
      $('#step1').hidden = true; $('#step2').hidden = false; $('#sentto').textContent = '+91 ' + n; $('#code').focus();
    } catch (e) {
      err(errText(e)); $('#send').disabled = false; $('#send').textContent = 'Send OTP';
      try { window.recaptchaVerifier?.clear(); } catch { /* ignore */ } window.recaptchaVerifier = null;
    }
  });
  $('#verify').addEventListener('click', async () => {
    const c = $('#code').value.trim(); if (!/^\d{6}$/.test(c)) return err('Enter the 6-digit code.');
    $('#verify').disabled = true; err('');
    try { await confirmation.confirm(c); afterLogin(next); } catch (e) { err(errText(e)); $('#verify').disabled = false; }
  });
  $('#code').addEventListener('input', (e) => { if (e.target.value.length === 6) $('#verify').click(); });
  $('#change').addEventListener('click', () => { $('#step1').hidden = false; $('#step2').hidden = true; $('#send').disabled = false; $('#send').textContent = 'Send OTP'; });
  $('#google').addEventListener('click', async () => {
    err('');
    try { await signInWithPopup(auth, new GoogleAuthProvider()); afterLogin(next); } catch (e) { err(errText(e)); }
  });
}
function afterLogin(next) {
  const go = () => { if (!S.profileLoaded) return setTimeout(go, 150); location.replace(needsProfile() ? `#/profile-edit/required` : next === 'cart' ? '#/cart' : '#/profile'); };
  go();
}

// ------------------------------------------------------------------ profile
function pProfile() {
  setTitle(null);
  if (S.user === undefined) { view().innerHTML = spinner(); return; }
  if (!S.user) {
    view().innerHTML = `<div class="empty"><h2>Your profile</h2><p>Log in to see your orders, addresses and details.</p><a class="btn" href="#/login/profile">Log in</a></div>${installCard()}${contactCard()}`;
    bindInstall();
    return;
  }
  const p = S.profile || {};
  view().innerHTML = `
    <div class="card"><h2>${esc(p.name || 'Your profile')}</h2>
      <p style="margin:0">${contactPhone() ? '+91 ' + esc(contactPhone()) : '<span class="err">Add your mobile number</span>'}</p>
      ${p.email || S.user.email ? `<p class="muted small" style="margin:2px 0 0">${esc(p.email || S.user.email)}</p>` : ''}
      <a class="btn line" href="#/profile-edit">Edit profile</a></div>
    <div class="card"><a class="row" href="#/orders" style="text-decoration:none;color:inherit"><b>My orders</b><span>›</span></a>
      <a class="row" href="#/addresses" style="text-decoration:none;color:inherit"><b>Saved addresses</b><span>›</span></a></div>
    ${installCard()}
    ${contactCard()}
    <button class="btn danger" id="logout">Log out</button>`;
  bindInstall();
  $('#logout').addEventListener('click', async () => { if (confirm('Log out? Your cart stays on this phone.')) { await signOut(auth); location.hash = '#/'; } });
}
function installCard() {
  if (!canOfferInstall()) return '';
  return `<div class="card"><h2>📲 Add to Home Screen</h2><p class="muted small" style="margin:0">Keep Parichayam on your phone like an app.</p>
    ${installEvt ? '<button class="btn" id="doinstall2">Add to Home Screen</button>' : `<p class="small" style="margin-bottom:0">${installSteps()}</p>`}</div>`;
}
function contactCard() {
  return `<div class="card"><h2>Parichayam Restaurant</h2><p class="muted small">${esc(R.address)}<br>Open every day, 11 AM – 11 PM</p>
    <div class="row"><a href="tel:${R.phone1}">📞 ${R.phone1}</a><a href="tel:${R.phone2}">📞 ${R.phone2}</a></div>
    <a href="https://wa.me/${R.whatsapp}" target="_blank" rel="noopener">💬 WhatsApp us</a></div>`;
}
function pProfileEdit() {
  setTitle(cur.arg === 'required' ? 'Complete your profile' : 'Edit profile');
  if (!S.user) { location.replace('#/login/profile'); return; }
  if (!S.profileLoaded) { view().innerHTML = spinner(); return; }
  const p = S.profile || {};
  const verified = auth.currentUser.phoneNumber;
  view().innerHTML = `<div class="card">
    ${cur.arg === 'required' ? '<p class="muted">Please add your details so the restaurant and delivery partner can reach you.</p>' : ''}
    <label class="field"><span>Full name *</span><input type="text" id="pname" maxlength="60" value="${esc(p.name || auth.currentUser.displayName || '')}" autocomplete="name"></label>
    ${verified ? `<label class="field"><span>Mobile number (verified)</span><input type="text" value="${esc(verified)}" disabled></label>`
      : `<label class="field"><span>Mobile number *</span><div class="prefix"><b>+91</b><input type="tel" id="pmobile" maxlength="10" inputmode="numeric" value="${esc(p.mobile || '')}" autocomplete="tel-national"></div></label><p class="muted small" style="margin-top:-4px">Required, so the restaurant and delivery partner can call you.</p>`}
    <label class="field"><span>Email (optional)</span><input type="email" id="pemail" maxlength="120" value="${esc(p.email || auth.currentUser.email || '')}" autocomplete="email"></label>
    <p class="err" id="perr"></p><button class="btn" id="psave">Save</button></div>`;
  $('#psave').addEventListener('click', async () => {
    const name = $('#pname').value.trim(), email = $('#pemail').value.trim();
    const mobile = verified ? null : normMobile($('#pmobile').value);
    if (name.length < 2) return ($('#perr').textContent = 'Enter your name.');
    if (!verified && !mobile) return ($('#perr').textContent = 'Enter a valid 10-digit mobile number.');
    if (email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) return ($('#perr').textContent = 'Enter a valid email or leave it empty.');
    $('#psave').disabled = true;
    try {
      const ref = doc(db, 'users', S.user.uid);
      const data = { name, email, updatedAt: serverTimestamp() };
      if (mobile) data.mobile = mobile;
      if (verified) data.phone = verified;
      if (!(await getDoc(ref)).exists()) data.createdAt = serverTimestamp();
      await setDoc(ref, data, { merge: true });
      toast('Saved');
      location.replace(cur.arg === 'required' ? (cartCount() ? '#/cart' : '#/') : '#/profile');
    } catch (e) { $('#perr').textContent = errText(e); $('#psave').disabled = false; }
  });
}

// ------------------------------------------------------------------ maps
// Free OpenStreetMap tiles through Leaflet (no API key, no billing). Loaded on first use only.
const RLAT = 13.6318002, RLNG = 78.4823367;
let leafletP = null;
function leaflet() {
  if (window.L) return Promise.resolve(window.L);
  leafletP ??= new Promise((ok, fail) => {
    const css = document.createElement('link'); css.rel = 'stylesheet'; css.href = 'https://unpkg.com/leaflet@1.9.4/dist/leaflet.css';
    css.integrity = 'sha256-p4NxAoJBhIIN+hmNHrzRCf9tD/miZyoHS5obTRR9BMY='; css.crossOrigin = '';
    const js = document.createElement('script'); js.src = 'https://unpkg.com/leaflet@1.9.4/dist/leaflet.js';
    js.integrity = 'sha256-20nQCchB9co0qIjJZRGuk2/Z9VM+kNiyxNV1lvTlZBo='; js.crossOrigin = '';
    js.onload = () => ok(window.L); js.onerror = () => { leafletP = null; fail(new Error('Map could not load')); };
    document.head.append(css, js);
  });
  return leafletP;
}
function baseMap(L, el, center, zoom) {
  const map = L.map(el, { zoomControl: false, attributionControl: true }).setView(center, zoom);
  L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 19, attribution: '© OpenStreetMap' }).addTo(map);
  L.control.zoom({ position: 'bottomright' }).addTo(map);
  return map;
}
const pinIcon = (L, emoji, color) => L.divIcon({ className: 'pin', html: `<span style="background:${color}"><i>${emoji}</i></span>`, iconSize: [36, 36], iconAnchor: [18, 36] });
function decodePolyline(str) {
  const pts = []; let i = 0, lat = 0, lng = 0;
  while (i < str.length) {
    for (const k of [0, 1]) {
      let b, shift = 0, res = 0;
      do { b = str.charCodeAt(i++) - 63; res |= (b & 0x1f) << shift; shift += 5; } while (b >= 0x20);
      const d = res & 1 ? ~(res >> 1) : res >> 1; if (k) lng += d; else lat += d;
    }
    pts.push([lat / 1e5, lng / 1e5]);
  }
  return pts;
}
const kmFrom = (lat, lng) => Math.hypot((lat - RLAT) * 111, (lng - RLNG) * 111 * Math.cos(RLAT * Math.PI / 180));

// ------------------------------------------------------------------ addresses
function pAddresses() {
  setTitle('Saved addresses');
  if (!S.user) { location.replace('#/login/profile'); return; }
  view().innerHTML = `${S.addresses.length ? S.addresses.map((a) => `<div class="card"><b>${esc(a.label || 'Home')}</b><p class="small" style="margin:4px 0">${esc([a.hostel, a.line, a.landmark].filter(Boolean).join(', '))}</p>
      <p class="muted small" style="margin:0">${esc(a.name)} · ${esc(a.phone)}${a.lat == null ? ' · <span class="err">no location</span>' : ''}</p><button class="link-btn" style="color:var(--red)" data-del="${esc(a.id)}">Delete</button></div>`).join('')
    : '<div class="empty"><h2>No addresses yet</h2><p>Hostel, PG, home or work, for faster checkout.</p></div>'}
    <a class="btn" href="#/address-new/addresses">+ Add new address</a>`;
  view().querySelectorAll('[data-del]').forEach((b) => b.addEventListener('click', async () => {
    if (!confirm('Delete this address?')) return;
    try { await deleteDoc(doc(db, 'users', S.user.uid, 'addresses', b.dataset.del)); toast('Address deleted'); } catch (e) { toast(errText(e)); }
  }));
}
function pAddressNew() {
  setTitle('Add address');
  if (!S.user) { location.replace('#/login/cart'); return; }
  const back = cur.arg === 'cart' ? '#/cart' : '#/addresses';
  let loc = null;
  view().innerHTML = `<div class="card">
    <div class="map-pick"><div id="amap" class="map"></div><div class="center-pin">📍</div></div>
    <p class="muted small" style="margin:6px 0 0">Move the map so the pin is on your building.</p>
    <button class="btn line" id="locate">◎ Use my current location</button><p class="small" id="locmsg"></p>
    <div class="pills" id="labels">${['Home', 'Hostel', 'PG', 'Work'].map((l, i) => `<button class="pill${i === 0 ? ' on' : ''}" data-l="${l}">${l}</button>`).join('')}</div>
    <label class="field"><span>Hostel / building, room or house no. *</span><input type="text" id="ahostel" maxlength="120"></label>
    <label class="field"><span>Area / street *</span><input type="text" id="aline" maxlength="300"></label>
    <label class="field"><span>Landmark (optional)</span><input type="text" id="alandmark" maxlength="120"></label>
    <label class="field"><span>Receiver name *</span><input type="text" id="aname" maxlength="60" value="${esc(S.profile?.name || '')}"></label>
    <label class="field"><span>Receiver mobile *</span><div class="prefix"><b>+91</b><input type="tel" id="aphone" maxlength="10" inputmode="numeric" value="${esc(contactPhone())}"></div></label>
    <p class="err" id="aerr"></p><button class="btn" id="asave">Save address</button></div>`;
  let label = 'Home';
  view().querySelectorAll('[data-l]').forEach((b) => b.addEventListener('click', () => { label = b.dataset.l; view().querySelectorAll('[data-l]').forEach((x) => x.classList.toggle('on', x === b)); }));
  let pickMap = null;
  const showDistance = () => {
    if (!loc) return;
    const m = $('#locmsg'); if (!m) return;
    const km = kmFrom(loc.lat, loc.lng), max = S.settings.maxRadiusKm ?? 5;
    m.className = km > max ? 'err small' : 'ok small';
    m.textContent = `✓ Pin set (${km.toFixed(1)} km from Parichayam)` + (km > max ? `. This is outside our ${max} km delivery area; you can still choose takeaway.` : '');
  };
  leaflet().then((L) => {
    if (!$('#amap')) return;
    pickMap = baseMap(L, 'amap', [RLAT, RLNG], 15);
    pickMap.on('moveend', () => { if (!pickMap._userMoved) return; const c = pickMap.getCenter(); loc = { lat: c.lat, lng: c.lng }; showDistance(); });
    pickMap.on('dragstart zoomstart', () => { pickMap._userMoved = true; });
  }).catch(() => { $('#amap').outerHTML = '<p class="err small">The map could not load. Use "Use my current location" instead.</p>'; });
  $('#locate').addEventListener('click', () => {
    const m = $('#locmsg');
    if (!navigator.geolocation) { m.className = 'err small'; m.textContent = 'Location is not available in this browser.'; return; }
    m.className = 'muted small'; m.textContent = 'Finding your location…';
    navigator.geolocation.getCurrentPosition(async (p) => {
      loc = { lat: p.coords.latitude, lng: p.coords.longitude };
      if (pickMap) { pickMap._userMoved = true; pickMap.setView([loc.lat, loc.lng], 18); }
      showDistance();
    }, (e) => {
      m.className = 'err small';
      m.textContent = e.code === 1 ? 'Location permission is off. You can move the map to your building instead. To allow it: in Chrome tap the icon left of the address › Permissions › Location; on iPhone: Settings › Privacy & Security › Location Services › Safari Websites › While Using, then try again.' : 'Could not find your location. Move the map so the pin is on your building.';
    }, { enableHighAccuracy: true, timeout: 15000, maximumAge: 60000 });
  });
  $('#asave').addEventListener('click', async () => {
    const a = {
      label, hostel: $('#ahostel').value.trim(), line: $('#aline').value.trim(), landmark: $('#alandmark').value.trim(),
      name: $('#aname').value.trim(), phone: normMobile($('#aphone').value) || '', lat: loc?.lat ?? null, lng: loc?.lng ?? null,
    };
    const e = !loc ? 'Move the map to your building or tap "Use my current location".' : !a.hostel || !a.line ? 'Enter the building/room and area.' : a.name.length < 2 ? 'Enter the receiver name.' : !a.phone ? 'Enter a valid 10-digit mobile number.' : '';
    if (e) { $('#aerr').textContent = e; return; }
    $('#asave').disabled = true;
    try {
      const r = await addDoc(collection(db, 'users', S.user.uid, 'addresses'), a);
      checkout.addressId = r.id; checkout.type = 'DELIVERY'; saveCheckout(); S.quote = null;
      toast('Address saved'); location.replace(back);
    } catch (er) { $('#aerr').textContent = errText(er); $('#asave').disabled = false; }
  });
}

// ------------------------------------------------------------------ orders
function badge(o) {
  const cls = o.status === 'CANCELLED' ? ' red' : o.status === 'COMPLETED' ? '' : ' gold';
  const label = o.status === 'COMPLETED' ? (o.type === 'DELIVERY' ? 'Delivered' : 'Picked up') : STATUS[o.status] || o.status;
  return `<span class="badge-s${cls}">${esc(label)}</span>`;
}
function pOrders() {
  setTitle(null);
  if (S.user === undefined) { view().innerHTML = spinner(); return; }
  if (!S.user) { view().innerHTML = '<div class="empty"><h2>Your orders</h2><p>Log in to see and track your orders.</p><a class="btn" href="#/login/profile">Log in</a></div>'; return; }
  if (!S.orders) { view().innerHTML = spinner(); return; }
  if (!S.orders.length) { view().innerHTML = '<div class="empty"><h2>No orders yet</h2><p>Your orders will show up here.</p><a class="btn" href="#/menu">Order now</a></div>'; return; }
  view().innerHTML = `<h2 class="group-title" style="margin-top:4px">My orders</h2>` + S.orders.map((o) => `
    <a class="card order" href="#/order/${encodeURIComponent(o.id)}"><div class="row"><b>Order #${esc(o.number)}</b>${badge(o)}</div>
      <div class="muted small">${(o.items || []).map((i) => `${esc(i.name)} × ${i.qty}`).join(', ')}</div>
      <div class="row small"><span class="muted">${fmtTime(o.createdAt)} · ${o.type === 'DELIVERY' ? 'Delivery' : 'Takeaway'}</span><b>${rs(o.total)}</b></div>
      ${['COMPLETED', 'CANCELLED'].includes(o.status) ? `<button class="btn line small-btn" data-reorder="${esc(o.id)}">↻ Reorder</button>` : ''}</a>`).join('');
  bindReorder(view());
}
let orderUnsub = null, orderLive = null, track = null;
function stopTrack() { track?.unsubs.forEach((f) => f()); track?.map?.remove(); track = null; }
function orderMap(o) {
  const el = $('#omap'); if (!el) return;
  const home = o.address?.lat != null ? [o.address.lat, o.address.lng] : null;
  if (track && track.id === o.id && track.el === el) return;
  stopTrack();
  const t = track = { id: o.id, el, unsubs: [], map: null, rider: null, route: null, riderPos: null };
  leaflet().then((L) => {
    if (track !== t || !document.body.contains(el)) return;
    const map = t.map = baseMap(L, el, home || [RLAT, RLNG], 15);
    const shop = L.marker([RLAT, RLNG], { icon: pinIcon(L, '🍽️', '#0F3D2A'), title: 'Parichayam Restaurant' }).addTo(map);
    if (home) L.marker(home, { icon: pinIcon(L, '🏠', '#B3261E'), title: 'Delivery address' }).addTo(map);
    const fit = () => { const pts = [home, t.riderPos || [RLAT, RLNG]].filter(Boolean); if (pts.length > 1) map.fitBounds(pts, { padding: [40, 40], maxZoom: 17 }); };
    const line = home ? L.polyline([[RLAT, RLNG], home], { color: '#0F3D2A', weight: 4, dashArray: '8 8', opacity: 0.8 }).addTo(map) : null;
    fit();
    if (o.status !== 'OUT_FOR_DELIVERY') return;
    t.unsubs.push(onSnapshot(doc(db, 'deliveryRoutes', o.id), (s) => {
      const p = s.data()?.polyline; if (!p || !home) return;
      t.route?.remove(); line?.remove();
      t.route = L.layerGroup([L.polyline(decodePolyline(p), { color: '#fff', weight: 9 }), L.polyline(decodePolyline(p), { color: '#0F3D2A', weight: 5 })]).addTo(map);
    }, () => {}));
    t.unsubs.push(onSnapshot(doc(db, 'riderLocations', o.id), (s) => {
      const d = s.data(); if (!d || d.lat == null) return;
      const first = !t.riderPos; t.riderPos = [d.lat, d.lng];
      if (!t.rider) { t.rider = L.marker(t.riderPos, { icon: pinIcon(L, '🛵', '#C9A24B'), title: 'Delivery partner', zIndexOffset: 1000 }).addTo(map); shop.setOpacity(0.6); }
      else t.rider.setLatLng(t.riderPos);
      if (first) fit();
    }, () => {}));
  }).catch(() => { el.remove(); });
}
function pOrder() {
  setTitle('Order');
  if (!S.user) { location.replace('#/login/profile'); return; }
  const id = cur.arg;
  if (!orderLive || orderLive.id !== id) {
    orderUnsub?.(); orderLive = { id, data: null };
    orderUnsub = onSnapshot(doc(db, 'orders', id), (s) => { orderLive = { id, data: s.exists() ? { id: s.id, ...s.data() } : 'missing' }; if (cur.name === 'order' && cur.arg === id) pOrder(); },
      () => { orderLive = { id, data: 'missing' }; if (cur.name === 'order') pOrder(); });
  }
  const o = orderLive.data;
  if (!o) { stopTrack(); view().innerHTML = spinner(); return; }
  if (o === 'missing') { view().innerHTML = '<div class="empty"><h2>Order not found</h2></div>'; return; }
  setTitle(`Order #${o.number}`);
  const steps = o.type === 'DELIVERY' ? ['PLACED', 'PREPARING', 'OUT_FOR_DELIVERY', 'COMPLETED'] : ['PLACED', 'PREPARING', 'READY', 'COMPLETED'];
  const labels = o.type === 'DELIVERY' ? ['Placed', 'Preparing', 'On the way', 'Delivered'] : ['Placed', 'Preparing', 'Ready', 'Picked up'];
  const rank = { PLACED: 0, CONFIRMED: 0.5, PREPARING: 1, READY: 2, OUT_FOR_DELIVERY: 2, COMPLETED: 3 }[o.status] ?? -1;
  const active = !['COMPLETED', 'CANCELLED'].includes(o.status);
  const msg = {
    PLACED: 'Waiting for Parichayam to accept your order.', CONFIRMED: `Accepted! Ready in about ${o.etaMinutes || 25} minutes.`,
    PREPARING: 'Your food is being freshly prepared.', READY: 'Your order is packed and waiting at the counter.',
    OUT_FOR_DELIVERY: o.riderName ? `${o.riderName} is on the way with your order.` : 'Your order is on the way.',
    COMPLETED: 'Thank you for ordering from Parichayam!', CANCELLED: o.cancelReason ? `Cancelled: ${o.cancelReason}` : 'This order was cancelled.',
  }[o.status] || '';
  view().innerHTML = `
    <div class="card"><div class="row"><h2 style="margin:0">${esc(STATUS[o.status] || o.status)}</h2>${badge(o)}</div>
      ${o.status !== 'CANCELLED' ? `<div class="track">${steps.map((_, i) => `<i class="${rank >= i ? 'on' : ''}"></i>`).join('')}</div><div class="track-l">${labels.map((l) => `<span>${l}</span>`).join('')}</div>` : ''}
      <p style="margin-bottom:0">${esc(msg)}</p>
      ${o.type === 'DELIVERY' && !['COMPLETED', 'CANCELLED'].includes(o.status) ? '<div id="omap" class="map" style="margin-top:12px"></div>' : ''}
      ${o.riderPhone && o.status === 'OUT_FOR_DELIVERY' ? `<a class="btn line" href="tel:${esc(o.riderPhone)}">📞 Call delivery partner</a>` : ''}</div>
    ${o.type === 'TAKEAWAY' && active ? `<div class="code-box"><div class="small">At the counter, tell your <b>name</b> or <b>pickup code</b></div>
      <div class="row"><div><div class="muted small">Name</div><b style="font-size:18px">${esc(o.customerName)}</b></div>
      ${o.pickupCode ? `<div style="text-align:right"><div class="muted small">Pickup code</div><div class="code">${esc(o.pickupCode)}</div></div>` : ''}</div></div>` : ''}
    <div class="card"><h2>${o.type === 'DELIVERY' ? 'Delivery address' : 'Pickup'}</h2>
      <p class="small" style="margin:0">${o.type === 'DELIVERY' && o.address ? esc([o.address.hostel, o.address.line, o.address.landmark].filter(Boolean).join(', ')) : esc(R.address)}</p>
      ${o.type === 'TAKEAWAY' ? `<p class="muted small">Pickup time: ${o.pickupTime ? time12(o.pickupTime) : 'As soon as ready'} · <a href="https://maps.app.goo.gl/h8qSgLERyrqjnvzaA" target="_blank" rel="noopener">Directions</a></p>` : ''}</div>
    <div class="card"><h2>Order summary</h2>
      ${(o.items || []).map((i) => `<div class="row"><span>${esc(i.name)} × ${i.qty}</span><span>${rs(i.price * i.qty)}</span></div>`).join('')}
      ${o.discount ? `<div class="row ok"><span>Coupon ${esc(o.couponCode || '')}</span><span>− ${rs(o.discount)}</span></div>` : ''}
      ${o.type === 'DELIVERY' ? `<div class="row"><span>Delivery</span><span>${o.deliveryFee ? rs(o.deliveryFee) : 'Free'}</span></div>` : ''}
      <div class="row total"><span>Total</span><span>${rs(o.total)}</span></div>
      <p class="muted small">${o.type === 'DELIVERY' ? 'Cash / UPI on delivery' : 'Pay at pickup'} · Placed ${fmtTime(o.createdAt)}</p></div>
    <div class="row" style="gap:10px"><a class="btn line" style="margin:0" href="tel:${R.phone1}">📞 Call</a><a class="btn line" style="margin:0" target="_blank" rel="noopener" href="https://wa.me/${R.whatsapp}?text=${encodeURIComponent('Hi, about my order #' + o.number)}">💬 WhatsApp</a></div>
    ${o.status === 'PLACED' ? '<button class="btn danger" id="cancel">Cancel order</button>' : ''}
    ${['COMPLETED', 'CANCELLED'].includes(o.status) ? `<button class="btn" data-reorder="${esc(o.id)}">↻ Reorder</button>` : ''}`;
  orderMap(o);
  bindReorder(view());
  $('#cancel')?.addEventListener('click', async () => {
    if (!confirm('Cancel this order?')) return;
    $('#cancel').disabled = true;
    try { await call('cancelOrder', { orderId: o.id, reason: 'Cancelled by customer' }); toast('Order cancelled'); } catch (e) { toast(errText(e)); $('#cancel').disabled = false; }
  });
}

route();
