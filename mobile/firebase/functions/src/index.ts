/**
 * Parichayam Restaurant — Cloud Functions (Firebase Functions v2, region asia-south1).
 *
 * The Android app never decides prices, payment status or order status. Everything that touches
 * money or the kitchen goes through these functions, which re-read prices from Firestore and verify
 * Razorpay payments with the secret key held in Secret Manager.
 */
import { createHash, randomInt } from 'node:crypto';
import { initializeApp } from 'firebase-admin/app';
import { getFirestore, FieldValue, Timestamp, DocumentData, DocumentReference } from 'firebase-admin/firestore';
import { getMessaging } from 'firebase-admin/messaging';
import { getAuth } from 'firebase-admin/auth';
import { getStorage } from 'firebase-admin/storage';
import { setGlobalOptions, logger } from 'firebase-functions/v2';
import { onCall, onRequest, HttpsError, CallableRequest } from 'firebase-functions/v2/https';
import { onDocumentCreated, onDocumentWritten } from 'firebase-functions/v2/firestore';
import { onSchedule } from 'firebase-functions/v2/scheduler';
import { defineSecret, defineString } from 'firebase-functions/params';
import * as v1 from 'firebase-functions/v1';
import {
  quote as priceQuote, normaliseCart, DEFAULT_SETTINGS, toSettings, isOpen, canMove, PricingError, MenuRow, CouponRow, Settings, Quote,
} from './pricing';
import { Razorpay, verifyCheckoutSignature, verifyWebhookSignature } from './razorpay';
export { requestOtp, verifyOtp, truecallerLogin } from './otp';

initializeApp();
const db = getFirestore();
const REGION = 'asia-south1';
setGlobalOptions({ region: REGION, maxInstances: 10 });

// ---- Configuration (set with `firebase functions:secrets:set` / .env — see README). Never shipped in the app.
const RAZORPAY_KEY_ID = defineString('RAZORPAY_KEY_ID', { default: 'not-configured', description: 'Razorpay key id (rzp_test_… or rzp_live_…). Public value.' });
const RAZORPAY_KEY_SECRET = defineSecret('RAZORPAY_KEY_SECRET');
const RAZORPAY_WEBHOOK_SECRET = defineSecret('RAZORPAY_WEBHOOK_SECRET');
/** Optional server-only Google key restricted to the Routes API (road route + ETA for live tracking). Empty = straight-line estimate. */
const ROUTES_API_KEY = defineString('ROUTES_API_KEY', { default: '', description: 'Google API key restricted to routes.googleapis.com. Leave empty to disable road routes.' });
const PAYMENT_SECRETS = [RAZORPAY_KEY_SECRET];

const UNPAID_EXPIRY_MINUTES = 30;
const ORDERS = db.collection('orders');

function razorpayConfigured(): boolean {
  const id = RAZORPAY_KEY_ID.value();
  return /^rzp_(test|live)_/.test(id);
}
function razorpay(): Razorpay {
  if (!razorpayConfigured()) throw new HttpsError('failed-precondition', 'Online payment is not set up yet. Please choose pay at delivery / pickup.');
  return new Razorpay(RAZORPAY_KEY_ID.value(), RAZORPAY_KEY_SECRET.value());
}

// ---- Auth helpers
function requireUser(req: CallableRequest): string {
  if (!req.auth) throw new HttpsError('unauthenticated', 'Please log in to continue.');
  return req.auth.uid;
}
function role(req: CallableRequest): string { return (req.auth?.token?.role as string | undefined) ?? ''; }
function requireStaff(req: CallableRequest): string {
  const uid = requireUser(req);
  if (!['admin', 'staff'].includes(role(req))) throw new HttpsError('permission-denied', 'Staff access only.');
  return uid;
}
function requireAdmin(req: CallableRequest): string {
  const uid = requireUser(req);
  if (role(req) !== 'admin') throw new HttpsError('permission-denied', 'Admin access only.');
  return uid;
}

// ---- Input helpers
const str = (v: unknown, max: number) => (typeof v === 'string' ? v.trim().slice(0, max) : '');
function phone10(v: unknown): string {
  const d = String(v ?? '').replace(/\D/g, '');
  const ten = d.length === 12 && d.startsWith('91') ? d.slice(2) : d.length === 11 && d.startsWith('0') ? d.slice(1) : d;
  if (!/^[6-9]\d{9}$/.test(ten)) throw new HttpsError('invalid-argument', 'Enter a valid 10-digit mobile number.');
  return ten;
}
function orderTypeOf(v: unknown): 'DELIVERY' | 'TAKEAWAY' {
  if (v === 'DELIVERY' || v === 'TAKEAWAY') return v;
  throw new HttpsError('invalid-argument', 'Choose delivery or takeaway.');
}
function addressOf(v: unknown): Record<string, unknown> | null {
  if (!v || typeof v !== 'object') return null;
  const a = v as Record<string, unknown>;
  const num = (x: unknown) => (typeof x === 'number' && Number.isFinite(x) ? x : null);
  return {
    label: str(a.label, 30) || 'Home', name: str(a.name, 60), phone: str(a.phone, 15), line: str(a.line, 300),
    hostel: str(a.hostel, 120), landmark: str(a.landmark, 120), lat: num(a.lat), lng: num(a.lng),
  };
}
function wrap<T>(fn: () => Promise<T>): Promise<T> {
  return fn().catch((e) => {
    if (e instanceof HttpsError) throw e;
    if (e instanceof PricingError) throw new HttpsError('invalid-argument', e.message);
    logger.error(e);
    throw new HttpsError('internal', 'Something went wrong. Please try again.');
  });
}

// ---- Data loading
async function loadSettings(): Promise<Settings> {
  return toSettings((await db.doc('app_settings/delivery').get()).data());
}
async function loadMenu(ids: string[]): Promise<Map<string, MenuRow>> {
  const refs = ids.map((id) => db.collection('menu_items').doc(id));
  const snaps = refs.length ? await db.getAll(...refs) : [];
  const m = new Map<string, MenuRow>();
  for (const s of snaps) {
    const d = s.data();
    if (!d) continue;
    m.set(s.id, { id: s.id, name: String(d.name ?? s.id), price: Number(d.price), veg: d.veg === true, available: d.available !== false });
  }
  return m;
}
async function loadCoupon(code: unknown): Promise<{ code: string; row: CouponRow | null }> {
  const c = str(code, 20).toUpperCase().replace(/[^A-Z0-9]/g, '');
  if (!c) return { code: '', row: null };
  const d = (await db.collection('coupons').doc(c).get()).data();
  if (!d) return { code: c, row: { code: c, type: 'FLAT', value: 0, minOrder: 0, maxDiscount: 0, expiresAtMs: null, active: false } };
  return {
    code: c,
    row: {
      code: c, type: d.type === 'FLAT' ? 'FLAT' : 'PERCENT', value: Number(d.value) || 0, minOrder: Number(d.minOrder) || 0,
      maxDiscount: Number(d.maxDiscount) || 0, expiresAtMs: d.expiresAt instanceof Timestamp ? d.expiresAt.toMillis() : null, active: d.active === true,
    },
  };
}
async function computeQuote(data: Record<string, unknown>): Promise<{ q: Quote; settings: Settings; couponCode: string; type: 'DELIVERY' | 'TAKEAWAY'; address: Record<string, unknown> | null }> {
  const cart = normaliseCart(data.items);
  const type = orderTypeOf(data.orderType);
  const address = type === 'DELIVERY' ? addressOf(data.address) : null;
  const [settings, menu, coupon] = await Promise.all([loadSettings(), loadMenu(cart.map((c) => c.id)), loadCoupon(data.couponCode)]);
  const q = priceQuote(cart, menu, settings, type, address ? { lat: address.lat as number | null, lng: address.lng as number | null } : null, coupon.row, Date.now());
  return { q, settings, couponCode: coupon.code, type, address };
}
function publicQuote(q: Quote) {
  const { lines: _lines, ...rest } = q;
  void _lines;
  return rest;
}

