package com.parichayam.cafe.data.repo

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.ActivityResultLauncher
import com.parichayam.cafe.BuildConfig
import com.truecaller.android.sdk.oAuth.CodeVerifierUtil
import com.truecaller.android.sdk.oAuth.TcOAuthCallback
import com.truecaller.android.sdk.oAuth.TcOAuthData
import com.truecaller.android.sdk.oAuth.TcOAuthError
import com.truecaller.android.sdk.oAuth.TcSdk
import com.truecaller.android.sdk.oAuth.TcSdkOptions
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Truecaller one-tap login (Truecaller users only; everyone else uses the OTP).
 * The app only receives a one-time authorization code. The backend exchanges it with
 * Truecaller for the verified number, using the PKCE verifier kept here.
 * Off unless TRUECALLER_CLIENT_ID is set in local.properties.
 */
object TruecallerLogin {
    sealed interface Result {
        data class Code(val code: String, val verifier: String) : Result
        data class Failed(val message: String) : Result
    }

    private val _usable = MutableStateFlow(false)
    /** True when Truecaller is installed and signed in on this phone. */
    val usable: StateFlow<Boolean> = _usable.asStateFlow()

    private val _results = MutableSharedFlow<Result>(extraBufferCapacity = 1)
    val results: SharedFlow<Result> = _results.asSharedFlow()

    private var started = false
    private var verifier: String? = null
    private var state: String? = null

    private val callback = object : TcOAuthCallback {
        override fun onSdkReady() {
            _usable.value = runCatching { TcSdk.getInstance().isOAuthFlowUsable }.getOrDefault(false)
        }

        override fun onSuccess(data: TcOAuthData) {
            val v = verifier
            if (v == null || data.state != state) {
                _results.tryEmit(Result.Failed("Truecaller login failed. Please use your mobile number."))
                return
            }
            verifier = null; state = null
            _results.tryEmit(Result.Code(data.authorizationCode, v))
        }

        override fun onFailure(error: TcOAuthError) {
            verifier = null; state = null
            when (error) {
                // The customer closed Truecaller or chose another number: just stay on the login screen.
                is TcOAuthError.UserDeniedError, is TcOAuthError.UserDeniedByPressingFooterError,
                is TcOAuthError.UserDeniedWhileLoadingError, is TcOAuthError.TruecallerClosedError -> Unit
                else -> {
                    android.util.Log.w("Truecaller", "login failed: ${error.errorCode} ${error.errorMessage}")
                    _results.tryEmit(Result.Failed("Truecaller login didn't work. Please use your mobile number."))
                }
            }
        }

        // Only offered to Truecaller users, so this means the number must be checked by OTP instead.
        override fun onVerificationRequired(error: TcOAuthError?) {
            verifier = null; state = null
        }
    }

    fun init(context: Context) {
        if (!BuildConfig.TRUECALLER_ENABLED || started) return
        started = true
        runCatching {
            TcSdk.initAsync(
                TcSdkOptions.Builder(context.applicationContext, callback)
                    .sdkOptions(TcSdkOptions.OPTION_VERIFY_ONLY_TC_USERS)
                    .consentHeadingOption(TcSdkOptions.SDK_CONSENT_HEADING_LOG_IN_TO)
                    .loginTextPrefix(TcSdkOptions.LOGIN_TEXT_PREFIX_TO_CONTINUE)
                    .ctaText(TcSdkOptions.CTA_TEXT_CONTINUE)
                    .footerType(TcSdkOptions.FOOTER_TYPE_ANOTHER_MOBILE_NO)
                    .consentMode(TcSdkOptions.CONSENT_MODE_BOTTOMSHEET)
                    .buttonShapeOptions(TcSdkOptions.BUTTON_SHAPE_ROUNDED)
                    .buttonColor(0xFF0F3D2A.toInt())
                    .buttonTextColor(0xFFFFFFFF.toInt())
                    .build()
            )
        }.onFailure { started = false; android.util.Log.w("Truecaller", "init failed", it) }
    }

    /** Opens Truecaller's consent sheet. The result comes back through [onActivityResult] and [results]. */
    fun start(activity: Activity, launcher: ActivityResultLauncher<Intent>) {
        val v = CodeVerifierUtil.generateRandomCodeVerifier()
        val challenge = CodeVerifierUtil.getCodeChallenge(v)
        if (challenge == null) {
            _results.tryEmit(Result.Failed("Truecaller login didn't work. Please use your mobile number."))
            return
        }
        val s = UUID.randomUUID().toString()
        verifier = v; state = s
        runCatching {
            TcSdk.getInstance().apply {
                setOAuthState(s)
                setOAuthScopes(arrayOf("profile", "phone", "openid"))
                setCodeChallenge(challenge)
                getAuthorizationCode(activity, launcher)
            }
        }.onFailure {
            verifier = null; state = null
            _results.tryEmit(Result.Failed("Truecaller login didn't work. Please use your mobile number."))
        }
    }

    fun onActivityResult(activity: Activity, resultCode: Int, data: Intent?) {
        runCatching { TcSdk.getInstance().onActivityResultObtained(activity, resultCode, data) }
    }
}
