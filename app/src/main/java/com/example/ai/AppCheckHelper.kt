package com.example.ai

import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

// App Check contract keys defined by the Firebase SDK and runtime harness.
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

/**
 * Non-sensitive diagnostic snapshot of Firebase & App Check initialization state.
 * Never stores or exposes secret tokens or private credentials.
 */
data class AppCheckDiagnostics(
    val firebaseInitialized: Boolean = false,
    val isDebugBuild: Boolean = true,
    val providerInstalled: String = "Not initialized",
    val debugTokenInjectedFromIntent: Boolean = false,
    val recaptchaSiteKeyPresent: Boolean = false,
    val lastError: String? = null,
)

object AppCheckStatusHolder {
    @Volatile
    var diagnostics: AppCheckDiagnostics = AppCheckDiagnostics(isDebugBuild = BuildConfig.DEBUG)
        internal set
}

/**
 * Configures FirebaseApp and Firebase App Check before any Compose UI, ViewModel,
 * or Firebase AI Logic call runs.
 *
 * MUST be invoked from MainActivity.onCreate() right after super.onCreate(savedInstanceState)
 * with the launch intent so FIREBASE_APPCHECK_DEBUG_TOKEN can be persisted synchronously.
 */
fun configureAppCheck(context: Context, intent: Intent?) {
    var firebaseReady = false
    var providerName = "None"
    var debugTokenPresent = false
    var recaptchaPresent = false
    var errorMessage: String? = null

    try {
        // 1. Ensure FirebaseApp is initialized
        val app = if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        } else {
            FirebaseApp.getInstance()
        }
        firebaseReady = app != null

        if (app == null) {
            errorMessage = "FirebaseApp could not be initialized (check app/google-services.json)."
            Log.e(TAG, errorMessage)
        } else if (BuildConfig.DEBUG) {
            // 2. Debug: Read debug token from Intent extra
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = app.persistenceKey
                val prefs = context.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE,
                )
                // CRITICAL: Synchronous commit() prevents race condition before DebugAppCheckProviderFactory reads it.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                debugTokenPresent = true
                Log.d(TAG, "App Check debug secret configured successfully.")
            } else {
                Log.w(TAG, "No debug token found in Intent extra; using SDK-managed debug token if registered.")
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance(),
            )
            providerName = "DebugAppCheckProviderFactory (Debug Build)"
            Log.d(TAG, "DebugAppCheckProviderFactory installed.")
        } else {
            // 3. Release: Look up recaptcha_site_key safely without throwing Resources.NotFoundException
            val resId = context.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                context.packageName,
            )
            if (resId != 0) {
                val siteKey = context.getString(resId)
                if (siteKey.isNotBlank()) {
                    recaptchaPresent = true
                    FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey),
                    )
                    providerName = "RecaptchaAppCheckProviderFactory (Release Build)"
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                } else {
                    errorMessage = "recaptcha_site_key resource string is blank."
                    Log.e(TAG, errorMessage)
                }
            } else {
                errorMessage = "recaptcha_site_key string resource not found in package."
                Log.e(TAG, errorMessage)
            }
        }
    } catch (e: Exception) {
        errorMessage = e.localizedMessage ?: "Failed to initialize Firebase App Check."
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }

    AppCheckStatusHolder.diagnostics = AppCheckDiagnostics(
        firebaseInitialized = firebaseReady,
        isDebugBuild = BuildConfig.DEBUG,
        providerInstalled = providerName,
        debugTokenInjectedFromIntent = debugTokenPresent,
        recaptchaSiteKeyPresent = recaptchaPresent,
        lastError = errorMessage,
    )
}