// =====================================================================================
// Customer: quote, place, pay, cancel
// =====================================================================================

/** Price preview for the cart screen. Works for guests too (no personal data involved). */
export const quoteOrder = onCall(async (req) => wrap(async () => publicQuote((await computeQuote(req.data ?? {})).q)));

function placedResponse(id: string, d: DocumentData) {
  const payment = d.status === 'AWAITING_PAYMENT' && d.razorpayOrderId
    ? { keyId: RAZORPAY_KEY_ID.value(), razorpayOrderId: d.razorpayOrderId, amountPaise: Math.round(Number(d.total) * 100) }
    : null;
  return { orderId: id, number: d.number, total: d.total, payment };
}

export const placeOrder = onCall({ secrets: PAYMENT_SECRETS }, async (req) => wrap(async () => {
  const uid = requireUser(req);
  const data = (req.data ?? {}) as Record<string, unknown>;
  const key = str(data.idempotencyKey, 64);
  if (key.length < 8) throw new HttpsError('invalid-argument', 'Missing checkout key. Please update the app.');
  const orderRef = ORDERS.doc(createHash('sha256').update(`${uid}:${key}`).digest('hex').slice(0, 20));

  // A retry of the same checkout returns the order created the first time.
  const existing = await orderRef.get();
  if (existing.exists) {
    if (existing.get('userId') !== uid) throw new HttpsError('permission-denied', 'Not allowed.');
    return placedResponse(existing.id, existing.data()!);
  }

  const method = data.paymentMethod === 'ONLINE' ? 'ONLINE' : data.paymentMethod === 'COD' ? 'COD' : null;
  if (!method) throw new HttpsError('invalid-argument', 'Choose a payment method.');
  const customerName = str(data.customerName, 60);
  if (customerName.length < 2) throw new HttpsError('invalid-argument', 'Enter your name.');
  const phone = phone10(data.phone);
  const instructions = str(data.instructions, 300);

  const { q, settings, couponCode, type, address } = await computeQuote(data);
  if (!isOpen(settings, Date.now())) throw new HttpsError('failed-precondition', `We are closed right now. Ordering opens at ${settings.openTime}.`);
  if (type === 'DELIVERY' && !settings.deliveryEnabled) throw new HttpsError('failed-precondition', 'Delivery is paused right now. Please choose takeaway.');
  if (type === 'TAKEAWAY' && !settings.takeawayEnabled) throw new HttpsError('failed-precondition', 'Takeaway is paused right now.');
  if (method === 'COD' && !settings.codEnabled) throw new HttpsError('failed-precondition', 'Pay at delivery / pickup is not available right now. Please pay online.');
  if (method === 'ONLINE' && (!settings.onlinePaymentEnabled || !razorpayConfigured())) throw new HttpsError('failed-precondition', 'Online payment is not available right now.');
  if (q.unavailable.length) throw new HttpsError('failed-precondition', `No longer available: ${q.unavailable.join(', ')}. Please update your cart.`);
  if (!q.lines.length) throw new HttpsError('invalid-argument', 'Your cart is empty.');
  if (type === 'DELIVERY') {
    if (!address || !String(address.line)) throw new HttpsError('invalid-argument', 'Add a delivery address.');
    if (!q.deliveryAvailable) throw new HttpsError('failed-precondition', q.deliveryMessage ?? 'Delivery is not available to this address.');
    if (q.minOrderShortfall > 0) throw new HttpsError('failed-precondition', `Add items worth ₹${q.minOrderShortfall} more for delivery.`);
  }
  if (couponCode && !q.couponApplied) throw new HttpsError('failed-precondition', q.couponMessage ?? 'This coupon cannot be applied.');
  if (q.total < 1) throw new HttpsError('failed-precondition', 'Order total must be at least ₹1.');
  let pickupTime: string | null = null;
  if (type === 'TAKEAWAY' && typeof data.pickupTime === 'string' && /^([01]\d|2[0-3]):[0-5]\d$/.test(data.pickupTime)) pickupTime = data.pickupTime;

  // Takeaway: the customer tells their name or this 4-digit code at the counter.
  const pickupCode = type === 'TAKEAWAY' ? String(randomInt(1000, 10000)) : null;

  const now = Timestamp.now();
  const status = method === 'ONLINE' ? 'AWAITING_PAYMENT' : 'PLACED';
  const order = {
    userId: uid, items: q.lines, subtotal: q.subtotal, discount: q.discount, deliveryFee: q.deliveryFee, total: q.total,
    couponCode: q.couponApplied, type, status, paymentMethod: method, paymentStatus: method === 'ONLINE' ? 'PENDING' : 'COD',
    customerName, phone, address, distanceKm: q.distanceKm, pickupTime, pickupCode, instructions, etaMinutes: q.etaMinutes,
    timeline: [{ status, at: now, note: method === 'ONLINE' ? 'Waiting for payment' : '' }],
    cancelReason: null, rated: false, razorpayOrderId: null, paymentId: null,
    riderUid: null, riderName: null, riderPhone: null,
    createdAt: FieldValue.serverTimestamp(), updatedAt: FieldValue.serverTimestamp(),
  };

  const number = await db.runTransaction(async (tx) => {
    const counterRef = db.doc('counters/orders');
    const [counter, again] = await Promise.all([tx.get(counterRef), tx.get(orderRef)]);
    if (again.exists) return again.get('number') as string;
    const next = (Number(counter.get('next')) || 0) + 1; // order numbers start at #1
    tx.set(counterRef, { next }, { merge: true });
    tx.create(orderRef, { ...order, number: String(next) });
    return String(next);
  });

  if (method === 'ONLINE') {
    try {
      const rp = await razorpay().createOrder(Math.round(q.total * 100), `order_${number}`, { orderId: orderRef.id, number });
      await orderRef.update({ razorpayOrderId: rp.id, updatedAt: FieldValue.serverTimestamp() });
    } catch (e) {
      logger.error('Razorpay order creation failed', e);
      await orderRef.update({
        status: 'CANCELLED', paymentStatus: 'FAILED', cancelReason: 'Payment could not be started',
        timeline: FieldValue.arrayUnion({ status: 'CANCELLED', at: Timestamp.now(), note: 'Payment could not be started' }),
      });
      throw new HttpsError('unavailable', 'Could not start online payment. Please try again or choose pay at delivery / pickup.');
    }
  }
  return placedResponse(orderRef.id, (await orderRef.get()).data()!);
}));

