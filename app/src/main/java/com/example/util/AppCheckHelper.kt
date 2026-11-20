package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Toast
import com.example.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import kotlin.coroutines.resume

private const val TAG = "AppCheckInit"

// App Check contract keys. These strings are defined by the Firebase SDK and
// the runtime harness, so do not rename them.
private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"
private const val FALLBACK_PROJECT_ID = "gen-lang-client-0462369681"
private const val FALLBACK_MOBILE_APP_ID = "1:594578099765:android:48683c5dafadf1f058ab7c"

data class AppCheckProbeResult(
    val isValid: Boolean,
    val detail: String,
    val providerMode: String,
    val debugToken: String?
)

fun configureAppCheck(context: Context, intent: Intent?) {
    try {
        // 1. Ensure FirebaseApp is initialized
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }

        val persistenceKey = FirebaseApp.getInstance().persistenceKey

        if (BuildConfig.DEBUG) {
            // 2. Debug: Read debug token from Intent extra (emulator/CI) or persist a deterministic UUID
            // per device so sideloaded app-debug.apk users can copy and whitelist their device debug token.
            val intentDebugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)?.trim()
            val prefs = context.getSharedPreferences(
                "$DEBUG_STORE_PREFIX$persistenceKey",
                Context.MODE_PRIVATE
            )
            val existingSecret = prefs.getString(DEBUG_SECRET_KEY, null)?.trim()
            val effectiveSecret = when {
                !intentDebugToken.isNullOrEmpty() -> intentDebugToken
                !existingSecret.isNullOrEmpty() -> existingSecret
                else -> UUID.randomUUID().toString()
            }

            if (effectiveSecret != existingSecret) {
                // apply() updates the in-memory SharedPreferences map synchronously before returning
                // so DebugAppCheckProviderFactory reads it immediately without blocking the Main thread on fsync.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, effectiveSecret)
                    .apply()
                context.getSharedPreferences("com.google.firebase.appcheck.store.$persistenceKey", Context.MODE_PRIVATE)
                    .edit()
                    .clear()
                    .apply()
            }

            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
            Log.d(
                TAG,
                if (!intentDebugToken.isNullOrEmpty()) {
                    "DebugAppCheckProviderFactory installed with launch intent debug secret."
                } else {
                    "DebugAppCheckProviderFactory installed with persistent device debug secret."
                }
            )
        } else {
            // 3. Release: Look up recaptcha_site_key safely without throwing Resources.NotFoundException
            val resId = context.resources.getIdentifier(RECAPTCHA_SITE_KEY_RES, "string", context.packageName)
            val siteKey = if (resId != 0) context.getString(resId).trim() else ""
            if (siteKey.isNotBlank()) {
                FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                )
                Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found or blank in package.")
            }
        }
    } catch (e: Exception) {
        // Log explicitly to keep App Check attestation failures visible
        Log.e(TAG, "Failed to initialize Firebase App Check", e)
    }
}

fun getAppCheckDebugToken(context: Context): String? {
    return runCatching {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        val prefs = context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        )
        val existing = prefs.getString(DEBUG_SECRET_KEY, null)?.trim()
        if (!existing.isNullOrBlank()) {
            existing
        } else if (BuildConfig.DEBUG) {
            val generated = UUID.randomUUID().toString()
            prefs.edit().putString(DEBUG_SECRET_KEY, generated).apply()
            generated
        } else {
            null
        }
    }.getOrNull()
}

fun setAppCheckDebugToken(context: Context, token: String): Boolean {
    val clean = token.trim()
    if (clean.length < 16) return false
    return runCatching {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        val persistenceKey = FirebaseApp.getInstance().persistenceKey
        context.getSharedPreferences(
            "$DEBUG_STORE_PREFIX$persistenceKey",
            Context.MODE_PRIVATE
        ).edit()
            .putString(DEBUG_SECRET_KEY, clean)
            .apply()
        context.getSharedPreferences(
            "com.google.firebase.appcheck.store.$persistenceKey",
            Context.MODE_PRIVATE
        ).edit()
            .clear()
            .apply()
        if (BuildConfig.DEBUG) {
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
        }
        true
    }.getOrDefault(false)
}

