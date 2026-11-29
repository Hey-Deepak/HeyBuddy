package com.heybuddy.mac.ui.comp

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import com.heybuddy.base.ui.theme.HeyColors

/** The `>_` mark on an amber tile, for the menu bar, the window and the Dock. */
class HeyBuddyIcon : Painter() {

    override val intrinsicSize = Size(ICON_SIZE, ICON_SIZE)

    override fun DrawScope.onDraw() {
        val side = size.minDimension
        val stroke = side * STROKE
        drawRoundRect(color = HeyColors.Amber, cornerRadius = CornerRadius(side * CORNER))

        val chevron = Path().apply {
            moveTo(side * 0.24f, side * 0.30f)
            lineTo(side * 0.46f, side * 0.50f)
            lineTo(side * 0.24f, side * 0.70f)
        }
        drawPath(
            path = chevron,
            color = HeyColors.OnAmber,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawLine(
            color = HeyColors.OnAmber,
            start = Offset(side * 0.54f, side * 0.70f),
            end = Offset(side * 0.78f, side * 0.70f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }

    private companion object {
        const val ICON_SIZE = 64f
        const val STROKE = 0.11f
        const val CORNER = 0.22f
    }
}
