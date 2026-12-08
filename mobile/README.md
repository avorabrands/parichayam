# Parichayam Cafe & Restaurant — Android app

A native Android food-ordering app for Parichayam Cafe & Restaurant, Angallu (near MITS College, Madanapalle), with a Firebase backend and Razorpay payments. Restaurant details, menu items, prices and photos come from the website in this repository (`index.html`) and are not changed.

```
mobile/
├── android/                 Kotlin · Jetpack Compose · Material 3 · MVVM
│   └── app/src/main/java/com/parichayam/cafe/
│       ├── data/model        Models, enums, RestaurantInfo (from the website)
│       ├── data/seed         Offline menu (all 31 website items)
│       ├── data/remote       Firebase access + Firestore mappers
│       ├── data/repo         Repositories: menu, cart, auth, orders, users, bookings, admin
│       ├── di                AppContainer (manual dependency injection)
│       ├── payment           Razorpay Checkout bridge
│       ├── notifications     FCM service + notification channels
│       ├── ui/components     Shared Compose components
│       ├── ui/screens        Customer screens
│       ├── ui/admin          Staff/admin dashboard
│       ├── ui/navigation     NavHost + bottom navigation
│       └── ui/ViewModels.kt  ViewModels
├── firebase/                Firestore/Storage rules, indexes, Cloud Functions (TypeScript)
│   └── functions/src         index.ts (callables, triggers, webhook), pricing.ts, razorpay.ts
└── docs/                    Privacy policy, terms, account deletion page, Data safety, Play listing, QA, store graphics
```

## How it stays safe

- **Prices are never sent by the app.** The app sends item IDs and quantities; Cloud Functions read prices from Firestore and compute coupons, delivery fees and totals.
- **Orders are never marked paid by the app.** After Razorpay Checkout, the server checks the HMAC signature with the secret key, fetches the payment from Razorpay to confirm the amount, and only then moves the order to the kitchen. A webhook and a 10-minute job catch payments if the app is closed mid-payment.
- **No secrets in the APK.** The Razorpay key secret and webhook secret live in Google Secret Manager. The only keys in the app are public identifiers (Firebase config, Maps key, Razorpay key id), which are restricted by package name and SHA certificate.
- **No hardcoded admins.** Staff/admin access is a Firebase custom claim set by the owner with a script, and enforced by Firestore rules and every staff function.
- **Duplicate orders are blocked** with an idempotency key per checkout; retries reuse the same Razorpay order.
- Customers cannot write orders, prices, menu, coupons or settings (see `firebase/firestore.rules`).

## Current status

| Part | State |
|---|---|
| Android app (customer + admin) | Builds: debug APK and R8-minified release AAB. 6 unit tests pass. |
| Cloud Functions | Type-checks. 8 unit tests pass (pricing, delivery radius, coupons, status flow, opening hours, Razorpay signatures). Not deployed. |
| Firestore / Storage rules | Written, **not yet run** in the emulator or deployed. |
| On-device testing | **Not done yet** — needs a phone or emulator and the Firebase project. See `docs/qa-checklist.md`. |

Without Firebase configured, the app still opens and shows the full menu from the website data, but login, ordering and the dashboard show a "not configured" message.

## Information still needed (placeholders, not invented)

| What | Where it goes | Default until then |
|---|---|---|
| Firebase project | `android/app/google-services.json`, `firebase/.firebaserc` | App runs in offline menu mode |
| Razorpay key id + secret + webhook secret | Functions config / Secret Manager | Online payment hidden by the server |
| Google Maps API key | `android/local.properties` → `MAPS_API_KEY=` | Address screen works without the map pin (GPS button only) |
| Delivery charge beyond 3 km, max radius, minimum order, prep/delivery times | Admin app → Delivery & ordering | Max 3 km, ₹0, ₹0, 25 min, 20 min |
| Restaurant email | Play Console contact email | — (website has none) |
| Coupons | Admin app → Coupons | None |
| Dish descriptions | Admin app → Menu | Empty (website has none) |

---

## 1. Required software

