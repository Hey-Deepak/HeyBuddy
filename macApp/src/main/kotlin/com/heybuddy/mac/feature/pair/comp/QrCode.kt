package com.heybuddy.mac.feature.pair.comp

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlin.math.floor

// Scanners need a light border of at least four modules around the code.
private const val QUIET_ZONE_MODULES = 4

/** Black modules on white, whatever the theme: phone cameras read dark-on-light best. */
@Composable
fun QrCode(
    modifier: Modifier = Modifier,
    text: String
) {
    val matrix = remember(text) { encode(text) }
    Canvas(modifier = modifier) {
        drawRect(color = Color.White)
        if (matrix == null) return@Canvas

        val modules = matrix.width + QUIET_ZONE_MODULES * 2
        // Whole pixels per module, so neighbouring modules never show seams.
        val cell = floor(size.minDimension / modules)
        val origin = (size.minDimension - cell * modules) / 2 + cell * QUIET_ZONE_MODULES
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix[x, y]) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset(origin + x * cell, origin + y * cell),
                        size = Size(cell, cell)
                    )
                }
            }
        }
    }
}

private fun encode(text: String): BitMatrix? {
    if (text.isEmpty()) return null
    val hints = mapOf(
        EncodeHintType.MARGIN to 0,
        EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        EncodeHintType.CHARACTER_SET to Charsets.UTF_8.name()
    )
    // Size 0 = one pixel per module; the canvas scales it.
    return QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
}
