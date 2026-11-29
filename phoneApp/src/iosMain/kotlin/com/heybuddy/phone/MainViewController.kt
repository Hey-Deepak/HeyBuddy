package com.heybuddy.phone

import androidx.compose.ui.window.ComposeUIViewController
import com.heybuddy.phone.data.PairMethod
import com.heybuddy.phone.data.PairingInbox
import com.heybuddy.phone.di.initKoin
import com.heybuddy.phone.di.iosModule
import com.heybuddy.phone.platform.IosAnalytics
import com.heybuddy.phone.platform.IosQrScanner
import com.heybuddy.phone.platform.NoIosAnalytics
import com.heybuddy.phone.platform.SwiftQrScanner
import com.heybuddy.phone.ui.main.App
import org.koin.mp.KoinPlatform
import platform.UIKit.UIViewController

/** Called first, from the SwiftUI app's init, before any screen or link: [analytics] is its Firebase/Clarity bridge. */
fun startApp(analytics: IosAnalytics) {
    initKoin(iosModule(analytics))
}

/** Called once by the SwiftUI app; [scanner] is its AVFoundation QR scanner. */
fun MainViewController(scanner: IosQrScanner): UIViewController {
    // Already started by startApp; this only covers a host that skipped it.
    initKoin(iosModule(NoIosAnalytics))
    val qrScanner = SwiftQrScanner(scanner)
    return ComposeUIViewController {
        App(qrScanner = qrScanner)
    }
}

/** SwiftUI's `onOpenURL` hands `heybuddy://pair?...` links here; it may run before the first screen exists. */
fun openPairingLink(url: String) {
    initKoin(iosModule(NoIosAnalytics))
    KoinPlatform.getKoin().get<PairingInbox>().offer(url, PairMethod.Link)
}