/** Moves an unpaid order into the kitchen queue. Idempotent; used by verifyPayment, the webhook and the expiry job. */
async function markPaid(orderRef: DocumentReference, paymentId: string, source: string): Promise<'paid' | 'already' | 'late'> {
  const result = await db.runTransaction(async (tx) => {
    const s = await tx.get(orderRef);
    if (!s.exists) throw new HttpsError('not-found', 'Order not found.');
    const d = s.data()!;
    if (d.paymentStatus === 'PAID' || d.paymentStatus === 'REFUND_PENDING' || d.paymentStatus === 'REFUNDED') return 'already' as const;
    if (d.status !== 'AWAITING_PAYMENT') {
      // Paid after the order was cancelled/expired: record it and refund (handled by caller).
      tx.update(orderRef, { paymentStatus: 'REFUND_PENDING', paymentId, updatedAt: FieldValue.serverTimestamp() });
      return 'late' as const;
    }
    tx.update(orderRef, {
      status: 'PLACED', paymentStatus: 'PAID', paymentId, paidAt: FieldValue.serverTimestamp(), paymentSource: source,
      timeline: FieldValue.arrayUnion({ status: 'PLACED', at: Timestamp.now(), note: 'Paid online' }),
      updatedAt: FieldValue.serverTimestamp(),
    });
    return 'paid' as const;
  });
  if (result === 'late') {
    const d = (await orderRef.get()).data()!;
    await startRefund(orderRef, paymentId, Number(d.total), 'Payment received after order was cancelled');
  }
  return result;
}

async function startRefund(orderRef: DocumentReference, paymentId: string, totalRupees: number, reason: string) {
  try {
    const r = await razorpay().refund(paymentId, Math.round(totalRupees * 100), { orderId: orderRef.id, reason: reason.slice(0, 200) });
    await orderRef.update({ paymentStatus: 'REFUND_PENDING', refundId: r.id, updatedAt: FieldValue.serverTimestamp() });
  } catch (e) {
    logger.error('Refund failed — needs manual refund in the Razorpay dashboard', { order: orderRef.id, e });
    await orderRef.update({ paymentStatus: 'REFUND_PENDING', refundError: String(e).slice(0, 300), updatedAt: FieldValue.serverTimestamp() });
  }
}

/** Called by the app after Razorpay Checkout returns. The signature is checked with the secret key. */
export const verifyPayment = onCall({ secrets: PAYMENT_SECRETS }, async (req) => wrap(async () => {
  const uid = requireUser(req);
  const d = (req.data ?? {}) as Record<string, unknown>;
  const orderId = str(d.orderId, 40), rpOrderId = str(d.razorpayOrderId, 60), paymentId = str(d.razorpayPaymentId, 60), signature = str(d.razorpaySignature, 200);
  if (!orderId || !rpOrderId || !paymentId || !signature) throw new HttpsError('invalid-argument', 'Missing payment details.');
  const ref = ORDERS.doc(orderId);
  const order = (await ref.get()).data();
  if (!order || order.userId !== uid) throw new HttpsError('not-found', 'Order not found.');
  if (order.razorpayOrderId !== rpOrderId) throw new HttpsError('invalid-argument', 'Payment does not match this order.');
  if (!verifyCheckoutSignature(rpOrderId, paymentId, signature, RAZORPAY_KEY_SECRET.value())) {
    logger.warn('Invalid Razorpay signature', { orderId, paymentId });
    throw new HttpsError('permission-denied', 'Payment could not be verified.');
  }
  // Double-check with Razorpay: right order, right amount, money actually authorised/captured.
  const rp = razorpay();
  const p = await rp.payment(paymentId);
  const amount = Math.round(Number(order.total) * 100);
  if (p.order_id !== rpOrderId || p.amount !== amount || p.currency !== 'INR') throw new HttpsError('permission-denied', 'Payment amount does not match.');
  if (p.status === 'authorized') await rp.capture(paymentId, amount);
  else if (p.status !== 'captured') throw new HttpsError('failed-precondition', 'Payment is not complete yet.');
  const r = await markPaid(ref, paymentId, 'checkout');
  return { status: r === 'late' ? 'REFUND_PENDING' : 'PAID' };
}));

export const reportPaymentFailure = onCall(async (req) => wrap(async () => {
  const uid = requireUser(req);
  const ref = ORDERS.doc(str(req.data?.orderId, 40));
  await db.runTransaction(async (tx) => {
    const s = await tx.get(ref);
    if (!s.exists || s.get('userId') !== uid) throw new HttpsError('not-found', 'Order not found.');
    if (s.get('status') === 'AWAITING_PAYMENT' && s.get('paymentStatus') === 'PENDING') {
      tx.update(ref, { paymentStatus: 'FAILED', lastPaymentError: str(req.data?.reason, 200), updatedAt: FieldValue.serverTimestamp() });
    }
  });
  return { ok: true };
}));

export const retryPayment = onCall({ secrets: PAYMENT_SECRETS }, async (req) => wrap(async () => {
  const uid = requireUser(req);
  const ref = ORDERS.doc(str(req.data?.orderId, 40));
  const d = (await ref.get()).data();
  if (!d || d.userId !== uid) throw new HttpsError('not-found', 'Order not found.');
  if (d.status !== 'AWAITING_PAYMENT' || !d.razorpayOrderId) throw new HttpsError('failed-precondition', 'This order no longer needs payment.');
  const created = (d.createdAt as Timestamp | undefined)?.toMillis() ?? 0;
  if (Date.now() - created > UNPAID_EXPIRY_MINUTES * 60_000) throw new HttpsError('deadline-exceeded', 'This order has expired. Please place it again.');
  // If a previous attempt actually went through, don't charge twice.
  const payments = await razorpay().orderPayments(d.razorpayOrderId);
  const captured = payments.items.find((p) => p.status === 'captured');
  if (captured) { await markPaid(ref, captured.id, 'retry-check'); throw new HttpsError('already-exists', 'This order is already paid.'); }
  await ref.update({ paymentStatus: 'PENDING', updatedAt: FieldValue.serverTimestamp() });
  return placedResponse(ref.id, { ...d, status: 'AWAITING_PAYMENT' });
}));

export const cancelOrder = onCall({ secrets: PAYMENT_SECRETS }, async (req) => wrap(async () => {
  const uid = requireUser(req);
  const ref = ORDERS.doc(str(req.data?.orderId, 40));
  const reason = str(req.data?.reason, 200) || 'Cancelled by customer';
  const before = await db.runTransaction(async (tx) => {
    const s = await tx.get(ref);
    const d = s.data();
    if (!d || d.userId !== uid) throw new HttpsError('not-found', 'Order not found.');
    if (!['PLACED', 'AWAITING_PAYMENT'].includes(d.status)) throw new HttpsError('failed-precondition', 'The kitchen has already accepted this order. Please call the restaurant to cancel.');
    tx.update(ref, {
      status: 'CANCELLED', cancelReason: reason, cancelledBy: 'customer',
      paymentStatus: d.paymentStatus === 'PENDING' ? 'FAILED' : d.paymentStatus,
      timeline: FieldValue.arrayUnion({ status: 'CANCELLED', at: Timestamp.now(), note: reason }),
      updatedAt: FieldValue.serverTimestamp(),
    });
    return d;
  });
  if (before.paymentStatus === 'PAID' && before.paymentId) await startRefund(ref, before.paymentId, Number(before.total), reason);
  return { ok: true };
}));

