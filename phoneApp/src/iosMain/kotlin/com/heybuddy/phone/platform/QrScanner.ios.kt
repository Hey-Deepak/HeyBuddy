package com.heybuddy.phone.platform

/** Implemented in Swift (`iosApp/iosApp/QrScanner.swift`): an AVFoundation camera that reports the first QR it reads. */
interface IosQrScanner {
    fun scan(onScanned: (String) -> Unit, onCancelled: () -> Unit, onFailed: (String) -> Unit)
}

class SwiftQrScanner(private val scanner: IosQrScanner) : QrScanner {

    override fun scan(onResult: (ScanResult) -> Unit) {
        scanner.scan(
            onScanned = { text -> onResult(ScanResult.Scanned(text)) },
            onCancelled = { onResult(ScanResult.Cancelled) },
            onFailed = { message -> onResult(ScanResult.Failed(message)) }
        )
    }
}
