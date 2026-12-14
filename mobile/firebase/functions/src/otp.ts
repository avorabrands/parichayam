/**
 * Login OTP sent from the restaurant's own DLT-registered SMS sender (MSG91), so customers
 * see "PRCHYM" instead of a Firebase/Google sender.
 *
 * Off by default: while SMS_PROVIDER is "firebase" the app keeps using Firebase phone auth.
 * Set SMS_PROVIDER=msg91, MSG91_TEMPLATE_ID and the MSG91_AUTH_KEY secret to switch over
 * (see docs/sms-otp-setup.md). After the code is checked here, the app signs in to Firebase
 * with a custom token for the same phone-number account, so roles and data stay the same.
 *
 * Codes are never stored in plain text, expire after 5 minutes and allow 5 wrong tries.
 */
import { createHash, randomBytes, randomInt, timingSafeEqual } from 'node:crypto';
import { getFirestore, Timestamp } from 'firebase-admin/firestore';
import { getAuth } from 'firebase-admin/auth';
import { logger } from 'firebase-functions/v2';
import { onCall, HttpsError } from 'firebase-functions/v2/https';
import { defineSecret, defineString } from 'firebase-functions/params';

const REGION = 'asia-south1';
const SMS_PROVIDER = defineString('SMS_PROVIDER', { default: 'firebase', description: '"firebase" (Firebase phone auth) or "msg91" (own DLT sender).' });
const MSG91_TEMPLATE_ID = defineString('MSG91_TEMPLATE_ID', { default: '', description: 'MSG91 OTP template id (DLT-approved template using ##OTP##).' });
const MSG91_AUTH_KEY = defineSecret('MSG91_AUTH_KEY');
const OTP_TEST_PHONE = defineString('OTP_TEST_PHONE', { default: '', description: 'Optional 10-digit number that never gets an SMS (for Play review). Empty = none.' });
const TRUECALLER_CLIENT_ID = defineString('TRUECALLER_CLIENT_ID', { default: '', description: 'Truecaller SDK client ids (public), comma-separated, one per app package. First is the default. Empty = Truecaller login off.' });
const OTP_TEST_CODE = defineString('OTP_TEST_CODE', { default: '', description: 'Fixed 6-digit code for OTP_TEST_PHONE.' });

const CODE_TTL_MS = 5 * 60 * 1000;
const RESEND_AFTER_MS = 30 * 1000;
const MAX_SENDS_PER_HOUR = 5;
const MAX_IP_SENDS_PER_HOUR = 20;
const MAX_WRONG_TRIES = 5;

const db = () => getFirestore();
const sha = (s: string) => createHash('sha256').update(s).digest('hex');

function phone10(v: unknown): string {
  const d = String(v ?? '').replace(/\D/g, '');
  const ten = d.length === 12 && d.startsWith('91') ? d.slice(2) : d;
  if (!/^[6-9]\d{9}$/.test(ten)) throw new HttpsError('invalid-argument', 'Enter a valid 10-digit mobile number.');
  return ten;
}

const serverMode = () => SMS_PROVIDER.value().trim().toLowerCase() === 'msg91';
const isTestPhone = (p: string) => !!OTP_TEST_PHONE.value() && /^\d{6}$/.test(OTP_TEST_CODE.value()) && p === OTP_TEST_PHONE.value();

/** Counts requests in a rolling hour; throws when the limit is hit. */
async function rateLimit(id: string, max: number, message: string) {
  const ref = db().collection('otpLimits').doc(id);
  await db().runTransaction(async (tx) => {
    const s = await tx.get(ref);
    const now = Date.now();
    const start = s.get('windowStart')?.toMillis?.() ?? 0;
    const count = now - start < 3600_000 ? (s.get('count') ?? 0) : 0;
    if (count >= max) throw new HttpsError('resource-exhausted', message);
    tx.set(ref, {
      windowStart: count === 0 ? Timestamp.fromMillis(now) : s.get('windowStart'),
      count: count + 1,
      expireAt: Timestamp.fromMillis(now + 2 * 3600_000),
    });
  });
}

