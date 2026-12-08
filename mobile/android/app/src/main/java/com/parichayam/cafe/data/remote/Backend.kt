package com.parichayam.cafe.data.remote

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.storage.FirebaseStorage
import com.parichayam.cafe.BuildConfig
import kotlinx.coroutines.tasks.await

/** Single entry point to Firebase. `ready` is false until google-services.json is added. */
object Backend {
    @Volatile
    var ready: Boolean = false
        private set

    fun init(context: Context) {
        ready = try {
            FirebaseApp.getApps(context).isNotEmpty() || FirebaseApp.initializeApp(context) != null
        } catch (e: Exception) {
            false
        }
    }

    val auth: FirebaseAuth get() = FirebaseAuth.getInstance()
    val db: FirebaseFirestore get() = FirebaseFirestore.getInstance()
    val functions: FirebaseFunctions get() = FirebaseFunctions.getInstance(BuildConfig.FUNCTIONS_REGION)
    val storage: FirebaseStorage get() = FirebaseStorage.getInstance()

    const val NOT_CONFIGURED = "Online ordering is not connected yet. Please call the restaurant to order."

    /** Calls an HTTPS callable Cloud Function and returns its result map. */
    @Suppress("UNCHECKED_CAST")
    suspend fun call(name: String, data: Map<String, Any?>): Map<String, Any?> {
        if (!ready) throw IllegalStateException(NOT_CONFIGURED)
        val result = functions.getHttpsCallable(name).call(data).await()
        return (result.getData() as? Map<String, Any?>) ?: emptyMap()
    }
}

/** Turns technical errors into short messages customers can act on. */
fun Throwable.friendly(): String = when (this) {
    is FirebaseNetworkException -> "No internet connection. Please check your network and try again."
    is FirebaseFunctionsException -> when (code) {
        FirebaseFunctionsException.Code.UNAVAILABLE, FirebaseFunctionsException.Code.DEADLINE_EXCEEDED ->
            "We couldn't reach the restaurant. Please try again."
        FirebaseFunctionsException.Code.UNAUTHENTICATED -> "Please log in to continue."
        FirebaseFunctionsException.Code.INTERNAL -> "Something went wrong on our side. Please try again."
        else -> message ?: "Something went wrong. Please try again."
    }
    is FirebaseFirestoreException -> when (code) {
        FirebaseFirestoreException.Code.UNAVAILABLE -> "You're offline. Showing saved information."
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> "You don't have access to this."
        else -> message ?: "Something went wrong."
    }
    else -> message ?: "Something went wrong. Please try again."
}
