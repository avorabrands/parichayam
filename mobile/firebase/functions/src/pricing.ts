/**
 * Pure pricing and delivery rules. No Firebase imports, so it is unit-tested directly.
 * Every amount is in whole rupees. The client never sends prices; they come from menu_items.
 */

export interface MenuRow { id: string; name: string; price: number; veg: boolean; available: boolean }
export interface CartInput { id: string; qty: number; note?: string | null }
export interface Settings {
  deliveryEnabled: boolean; takeawayEnabled: boolean; codEnabled: boolean; onlinePaymentEnabled: boolean;
  restaurantLat: number; restaurantLng: number; maxRadiusKm: number; freeRadiusKm: number;
  chargeBeyondFree: number; minOrderValue: number; prepMinutes: number; deliveryMinutes: number;
  openTime: string; closeTime: string;
}
export interface CouponRow {
  code: string; type: 'PERCENT' | 'FLAT'; value: number; minOrder: number; maxDiscount: number;
  expiresAtMs: number | null; active: boolean;
}
export interface Point { lat: number | null | undefined; lng: number | null | undefined }

/** Defaults: location from the restaurant website; 4 km covers all of Angallu (free delivery); the rest are editable placeholders. */
export const DEFAULT_SETTINGS: Settings = {
  deliveryEnabled: true, takeawayEnabled: true, codEnabled: true, onlinePaymentEnabled: true,
  restaurantLat: 13.6318002, restaurantLng: 78.4823367, maxRadiusKm: 4, freeRadiusKm: 4,
  chargeBeyondFree: 0, minOrderValue: 0, prepMinutes: 25, deliveryMinutes: 20,
  openTime: '11:00', closeTime: '23:00',
};

export const MAX_LINES = 30;
export const MAX_QTY = 20;

export class PricingError extends Error {}

export interface PricedLine { id: string; name: string; price: number; qty: number; veg: boolean; note: string }
export interface Quote {
  lines: PricedLine[]; subtotal: number; discount: number; deliveryFee: number; total: number;
  couponApplied: string | null; couponMessage: string | null;
  deliveryAvailable: boolean; deliveryMessage: string | null; distanceKm: number | null;
  unavailable: string[]; minOrderShortfall: number; etaMinutes: number;
}

export function distanceKm(lat1: number, lng1: number, lat2: number, lng2: number): number {
  const r = 6371;
  const toRad = (d: number) => (d * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLng = toRad(lng2 - lng1);
  const a = Math.sin(dLat / 2) ** 2 + Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLng / 2) ** 2;
  return 2 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
}

/** Validates the raw cart shape coming from the client. */
export function normaliseCart(raw: unknown): CartInput[] {
  if (!Array.isArray(raw) || raw.length === 0) throw new PricingError('Your cart is empty.');
  if (raw.length > MAX_LINES) throw new PricingError('Too many different items in one order.');
  const merged = new Map<string, CartInput>();
  for (const r of raw) {
    const id = typeof r?.id === 'string' ? r.id.trim() : '';
    const qty = Number(r?.qty);
    if (!id || id.length > 80 || !Number.isInteger(qty) || qty < 1 || qty > MAX_QTY) throw new PricingError('Invalid item in cart.');
    const note = typeof r?.note === 'string' ? r.note.trim().slice(0, 140) : '';
    const prev = merged.get(id);
    merged.set(id, { id, qty: Math.min(MAX_QTY, (prev?.qty ?? 0) + qty), note: note || prev?.note || '' });
  }
  return [...merged.values()];
}

export function couponDiscount(c: CouponRow | null, subtotal: number, nowMs: number): { discount: number; message: string | null; applied: string | null } {
  if (!c) return { discount: 0, message: null, applied: null };
  if (!c.active) return { discount: 0, message: 'This coupon is not active.', applied: null };
  if (c.expiresAtMs != null && c.expiresAtMs < nowMs) return { discount: 0, message: 'This coupon has expired.', applied: null };
  if (subtotal < c.minOrder) return { discount: 0, message: `Add items worth ₹${c.minOrder - subtotal} more to use ${c.code}.`, applied: null };
  let d = c.type === 'FLAT' ? c.value : Math.floor((subtotal * c.value) / 100);
  if (c.type === 'PERCENT' && c.maxDiscount > 0) d = Math.min(d, c.maxDiscount);
  d = Math.max(0, Math.min(d, subtotal));
  return { discount: d, message: `${c.code} applied. You save ₹${d}.`, applied: c.code };
}

