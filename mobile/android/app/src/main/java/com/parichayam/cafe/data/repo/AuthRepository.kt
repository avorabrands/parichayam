package com.parichayam.cafe.data.repo

import android.app.Activity
import com.google.firebase.FirebaseException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import com.parichayam.cafe.data.model.UserProfile
import com.parichayam.cafe.data.remote.Backend
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

data class SessionUser(val uid: String, val phone: String?, val role: String?) {
    val isStaff: Boolean get() = role == "admin" || role == "staff"
    val isAdmin: Boolean get() = role == "admin"
    val isDelivery: Boolean get() = role == "delivery"
}

sealed interface PhoneEvent {
    data class CodeSent(val verificationId: String, val token: PhoneAuthProvider.ForceResendingToken) : PhoneEvent
    data object AutoVerified : PhoneEvent
    data class Failed(val message: String) : PhoneEvent
}

class AuthRepository(private val scope: CoroutineScope) {
    private val _user = MutableStateFlow<SessionUser?>(null)
    val user: StateFlow<SessionUser?> = _user.asStateFlow()

    private val _profile = MutableStateFlow<UserProfile?>(null)
    /** Null until loaded; a profile with blank name means registration isn't finished. */
    val profile: StateFlow<UserProfile?> = _profile.asStateFlow()

    private val _profileLoaded = MutableStateFlow(false)
    val profileLoaded: StateFlow<Boolean> = _profileLoaded.asStateFlow()

    private var profileReg: ListenerRegistration? = null

    init {
        if (Backend.ready) {
            Backend.auth.addAuthStateListener { a ->
                val u = a.currentUser
                profileReg?.remove(); profileReg = null
                if (u == null) {
                    _user.value = null; _profile.value = null; _profileLoaded.value = false
                } else {
                    _user.value = SessionUser(u.uid, u.phoneNumber, null)
                    scope.launch { refreshRole() }
                    listenProfile(u.uid)
                    registerPushToken()
                }
            }
        }
    }

    private fun listenProfile(uid: String) {
        _profileLoaded.value = false
        profileReg = Backend.db.collection("users").document(uid).addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { s, e ->
            // "No profile" from the phone's cache is not an answer: a returning customer on a new phone has
            // a profile on the server. Wait for the server before deciding (else they'd be asked for name/mobile again).
            if (e == null && s != null && !s.exists() && s.metadata.isFromCache) return@addSnapshotListener
            _profileLoaded.value = true
            _profile.value = s?.takeIf { it.exists() }?.let {
                UserProfile(
                    uid = uid,
                    name = it.getString("name").orEmpty(),
                    phone = it.getString("phone").orEmpty(),
                    email = it.getString("email").orEmpty(),
                    role = it.getString("role"),
                    createdAt = it.getTimestamp("createdAt")?.toDate()?.time ?: 0L,
                    photoUrl = it.getString("photoUrl").orEmpty(),
                    mobile = it.getString("mobile").orEmpty(),
                )
            }
        }
    }

    /** Role comes from a custom claim set by the restaurant owner with the setRole script. */
    suspend fun refreshRole() {
        val u = Backend.auth.currentUser ?: return
        val role = runCatching { u.getIdToken(true).await().claims["role"] as? String }.getOrNull()
        _user.value = SessionUser(u.uid, u.phoneNumber, role)
    }

