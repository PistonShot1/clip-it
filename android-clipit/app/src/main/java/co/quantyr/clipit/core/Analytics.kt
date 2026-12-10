package co.quantyr.clipit.core

import android.content.Context
import android.os.Bundle
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics

/**
 * Anonymous usage analytics (Firebase / Google Analytics) and crash reports (Crashlytics).
 * One user setting covers both.
 *
 * Privacy rules, shared with the iOS and macOS apps:
 *  - Only event names and small enum-like values are sent (e.g. source = "tile",
 *    peer_platform = "ios"). Never clipboard text, device names, peer ids or IPs.
 *  - Advertising ID collection and ad personalisation are off (see AndroidManifest.xml).
 *  - The user can turn analytics off in the app; the choice is stored locally and
 *    applied with setAnalyticsCollectionEnabled, which also stops automatic events.
 *
 * Failure handling: analytics must never break the app. If Firebase can't start (no
 * google-services.json in this build, bad config, Play services trouble...) every call
 * here is a no-op, and any exception from the SDK is caught and logged.
 */
object Analytics {
    private const val TAG = "ClipIt.Analytics"
    private const val PREFS = "clipit-ui"
    private const val KEY_ENABLED = "analytics_enabled"

    @Volatile private var fa: FirebaseAnalytics? = null
    @Volatile private var crashlytics: FirebaseCrashlytics? = null
    @Volatile private var appContext: Context? = null

    @Synchronized
    fun init(context: Context) {
        if (appContext != null) return
        val ctx = context.applicationContext
        appContext = ctx
        fa = try {
            // The google-services plugin normally starts Firebase via a ContentProvider. If
            // that didn't happen (no config in this build), try once; null means no config.
            val app = FirebaseApp.getApps(ctx).firstOrNull() ?: FirebaseApp.initializeApp(ctx)
            if (app == null) {
                Log.i(TAG, "Firebase not configured in this build; analytics off")
                null
            } else {
                FirebaseAnalytics.getInstance(ctx).also { it.setAnalyticsCollectionEnabled(isEnabled()) }
            }
        } catch (t: Throwable) {
            // Throwable, not Exception: also covers LinkageError / NoClassDefFoundError.
            Log.w(TAG, "Firebase Analytics failed to start; analytics off", t)
            null
        }
        // Separate try: a Crashlytics problem mustn't take analytics down, or vice versa.
        crashlytics = try {
            if (FirebaseApp.getApps(ctx).isEmpty()) null
            else FirebaseCrashlytics.getInstance().also { it.setCrashlyticsCollectionEnabled(isEnabled()) }
        } catch (t: Throwable) {
            Log.w(TAG, "Crashlytics failed to start; crash reports off", t)
            null
        }
    }

    fun isEnabled(): Boolean =
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.getBoolean(KEY_ENABLED, true) ?: true

    fun setEnabled(enabled: Boolean) {
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putBoolean(KEY_ENABLED, enabled)?.apply()
        safely("setEnabled") {
            it.setAnalyticsCollectionEnabled(enabled)
            // Also clears the app instance id so a later opt-in starts fresh.
            if (!enabled) it.resetAnalyticsData()
        }
        crashlytics?.let { c ->
            try {
                c.setCrashlyticsCollectionEnabled(enabled)
                if (!enabled) c.deleteUnsentReports()
            } catch (t: Throwable) {
                Log.w(TAG, "crashlytics setEnabled failed", t)
            }
        }
    }

    // ---- events (keep names and params identical across platforms) ----

    /** How a clip was sent: "app", "tile", "share" or "notification". */
    fun clipSent(source: String, peerCount: Int) =
        log("clip_sent", "source" to source, "peer_count" to peerCount.toLong())

    fun clipReceived() = log("clip_received")

    /** [peerPlatform] is the protocol's platform tag ("android", "ios", "macos", ...). */
    fun pairSuccess(peerPlatform: String) = log("pair_success", "peer_platform" to peerPlatform.take(16))

    fun pairRejected() = log("pair_rejected")

    fun deviceForgotten() = log("device_forgotten")

    private fun log(name: String, vararg params: Pair<String, Any>) = safely(name) { a ->
        val b = Bundle()
        params.forEach { (k, v) ->
            when (v) {
                is Long -> b.putLong(k, v)
                else -> b.putString(k, v.toString())
            }
        }
        a.logEvent(name, b)
    }

    /** Runs [block] only if Firebase started, and never lets it throw. */
    private inline fun safely(what: String, block: (FirebaseAnalytics) -> Unit) {
        val a = fa ?: return
        try {
            block(a)
        } catch (t: Throwable) {
            Log.w(TAG, "analytics $what failed", t)
        }
    }
}
