package com.heybuddy.phone.platform

import android.app.Activity
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

/** Google's code scanner: Play services draws the camera screen, so the app needs no camera permission. */
class GoogleCodeScanner(private val activity: Activity) : QrScanner {

    override fun scan(onResult: (ScanResult) -> Unit) {
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        GmsBarcodeScanning.getClient(activity, options)
            .startScan()
            .addOnSuccessListener { barcode -> onResult(ScanResult.Scanned(barcode.rawValue.orEmpty())) }
            .addOnCanceledListener { onResult(ScanResult.Cancelled) }
            .addOnFailureListener { error ->
                onResult(ScanResult.Failed("The scanner didn't open (${error.message}). Type the code instead."))
            }
    }
}
