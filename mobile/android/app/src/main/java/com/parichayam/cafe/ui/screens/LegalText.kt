package com.parichayam.cafe.ui.screens

import com.parichayam.cafe.data.model.RestaurantInfo

/** Keep in sync with mobile/docs/privacy-policy.md and terms.md (also hosted on the website). */
object LegalText {
    val PRIVACY = """
Last updated: 8 December 2026

${RestaurantInfo.NAME} ("Parichayam", "we") runs this app so you can browse our menu, order food, book tables and contact us. This policy explains what we collect and why.

What we collect
• Mobile number — to log you in with a one-time code and to contact you about your order.
• Name and optional email — so we know who the order is for; the email is shared with our payment gateway for receipts.
• Delivery addresses and their map location — to deliver your food and check the distance from the restaurant. Location is only read when you tap "Use my current location" or move the map pin.
• Orders, bookings, ratings and coupon use — to prepare your food, show your history and improve our service.
• A notification token for your device — to send order and booking updates.
• Basic app usage (screens opened, items added to cart, checkout started) through Google Firebase Analytics, without your name or number.

Payments
Online payments are processed by Razorpay. We never see or store your card number, UPI PIN or bank login. We store only the payment reference and status.

Who we share data with
• Google Firebase (hosting, login, database, notifications, analytics) and Razorpay (payments) as our service providers.
• Our restaurant staff, only to prepare and deliver your order or booking.
We do not sell your personal data.

How long we keep it
Order and payment records are kept as long as required for accounts and tax purposes. You can ask us to delete your account and personal data at any time; records we must keep by law are retained only for that purpose.

Your choices
• Use the app as a guest to browse without logging in.
• Turn off notifications or location in your phone settings.
• Delete your account any time from Profile → Delete account.
• Ask for a copy, correction or deletion of your data by calling ${RestaurantInfo.PHONE_1} or visiting us.

Children
The app is meant for general audiences; ordering requires a mobile number of the account holder.

Contact
${RestaurantInfo.NAME}
${RestaurantInfo.ADDRESS}
Phone: ${RestaurantInfo.PHONE_1}, ${RestaurantInfo.PHONE_2}
""".trimIndent()

    val TERMS = """
Last updated: 8 December 2026

These terms apply when you use the ${RestaurantInfo.NAME} app.

Orders and prices
• Prices are in Indian rupees and are those shown in the app at checkout. The restaurant's server confirms the final amount before you pay.
• An order is accepted when the restaurant confirms it. We may decline an order, for example if an item runs out or the address is outside our delivery area; any online payment is then refunded.

Delivery and takeaway
• Delivery is available only within the delivery area shown in the app. Delivery charges, if any, are shown before you pay.
• Estimated times are approximate.
• For takeaway, please collect your order around the selected time.

Cancellations and refunds
• You can cancel from the app until the restaurant confirms the order.
• Refunds for online payments go back to the original payment method, usually within 5–7 working days depending on your bank.
• Once food is being prepared, cancellations are at the restaurant's discretion.

Coupons
Coupons have their own conditions (minimum order, expiry, maximum discount) shown in the app and cannot be exchanged for cash.

Bookings
Table, party hall and catering requests are confirmed by the restaurant. A request is not a confirmed booking until you see "Confirmed" in the app.

Your account
Keep your phone and one-time codes private. Do not misuse the app or place fake orders.

Contact
${RestaurantInfo.ADDRESS} · ${RestaurantInfo.PHONE_1}

These terms are governed by the laws of India.
""".trimIndent()
}