/**
 * Play Store account deletion. Deletes the profile, addresses and notifications and the login itself.
 * Order documents are kept for accounts/tax but personal fields are removed and the userId is detached.
 */
export const deleteAccount = onCall(async (req) => wrap(async () => {
  const uid = requireUser(req);
  const active = await ORDERS.where('userId', '==', uid).where('status', 'in', ['AWAITING_PAYMENT', 'PLACED', 'CONFIRMED', 'PREPARING', 'READY', 'OUT_FOR_DELIVERY']).limit(1).get();
  if (!active.empty) throw new HttpsError('failed-precondition', 'You have an order in progress. Please try again after it is completed or cancelled.');
  const userRef = db.collection('users').doc(uid);
  await db.recursiveDelete(userRef);
  const orders = await ORDERS.where('userId', '==', uid).get();
  const writer = db.bulkWriter();
  for (const o of orders.docs) writer.update(o.ref, { userId: `deleted:${o.id}`, customerName: 'Deleted user', phone: '', address: null, instructions: '', accountDeletedAt: FieldValue.serverTimestamp() });
  const bookings = await db.collection('reservations').where('userId', '==', uid).get();
  for (const b of bookings.docs) writer.update(b.ref, { userId: `deleted:${b.id}`, name: 'Deleted user', phone: '', notes: '' });
  const reviews = await db.collection('reviews').where('userId', '==', uid).get();
  for (const r of reviews.docs) writer.update(r.ref, { userId: `deleted:${r.id}` });
  await writer.close();
  await getStorage().bucket().deleteFiles({ prefix: `avatars/${uid}/` }).catch((e) => logger.warn('Avatar cleanup failed', { uid, e: String(e) }));
  await getAuth().deleteUser(uid);
  logger.info('Account deleted', { uid });
  return { ok: true };
}));

// =====================================================================================
// Staff
// =====================================================================================

export const updateOrderStatus = onCall(async (req) => wrap(async () => {
  const staffUid = requireStaff(req);
  const ref = ORDERS.doc(str(req.data?.orderId, 40));
  const to = str(req.data?.status, 30);
  const note = str(req.data?.note, 200);
  await db.runTransaction(async (tx) => {
    const d = (await tx.get(ref)).data();
    if (!d) throw new HttpsError('not-found', 'Order not found.');
    if (!canMove(d.status, to, d.type)) throw new HttpsError('failed-precondition', `Cannot move an order from ${d.status} to ${to}.`);
    tx.update(ref, {
      status: to, updatedBy: staffUid,
      timeline: FieldValue.arrayUnion({ status: to, at: Timestamp.now(), note }),
      ...(to === 'COMPLETED' ? { completedAt: FieldValue.serverTimestamp() } : {}),
      updatedAt: FieldValue.serverTimestamp(),
    });
  });
  return { ok: true };
}));

export const staffCancelOrder = onCall({ secrets: PAYMENT_SECRETS }, async (req) => wrap(async () => {
  const staffUid = requireStaff(req);
  const ref = ORDERS.doc(str(req.data?.orderId, 40));
  const reason = str(req.data?.reason, 200);
  if (reason.length < 3) throw new HttpsError('invalid-argument', 'Give a reason for the customer.');
  const before = await db.runTransaction(async (tx) => {
    const d = (await tx.get(ref)).data();
    if (!d) throw new HttpsError('not-found', 'Order not found.');
    if (['COMPLETED', 'CANCELLED'].includes(d.status)) throw new HttpsError('failed-precondition', 'This order is already closed.');
    tx.update(ref, {
      status: 'CANCELLED', cancelReason: reason, cancelledBy: 'restaurant', updatedBy: staffUid,
      paymentStatus: d.paymentStatus === 'PENDING' ? 'FAILED' : d.paymentStatus,
      timeline: FieldValue.arrayUnion({ status: 'CANCELLED', at: Timestamp.now(), note: reason }),
      updatedAt: FieldValue.serverTimestamp(),
    });
    return d;
  });
  // Refund is decided by the server from the stored payment status, not by the client flag.
  if (before.paymentStatus === 'PAID' && before.paymentId) await startRefund(ref, before.paymentId, Number(before.total), reason);
  return { ok: true };
}));

export const updateReservation = onCall(async (req) => wrap(async () => {
  requireStaff(req);
  const ref = db.collection('reservations').doc(str(req.data?.id, 40));
  const status = str(req.data?.status, 20);
  if (!['CONFIRMED', 'REJECTED', 'CANCELLED'].includes(status)) throw new HttpsError('invalid-argument', 'Invalid status.');
  const d = (await ref.get()).data();
  if (!d) throw new HttpsError('not-found', 'Booking not found.');
  await ref.update({ status, adminNote: str(req.data?.note, 200), updatedAt: FieldValue.serverTimestamp() });
  const when = `${d.date} ${d.time}`;
  const title = status === 'CONFIRMED' ? 'Booking confirmed' : status === 'REJECTED' ? 'Booking not available' : 'Booking cancelled';
  const body = status === 'CONFIRMED' ? `Your ${String(d.type).toLowerCase().replace('_', ' ')} booking for ${when} (${d.guests} guests) is confirmed.`
    : `We couldn't confirm your booking for ${when}.` + (req.data?.note ? ` ${str(req.data.note, 200)}` : ' Please call us to find another slot.');
  await notifyUser(d.userId, { title, body, subtext: 'Parichayam bookings', action: 'View booking', channel: 'bookings', target: 'my_bookings' });
  return { ok: true };
}));

const IST_DAY = new Intl.DateTimeFormat('en-IN', { timeZone: 'Asia/Kolkata', day: 'numeric', month: 'short' });

export const getSalesReport = onCall(async (req) => wrap(async () => {
  requireAdmin(req);
  const from = Number(req.data?.from), to = Number(req.data?.to);
  if (!Number.isFinite(from) || !Number.isFinite(to) || to < from || to - from > 400 * 86_400_000) throw new HttpsError('invalid-argument', 'Invalid date range.');
  const snap = await ORDERS.where('createdAt', '>=', Timestamp.fromMillis(from)).where('createdAt', '<=', Timestamp.fromMillis(to)).get();
  let orders = 0, revenue = 0, cancelled = 0, online = 0, cod = 0, delivery = 0, takeaway = 0;
  const best = new Map<string, number>(), reasons = new Map<string, number>(), daily = new Map<string, number>();
  const docs = snap.docs.map((s) => s.data()).sort((a, b) => (a.createdAt?.toMillis?.() ?? 0) - (b.createdAt?.toMillis?.() ?? 0));
  for (const d of docs) {
    if (d.status === 'AWAITING_PAYMENT') continue;
    const day = IST_DAY.format(d.createdAt?.toDate?.() ?? new Date(0));
    if (!daily.has(day)) daily.set(day, 0);
    if (d.status === 'CANCELLED') {
      if (d.paymentStatus !== 'FAILED' || d.timeline?.length > 2) { cancelled++; reasons.set(d.cancelReason || 'No reason', (reasons.get(d.cancelReason || 'No reason') ?? 0) + 1); }
      continue;
    }
    orders++;
    if (d.type === 'DELIVERY') delivery++; else takeaway++;
    const counts = d.paymentStatus === 'PAID' || d.status === 'COMPLETED';
    if (!counts) continue;
    revenue += d.total; daily.set(day, (daily.get(day) ?? 0) + d.total);
    if (d.paymentMethod === 'ONLINE') online += d.total; else cod += d.total;
    for (const l of d.items ?? []) best.set(l.name, (best.get(l.name) ?? 0) + l.qty);
  }
  const top = (m: Map<string, number>, n: number) => [...m.entries()].sort((a, b) => b[1] - a[1]).slice(0, n).map(([name, value]) => ({ name, value }));
  return {
    orders, revenue, averageOrder: orders ? Math.round(revenue / Math.max(1, orders)) : 0, cancelled,
    onlineRevenue: online, codRevenue: cod, deliveryOrders: delivery, takeawayOrders: takeaway,
    bestSellers: top(best, 10), cancelReasons: top(reasons, 10), daily: [...daily.entries()].map(([name, value]) => ({ name, value })),
  };
}));

