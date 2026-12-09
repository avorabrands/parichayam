# Google Play listing — Parichayam Cafe & Restaurant

All text below uses only information from the restaurant website. No ratings, review counts or awards are claimed.

| Field | Value |
|---|---|
| App name (≤30) | Parichayam Cafe & Restaurant |
| Package name | `com.parichayam.cafe` |
| Category | Food & Drink |
| Contains ads | No |
| In-app purchases | No (food orders are physical goods paid through Razorpay, which Play allows) |
| Content rating | Complete the IARC questionnaire; expected "Everyone / 3+" |
| Target audience | 18+ is simplest (ordering needs a mobile number and payment); 13+ is also reasonable |
| Contact phone | 9014498145 |
| Contact email | **Required by Play — the website does not list one. Add the restaurant's email.** |
| Privacy policy URL | Upload `docs/privacy-policy.html` to the website, e.g. `https://<your-domain>/privacy.html` |
| Account deletion URL | Upload `docs/delete-account.html`, e.g. `https://<your-domain>/delete-account.html` |

## Short description (≤80 characters)

Order authentic dum biryani for delivery or takeaway in Angallu, Madanapalle.

## Full description (≤4000 characters)

Parichayam Cafe & Restaurant brings authentic Hyderabadi-style dum biryani, starters and milkshakes from Angallu, near MITS College, Madanapalle — now on your phone.

ORDER IN A FEW TAPS
• Browse the full menu: non-veg and veg biryanis, starters, regular and double milkshakes
• Filter by veg / non-veg and category, search dishes, and save favourites
• Choose delivery or takeaway and pick a pickup time

DELIVERY AROUND ANGALLU
• Free delivery within 3 km of the restaurant — hostels, PGs and the MITS campus
• Pin your address on the map so the rider finds you
• Outside the delivery area? Choose takeaway instead

PAY YOUR WAY
• UPI (Google Pay, PhonePe and other UPI apps), cards and net banking through Razorpay
• Or pay at delivery / pickup
• Payments are verified securely by our server before your order goes to the kitchen

TRACK EVERY STEP
• Live order status: placed, confirmed, preparing, ready / out for delivery, completed
• Notifications at each step
• Reorder your favourites from order history

BOOK WITH US
• Table reservations and celebrations
• Private party hall for up to 50 guests
• College and family outdoor catering requests

Open Monday to Sunday, 11:00 AM – 11:00 PM.
Parichayam Cafe & Restaurant, Angallu, Near MITS College, Madanapalle, Andhra Pradesh.
Call 9014498145 or 9347209229.

## Graphics

| Asset | File | Status |
|---|---|---|
| App icon 512×512 PNG | `store-assets/play-icon-512.png` | Ready (rendered from the website leaf logo) |
| Feature graphic 1024×500 | `store-assets/feature-graphic-1024x500.png` | Ready (website hero photo) |
| Phone screenshots (2–8, at most 2:1) | `store-assets/screenshots/01-home.png` … `06-booking.png` | Ready: 6 screenshots, 1125×2250, taken on a real phone with live menu and prices (Home, Menu, Filters, Dish, Cart, Booking) |

Regenerate the graphics with headless Chrome from `store-assets/icon.html` and `store-assets/feature.html` if you change them.

## Release notes for version 1.0.0

First release: order biryani, starters and milkshakes for delivery or takeaway, pay at delivery or pickup, track your order live, and book tables, the party hall or catering.

## App access (for Google's reviewers)

Play Console → App content → App access → "All or some functionality is restricted" → add instructions:

- Login: mobile number **9999999990** with the fixed one-time code from Firebase console → Authentication → Sign-in method → Phone → Phone numbers for testing. No real SMS is sent.
- This number is a normal customer account ("Play Reviewer"). Don't use 9999999999 here: that number is a delivery partner.

## Upload key (one time, keep it safe forever)

Play needs every upload signed with your own upload key. Create it once on this Mac (it asks you to choose a password):

```bash
keytool -genkeypair -v -keystore mobile/android/parichayam-release.jks -alias parichayam -keyalg RSA -keysize 2048 -validity 10000
```

Then copy `mobile/android/keystore.properties.example` to `keystore.properties` and fill in the passwords. Both files are git-ignored. Back up the `.jks` file and passwords somewhere safe: losing them means asking Google to reset the upload key.

Build the bundle to upload: `cd mobile/android && ./gradlew bundleRelease` → `app/build/outputs/bundle/release/app-release.aab`.

## Before turning on online payment

"Pay online" is switched off in Admin → Settings until Razorpay is set up (key id, key secret and webhook secret in the Firebase functions config). Turn it back on only after that.
