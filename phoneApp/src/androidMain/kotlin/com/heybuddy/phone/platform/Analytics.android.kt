package com.heybuddy.phone.platform

import android.app.Application
import android.os.Bundle
import android.view.View
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.heybuddy.phone.BuildConfig
import com.microsoft.clarity.Clarity
import com.microsoft.clarity.ClarityConfig
import com.microsoft.clarity.models.LogLevel

/** Firebase Analytics + Crashlytics and Clarity; each part is off when its config wasn't in the build. */
class AndroidAnalytics private constructor(
    private val firebase: FirebaseAnalytics?,
    private val crashlytics: FirebaseCrashlytics?,
    private val replayOn: Boolean
) : Analytics {

    override fun event(name: String, params: Map<String, String>) {
        crashlytics?.log(if (params.isEmpty()) name else "$name $params")
        firebase?.logEvent(name, Bundle().apply { params.forEach { (key, value) -> putString(key, value) } })
    }

    override fun breadcrumb(message: String) {
        crashlytics?.log(message)
    }

    override fun recordError(error: Throwable, where: String) {
        crashlytics?.recordException(HandledError(where, error))
    }

    override fun pauseReplay(paused: Boolean) {
        if (!replayOn) return
        if (paused) Clarity.pause() else Clarity.resume()
    }

    /** Clarity draws [view] as a solid block: used for the terminal, whose text never leaves the phone. */
    fun mask(view: View) {
        if (replayOn) Clarity.maskView(view)
    }

    companion object {

        /** Call once from Application.onCreate. Firebase starts itself when google-services.json was in the build. */
        fun start(application: Application): AndroidAnalytics {
            val firebaseOn = FirebaseApp.getApps(application).isNotEmpty()
            val clarityProjectId = BuildConfig.CLARITY_PROJECT_ID
            // Debug builds log Clarity's own steps to logcat.
            val clarityLogLevel = if (BuildConfig.DEBUG) LogLevel.Info else LogLevel.None
            val replayOn = clarityProjectId.isNotBlank() &&
                Clarity.initialize(application, ClarityConfig(projectId = clarityProjectId, logLevel = clarityLogLevel)) == true
            return AndroidAnalytics(
                firebase = if (firebaseOn) FirebaseAnalytics.getInstance(application) else null,
                crashlytics = if (firebaseOn) FirebaseCrashlytics.getInstance() else null,
                replayOn = replayOn
            )
        }
    }
}

/** A handled error with the original stack but not its message, which can hold an address. */
private class HandledError(where: String, cause: Throwable) : Exception("$where: ${cause::class.simpleName}") {
    init {
        stackTrace = cause.stackTrace
    }
}
