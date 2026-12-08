/**
 * Parichayam Cafe & Restaurant — Cloud Functions (Firebase Functions v2, region asia-south1).
 *
 * The Android app never decides prices, payment status or order status. Everything that touches
 * money or the kitchen goes through these functions, which re-read prices from Firestore and verify
 * Razorpay payments with the secret key held in Secret Manager.
 */
import { createHash } from 'node:crypto';
import { initializeApp } from 'firebase-admin/app';
import { getFirestore, FieldValue, Timestamp, DocumentData, DocumentReference } from 'firebase-admin/firestore';
import { getMessaging } from 'firebase-admin/messaging';
import { getAuth } from 'firebase-admin/auth';
import { setGlobalOptions, logger } from 'firebase-functions/v2';
import { onCall, onRequest, HttpsError, CallableRequest } from 'firebase-functions/v2/https';
import { onDocumentCreated, onDocumentWritten } from 'firebase-functions/v2/firestore';
import { onSchedule } from 'firebase-functions/v2/scheduler';
import { defineSecret, defineString } from 'firebase-functions/params';
import * as v1 from 'firebase-functions/v1';
import {
  quote as priceQuote, normaliseCart, toSettings, isOpen, canMove, PricingError, MenuRow, CouponRow, Settings, Quote,
} from './pricing';
import { Razorpay, verifyCheckoutSignature, verifyWebhookSignature } from './razorpay';

initializeApp();
const db = getFirestore();
const REGION = 'asia-south1';
setGlobalOptions({ region: REGION, maxInstances: 10 });

// ---- Configuration (set with `firebase functions:secrets:set` / .env — see README). Never shipped in the app.
const RAZORPAY_KEY_ID = defineString('RAZORPAY_KEY_ID', { default: 'not-configured', description: 'Razorpay key id (rzp_test_… or rzp_live_…). Public value.' });
const RAZORPAY_KEY_SECRET = defineSecret('RAZORPAY_KEY_SECRET');
const RAZORPAY_WEBHOOK_SECRET = defineSecret('RAZORPAY_WEBHOOK_SECRET');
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

  const now = Timestamp.now();
  const status = method === 'ONLINE' ? 'AWAITING_PAYMENT' : 'PLACED';
  const order = {
    userId: uid, items: q.lines, subtotal: q.subtotal, discount: q.discount, deliveryFee: q.deliveryFee, total: q.total,
    couponCode: q.couponApplied, type, status, paymentMethod: method, paymentStatus: method === 'ONLINE' ? 'PENDING' : 'COD',
    customerName, phone, address, distanceKm: q.distanceKm, pickupTime, instructions, etaMinutes: q.etaMinutes,
    timeline: [{ status, at: now, note: method === 'ONLINE' ? 'Waiting for payment' : '' }],
    cancelReason: null, rated: false, razorpayOrderId: null, paymentId: null,
    createdAt: FieldValue.serverTimestamp(), updatedAt: FieldValue.serverTimestamp(),
  };

  const number = await db.runTransaction(async (tx) => {
    const counterRef = db.doc('counters/orders');
    const [counter, again] = await Promise.all([tx.get(counterRef), tx.get(orderRef)]);
    if (again.exists) return again.get('number') as string;
    const next = (Number(counter.get('next')) || 1000) + 1;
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
  await notifyUser(d.userId, { title, body, channel: 'bookings', target: 'my_bookings' });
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
// Notifications
// =====================================================================================
interface Push { title: string; body: string; channel: 'orders' | 'bookings' | 'staff_new_orders'; orderId?: string; target?: string }

async function sendToTokens(userRef: DocumentReference, tokens: string[], p: Push) {
  if (!tokens.length) return;
  const data: Record<string, string> = { title: p.title, body: p.body, channel: p.channel };
  if (p.orderId) data.orderId = p.orderId;
  if (p.target) data.target = p.target;
  const res = await getMessaging().sendEachForMulticast({ tokens, data, android: { priority: 'high' } });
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

const STATUS_TEXT: Record<string, (n: string, type: string) => [string, string]> = {
  PLACED: (n) => [`Order #${n} placed`, 'The restaurant will confirm it shortly.'],
  CONFIRMED: (n) => [`Order #${n} confirmed`, 'The kitchen has accepted your order.'],
  PREPARING: (n) => [`Order #${n} is being prepared`, 'Your food is on the stove.'],
  READY: (n) => [`Order #${n} is ready`, 'Your order is ready for pickup at Parichayam, Angallu.'],
  OUT_FOR_DELIVERY: (n) => [`Order #${n} is on the way`, 'Your order is out for delivery.'],
  COMPLETED: (n, t) => [`Order #${n} ${t === 'DELIVERY' ? 'delivered' : 'completed'}`, 'Enjoy your meal! Tap to rate your order.'],
  CANCELLED: (n) => [`Order #${n} cancelled`, ''],
};

export const onOrderWritten = onDocumentWritten('orders/{orderId}', async (event) => {
  const before = event.data?.before.data();
  const after = event.data?.after.data();
  if (!after) return;
  const id = event.params.orderId;
  const n = String(after.number ?? id.slice(0, 6));
  const newlyPlaced = after.status === 'PLACED' && (!before || before.status === 'AWAITING_PAYMENT');
  if (newlyPlaced) {
    const where = after.type === 'DELIVERY' ? 'Delivery' : `Takeaway${after.pickupTime ? ' at ' + after.pickupTime : ''}`;
    await notifyStaff({ title: `New order #${n} · ₹${after.total}`, body: `${where} · ${after.customerName} · ${after.paymentStatus === 'PAID' ? 'Paid online' : 'Pay on delivery/pickup'}`, channel: 'staff_new_orders', orderId: id, target: 'admin' });
  }
  if (before && before.status === after.status) {
    if (before.paymentStatus !== 'REFUNDED' && after.paymentStatus === 'REFUNDED') {
      await notifyUser(after.userId, { title: `Refund processed for #${n}`, body: `₹${after.total} is on its way back to your account.`, channel: 'orders', orderId: id });
    }
    return;
  }
  if (after.status === 'AWAITING_PAYMENT') return;
  const [title, body0] = (STATUS_TEXT[after.status] ?? ((x: string) => [`Order #${x} updated`, '']))(n, after.type);
  const body = after.status === 'CANCELLED'
    ? `${after.cancelReason ?? ''}${['REFUND_PENDING', 'PAID'].includes(after.paymentStatus) ? ' Your refund has been started.' : ''}`.trim() || 'Your order was cancelled.'
    : body0;
  if (after.status === 'CANCELLED' && after.cancelledBy === 'customer') return; // they just did it themselves
  await notifyUser(after.userId, { title, body, channel: 'orders', orderId: id });
});

export const onReservationCreated = onDocumentCreated('reservations/{id}', async (event) => {
  const d = event.data?.data();
  if (!d) return;
  await notifyStaff({ title: `New booking request · ${d.guests} guests`, body: `${String(d.type).replace('_', ' ')} on ${d.date} at ${d.time} · ${d.name}`, channel: 'bookings', target: 'admin/bookings' });
});

/** Marks the order as rated once its customer leaves a review (rules already checked ownership). */
export const onReviewCreated = onDocumentCreated('reviews/{orderId}', async (event) => {
  const r = event.data?.data();
  if (!r) return;
  const ref = ORDERS.doc(event.params.orderId);
  const o = (await ref.get()).data();
  if (o && o.userId === r.userId) await ref.update({ rated: true, rating: r.rating });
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
