import { test } from 'node:test';
import assert from 'node:assert/strict';
import { quote, normaliseCart, couponDiscount, canMove, isOpen, DEFAULT_SETTINGS, MenuRow, PricingError } from '../src/pricing';

const menu = new Map<string, MenuRow>([
  ['chicken-dum-biryani', { id: 'chicken-dum-biryani', name: 'Chicken Dum Biryani', price: 129, veg: false, available: true }],
  ['paneer-biryani', { id: 'paneer-biryani', name: 'Paneer Biryani', price: 149, veg: true, available: true }],
  ['sold-out', { id: 'sold-out', name: 'Sold Out Dish', price: 99, veg: true, available: false }],
]);
const S = DEFAULT_SETTINGS;
const near = { lat: S.restaurantLat + 0.009, lng: S.restaurantLng }; // ~1 km
const far = { lat: S.restaurantLat + 0.05, lng: S.restaurantLng };   // ~5.5 km
const NOW = Date.UTC(2026, 11, 8, 8, 0); // 13:30 IST

test('prices come from the menu, not the client', () => {
  const cart = normaliseCart([{ id: 'chicken-dum-biryani', qty: 2, price: 1 }, { id: 'paneer-biryani', qty: 1 }]);
  const q = quote(cart, menu, S, 'TAKEAWAY', null, null, NOW);
  assert.equal(q.subtotal, 129 * 2 + 149);
  assert.equal(q.total, q.subtotal);
});

test('free delivery within 3 km, refused outside the radius', () => {
  const cart = normaliseCart([{ id: 'paneer-biryani', qty: 1 }]);
  const a = quote(cart, menu, S, 'DELIVERY', near, null, NOW);
  assert.equal(a.deliveryAvailable, true); assert.equal(a.deliveryFee, 0);
  const b = quote(cart, menu, S, 'DELIVERY', far, null, NOW);
  assert.equal(b.deliveryAvailable, false); assert.match(b.deliveryMessage ?? '', /Takeaway is available/);
  const c = quote(cart, menu, S, 'DELIVERY', { lat: null, lng: null }, null, NOW);
  assert.equal(c.deliveryAvailable, false);
});

test('unavailable items are reported, not charged', () => {
  const q = quote(normaliseCart([{ id: 'sold-out', qty: 1 }, { id: 'ghost', qty: 1 }]), menu, S, 'TAKEAWAY', null, null, NOW);
  assert.deepEqual(q.unavailable, ['Sold Out Dish', 'ghost']);
  assert.equal(q.subtotal, 0);
});

test('cart validation rejects bad quantities', () => {
  assert.throws(() => normaliseCart([{ id: 'x', qty: 0 }]), PricingError);
  assert.throws(() => normaliseCart([{ id: 'x', qty: 1.5 }]), PricingError);
  assert.throws(() => normaliseCart([]), PricingError);
  assert.equal(normaliseCart([{ id: 'x', qty: 15 }, { id: 'x', qty: 15 }])[0].qty, 20);
});

test('coupons: min order, cap, expiry', () => {
  const pct = { code: 'SAVE10', type: 'PERCENT' as const, value: 10, minOrder: 200, maxDiscount: 30, expiresAtMs: null, active: true };
  assert.equal(couponDiscount(pct, 150, NOW).discount, 0);
  assert.equal(couponDiscount(pct, 250, NOW).discount, 25);
  assert.equal(couponDiscount(pct, 1000, NOW).discount, 30);
  assert.equal(couponDiscount({ ...pct, expiresAtMs: NOW - 1 }, 1000, NOW).discount, 0);
  assert.equal(couponDiscount({ ...pct, type: 'FLAT', value: 500, minOrder: 0 }, 100, NOW).discount, 100);
});

test('status transitions follow the kitchen flow', () => {
  assert.ok(canMove('PLACED', 'CONFIRMED', 'DELIVERY'));
  assert.ok(canMove('PREPARING', 'OUT_FOR_DELIVERY', 'DELIVERY'));
  assert.ok(!canMove('PREPARING', 'OUT_FOR_DELIVERY', 'TAKEAWAY'));
  assert.ok(!canMove('AWAITING_PAYMENT', 'CONFIRMED', 'DELIVERY'));
  assert.ok(!canMove('PLACED', 'COMPLETED', 'DELIVERY'));
});

test('opening hours use India time', () => {
  assert.ok(isOpen(S, NOW));                                   // 13:30 IST
  assert.ok(!isOpen(S, Date.UTC(2026, 11, 8, 2, 0)));          // 07:30 IST
  assert.ok(!isOpen(S, Date.UTC(2026, 11, 8, 17, 45)));        // 23:15 IST
});

import { createHmac } from 'node:crypto';
import { verifyCheckoutSignature, verifyWebhookSignature } from '../src/razorpay';

test('Razorpay signatures are verified with the secret', () => {
  const secret = 'test_secret_only_for_unit_tests';
  const sig = createHmac('sha256', secret).update('order_1|pay_1').digest('hex');
  assert.ok(verifyCheckoutSignature('order_1', 'pay_1', sig, secret));
  assert.ok(!verifyCheckoutSignature('order_1', 'pay_2', sig, secret));
  assert.ok(!verifyCheckoutSignature('order_1', 'pay_1', 'forged', secret));
  const body = Buffer.from('{"event":"payment.captured"}');
  const wsig = createHmac('sha256', secret).update(body).digest('hex');
  assert.ok(verifyWebhookSignature(body, wsig, secret));
  assert.ok(!verifyWebhookSignature(Buffer.from('{}'), wsig, secret));
});
