package com.heybuddy.phone.platform

sealed class ScanResult {
    data class Scanned(val text: String) : ScanResult()
    data object Cancelled : ScanResult()
    data class Failed(val message: String) : ScanResult()
}

/** Opens the platform's QR scanner; [scan] reports once, on the main thread. */
fun interface QrScanner {
    fun scan(onResult: (ScanResult) -> Unit)
}