// =====================================================================================
// Razorpay webhook (backup path if the app closes before verifyPayment runs)
// Configure in Razorpay Dashboard → Webhooks: URL of this function; events payment.captured, payment.failed, refund.processed.
// =====================================================================================
export const razorpayWebhook = onRequest({ secrets: [RAZORPAY_KEY_SECRET, RAZORPAY_WEBHOOK_SECRET] }, async (req, res) => {
  if (req.method !== 'POST') { res.status(405).send('Method not allowed'); return; }
  const sig = req.get('x-razorpay-signature') ?? '';
  if (!sig || !verifyWebhookSignature(req.rawBody, sig, RAZORPAY_WEBHOOK_SECRET.value())) { res.status(400).send('Bad signature'); return; }
  try {
    const event = req.body?.event as string;
    const payment = req.body?.payload?.payment?.entity;
    const refund = req.body?.payload?.refund?.entity;
    if ((event === 'payment.captured' || event === 'order.paid') && payment?.order_id) {
      const q = await ORDERS.where('razorpayOrderId', '==', payment.order_id).limit(1).get();
      const doc = q.docs[0];
      if (doc && Math.round(Number(doc.get('total')) * 100) === payment.amount) await markPaid(doc.ref, payment.id, 'webhook');
      else if (doc) logger.error('Webhook amount mismatch', { order: doc.id, amount: payment.amount });
    } else if (event === 'payment.failed' && payment?.order_id) {
      const q = await ORDERS.where('razorpayOrderId', '==', payment.order_id).limit(1).get();
      const doc = q.docs[0];
      if (doc && doc.get('status') === 'AWAITING_PAYMENT' && doc.get('paymentStatus') === 'PENDING') {
        await doc.ref.update({ paymentStatus: 'FAILED', lastPaymentError: String(payment.error_description ?? '').slice(0, 200) });
      }
    } else if (event === 'refund.processed' && refund?.payment_id) {
      const q = await ORDERS.where('paymentId', '==', refund.payment_id).limit(1).get();
      if (q.docs[0]) await q.docs[0].ref.update({ paymentStatus: 'REFUNDED', refundedAt: FieldValue.serverTimestamp() });
    }
    res.status(200).send('ok');
  } catch (e) {
    logger.error('Webhook handling failed', e);
    res.status(500).send('error'); // Razorpay retries
  }
});

/** Unpaid online orders: confirm with Razorpay once more, then expire. */
export const expireUnpaidOrders = onSchedule({ schedule: 'every 10 minutes', secrets: PAYMENT_SECRETS }, async () => {
  const cutoff = Timestamp.fromMillis(Date.now() - UNPAID_EXPIRY_MINUTES * 60_000);
  const snap = await ORDERS.where('status', '==', 'AWAITING_PAYMENT').where('createdAt', '<', cutoff).limit(200).get();
  for (const doc of snap.docs) {
    try {
      const rpId = doc.get('razorpayOrderId');
      if (rpId && razorpayConfigured()) {
        const captured = (await razorpay().orderPayments(rpId)).items.find((p) => p.status === 'captured');
        if (captured) { await markPaid(doc.ref, captured.id, 'expiry-check'); continue; }
      }
      await doc.ref.update({
        status: 'CANCELLED', paymentStatus: 'FAILED', cancelReason: 'Payment not completed', cancelledBy: 'system',
        timeline: FieldValue.arrayUnion({ status: 'CANCELLED', at: Timestamp.now(), note: 'Payment not completed' }),
        updatedAt: FieldValue.serverTimestamp(),
      });
    } catch (e) { logger.error('Expiry failed', { order: doc.id, e }); }
  }
});


// =====================================================================================
// Delivery partners
// =====================================================================================
function requireRider(req: CallableRequest): string {
  if (!req.auth) throw new HttpsError('unauthenticated', 'Please log in.');
  if (role(req) !== 'delivery') throw new HttpsError('permission-denied', 'Delivery partners only.');
  return req.auth.uid;
}

/**
 * Admin adds or removes another admin by mobile number. The new admin logs in with that number (OTP)
 * and gets the full admin dashboard and new-order alerts. You can't remove yourself or the last admin.
 */
export const manageAdmin = onCall(async (req) => wrap(async () => {
  const me = requireAdmin(req);
  const action = str(req.data?.action, 10);
  const auth = getAuth();
  if (action === 'add') {
    const name = str(req.data?.name, 60);
    const p10 = str(req.data?.phone, 15).replace(/\D/g, '').replace(/^91(?=\d{10}$)/, '');
    if (name.length < 2) throw new HttpsError('invalid-argument', 'Enter the admin\'s name.');
    if (!/^[6-9]\d{9}$/.test(p10)) throw new HttpsError('invalid-argument', 'Enter a valid 10-digit mobile number.');
    const phone = '+91' + p10;
    const user = await auth.getUserByPhoneNumber(phone).catch(() => auth.createUser({ phoneNumber: phone, displayName: name }));
    const current = (user.customClaims?.role as string | undefined) ?? '';
    if (current === 'admin') throw new HttpsError('already-exists', 'This number is already an admin.');
    if (current === 'delivery') throw new HttpsError('failed-precondition', 'This number is a delivery partner. Remove them from Delivery partners first.');
    await auth.setCustomUserClaims(user.uid, { ...(user.customClaims ?? {}), role: 'admin' });
    await db.collection('users').doc(user.uid).set({
      role: 'admin', name, phone, phone10: p10, adminSince: FieldValue.serverTimestamp(), adminAddedBy: me,
    }, { merge: true });
    logger.info('admin added', { uid: user.uid, by: me });
    return { uid: user.uid };
  }
  if (action === 'remove') {
    const uid = str(req.data?.uid, 128);
    if (uid === me) throw new HttpsError('failed-precondition', 'You can\'t remove yourself. Ask another admin to do it.');
    const user = await auth.getUser(uid).catch(() => null);
    if (!user || user.customClaims?.role !== 'admin') throw new HttpsError('not-found', 'Admin not found.');
    const admins = await db.collection('users').where('role', '==', 'admin').get();
    if (admins.size <= 1) throw new HttpsError('failed-precondition', 'There must be at least one admin.');
    const { role: _r, ...rest } = user.customClaims ?? {};
    void _r;
    await auth.setCustomUserClaims(uid, rest);
    await auth.revokeRefreshTokens(uid);
    await db.collection('users').doc(uid).set({ role: FieldValue.delete(), adminSince: FieldValue.delete(), adminAddedBy: FieldValue.delete() }, { merge: true });
    logger.info('admin removed', { uid, by: me });
    return { ok: true };
  }
  throw new HttpsError('invalid-argument', 'Unknown action.');
}));