- **Android Studio** (Narwhal 2025.1 or newer) — includes the JDK 17+ and Android SDK. Command line alone also works: JDK 17+, Android SDK platform 36, build-tools 36.
- **Node.js 22** and npm (Cloud Functions retired Node 20 on 30 Oct 2026).
- **Firebase CLI**: `npm install -g firebase-tools`, then `firebase login`.
- A Google account, a Razorpay account (free; KYC needed for live payments), and a Google Play developer account ($25 one-time).

## 2. Android Studio setup

1. *File → Open* → choose `mobile/android`. Let Gradle sync.
2. If Android Studio doesn't create it, add `mobile/android/local.properties`:
   ```
   sdk.dir=/Users/<you>/Library/Android/sdk
   MAPS_API_KEY=
   ```
3. Run the **app** configuration on a phone (USB debugging on) or an emulator.

## 3. Firebase setup

1. Go to <https://console.firebase.google.com> → **Add project** (e.g. `parichayam-cafe`). Analytics on is fine.
2. Upgrade to the **Blaze** (pay-as-you-go) plan — required for Cloud Functions and for calling Razorpay. A small restaurant normally stays within the free allowances; set a budget alert.
3. **Add an Android app** with package `com.parichayam.cafe`.
   - Add the SHA-1 and SHA-256 of your debug key (`cd mobile/android && ./gradlew signingReport`) and, later, of your release key and of **Play App Signing** (Play Console → Test and release → App integrity).
   - For the debug build (package `com.parichayam.cafe.debug`), add a second Android app with that package, then download `google-services.json` again (it then contains both).
   - Save the file as `mobile/android/app/google-services.json` (git-ignored).
4. **Authentication** → Sign-in method → enable **Phone**. For testing without SMS cost, add test numbers under *Phone numbers for testing*.
5. **Firestore Database** → Create database → production mode → location **asia-south1 (Mumbai)**.
6. **Storage** → Get started → same location.
7. **Cloud Messaging** works automatically with `google-services.json`.

### Deploy rules, indexes and functions

```bash
cd mobile/firebase
cp .firebaserc.example .firebaserc        # then put your project id in it
cd functions && npm install && npm test && cd ..
firebase deploy --only firestore,storage
```

Razorpay configuration (needed before the first functions deploy — see §5):

```bash
firebase functions:secrets:set RAZORPAY_KEY_SECRET      # paste the key secret when asked
firebase functions:secrets:set RAZORPAY_WEBHOOK_SECRET  # any long random string; reuse it in the Razorpay webhook
echo "RAZORPAY_KEY_ID=rzp_test_xxxxxxxxxxxx" > functions/.env.<your-project-id>
firebase deploy --only functions
```

If you want to launch with **pay at delivery/pickup only**, set both secrets to `not-configured` and leave `RAZORPAY_KEY_ID` unset: the server then refuses online payment and the app only offers cash. Nothing is faked.

### Database setup (menu and settings)

1. Firebase console → Project settings → Service accounts → **Generate new private key**. Keep the file outside the repository.
2. Seed the 31 website dishes, default delivery settings and the order counter:
   ```bash
   cd mobile/firebase/functions
   export GOOGLE_APPLICATION_CREDENTIALS=/secure/path/service-account.json
   npm run seed
   ```
   It only adds missing items, so later price edits made in the admin app are never overwritten (`npm run seed -- --force` resets to website values).

### Give the owner and staff access

The person logs into the app once with their number, then you run:

```bash
npm run set-role -- 9014498145 admin   # full access: menu, prices, delivery, coupons, customers, reports
npm run set-role -- 9xxxxxxxxx staff   # orders and bookings only
npm run set-role -- 9xxxxxxxxx none    # remove access
```

They log out and in again; *Profile → Restaurant dashboard* appears.

## 4. Google Maps (optional, for the map pin on addresses)

Google Cloud console (same project) → enable **Maps SDK for Android** → Credentials → Create API key → restrict to *Android apps* with your package name(s) and SHA-1s → put it in `local.properties` as `MAPS_API_KEY=...`. Without it the "Use my current location" button still sets the location.

## 5. Payment gateway (Razorpay)

