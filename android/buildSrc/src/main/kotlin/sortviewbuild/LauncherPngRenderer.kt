package sortviewbuild

import java.awt.BasicStroke
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import java.io.IOException
import javax.imageio.ImageIO

/**
 * Renders the SortView raster launcher icon for one density: the indigo
 * #3D5AF1 rounded tile, a white 2x2 sorting grid (two solid + two
 * semi-transparent cells) and a white transfer arrow — the Chrome
 * APK-download crash fix (v1.4.0). Lives in buildSrc because java.desktop
 * is not on the Kotlin DSL script compilation classpath once AGP is
 * applied (v1.4.1); the generateLauncherPngs Gradle task calls [render]
 * for each of the five densities.
 */
object LauncherPngRenderer {

    fun render(px: Int, out: File) {
        System.setProperty("java.awt.headless", "true")
        val img = BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        try {
            // Rounded indigo tile (#3D5AF1).
            g.color = Color(0x3D, 0x5A, 0xF1)
            g.fill(RoundRectangle2D.Float(
                0f, 0f, px.toFloat(), px.toFloat(),
                px * 0.22f, px * 0.22f,
            ))
            // The 2x2 sorting grid: two solid + two semi-transparent cells.
            val cell = px * 0.26f
            val gap = px * 0.10f
            val x0 = px * 0.18f
            val y0 = px * 0.18f
            val corner = px * 0.07f
            g.color = Color.WHITE
            g.fill(RoundRectangle2D.Float(x0, y0, cell, cell, corner, corner))
            g.fill(RoundRectangle2D.Float(
                x0 + cell + gap, y0 + cell + gap, cell, cell, corner, corner,
            ))
            g.color = Color(255, 255, 255, 150)
            g.fill(RoundRectangle2D.Float(
                x0 + cell + gap, y0, cell, cell, corner, corner,
            ))
            g.fill(RoundRectangle2D.Float(
                x0, y0 + cell + gap, cell, cell, corner, corner,
            ))
            // White transfer arrow across the grid (file moving out).
            g.color = Color.WHITE
            g.stroke = BasicStroke(px * 0.055f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            val ax0 = px * 0.30f
            val ay0 = px * 0.74f
            val ax1 = px * 0.74f
            val ay1 = px * 0.30f
            g.drawLine(ax0.toInt(), ay0.toInt(), ax1.toInt(), ay1.toInt())
            // Arrow head.
            val head = px * 0.14f
            g.fill(
                java.awt.Polygon(
                    intArrayOf(ax1.toInt(), (ax1 - head).toInt(), ax1.toInt(), (ax1 - head * 0.35f).toInt()),
                    intArrayOf(
                        (ay1 - head * 0.1f).toInt(),
                        (ay1 + head * 0.45f).toInt(),
                        (ay1 + head * 0.75f).toInt(),
                        (ay1 + head * 0.1f).toInt(),
                    ),
                    4,
                ),
            )
        } finally {
            g.dispose()
        }
        ImageIO.write(img, "png", out)
        // ImageIO.write returns false (and writes nothing) when no PNG
        // writer accepts the call — fail loudly instead of shipping a
        // broken icon.
        if (!out.isFile || out.length() < 100) {
            throw IOException(
                "${out.name} was not written " +
                    "(${if (out.isFile) "${out.length()} bytes" else "no file"})",
            )
        }
    }
}
