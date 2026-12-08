import { createHmac, timingSafeEqual } from 'node:crypto';

/** Minimal Razorpay REST client (Orders, Payments, Refunds). Secrets are passed in from Secret Manager. */
export class Razorpay {
  constructor(private keyId: string, private keySecret: string) {}

  private async req<T>(method: string, path: string, body?: unknown): Promise<T> {
    const res = await fetch(`https://api.razorpay.com/v1${path}`, {
      method,
      headers: {
        Authorization: 'Basic ' + Buffer.from(`${this.keyId}:${this.keySecret}`).toString('base64'),
        'Content-Type': 'application/json',
      },
      body: body ? JSON.stringify(body) : undefined,
    });
    const json = (await res.json().catch(() => ({}))) as Record<string, unknown>;
    if (!res.ok) {
      const err = (json.error as Record<string, unknown> | undefined)?.description ?? res.statusText;
      throw new Error(`Razorpay ${method} ${path} failed: ${err}`);
    }
    return json as T;
  }

  createOrder(amountPaise: number, receipt: string, notes: Record<string, string>) {
    return this.req<{ id: string; amount: number; status: string }>('POST', '/orders', {
      amount: amountPaise, currency: 'INR', receipt: receipt.slice(0, 40), notes,
    });
  }
  orderPayments(razorpayOrderId: string) {
    return this.req<{ items: { id: string; status: string; amount: number; order_id: string }[] }>('GET', `/orders/${razorpayOrderId}/payments`);
  }
  payment(paymentId: string) {
    return this.req<{ id: string; status: string; amount: number; order_id: string; currency: string }>('GET', `/payments/${paymentId}`);
  }
  capture(paymentId: string, amountPaise: number) {
    return this.req('POST', `/payments/${paymentId}/capture`, { amount: amountPaise, currency: 'INR' });
  }
  refund(paymentId: string, amountPaise: number, notes: Record<string, string>) {
    return this.req<{ id: string; status: string }>('POST', `/payments/${paymentId}/refund`, { amount: amountPaise, speed: 'normal', notes });
  }
}

function safeEqualHex(a: string, b: string): boolean {
  const x = Buffer.from(a, 'utf8'), y = Buffer.from(b, 'utf8');
  return x.length === y.length && timingSafeEqual(x, y);
}

/** Checkout signature: HMAC_SHA256(order_id + "|" + payment_id, key_secret). */
export function verifyCheckoutSignature(razorpayOrderId: string, paymentId: string, signature: string, keySecret: string): boolean {
  const expected = createHmac('sha256', keySecret).update(`${razorpayOrderId}|${paymentId}`).digest('hex');
  return safeEqualHex(expected, signature);
}

/** Webhook signature: HMAC_SHA256(raw body, webhook secret). */
export function verifyWebhookSignature(rawBody: Buffer, signature: string, webhookSecret: string): boolean {
  const expected = createHmac('sha256', webhookSecret).update(rawBody).digest('hex');
  return safeEqualHex(expected, signature);
}