/** Minutes since midnight in India (UTC+5:30, no DST). */
export function istMinutes(nowMs: number): number {
  const m = Math.floor((nowMs / 60000 + 330) % 1440);
  return m < 0 ? m + 1440 : m;
}
export function hm(s: string): number {
  const m = /^(\d{1,2}):(\d{2})$/.exec(s ?? '');
  if (!m) return -1;
  return Number(m[1]) * 60 + Number(m[2]);
}
export function isOpen(s: Settings, nowMs: number): boolean {
  const open = hm(s.openTime), close = hm(s.closeTime), now = istMinutes(nowMs);
  if (open < 0 || close < 0) return true;
  return open <= close ? now >= open && now < close : now >= open || now < close; // handles past-midnight closing
}

export function quote(
  cart: CartInput[], menu: Map<string, MenuRow>, settings: Settings, orderType: 'DELIVERY' | 'TAKEAWAY',
  address: Point | null, coupon: CouponRow | null, nowMs: number,
): Quote {
  const unavailable: string[] = [];
  const lines: PricedLine[] = [];
  for (const c of cart) {
    const m = menu.get(c.id);
    if (!m || !m.available || !(m.price > 0)) { unavailable.push(m?.name ?? c.id); continue; }
    lines.push({ id: m.id, name: m.name, price: m.price, qty: c.qty, veg: m.veg, note: c.note ?? '' });
  }
  const subtotal = lines.reduce((s, l) => s + l.price * l.qty, 0);
  const cd = couponDiscount(coupon, subtotal, nowMs);

  let deliveryAvailable = true, deliveryMessage: string | null = null, distance: number | null = null, fee = 0, shortfall = 0;
  if (orderType === 'DELIVERY') {
    if (!settings.deliveryEnabled) {
      deliveryAvailable = false; deliveryMessage = 'Delivery is paused right now. Takeaway is available.';
    } else if (address?.lat == null || address?.lng == null) {
      deliveryAvailable = false; deliveryMessage = 'Pin your delivery location so we can check the distance.';
    } else {
      distance = Math.round(distanceKm(settings.restaurantLat, settings.restaurantLng, address.lat, address.lng) * 100) / 100;
      if (distance > settings.maxRadiusKm) {
        deliveryAvailable = false;
        deliveryMessage = `We currently deliver within ${settings.maxRadiusKm} km of the restaurant. Your location is about ${distance.toFixed(1)} km away. Takeaway is available.`;
      } else {
        fee = distance <= settings.freeRadiusKm ? 0 : Math.max(0, Math.round(settings.chargeBeyondFree));
        deliveryMessage = fee === 0 ? 'Free delivery' : `Delivery charge ₹${fee}`;
      }
    }
    shortfall = Math.max(0, settings.minOrderValue - subtotal);
  }
  const etaMinutes = settings.prepMinutes + (orderType === 'DELIVERY' ? settings.deliveryMinutes : 0);
  return {
    lines, subtotal, discount: cd.discount, deliveryFee: fee, total: Math.max(0, subtotal - cd.discount + fee),
    couponApplied: cd.applied, couponMessage: cd.message, deliveryAvailable, deliveryMessage, distanceKm: distance,
    unavailable, minOrderShortfall: shortfall, etaMinutes,
  };
}

/** Staff status transitions. Mirrors OrderStatus.next in the Android app. */
export const NEXT_STATUS: Record<string, (type: string) => string | null> = {
  PLACED: () => 'CONFIRMED',
  CONFIRMED: () => 'PREPARING',
  PREPARING: (t) => (t === 'DELIVERY' ? 'OUT_FOR_DELIVERY' : 'READY'),
  READY: () => 'COMPLETED',
  OUT_FOR_DELIVERY: () => 'COMPLETED',
};
export function canMove(from: string, to: string, type: string): boolean {
  return NEXT_STATUS[from]?.(type) === to;
}

export function toSettings(d: Record<string, unknown> | undefined): Settings {
  const s = { ...DEFAULT_SETTINGS };
  if (!d) return s;
  for (const k of Object.keys(s) as (keyof Settings)[]) {
    const v = d[k];
    if (typeof v === typeof s[k]) (s as Record<string, unknown>)[k] = v;
  }
  return s;
}
