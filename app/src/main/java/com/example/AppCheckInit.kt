package com.example

import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory

private const val TAG = "AppCheckInit"

private const val DEBUG_TOKEN_EXTRA = "FIREBASE_APPCHECK_DEBUG_TOKEN"
private const val DEBUG_STORE_PREFIX = "com.google.firebase.appcheck.debug.store."
private const val DEBUG_SECRET_KEY = "com.google.firebase.appcheck.debug.DEBUG_SECRET"
private const val RECAPTCHA_SITE_KEY_RES = "recaptcha_site_key"

private const val GOOGLE_APP_ID_RES = "google_app_id"

@Volatile
private var appCheckInstalled = false

fun isFirebaseConfigured(context: Context): Boolean {
    val appContext = context.applicationContext ?: context
    if (FirebaseApp.getApps(appContext).isNotEmpty()) return true
    val resId = appContext.resources.getIdentifier(GOOGLE_APP_ID_RES, "string", appContext.packageName)
    return resId != 0 && appContext.getString(resId).isNotBlank()
}

fun configureAppCheck(context: Context, intent: Intent?): Boolean {
    val appContext = context.applicationContext ?: context
    return try {
        val app = if (FirebaseApp.getApps(appContext).isEmpty()) {
            if (!isFirebaseConfigured(appContext)) {
                Log.w(TAG, "Firebase resources (google_app_id from google-services.json) not found in this build.")
                return false
            }
            FirebaseApp.initializeApp(appContext)
        } else {
            FirebaseApp.getInstance()
        }

        if (app == null) {
            Log.e(TAG, "FirebaseApp.initializeApp returned null; check google-services.json configuration.")
            return false
        }

        if (BuildConfig.DEBUG) {
            val debugToken = intent?.getStringExtra(DEBUG_TOKEN_EXTRA)
            if (!debugToken.isNullOrEmpty()) {
                val persistenceKey = app.persistenceKey
                val prefs = appContext.getSharedPreferences(
                    "$DEBUG_STORE_PREFIX$persistenceKey",
                    Context.MODE_PRIVATE
                )
                // Synchronous commit() ensures DebugAppCheckProviderFactory reads the injected secret immediately.
                prefs.edit()
                    .putString(DEBUG_SECRET_KEY, debugToken)
                    .commit()
                Log.d(TAG, "App Check debug secret configured successfully.")
                appCheckInstalled = false
            } else if (!appCheckInstalled) {
                Log.w(TAG, "No debug token found in Intent extra; using default debug token.")
            }

            if (!appCheckInstalled) {
                FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(
                    DebugAppCheckProviderFactory.getInstance()
                )
                appCheckInstalled = true
                Log.d(TAG, "DebugAppCheckProviderFactory installed.")
            }
            true
        } else {
            if (appCheckInstalled) return true
            val resId = appContext.resources.getIdentifier(
                RECAPTCHA_SITE_KEY_RES,
                "string",
                appContext.packageName
            )
            if (resId != 0) {
                val siteKey = appContext.getString(resId)
                if (siteKey.isNotBlank()) {
                    FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(
                        RecaptchaAppCheckProviderFactory.getInstance(siteKey)
                    )
                    appCheckInstalled = true
                    Log.d(TAG, "RecaptchaAppCheckProviderFactory installed.")
                    true
                } else {
                    Log.e(TAG, "recaptcha_site_key resource string is blank.")
                    false
                }
            } else {
                Log.e(TAG, "recaptcha_site_key string resource not found in package.")
                false
            }
        }
    } catch (e: Throwable) {
        Log.e(TAG, "Failed to initialize Firebase / App Check", e)
        false
    }
}