async function sendMsg91(p10: string, code: string) {
  const key = MSG91_AUTH_KEY.value();
  const template = MSG91_TEMPLATE_ID.value();
  if (!key || key === 'not-configured' || !template) {
    logger.error('MSG91 is selected but MSG91_AUTH_KEY or MSG91_TEMPLATE_ID is missing');
    throw new HttpsError('failed-precondition', "Couldn't send the OTP right now. Please try again later.");
  }
  const url = `https://control.msg91.com/api/v5/otp?template_id=${encodeURIComponent(template)}&mobile=91${p10}&otp=${code}&otp_expiry=5`;
  const res = await fetch(url, { method: 'POST', headers: { authkey: key, 'content-type': 'application/json' }, body: '{}' });
  const body = (await res.json().catch(() => ({}))) as { type?: string; message?: string };
  if (!res.ok || body.type !== 'success') {
    logger.error('MSG91 send failed', { status: res.status, type: body.type, message: body.message });
    throw new HttpsError('aborted', "Couldn't send the OTP. Please try again.");
  }
}

/** Step 1: send a code. Returns mode "firebase" when the app should use Firebase phone auth instead. */
export const requestOtp = onCall({ region: REGION, secrets: [MSG91_AUTH_KEY] }, async (req) => {
  if (!serverMode()) return { mode: 'firebase' };
  const p10 = phone10(req.data?.phone);
  const ref = db().collection('otpCodes').doc(p10);
  const prev = await ref.get();
  const sentAt = prev.get('sentAt')?.toMillis?.() ?? 0;
  if (Date.now() - sentAt < RESEND_AFTER_MS) throw new HttpsError('resource-exhausted', 'Please wait a few seconds before asking for a new code.');

  const ip = req.rawRequest?.ip ?? 'unknown';
  await rateLimit(`ip_${sha(ip).slice(0, 32)}`, MAX_IP_SENDS_PER_HOUR, 'Too many attempts. Please wait a while and try again.');
  await rateLimit(`ph_${p10}`, MAX_SENDS_PER_HOUR, 'Too many codes requested for this number. Please try again in an hour.');

  const test = isTestPhone(p10);
  const code = test ? OTP_TEST_CODE.value() : String(randomInt(100000, 1000000));
  const salt = randomBytes(16).toString('hex');
  await ref.set({
    hash: sha(`${salt}:${p10}:${code}`), salt, attempts: 0,
    sentAt: Timestamp.now(), expiresAt: Timestamp.fromMillis(Date.now() + CODE_TTL_MS),
  });
  if (!test) {
    try { await sendMsg91(p10, code); } catch (e) { await ref.delete(); throw e; }
  }
  return { mode: 'server', resendAfterSec: RESEND_AFTER_MS / 1000 };
});

/** Step 2: check the code and return a Firebase custom token for the phone-number account. */
export const verifyOtp = onCall({ region: REGION }, async (req) => {
  if (!serverMode()) throw new HttpsError('failed-precondition', 'Please update the app and try again.');
  const p10 = phone10(req.data?.phone);
  const code = String(req.data?.code ?? '').replace(/\D/g, '');
  if (code.length !== 6) throw new HttpsError('invalid-argument', 'Enter the 6-digit code.');
  const ref = db().collection('otpCodes').doc(p10);

  const EXPIRED = 'That code has expired. Tap Resend code to get a new one.';
  // Errors are returned (not thrown) from the transaction so the wrong-try count is saved.
  const problem = await db().runTransaction(async (tx): Promise<[string, string] | null> => {
    const s = await tx.get(ref);
    if (!s.exists) return ['failed-precondition', EXPIRED];
    if ((s.get('expiresAt') as Timestamp).toMillis() < Date.now()) { tx.delete(ref); return ['failed-precondition', EXPIRED]; }
    const attempts = s.get('attempts') ?? 0;
    if (attempts >= MAX_WRONG_TRIES) { tx.delete(ref); return ['resource-exhausted', 'Too many wrong tries. Tap Resend code to get a new one.']; }
    const want = Buffer.from(s.get('hash') as string, 'hex');
    const got = Buffer.from(sha(`${s.get('salt')}:${p10}:${code}`), 'hex');
    if (want.length !== got.length || !timingSafeEqual(want, got)) {
      if (attempts + 1 >= MAX_WRONG_TRIES) tx.delete(ref); else tx.update(ref, { attempts: attempts + 1 });
      return ['permission-denied', attempts + 1 >= MAX_WRONG_TRIES
        ? 'Too many wrong tries. Tap Resend code to get a new one.'
        : "That code didn't match. Use the latest SMS code and try again."];
    }
    tx.delete(ref);
    return null;
  });
  if (problem) throw new HttpsError(problem[0] as 'failed-precondition', problem[1]);

  return { token: await customTokenFor(p10) };
});

