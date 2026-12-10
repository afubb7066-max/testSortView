package com.mohammadjafari.sortview.ui.feed

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter

/**
 * Canvas-drawn vector painters for feed actions, navigation, and range controls.
 * Kept lightweight so `material-icons-extended` (~10 MB) stays out of the APK.
 */
internal fun undoPainter(color: Color): Painter = object : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
        val stroke = Stroke(width = 2.2f, cap = StrokeCap.Round)
        drawArc(
            color = color,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(4.5f, 6f),
            size = Size(15f, 15f),
            style = stroke,
        )
        val head = Path().apply {
            moveTo(1.5f, 13.5f)
            lineTo(8f, 9.8f)
            lineTo(8f, 17.2f)
            close()
        }
        drawPath(head, color)
    }
}

/** Speaker glyph with a slash when muted. */
internal fun mutePainter(muted: Boolean, color: Color): Painter = object : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
        val body = Path().apply {
            moveTo(4f, 9.5f)
            lineTo(8f, 9.5f)
            lineTo(13f, 5f)
            lineTo(13f, 19f)
            lineTo(8f, 14.5f)
            lineTo(4f, 14.5f)
            close()
        }
        drawPath(body, color)
        if (!muted) {
            drawArc(
                color = color,
                startAngle = -55f,
                sweepAngle = 85f,
                useCenter = false,
                topLeft = Offset(9f, 5.5f),
                size = Size(10.5f, 13f),
                style = Stroke(width = 2f, cap = StrokeCap.Round),
            )
        } else {
            drawLine(color, Offset(15.5f, 9f), Offset(21f, 15f), strokeWidth = 2.2f, cap = StrokeCap.Round)
            drawLine(color, Offset(21f, 9f), Offset(15.5f, 15f), strokeWidth = 2.2f, cap = StrokeCap.Round)
        }
    }
}

/** "Open with a system app" glyph — external-link arrow leaving an open box. */
internal fun openWithPainter(color: Color): Painter = object : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
        val stroke = Stroke(width = 2f, cap = StrokeCap.Round)
        val box = Path().apply {
            moveTo(11f, 4f)
            lineTo(4f, 4f)
            lineTo(4f, 20f)
            lineTo(20f, 20f)
            lineTo(20f, 13f)
        }
        drawPath(box, color, style = stroke)
        drawLine(color, Offset(10f, 14f), Offset(20f, 4f), strokeWidth = 2f, cap = StrokeCap.Round)
        drawLine(color, Offset(14.5f, 4f), Offset(20f, 4f), strokeWidth = 2f, cap = StrokeCap.Round)
        drawLine(color, Offset(20f, 4f), Offset(20f, 9.5f), strokeWidth = 2f, cap = StrokeCap.Round)
    }
}

/** Four corner strokes used for the header's enter-full-screen action. */
internal fun fullscreenPainter(color: Color): Painter = object : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
        val stroke = 2f
        val cap = StrokeCap.Round
        drawLine(color, Offset(4f, 9f), Offset(4f, 4f), strokeWidth = stroke, cap = cap)
        drawLine(color, Offset(4f, 4f), Offset(9f, 4f), strokeWidth = stroke, cap = cap)
        drawLine(color, Offset(15f, 4f), Offset(20f, 4f), strokeWidth = stroke, cap = cap)
        drawLine(color, Offset(20f, 4f), Offset(20f, 9f), strokeWidth = stroke, cap = cap)
        drawLine(color, Offset(4f, 15f), Offset(4f, 20f), strokeWidth = stroke, cap = cap)
        drawLine(color, Offset(4f, 20f), Offset(9f, 20f), strokeWidth = stroke, cap = cap)
        drawLine(color, Offset(15f, 20f), Offset(20f, 20f), strokeWidth = stroke, cap = cap)
        drawLine(color, Offset(20f, 15f), Offset(20f, 20f), strokeWidth = stroke, cap = cap)
    }
}

/** Range bracket glyph: two endpoints connected by a vertical span (no language-dependent letters/arrows). */
internal fun rangeAnchorPainter(color: Color): Painter = object : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
        drawLine(color, Offset(6f, 4f), Offset(6f, 20f), strokeWidth = 2f, cap = StrokeCap.Round)
        drawLine(color, Offset(6f, 4f), Offset(17f, 4f), strokeWidth = 2f, cap = StrokeCap.Round)
        drawLine(color, Offset(6f, 20f), Offset(17f, 20f), strokeWidth = 2f, cap = StrokeCap.Round)
        drawCircle(color, radius = 2.3f, center = Offset(17f, 4f))
        drawCircle(color, radius = 2.3f, center = Offset(17f, 20f))
    }
}

/** Arrow into the top boundary of the vertical feed (jump to its first file). */
internal fun jumpToFirstPainter(color: Color): Painter = object : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
        val cap = StrokeCap.Round
        drawLine(color, Offset(6f, 5f), Offset(18f, 5f), strokeWidth = 2f, cap = cap)
        drawLine(color, Offset(12f, 19f), Offset(12f, 9f), strokeWidth = 2f, cap = cap)
        drawLine(color, Offset(8f, 13f), Offset(12f, 9f), strokeWidth = 2f, cap = cap)
        drawLine(color, Offset(16f, 13f), Offset(12f, 9f), strokeWidth = 2f, cap = cap)
    }
}

/** Arrow into the bottom boundary of the vertical feed (jump to its last file). */
internal fun jumpToLastPainter(color: Color): Painter = object : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
        val cap = StrokeCap.Round
        drawLine(color, Offset(6f, 19f), Offset(18f, 19f), strokeWidth = 2f, cap = cap)
        drawLine(color, Offset(12f, 5f), Offset(12f, 15f), strokeWidth = 2f, cap = cap)
        drawLine(color, Offset(8f, 11f), Offset(12f, 15f), strokeWidth = 2f, cap = cap)
        drawLine(color, Offset(16f, 11f), Offset(12f, 15f), strokeWidth = 2f, cap = cap)
    }
}

/** Two columns of dots make a compact, locale-neutral drag grip. */
internal fun dragHandlePainter(color: Color): Painter = object : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
        val radius = 1.7f
        drawCircle(color, radius, Offset(8f, 6f))
        drawCircle(color, radius, Offset(16f, 6f))
        drawCircle(color, radius, Offset(8f, 12f))
        drawCircle(color, radius, Offset(16f, 12f))
        drawCircle(color, radius, Offset(8f, 18f))
        drawCircle(color, radius, Offset(16f, 18f))
    }
}