1. Sign up at <https://razorpay.com>. In **Test mode**, Account & Settings → API Keys → Generate. You get a **key id** (`rzp_test_…`, public) and a **key secret** (private — only into Firebase secrets, never into the app, chat or git).
2. Payment capture: Account & Settings → Payment capture → **Automatic** (the server also captures authorised payments itself).
3. Webhooks → Add: URL = the `razorpayWebhook` URL printed by `firebase deploy` (also in Firebase console → Functions), secret = the `RAZORPAY_WEBHOOK_SECRET` you set, events `payment.captured`, `payment.failed`, `refund.processed`.
4. UPI apps (GPay, PhonePe…), cards and net banking all appear in Razorpay Checkout; no separate integration is needed.
5. To go live: finish KYC, generate live keys, update the secret and `RAZORPAY_KEY_ID=rzp_live_…`, redeploy functions, and add a live-mode webhook.

## 6. API configuration summary

| Setting | File / place | In the APK? |
|---|---|---|
| Firebase config | `android/app/google-services.json` | Yes (public identifiers) |
| Functions region | `app/build.gradle.kts` → `FUNCTIONS_REGION` = `asia-south1` | Yes |
| Maps key | `android/local.properties` → `MAPS_API_KEY` | Yes (restricted key) |
| Razorpay key id | `firebase/functions/.env.<project>` | Sent by the server per order |
| Razorpay key secret, webhook secret | Firebase Secret Manager | **Never** |
| Release keystore | `android/keystore.properties` + `.jks` | **Never** (git-ignored) |

## 7. Run the app

Android Studio: select **app** → Run. Or from the command line with a device connected:

```bash
cd mobile/android
./gradlew installDebug
```

## 8. Tests

```bash
cd mobile/android && ./gradlew :app:testDebugUnitTest
cd mobile/firebase/functions && npm test
```

Manual release checklist: `docs/qa-checklist.md`.

## 9. Build a debug APK

```bash
cd mobile/android
./gradlew assembleDebug
# → app/build/outputs/apk/debug/app-debug.apk
```

## 10. Generate a signed release AAB

1. Create an upload key once (keep the file and passwords somewhere safe — losing them means you can't update the app without Google support):
   ```bash
   cd mobile/android
   keytool -genkeypair -v -keystore parichayam-release.jks -alias parichayam -keyalg RSA -keysize 2048 -validity 10000
   ```
2. `cp keystore.properties.example keystore.properties` and fill in the passwords.
3. Bump `versionCode` (and `versionName`) in `app/build.gradle.kts` for every upload.
4. Build:
   ```bash
   ./gradlew bundleRelease
   # → app/build/outputs/bundle/release/app-release.aab   (R8 minified, resources shrunk)
   ```

## 11. Publish on Google Play Console

1. <https://play.google.com/console> → **Create app** → name "Parichayam Cafe & Restaurant", App, Free.
2. **App content**: privacy policy URL (upload `docs/privacy-policy.html` to the website), ads = No, app access (give reviewers a Firebase *test phone number* and code so they can log in), content rating questionnaire, target audience, **Data safety** (answers in `docs/data-safety.md`), account deletion URL (`docs/delete-account.html`), government app = No, financial features = None.
3. **Store listing**: text and graphics from `docs/play-store-listing.md` and `docs/store-assets/`; add 2–8 real phone screenshots.
4. **Testing → Internal testing** → create release → upload the AAB → opt in to Play App Signing → add testers' emails → roll out. Then copy the Play app-signing SHA-1/SHA-256 into Firebase (§3) — otherwise phone login fails in the Play-installed build.
5. New personal developer accounts must run a **closed test with at least 12 testers for 14 days** before production access. Organisation accounts can skip this.
6. **Production** → create release → same AAB (or newer) → countries: India → review → rollout.

In-app updates are built in: once a newer version is live on Play, users get a flexible update prompt.

## Admin dashboard features

Live order queue with alarm-sound alert, accept/reject, status steps, cancel with reason (automatic Razorpay refund for paid orders), menu add/edit/delete with photo upload and sold-out switch, delivery radius/charges/hours, coupons, booking requests, customers with order history, and daily/weekly/monthly sales reports with best sellers, payment split and cancellation reasons.