/** Finds (or creates) the Firebase account for this verified number and returns a sign-in token. */
async function customTokenFor(p10: string, name?: string): Promise<string> {
  const phone = `+91${p10}`;
  const auth = getAuth();
  const user = await auth.getUserByPhoneNumber(phone).catch(async (e: { code?: string }) => {
    if (e.code === 'auth/user-not-found') return auth.createUser({ phoneNumber: phone });
    throw e;
  });
  if (user.disabled) throw new HttpsError('permission-denied', 'This account has been disabled. Please contact the restaurant.');
  if (name) {
    // Fill in the name from Truecaller only if the customer hasn't set one yet.
    const ref = db().collection('users').doc(user.uid);
    await db().runTransaction(async (tx) => {
      const s = await tx.get(ref);
      if (!String(s.get('name') ?? '').trim()) tx.set(ref, { name, phone, phone10: p10 }, { merge: true });
    });
  }
  return auth.createCustomToken(user.uid);
}

const TC_BASE = 'https://oauth-account-noneu.truecaller.com/v1';

/**
 * Truecaller one-tap login. The app sends the one-time authorization code and its PKCE verifier;
 * the server exchanges them with Truecaller for the verified phone number, so the app's word is
 * never trusted on its own.
 */
export const truecallerLogin = onCall({ region: REGION }, async (req) => {
  // One client id per app package (test app, customer app). The app says which one it used;
  // only ids configured here are accepted. Older apps send none and get the first.
  const allowed = TRUECALLER_CLIENT_ID.value().split(',').map((s) => s.trim()).filter(Boolean);
  const asked = String(req.data?.clientId ?? '').trim();
  const clientId = asked && allowed.includes(asked) ? asked : allowed[0];
  if (!clientId) throw new HttpsError('failed-precondition', 'Truecaller login is not available. Please use your mobile number.');
  const code = String(req.data?.code ?? '').slice(0, 512);
  const verifier = String(req.data?.codeVerifier ?? '').slice(0, 256);
  if (!code || !verifier) throw new HttpsError('invalid-argument', 'Truecaller login failed. Please try again.');

  const fail = (what: string, detail: unknown): never => {
    logger.warn(`Truecaller ${what} failed`, detail);
    throw new HttpsError('unauthenticated', 'Truecaller login failed. Please use your mobile number.');
  };
  const tokenRes = await fetch(`${TC_BASE}/token`, {
    method: 'POST',
    headers: { 'content-type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ grant_type: 'authorization_code', client_id: clientId, code, code_verifier: verifier }).toString(),
  });
  const tok = (await tokenRes.json().catch(() => ({}))) as { access_token?: string };
  if (!tokenRes.ok || !tok.access_token) fail('token', { status: tokenRes.status });

  const infoRes = await fetch(`${TC_BASE}/userinfo`, { headers: { authorization: `Bearer ${tok.access_token}` } });
  const info = (await infoRes.json().catch(() => ({}))) as { phone_number?: string | number; given_name?: string; family_name?: string };
  if (!infoRes.ok) fail('userinfo', { status: infoRes.status });

  const digits = String(info.phone_number ?? '').replace(/\D/g, '');
  const p10 = digits.length === 12 && digits.startsWith('91') ? digits.slice(2) : '';
  if (!/^[6-9]\d{9}$/.test(p10)) throw new HttpsError('failed-precondition', 'Only Indian mobile numbers can log in. Please use your mobile number.');
  const name = [info.given_name, info.family_name].map((x) => String(x ?? '').trim()).filter(Boolean).join(' ').slice(0, 60);
  return { token: await customTokenFor(p10, name || undefined) };
});