/** Admin adds or removes a delivery partner by mobile number. They log in with the same OTP flow as customers. */
export const manageDeliveryPartner = onCall(async (req) => wrap(async () => {
  requireAdmin(req);
  const action = str(req.data?.action, 10);
  const auth = getAuth();
  if (action === 'add') {
    const name = str(req.data?.name, 60);
    const phone10 = str(req.data?.phone, 15).replace(/\D/g, '').replace(/^91(?=\d{10}$)/, '');
    if (name.length < 2) throw new HttpsError('invalid-argument', 'Enter the delivery partner\'s name.');
    if (!/^[6-9]\d{9}$/.test(phone10)) throw new HttpsError('invalid-argument', 'Enter a valid 10-digit mobile number.');
    const phone = '+91' + phone10;
    const user = await auth.getUserByPhoneNumber(phone).catch(() => auth.createUser({ phoneNumber: phone, displayName: name }));
    const current = (user.customClaims?.role as string | undefined) ?? '';
    if (current === 'admin' || current === 'staff') throw new HttpsError('failed-precondition', 'This number belongs to restaurant staff.');
    await auth.setCustomUserClaims(user.uid, { ...(user.customClaims ?? {}), role: 'delivery' });
    await db.collection('users').doc(user.uid).set({
      role: 'delivery', name, phone, phone10, partnerSince: FieldValue.serverTimestamp(),
    }, { merge: true });
    return { uid: user.uid };
  }
  if (action === 'remove') {
    const uid = str(req.data?.uid, 128);
    const user = await auth.getUser(uid).catch(() => null);
    if (!user || user.customClaims?.role !== 'delivery') throw new HttpsError('not-found', 'Delivery partner not found.');
    const active = await ORDERS.where('riderUid', '==', uid).where('status', 'in', ['PLACED', 'CONFIRMED', 'PREPARING', 'OUT_FOR_DELIVERY']).get();
    if (active.docs.some((d) => d.get('status') === 'OUT_FOR_DELIVERY')) {
      throw new HttpsError('failed-precondition', 'They are delivering an order right now. Remove them after it is delivered.');
    }
    await Promise.all(active.docs.map((d) => d.ref.update({ riderUid: null, riderName: null, riderPhone: null, updatedAt: FieldValue.serverTimestamp() })));
    const { role: _r, ...rest } = user.customClaims ?? {};
    void _r;
    await auth.setCustomUserClaims(uid, rest);
    await auth.revokeRefreshTokens(uid);
    await db.collection('users').doc(uid).set({ role: FieldValue.delete(), partnerSince: FieldValue.delete() }, { merge: true });
    return { ok: true, unassigned: active.size };
  }
  throw new HttpsError('invalid-argument', 'Unknown action.');
}));

async function riderInfo(uid: string) {
  const u = (await db.collection('users').doc(uid).get()).data();
  if (!u || u.role !== 'delivery') throw new HttpsError('failed-precondition', 'That person is not an active delivery partner.');
  return { riderUid: uid, riderName: String(u.name || 'Delivery partner'), riderPhone: String(u.phone10 || String(u.phone || '').replace(/^\+91/, '')) };
}

/** Staff assign (or unassign) a delivery partner to a delivery order before it leaves the restaurant. */
export const assignRider = onCall(async (req) => wrap(async () => {
  requireStaff(req);
  const ref = ORDERS.doc(str(req.data?.orderId, 40));
  const riderUid = str(req.data?.riderUid, 128);
  const info = riderUid ? await riderInfo(riderUid) : { riderUid: null, riderName: null, riderPhone: null };
  await db.runTransaction(async (tx) => {
    const d = (await tx.get(ref)).data();
    if (!d) throw new HttpsError('not-found', 'Order not found.');
    if (d.type !== 'DELIVERY') throw new HttpsError('failed-precondition', 'Only delivery orders need a delivery partner.');
    if (!['PLACED', 'CONFIRMED', 'PREPARING'].includes(d.status)) throw new HttpsError('failed-precondition', 'The delivery partner can only be changed before the order leaves the restaurant.');
    tx.update(ref, { ...info, updatedAt: FieldValue.serverTimestamp() });
  });
  return { ok: true };
}));

/** Delivery partner actions: ACCEPT an available order, RELEASE it, PICKED_UP (out for delivery) and DELIVERED. */
export const riderAction = onCall(async (req) => wrap(async () => {
  const uid = requireRider(req);
  const ref = ORDERS.doc(str(req.data?.orderId, 40));
  const action = str(req.data?.action, 20);
  const me = action === 'ACCEPT' ? await riderInfo(uid) : null;
  await db.runTransaction(async (tx) => {
    const d = (await tx.get(ref)).data();
    if (!d || d.type !== 'DELIVERY') throw new HttpsError('not-found', 'Order not found.');
    const now = Timestamp.now();
    const base = { updatedBy: uid, updatedAt: FieldValue.serverTimestamp() };
    if (action === 'ACCEPT') {
      if (d.riderUid) throw new HttpsError('failed-precondition', d.riderUid === uid ? 'This order is already yours.' : 'Another delivery partner has already taken this order.');
      if (!['CONFIRMED', 'PREPARING'].includes(d.status)) throw new HttpsError('failed-precondition', 'This order is no longer available.');
      tx.update(ref, { ...me!, ...base });
      return;
    }
    if (d.riderUid !== uid) throw new HttpsError('permission-denied', 'This order is assigned to someone else.');
    if (action === 'RELEASE') {
      if (d.status === 'OUT_FOR_DELIVERY') throw new HttpsError('failed-precondition', 'You have already picked up this order.');
      tx.update(ref, { riderUid: null, riderName: null, riderPhone: null, ...base });
    } else if (action === 'PICKED_UP') {
      if (!['CONFIRMED', 'PREPARING'].includes(d.status)) throw new HttpsError('failed-precondition', 'This order cannot be picked up now.');
      const steps = d.status === 'CONFIRMED'
        ? [{ status: 'PREPARING', at: now, note: '' }, { status: 'OUT_FOR_DELIVERY', at: now, note: `Picked up by ${d.riderName}` }]
        : [{ status: 'OUT_FOR_DELIVERY', at: now, note: `Picked up by ${d.riderName}` }];
      tx.update(ref, { status: 'OUT_FOR_DELIVERY', pickedUpAt: FieldValue.serverTimestamp(), timeline: FieldValue.arrayUnion(...steps), ...base });
    } else if (action === 'DELIVERED') {
      if (d.status !== 'OUT_FOR_DELIVERY') throw new HttpsError('failed-precondition', 'Pick up the order before marking it delivered.');
      tx.update(ref, {
        status: 'COMPLETED', completedAt: FieldValue.serverTimestamp(),
        timeline: FieldValue.arrayUnion({ status: 'COMPLETED', at: now, note: `Delivered by ${d.riderName}` }),
        ...(d.paymentMethod === 'COD' ? { cashCollected: d.total } : {}), ...base,
      });
    } else throw new HttpsError('invalid-argument', 'Unknown action.');
  });
  return { ok: true };
}));