fun getFirebaseAppCheckConsoleUrl(context: Context): String {
    return runCatching {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context)
        }
        val options = FirebaseApp.getInstance().options
        val projectId = options.projectId?.takeIf { it.isNotBlank() } ?: FALLBACK_PROJECT_ID
        val appId = options.applicationId.takeIf { it.isNotBlank() } ?: FALLBACK_MOBILE_APP_ID
        "https://console.firebase.google.com/project/$projectId/appcheck/apps?selectedAppId=$appId"
    }.getOrElse {
        "https://console.firebase.google.com/project/$FALLBACK_PROJECT_ID/appcheck/apps?selectedAppId=$FALLBACK_MOBILE_APP_ID"
    }
}

fun openFirebaseAppCheckWhitelistInBrowser(
    context: Context,
    appLanguage: String = "en"
): String? {
    val token = getAppCheckDebugToken(context)
    if (!token.isNullOrBlank()) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("AppCheckDebugToken", token))
    }
    val consoleUrl = getFirebaseAppCheckConsoleUrl(context)
    val launched = runCatching {
        val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(consoleUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(browserIntent)
    }.isSuccess

    val toastMsg = if (appLanguage == "ar") {
        if (!token.isNullOrBlank()) {
            if (launched) {
                "تم نسخ الرمز ($token)\nاختر Manage debug tokens -> Add debug token وألصقه"
            } else {
                "تم نسخ الرمز ($token) — افتح Firebase App Check في المتصفح"
            }
        } else {
            "افتح Firebase Console -> App Check"
        }
    } else {
        if (!token.isNullOrBlank()) {
            if (launched) {
                "Token copied ($token)\nTap Manage debug tokens -> Add debug token & paste"
            } else {
                "Token copied ($token) — open Firebase Console App Check"
            }
        } else {
            "Opening Firebase Console App Check"
        }
    }
    Toast.makeText(context, toastMsg, Toast.LENGTH_LONG).show()
    return token
}

suspend fun probeAppCheckTokenStatus(
    context: Context,
    forceRefresh: Boolean = true
): AppCheckProbeResult {
    val mode = if (BuildConfig.DEBUG) "DebugAppCheckProvider" else "RecaptchaAppCheckProvider"
    val debugToken = getAppCheckDebugToken(context)
    val outcome = withTimeoutOrNull(8_000L) {
        suspendCancellableCoroutine<Pair<Boolean, String>> { cont ->
            try {
                if (FirebaseApp.getApps(context).isEmpty()) {
                    FirebaseApp.initializeApp(context)
                }
                FirebaseAppCheck.getInstance()
                    .getAppCheckToken(forceRefresh)
                    .addOnSuccessListener { appCheckToken ->
                        val ok = appCheckToken.token.isNotBlank() &&
                            appCheckToken.token != "eyJlcnJvciI6IlVOS05PV05fRVJST1IifQ=="
                        val msg = if (ok) {
                            "App Check attestation verified (token active)."
                        } else {
                            "App Check returned fallback error token."
                        }
                        if (cont.isActive) cont.resume(ok to msg)
                    }
                    .addOnFailureListener { exc ->
                        val raw = exc.localizedMessage?.trim().orEmpty()
                            .ifBlank { exc::class.java.simpleName }
                        val formatted = if (raw.contains("Too many attempts", ignoreCase = true)) {
                            "Too many attempts (SDK retry backoff after 403 — whitelist the phone UUID in Firebase Console, then wait ~30s or reopen the app)."
                        } else {
                            raw
                        }
                        if (cont.isActive) cont.resume(false to formatted)
                    }
            } catch (e: Throwable) {
                val raw = e.localizedMessage?.trim().orEmpty()
                    .ifBlank { e::class.java.simpleName }
                if (cont.isActive) cont.resume(false to raw)
            }
        }
    } ?: (false to "Timed out waiting for Firebase App Check token exchange (8s).")

    return AppCheckProbeResult(
        isValid = outcome.first,
        detail = outcome.second,
        providerMode = mode,
        debugToken = debugToken
    )
}

