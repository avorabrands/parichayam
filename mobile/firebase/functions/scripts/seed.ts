/**
 * One-time setup of Firestore with the menu from the website and default delivery settings.
 *
 *   export GOOGLE_APPLICATION_CREDENTIALS=/secure/path/service-account.json   # never commit this file
 *   npm run seed                # adds missing items only; never overwrites prices edited in the admin app
 *   npm run seed -- --force     # resets every seeded item to the website values
 */
import { initializeApp } from 'firebase-admin/app';
import { getFirestore, FieldValue } from 'firebase-admin/firestore';
import { readFileSync } from 'node:fs';
import { join } from 'node:path';
import { DEFAULT_SETTINGS } from '../src/pricing';

async function main() {
  initializeApp();
  const db = getFirestore();
  const force = process.argv.includes('--force');
  const { items } = JSON.parse(readFileSync(join(__dirname, '../../scripts/menu.json'), 'utf8')) as { items: Record<string, unknown>[] };

  let added = 0, skipped = 0;
  for (const it of items) {
    const ref = db.collection('menu_items').doc(String(it.id));
    if (!force && (await ref.get()).exists) { skipped++; continue; }
    const { id: _id, ...data } = it;
    void _id;
    await ref.set({ ...data, updatedAt: FieldValue.serverTimestamp() });
    added++;
  }
  const settingsRef = db.doc('app_settings/delivery');
  if (force || !(await settingsRef.get()).exists) await settingsRef.set({ ...DEFAULT_SETTINGS, updatedAt: FieldValue.serverTimestamp() });
  const counter = db.doc('counters/orders');
  if (!(await counter.get()).exists) await counter.set({ next: 1000 });
  console.log(`Menu: ${added} written, ${skipped} already present. Delivery settings and order counter ready.`);
}
main().catch((e) => { console.error(e); process.exit(1); });