// ---- Road route + ETA for live tracking (Google Routes API, called from the server only)
async function computeRoute(orderId: string, origin: { lat: number; lng: number }) {
  const key = ROUTES_API_KEY.value();
  if (!key) return;
  const a = (await ORDERS.doc(orderId).get()).get('address') as { lat?: number; lng?: number } | undefined;
  if (typeof a?.lat !== 'number' || typeof a?.lng !== 'number') return;
  const res = await fetch('https://routes.googleapis.com/directions/v2:computeRoutes', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-Goog-Api-Key': key, 'X-Goog-FieldMask': 'routes.duration,routes.distanceMeters,routes.polyline.encodedPolyline' },
    body: JSON.stringify({
      origin: { location: { latLng: { latitude: origin.lat, longitude: origin.lng } } },
      destination: { location: { latLng: { latitude: a.lat, longitude: a.lng } } },
      travelMode: 'TWO_WHEELER', routingPreference: 'TRAFFIC_UNAWARE', languageCode: 'en-IN', units: 'METRIC',
    }),
  });
  if (!res.ok) { logger.warn('route failed', { status: res.status, body: (await res.text()).slice(0, 300) }); return; }
  const r = ((await res.json()) as { routes?: Array<{ duration?: string; distanceMeters?: number; polyline?: { encodedPolyline?: string } }> }).routes?.[0];
  if (!r?.polyline?.encodedPolyline) return;
  await db.collection('deliveryRoutes').doc(orderId).set({
    polyline: r.polyline.encodedPolyline, distanceMeters: r.distanceMeters ?? 0,
    durationSec: parseInt(String(r.duration ?? '0'), 10) || 0,
    originLat: origin.lat, originLng: origin.lng, computedAt: FieldValue.serverTimestamp(),
  });
}

/** Refreshes the road route from the delivery partner's position at most every 90 seconds. */
export const onRiderMoved = onDocumentWritten('riderLocations/{orderId}', async (event) => {
  const loc = event.data?.after.data();
  if (!loc) return;
  const id = event.params.orderId;
  const prev = (await db.collection('deliveryRoutes').doc(id).get()).data();
  const age = prev?.computedAt ? Date.now() - (prev.computedAt as Timestamp).toMillis() : Infinity;
  const moved = prev ? Math.hypot((loc.lat - prev.originLat) * 111, (loc.lng - prev.originLng) * 108) : Infinity;
  if (age < 90_000 && moved < 0.4) return;
  if (age < 30_000) return;
  await computeRoute(id, { lat: loc.lat, lng: loc.lng }).catch((e) => logger.warn('route error', e));
});

async function notifyRiders(p: Push) {
  const riders = await db.collection('users').where('role', '==', 'delivery').get();
  await Promise.all(riders.docs.map((s) => sendToTokens(s.ref, (s.get('fcmTokens') as string[] | undefined) ?? [], p).catch((e) => logger.warn('rider push failed', e))));
}

// =====================================================================================
// Notifications
// =====================================================================================
interface Push {
  title: string; body: string; channel: 'orders' | 'bookings' | 'staff_new_orders' | 'delivery_jobs';
  orderId?: string; target?: string;
  /** Short context line shown next to the app name, e.g. "Order #1003". */
  subtext?: string;
  /** Extra lines for the expanded view, e.g. the items in an order. */
  lines?: string[];
  /** Label for the notification's button, e.g. "View order". */
  action?: string;
}

async function sendToTokens(userRef: DocumentReference, tokens: string[], p: Push) {
  if (!tokens.length) return;
  const data: Record<string, string> = { title: p.title, body: p.body, channel: p.channel };
  if (p.orderId) data.orderId = p.orderId;
  if (p.target) data.target = p.target;
  if (p.subtext) data.subtext = p.subtext;
  if (p.lines?.length) data.lines = JSON.stringify(p.lines.slice(0, 6));
  if (p.action) data.action = p.action;
  const res = await getMessaging().sendEachForMulticast({ tokens, data, android: { priority: 'high', ttl: 6 * 3600 * 1000 } });
  const dead = res.responses.map((r, i) => (!r.success && ['messaging/registration-token-not-registered', 'messaging/invalid-registration-token'].includes(r.error?.code ?? '') ? tokens[i] : null)).filter(Boolean);
  if (dead.length) await userRef.update({ fcmTokens: FieldValue.arrayRemove(...dead) });
}

async function notifyUser(uid: string, p: Push) {
  if (!uid) return;
  const userRef = db.collection('users').doc(uid);
  await userRef.collection('notifications').add({ title: p.title, body: p.body, orderId: p.orderId ?? null, read: false, createdAt: FieldValue.serverTimestamp() });
  const tokens = ((await userRef.get()).get('fcmTokens') as string[] | undefined) ?? [];
  await sendToTokens(userRef, tokens, p).catch((e) => logger.warn('push failed', e));
}

async function notifyStaff(p: Push) {
  const staff = await db.collection('users').where('role', 'in', ['admin', 'staff']).get();
  await Promise.all(staff.docs.map((s) => sendToTokens(s.ref, (s.get('fcmTokens') as string[] | undefined) ?? [], p).catch((e) => logger.warn('staff push failed', e))));
}

async function stopStaffAlarm(orderId: string) {
  const staff = await db.collection('users').where('role', 'in', ['admin', 'staff']).get();
  const tokens = staff.docs.flatMap((s) => (s.get('fcmTokens') as string[] | undefined) ?? []);
  if (!tokens.length) return;
  await getMessaging().sendEachForMulticast({ tokens, data: { type: 'stop_alarm', orderId }, android: { priority: 'high', ttl: 3600 * 1000 } });
}

const inr = (v: number) => '₹' + Number(v || 0).toLocaleString('en-IN');

/** "13:30" -> "1:30 PM" */
function time12(hhmm: string | null | undefined): string | null {
  const m = /^(\d{2}):(\d{2})$/.exec(hhmm ?? '');
  if (!m) return null;
  const h = Number(m[1]);
  return `${((h + 11) % 12) + 1}:${m[2]} ${h < 12 ? 'AM' : 'PM'}`;
}

function itemLines(o: Record<string, unknown>): string[] {
  const items = (o.items as Array<{ name: string; qty: number }> | undefined) ?? [];
  const lines = items.slice(0, 5).map((i) => `${i.qty} × ${i.name}`);
  if (items.length > 5) lines.push(`+ ${items.length - 5} more item${items.length - 5 === 1 ? '' : 's'}`);
  return lines;
}

function itemCount(o: Record<string, unknown>): number {
  return ((o.items as Array<{ qty: number }> | undefined) ?? []).reduce((n, i) => n + (Number(i.qty) || 0), 0);
}

/** Customer-facing status messages: calm, specific, no slang. */
const STATUS_TEXT: Record<string, (o: Record<string, unknown>) => [string, string]> = {
  PLACED: () => ['Order placed', 'Parichayam has received your order and will confirm it shortly.'],
  CONFIRMED: (o) => ['Order confirmed', `The kitchen has accepted your order. Estimated ${o.type === 'DELIVERY' ? 'delivery' : 'ready'} time: about ${o.etaMinutes ?? 25} minutes.`],
  PREPARING: () => ['Preparing your order', 'Your food is being freshly prepared.'],
  READY: (o) => ['Ready for pickup', `Your order is packed and waiting at Parichayam, Angallu (near MITS College).${o.pickupCode ? ` At the counter, tell your name or pickup code ${o.pickupCode}.` : ''}`],
  OUT_FOR_DELIVERY: (o) => ['Out for delivery', o.riderName ? `${o.riderName} has picked up your order and is on the way. Track it live on the map.` : 'Your order has left the restaurant and is on its way.'],
  COMPLETED: (o) => [o.type === 'DELIVERY' ? 'Order delivered' : 'Order picked up', 'Thank you for ordering from Parichayam. Tap to rate your order.'],
  CANCELLED: () => ['Order cancelled', ''],
};

