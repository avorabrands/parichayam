package com.parichayam.cafe.data.repo

import android.app.Activity
import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential

/** "Continue with Google": shows Google's account picker and returns an ID token for Firebase. */
object GoogleLogin {
    /** Web client id written by the google-services plugin once Google sign-in is on in Firebase. */
    fun webClientId(context: Context): String? {
        val id = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        return if (id == 0) null else context.getString(id).takeIf { it.isNotBlank() }
    }

    fun available(context: Context) = webClientId(context) != null

    /** Returns the Google ID token, or null if the person closed the picker. */
    suspend fun idToken(activity: Activity): String? {
        val clientId = webClientId(activity) ?: error("Google sign-in isn't set up yet.")
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(clientId).build())
            .build()
        val result = try {
            CredentialManager.create(activity).getCredential(activity, request)
        } catch (e: GetCredentialCancellationException) {
            return null
        } catch (e: NoCredentialException) {
            error("No Google account on this phone. Add one in Settings › Accounts, or log in with your mobile number.")
        }
        val c = result.credential
        if (c is CustomCredential && c.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            return GoogleIdTokenCredential.createFrom(c.data).idToken
        }
        error("Google sign-in failed. Please try again or use your mobile number.")
    }
}
