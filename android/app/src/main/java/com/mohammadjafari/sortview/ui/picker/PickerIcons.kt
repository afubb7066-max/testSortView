package com.mohammadjafari.sortview.ui.picker

import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.stringResource
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.fs.PickerSort
import com.mohammadjafari.sortview.fs.VolumeKind

/** Localized label of a storage volume kind (internal / SD card / USB). */
@Composable
internal fun pickerVolumeLabel(kind: VolumeKind): String = stringResource(
    when (kind) {
        VolumeKind.INTERNAL -> R.string.vol_internal
        VolumeKind.SD_CARD -> R.string.vol_sd
        VolumeKind.USB_OTG -> R.string.vol_usb
    },
)

/** String resource ID for a picker sort mode. */
internal fun pickerSortLabelRes(mode: PickerSort): Int = when (mode) {
    PickerSort.NAME -> R.string.sort_name
    PickerSort.NEWEST -> R.string.sort_newest
    PickerSort.LARGEST -> R.string.sort_largest
}

/**
 * Canvas-drawn folder glyph (avoids adding `material-icons-extended`).
 */
internal fun pickerFolderPainter(tint: Color): Painter = object : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
        val path = Path().apply {
            moveTo(3f, 7f)
            lineTo(3f, 5.8f)
            quadraticTo(3f, 5f, 3.8f, 5f)
            lineTo(8.6f, 5f)
            quadraticTo(9.2f, 5f, 9.6f, 5.4f)
            lineTo(10.9f, 6.8f)
            lineTo(20.2f, 6.8f)
            quadraticTo(21f, 6.8f, 21f, 7.6f)
            lineTo(21f, 18.2f)
            quadraticTo(21f, 19f, 20.2f, 19f)
            lineTo(3.8f, 19f)
            quadraticTo(3f, 19f, 3f, 18.2f)
            close()
        }
        drawPath(path, tint, style = Fill)
    }
}

/** OS-lock glyph for kernel-locked `Android/data` and `Android/obb` rows. */
internal fun lockPainter(tint: Color): Painter = object : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
        drawArc(
            color = tint,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(8f, 4.5f),
            size = Size(8f, 8f),
            style = Stroke(2f),
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(5.5f, 11f),
            size = Size(13f, 9f),
            cornerRadius = CornerRadius(2f, 2f),
            style = Fill,
        )
    }
}

/** Phone / SD card / USB drive glyphs for the volume cards. */
internal fun storageGlyphPainter(kind: VolumeKind, tint: Color): Painter = object : Painter() {
    override val intrinsicSize: Size = Size(24f, 24f)

    override fun DrawScope.onDraw() {
        when (kind) {
            VolumeKind.INTERNAL -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(6.5f, 3f),
                    size = Size(11f, 18f),
                    cornerRadius = CornerRadius(2.5f, 2.5f),
                    style = Fill,
                )
            }
            VolumeKind.SD_CARD -> {
                val body = Path().apply {
                    moveTo(6.5f, 4.5f)
                    lineTo(12.5f, 4.5f)
                    lineTo(17f, 9f)
                    lineTo(17f, 18.5f)
                    quadraticTo(17f, 20f, 15.5f, 20f)
                    lineTo(8f, 20f)
                    quadraticTo(6.5f, 20f, 6.5f, 18.5f)
                    close()
                }
                drawPath(body, tint, style = Stroke(1.6f))
                for (i in 0 until 3) {
                    drawRect(
                        color = tint,
                        topLeft = Offset(9f + i * 2.2f, 6f),
                        size = Size(1.4f, 3.2f),
                        style = Fill,
                    )
                }
            }
            VolumeKind.USB_OTG -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(8f, 3.5f),
                    size = Size(8f, 6.5f),
                    cornerRadius = CornerRadius(1f, 1f),
                    style = Fill,
                )
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(6f, 11.5f),
                    size = Size(12f, 9f),
                    cornerRadius = CornerRadius(2f, 2f),
                    style = Fill,
                )
            }
        }
    }
}