export const onOrderWritten = onDocumentWritten('orders/{orderId}', async (event) => {
  const before = event.data?.before.data();
  const after = event.data?.after.data();
  if (!after) return;
  const id = event.params.orderId;
  const n = String(after.number ?? id.slice(0, 6));
  const ref = `Order #${n}`;
  const newlyPlaced = after.status === 'PLACED' && (!before || before.status === 'AWAITING_PAYMENT');
  if (newlyPlaced) {
    const count = itemCount(after);
    const mode = after.type === 'DELIVERY'
      ? 'Delivery'
      : `Takeaway · ${time12(after.pickupTime) ? 'pickup ' + time12(after.pickupTime) : 'as soon as ready'}`;
    const pay = after.paymentStatus === 'PAID' ? 'Paid online' : (after.type === 'DELIVERY' ? 'Cash on delivery' : 'Pay at pickup');
    await notifyStaff({
      title: `New order #${n} · ${inr(after.total)}`,
      body: `${after.customerName || 'Customer'} · ${count} item${count === 1 ? '' : 's'} · ${mode}`,
      subtext: pay,
      lines: [...itemLines(after), ...(after.instructions ? [`Note: ${String(after.instructions).slice(0, 80)}`] : [])],
      action: 'View order',
      channel: 'staff_new_orders', orderId: id, target: 'admin',
    });
  }
  // The order was handled (accepted, rejected or cancelled): stop the new-order alarm on every staff phone.
  if (before?.status === 'PLACED' && after.status !== 'PLACED') {
    await stopStaffAlarm(id).catch((e) => logger.warn('stop alarm failed', e));
  }
  // Delivery partners: a new delivery is ready to be taken, or one was assigned to a partner by staff.
  if (after.type === 'DELIVERY' && after.status === 'CONFIRMED' && before?.status !== 'CONFIRMED' && !after.riderUid) {
    await notifyRiders({
      title: `New delivery available · #${n}`, body: `${after.address?.line ?? 'Delivery'} · ${inr(after.total)}`,
      subtext: after.paymentMethod === 'COD' ? `Collect ${inr(after.total)} cash` : 'Paid online',
      action: 'View order', channel: 'delivery_jobs', orderId: id, target: 'delivery',
    });
  }
  if (after.riderUid && after.riderUid !== before?.riderUid && after.updatedBy !== after.riderUid) {
    const u = await db.collection('users').doc(after.riderUid).get();
    await sendToTokens(u.ref, (u.get('fcmTokens') as string[] | undefined) ?? [], {
      title: `Delivery assigned · #${n}`, body: `${after.customerName} · ${after.address?.line ?? ''}`.trim(),
      subtext: after.paymentMethod === 'COD' ? `Collect ${inr(after.total)} cash` : 'Paid online',
      action: 'View order', channel: 'delivery_jobs', orderId: id, target: 'delivery',
    }).catch((e) => logger.warn('rider push failed', e));
  }
  if (after.status === 'OUT_FOR_DELIVERY' && before?.status !== 'OUT_FOR_DELIVERY') {
    await computeRoute(id, { lat: DEFAULT_SETTINGS.restaurantLat, lng: DEFAULT_SETTINGS.restaurantLng }).catch((e) => logger.warn('route error', e));
  }
  if (before && before.status === after.status) {
    if (before.paymentStatus !== 'REFUNDED' && after.paymentStatus === 'REFUNDED') {
      await notifyUser(after.userId, {
        title: 'Refund processed', body: `${inr(after.total)} has been refunded to your original payment method. It may take 5–7 working days to appear.`,
        subtext: ref, channel: 'orders', orderId: id, action: 'View order',
      });
    }
    return;
  }
  if (after.status === 'AWAITING_PAYMENT') return;
  // Delivery finished or cancelled: stop exposing the delivery person's location.
  if (before?.status === 'OUT_FOR_DELIVERY') {
    await Promise.all(['riderLocations', 'deliveryRoutes'].map((c) => db.collection(c).doc(id).delete().catch((e) => logger.warn('tracking cleanup failed', e))));
  }
  if (after.status === 'CANCELLED' && after.cancelledBy === 'customer') return; // they just did it themselves
  const [title, body0] = (STATUS_TEXT[after.status] ?? (() => ['Order updated', '']))(after);
  const body = after.status === 'CANCELLED'
    ? [after.cancelReason ? `Reason: ${after.cancelReason}.` : 'The restaurant could not accept this order.',
       ['REFUND_PENDING', 'PAID'].includes(after.paymentStatus) ? 'Your refund has been started.' : ''].join(' ').trim()
    : body0;
  await notifyUser(after.userId, {
    title, body, subtext: ref, channel: 'orders', orderId: id,
    action: after.status === 'COMPLETED' ? 'Rate order' : 'Track order',
  });
});

export const onReservationCreated = onDocumentCreated('reservations/{id}', async (event) => {
  const d = event.data?.data();
  if (!d) return;
  const kind = String(d.type ?? 'TABLE').replace('_', ' ').toLowerCase();
  await notifyStaff({
    title: `New booking request · ${d.guests} guest${Number(d.guests) === 1 ? '' : 's'}`,
    body: `${d.name} · ${kind.charAt(0).toUpperCase() + kind.slice(1)} on ${d.date} at ${time12(d.time) ?? d.time}`,
    subtext: 'Awaiting your reply',
    lines: d.notes ? [`Note: ${String(d.notes).slice(0, 80)}`] : undefined,
    action: 'Review booking',
    channel: 'bookings', target: 'admin/bookings',
  });
});

/** Marks the order as rated once its customer leaves a review (rules already checked ownership). */
export const onReviewCreated = onDocumentCreated('reviews/{orderId}', async (event) => {
  const r = event.data?.data();
  if (!r) return;
  const ref = ORDERS.doc(event.params.orderId);
  const o = (await ref.get()).data();
  if (o && o.userId === r.userId) {
    await ref.update({ rated: true, rating: r.rating });
    // Context for the admin Ratings screen (clients cannot write these fields).
    await event.data!.ref.update({ customerName: o.customerName ?? '', orderNumber: o.number ?? null, orderType: o.type ?? null });
  }
});

/** Creates the profile document with the verified phone number on first login. */
export const onUserCreated = v1.region(REGION).auth.user().onCreate(async (user) => {
  const ref = db.collection('users').doc(user.uid);
  await db.runTransaction(async (tx) => {
    const s = await tx.get(ref);
    const phone = (user.phoneNumber ?? '').replace(/^\+91/, '');
    if (!s.exists) tx.set(ref, { phone: user.phoneNumber ?? '', phone10: phone, createdAt: FieldValue.serverTimestamp() });
    else if (!s.get('createdAt')) tx.update(ref, { createdAt: FieldValue.serverTimestamp(), phone10: phone });
  });
});
