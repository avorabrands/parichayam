/**
 * Grants or removes staff/admin access. Run by the restaurant owner from a trusted computer.
 *
 *   export GOOGLE_APPLICATION_CREDENTIALS=/secure/path/service-account.json
 *   npm run set-role -- 9014498145 admin     # owner: everything
 *   npm run set-role -- 9xxxxxxxxx staff     # kitchen/counter: orders and bookings only
 *   npm run set-role -- 9xxxxxxxxx none      # remove access
 *
 * The person must have logged in to the app once with that number. They need to log out and in again afterwards.
 */
import { initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { getFirestore, FieldValue } from 'firebase-admin/firestore';

async function main() {
  const [rawPhone, role] = process.argv.slice(2);
  if (!rawPhone || !['admin', 'staff', 'none'].includes(role ?? '')) {
    console.error('Usage: npm run set-role -- <10-digit mobile> <admin|staff|none>');
    process.exit(1);
  }
  const digits = rawPhone.replace(/\D/g, '').replace(/^91(?=\d{10}$)/, '');
  initializeApp();
  const user = await getAuth().getUserByPhoneNumber(`+91${digits}`);
  await getAuth().setCustomUserClaims(user.uid, role === 'none' ? {} : { role });
  await getFirestore().collection('users').doc(user.uid).set({ role: role === 'none' ? FieldValue.delete() : role }, { merge: true });
  await getAuth().revokeRefreshTokens(user.uid);
  console.log(`${user.phoneNumber}: role set to ${role}. Ask them to log out and log in again.`);
}
main().catch((e) => { console.error(e.message ?? e); process.exit(1); });