    fun startPhoneVerification(
        activity: Activity,
        phone10: String,
        resendToken: PhoneAuthProvider.ForceResendingToken?,
        onEvent: (PhoneEvent) -> Unit,
    ) {
        if (!Backend.ready) { onEvent(PhoneEvent.Failed(Backend.NOT_CONFIGURED)); return }
        val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
            override fun onVerificationCompleted(credential: PhoneAuthCredential) {
                scope.launch {
                    runCatching { Backend.auth.signInWithCredential(credential).await() }
                        .onSuccess { onEvent(PhoneEvent.AutoVerified) }
                        .onFailure { onEvent(PhoneEvent.Failed(it.message ?: "Verification failed")) }
                }
            }
            override fun onVerificationFailed(e: FirebaseException) {
                onEvent(PhoneEvent.Failed(if (e is FirebaseAuthInvalidCredentialsException) "That mobile number doesn't look right." else e.message ?: "Couldn't send the OTP. Try again."))
            }
            override fun onCodeSent(id: String, token: PhoneAuthProvider.ForceResendingToken) {
                onEvent(PhoneEvent.CodeSent(id, token))
            }
        }
        val builder = PhoneAuthOptions.newBuilder(Backend.auth)
            .setPhoneNumber("+91$phone10")
            .setTimeout(60L, TimeUnit.SECONDS)
            .setActivity(activity)
            .setCallbacks(callbacks)
        resendToken?.let { builder.setForceResendingToken(it) }
        PhoneAuthProvider.verifyPhoneNumber(builder.build())
    }

    /**
     * Asks the backend to send the code from the restaurant's own SMS sender.
     * Returns false when the backend says to use Firebase phone auth instead.
     */
    suspend fun requestServerOtp(phone10: String): Boolean {
        if (!Backend.ready) throw IllegalStateException(Backend.NOT_CONFIGURED)
        return Backend.call("requestOtp", mapOf("phone" to phone10))["mode"] == "server"
    }

    /** Checks the code on the backend, then signs in with the token it returns. */
    suspend fun verifyServerOtp(phone10: String, code: String) {
        val token = Backend.call("verifyOtp", mapOf("phone" to phone10, "code" to code))["token"] as? String
            ?: error("Couldn't verify the code. Try again.")
        Backend.auth.signInWithCustomToken(token).await()
    }

    /** Truecaller one-tap: the backend swaps the one-time code for the verified number. */
    suspend fun truecallerLogin(code: String, verifier: String) {
        val token = Backend.call("truecallerLogin", mapOf("code" to code, "codeVerifier" to verifier, "clientId" to com.parichayam.cafe.BuildConfig.TRUECALLER_CLIENT_ID))["token"] as? String
            ?: error("Truecaller login failed. Please use your mobile number.")
        Backend.auth.signInWithCustomToken(token).await()
    }

    /** True when this login has no verified phone number (Google), so the customer must type one in. */
    val needsMobile: Boolean get() = Backend.ready && Backend.auth.currentUser?.let { it.phoneNumber.isNullOrBlank() } == true

    /** Sign in with a Google ID token from [GoogleLogin]. Name and email are pre-filled on the profile screen. */
    suspend fun googleLogin(idToken: String) {
        Backend.auth.signInWithCredential(com.google.firebase.auth.GoogleAuthProvider.getCredential(idToken, null)).await()
    }

    suspend fun verifyCode(verificationId: String, code: String) {
        val credential = PhoneAuthProvider.getCredential(verificationId, code)
        Backend.auth.signInWithCredential(credential).await()
    }

    suspend fun saveProfile(name: String, email: String, mobile: String? = null) {
        val u = Backend.auth.currentUser ?: error("Please log in again.")
        val data = mutableMapOf<String, Any?>(
            "name" to name.trim(), "email" to email.trim(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        // Only phone logins have a verified number; Google logins give their number at checkout.
        u.phoneNumber?.let { data["phone"] = it }
        if (u.phoneNumber == null && mobile != null) data["mobile"] = mobile
        val ref = Backend.db.collection("users").document(u.uid)
        // Only a brand-new profile gets createdAt: the server may already have created the document
        // (rules reject changing it), and the local profile can still be loading.
        val exists = _profile.value != null || runCatching { ref.get().await().exists() }.getOrDefault(true)
        if (!exists) data["createdAt"] = FieldValue.serverTimestamp()
        ref.set(data, SetOptions.merge()).await()
    }

    /** Shrinks the picked photo to a 512 px JPEG, uploads it to avatars/{uid}/ and saves the link on the profile. */
    suspend fun uploadPhoto(context: android.content.Context, uri: android.net.Uri) {
        val u = Backend.auth.currentUser ?: error("Please log in again.")
        val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val src = android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
            val bmp = android.graphics.ImageDecoder.decodeBitmap(src) { d, info, _ ->
                val longest = maxOf(info.size.width, info.size.height)
                if (longest > 512) d.setTargetSize(info.size.width * 512 / longest, info.size.height * 512 / longest)
                d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
            }
            java.io.ByteArrayOutputStream().also { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        }
        val ref = Backend.storage.reference.child("avatars/${u.uid}/photo.jpg")
        ref.putBytes(bytes, com.google.firebase.storage.StorageMetadata.Builder().setContentType("image/jpeg").build()).await()
        val url = ref.downloadUrl.await().toString()
        val data = mutableMapOf<String, Any?>("photoUrl" to url, "updatedAt" to FieldValue.serverTimestamp())
        val doc = Backend.db.collection("users").document(u.uid)
        val exists = _profile.value != null || runCatching { doc.get().await().exists() }.getOrDefault(true)
        if (!exists) { data["createdAt"] = FieldValue.serverTimestamp(); u.phoneNumber?.let { data["phone"] = it } }
        doc.set(data, SetOptions.merge()).await()
    }

    suspend fun removePhoto() {
        val u = Backend.auth.currentUser ?: error("Please log in again.")
        runCatching { Backend.storage.reference.child("avatars/${u.uid}/photo.jpg").delete().await() }
        Backend.db.collection("users").document(u.uid)
            .set(mapOf("photoUrl" to "", "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge()).await()
    }

    fun registerPushToken() {
        val u = Backend.auth.currentUser ?: return
        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
            Backend.db.collection("users").document(u.uid)
                .set(mapOf("fcmTokens" to FieldValue.arrayUnion(token)), SetOptions.merge())
        }
    }

    /** Server deletes the profile data and the login; then this device signs out. */
    suspend fun deleteAccount() {
        Backend.call("deleteAccount", emptyMap())
        Backend.auth.signOut()
    }

    /** Stops push alerts to this phone for the account, then signs out. Signs out anyway after 6 s on a slow network. */
    fun signOut() {
        if (!Backend.ready) return
        val u = Backend.auth.currentUser
        var done = false
        val finish = { if (!done) { done = true; Backend.auth.signOut() } }
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ finish() }, 6000)
        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
            if (u == null) { finish(); return@addOnSuccessListener }
            Backend.db.collection("users").document(u.uid)
                .set(mapOf("fcmTokens" to FieldValue.arrayRemove(token)), SetOptions.merge())
                .addOnCompleteListener { finish() }
        }.addOnFailureListener { finish() }
    }
}
