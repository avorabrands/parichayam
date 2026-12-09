# Login OTP from your own SMS sender (PRCHYM)

Right now login codes come from Firebase, so the SMS shows a Google/Firebase sender and some
phones mark it as spam. The app and backend are ready to send the code from **your own
registered sender** (for example `PRCHYM`) through **MSG91** instead. It stays off until the
steps below are done; nothing changes for customers before that.

## How it works once switched on

1. The customer enters their mobile number. The backend (`requestOtp`) creates a 6-digit code,
   stores only a salted hash of it, and asks MSG91 to send it from your sender.
2. Android shows "Allow Parichayam to read this message?". One tap fills the code in.
   Customers can also type it. No SMS permission is needed.
3. The backend (`verifyOtp`) checks the code and signs the customer in to the same Firebase
   account their number already has. Admin, staff, delivery partners, orders and addresses
   all keep working.

Safety limits: codes expire after 5 minutes, 5 wrong tries cancel a code, a new code
needs a 30-second wait, a number can get at most 5 codes an hour, and a network address
at most 20.

## Step 1 — DLT registration (you; usually a few days)

Indian rules require business SMS to be registered on a DLT portal (for example Jio's
or Vodafone Idea's).

1. Register as a **Principal Entity** (business) with your PAN/GST and business proof.
2. Register a **Header (sender ID)**, 6 letters, for example `PRCHYM`. Type: transactional/service.
3. Register a **Content template**, category *Service Implicit* (OTP), for example:

   `Your Parichayam Cafe login code is {#var#}. It is valid for 5 minutes. Do not share it with anyone.`

Note your **Entity ID**, **Header** and **Template ID** from DLT.

## Step 2 — MSG91 account (you)

1. Sign up at msg91.com and complete their KYC.
2. Add your DLT Entity ID and sender ID `PRCHYM`.
3. Under **OTP → Templates**, create a template with the same text as the DLT one, using
   `##OTP##` where DLT has `{#var#}`, and link it to the DLT Template ID.
4. Copy the MSG91 **template ID** and your **Auth Key** (Account → Authkey).

## Step 3 — Google Cloud permission (done)

The backend's account (`999084572957-compute@developer.gserviceaccount.com`) has the role
**Service Account Token Creator** on itself, so it can sign customers in. Granted 9 Dec 2026.

## Step 4 — Switch on (Claude can do this; the Auth Key is set by you)

1. Save the Auth Key as a server secret (never in the app). From `mobile/firebase`:

   ```bash
   npx firebase functions:secrets:set MSG91_AUTH_KEY --project parichayam-cafe-d80a2
   ```

   Paste the key when asked.
2. In `mobile/firebase/functions/.env.parichayam-cafe-d80a2` set:

   ```
   SMS_PROVIDER=msg91
   MSG91_TEMPLATE_ID=<your MSG91 template id>
   ```

   Optional, for Google Play reviewers: `OTP_TEST_PHONE=<10-digit number>` and
   `OTP_TEST_CODE=<6 digits>`. That number never gets an SMS; keep it private.
3. Deploy: `npx firebase deploy --only functions:requestOtp,functions:verifyOtp --project parichayam-cafe-d80a2`.
4. Log in with your own number and check that the SMS comes from `PRCHYM`.

To go back to Firebase codes at any time, set `SMS_PROVIDER=firebase` and deploy again.
Apps already installed pick the change up with no update needed.
