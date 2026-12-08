# QA checklist — the 20 release scenarios

**Status key**
- **Unit-tested**: covered by an automated test that passes now (`./gradlew :app:testDebugUnitTest` in `android/`, `npm test` in `firebase/functions/`).
- **Built**: the code is written and compiles, but it has **not** been run on a device or against a real Firebase project yet.
- **Device test**: run it by hand once Firebase, Razorpay (test mode) and Maps keys are set up (see the README).

Use Razorpay **test mode** keys for scenarios 9–11. Test cards and UPI IDs are in Razorpay's docs.

| # | Scenario | How to test | Expected result | Status |
|---|---|---|---|---|
| 1 | New customer registration | Fresh install → Profile → Log in → number → OTP → enter name | Profile screen shows name and number; `users/{uid}` has `createdAt` and phone | Built · device test |
| 2 | Existing customer login | Log out, log in again with the same number | Name, addresses, orders come back; no registration screen | Built · device test |
| 3 | Browsing food items | Home → Explore → categories and veg/non-veg filters | 31 items with website prices; filters show the right groups | Prices verified against index.html; filters unit-tested; UI device test |
| 4 | Searching for food | Explore → type "pan", "milk" | Paneer Biryani; milkshakes; recent searches saved | Built · device test |
| 5 | Adding/removing cart items | Add from list and detail; set quantity to 0 | Cart bar total updates; item removed at 0 | Built · device test |
| 6 | Quantity updates | +/- in cart, up to 20 | Server quote total matches; above 20 is refused | Server limit unit-tested; UI device test |
| 7 | Delivery checkout | Address inside 3 km → place order (pay at delivery) | Order PLACED, "Free delivery", appears in admin queue with sound | Pricing unit-tested; device test |
| 8 | Takeaway checkout | Takeaway → choose pickup time → place | Order PLACED with pickup time; READY step instead of out-for-delivery | Status flow unit-tested; device test |
| 9 | Online payment success | Pay online with a Razorpay test card / UPI success | Order stays "Awaiting payment" until server verifies, then PLACED + PAID | Signature check unit-tested; device test |
| 10 | Online payment failure | Use the test failure flow or close Checkout | Order shows "Payment failed" with Retry; kitchen never sees it; auto-cancels after 30 min | Built · device test |
| 11 | Duplicate payment prevention | Double-tap Place order; kill the app during payment and reopen | One order only (idempotency key); retry reuses the same Razorpay order; already-captured payments are detected | Built · device test |
| 12 | Order confirmation | After placing, open tracking | Order number, items, bill, ETA, timeline | Built · device test |
| 13 | Admin order acceptance | Staff phone: Dashboard → new order alert → Accept | Status CONFIRMED; customer gets a notification | Built · device test (needs `set-role`) |
| 14 | Order status updates | Staff: Preparing → Ready / Out for delivery → Completed | Customer timeline updates live; illegal jumps refused by the server | Transitions unit-tested; device test |
| 15 | Push notifications | Background the customer app, change status | Notification arrives; tapping opens that order | Built · device test (needs FCM) |
| 16 | Out-of-range delivery address | Pin an address ~5 km away | "We currently deliver within 3 km… Takeaway is available"; Place order disabled | Unit-tested (server) · device test for UI |
| 17 | Unavailable food item | Admin switches an item off while it's in a customer cart | Item greyed out; checkout blocked with item name | Unit-tested (server) · device test for UI |
| 18 | Coupon validation | Create coupon (min ₹200, 10%, max ₹30); try at ₹150, ₹250, ₹1000, after expiry | ₹0 with "add ₹50 more", ₹25, ₹30, "expired" | Unit-tested · device test for UI |
| 19 | Reservation submission | Book → Party hall → 40 guests → submit; staff confirms | Request PENDING, staff alert; customer sees CONFIRMED + notification; >50 guests refused | Rules written; device test |
| 20 | Logout and session handling | Log out; reopen app; log in on second phone | Cart stays on phone; orders hidden when logged out; push token removed on logout | Built · device test |

## Screen sizes

Not yet run. Check at least: a small phone (360×640 dp, e.g. Pixel 4a with large font), a normal phone (411×891 dp), a tablet (800×1280 dp), and dark mode. Look for clipped text in the cart bar, checkout bill and admin cards with font scale 1.3.

## Things to verify before going live

- [ ] Firestore rules deployed, then from a customer account confirm you **cannot** write to `orders`, `menu_items` or another user's documents (try in the app or the Rules Playground).
- [ ] Razorpay webhook delivers `payment.captured` (Razorpay Dashboard → Webhooks → test).
- [ ] Switch Razorpay keys from `rzp_test_` to `rzp_live_` only after KYC approval, and redeploy functions.
- [ ] Signed release build installed from the Play internal testing track (not sideloaded) works for login — add the Play app-signing SHA-256 to Firebase.
