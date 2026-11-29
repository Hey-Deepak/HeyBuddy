package com.heybuddy.phone.platform

import platform.UIKit.UIView

/** Implemented in Swift (`iosApp/iosApp/AppAnalytics.swift`): Firebase Analytics + Crashlytics and Clarity. */
interface IosAnalytics {
    fun logEvent(name: String, params: Map<String, String>)
    fun log(message: String)
    fun recordError(type: String, where: String)
    fun pauseReplay(paused: Boolean)
    fun maskView(view: UIView)
}

/** Used only if the SwiftUI app never called `startApp`: records nothing. */
object NoIosAnalytics : IosAnalytics {
    override fun logEvent(name: String, params: Map<String, String>) = Unit
    override fun log(message: String) = Unit
    override fun recordError(type: String, where: String) = Unit
    override fun pauseReplay(paused: Boolean) = Unit
    override fun maskView(view: UIView) = Unit
}

class SwiftAnalytics(private val swift: IosAnalytics) : Analytics {

    override fun event(name: String, params: Map<String, String>) {
        swift.log(if (params.isEmpty()) name else "$name $params")
        swift.logEvent(name, params)
    }

    override fun breadcrumb(message: String) {
        swift.log(message)
    }

    // Only the kind crosses over: a Kotlin message can hold an address.
    override fun recordError(error: Throwable, where: String) {
        swift.recordError(type = error::class.simpleName ?: "Unknown", where = where)
    }

    override fun pauseReplay(paused: Boolean) {
        swift.pauseReplay(paused)
    }
}
