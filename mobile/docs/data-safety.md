# Google Play — Data safety form answers

Fill these in Play Console → App content → Data safety. They describe what the code in this repository does. **Check them again if you add SDKs or features**, and check Razorpay's current Play Store data-safety guidance for its Checkout SDK before submitting.

## Overview questions

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | Yes |
| Is all of the user data collected by your app encrypted in transit? | Yes (Firebase and Razorpay use HTTPS/TLS) |
| Do you provide a way for users to request that their data is deleted? | Yes — in-app (Profile → Delete account) and web: upload `delete-account.html` to the website and give its URL |

## Data collected

"Shared" = No for every row: Firebase and Razorpay act as service providers processing data on the restaurant's behalf, which Google does not count as sharing. Nothing is sold.

| Data type | Collected | Required or optional | Purposes | Notes |
|---|---|---|---|---|
| Personal info → Name | Yes | Required to order | App functionality | Shown to staff on the order |
| Personal info → Email address | Yes | Optional | App functionality | Pre-filled in Razorpay for the receipt |
| Personal info → Phone number | Yes | Required to log in | Account management, App functionality | Firebase phone OTP, MSG91 (India) once the own SMS sender is on, or Truecaller one-tap if the user chooses it |
| Personal info → Address | Yes | Required for delivery only | App functionality | Saved addresses |
| Location → Precise location | Yes | Optional | App functionality | Only when the user taps "Use my current location" while adding an address; not collected in background |
| Financial info → User payment info | Yes (by the Razorpay SDK) | Optional (online payment only) | App functionality | Card/UPI details go to Razorpay; the app and server never see them |
| Financial info → Purchase history | Yes | Required to order | App functionality, Analytics | Orders |
| App activity → App interactions | Yes | Required | Analytics | Firebase Analytics events (view item, add to cart, checkout) |
| App activity → Other user-generated content | Yes | Optional | App functionality | Cooking instructions, ratings, booking notes |
| Device or other IDs | Yes | Required | App functionality, Analytics | FCM token for notifications; Firebase installation ID |

Not collected: contacts, photos (admins pick menu photos but they are uploaded as menu content, not user data — if you prefer, declare Photos → App functionality), messages, audio, files, calendar, health, web history, crash logs.

## Permissions used (AndroidManifest)

- `INTERNET`, `ACCESS_NETWORK_STATE` — talk to Firebase and Razorpay
- `POST_NOTIFICATIONS` — order and booking updates (asked at checkout, Android 13+)
- `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION` — only when the user taps "Use my current location" for a delivery address

No background location, camera, contacts, SMS or storage permissions are requested. OTP auto-read uses Google's SMS Retriever through Firebase Auth, or Google's SMS User Consent (the user taps Allow for that one message) when the own SMS sender is on. Neither needs an SMS permission.
