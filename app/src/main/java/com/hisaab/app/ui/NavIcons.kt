package com.hisaab.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Bottom-bar icons, drawn as one matching set: rounded, outlined when not selected,
 * filled when selected (like Google's own apps).
 */
object NavIcons {
    private fun icon(name: String, block: ImageVector.Builder.() -> Unit) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(block).build()

    private fun ImageVector.Builder.fill(even: Boolean = false, p: PathBuilder.() -> Unit) =
        path(fill = SolidColor(Color.Black), pathFillType = if (even) PathFillType.EvenOdd else PathFillType.NonZero, pathBuilder = p)

    private fun ImageVector.Builder.line(p: PathBuilder.() -> Unit) =
        path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = p)

    private fun PathBuilder.rr(x: Float, y: Float, w: Float, h: Float, r: Float) {
        moveTo(x + r, y); lineTo(x + w - r, y); arcTo(r, r, 0f, false, true, x + w, y + r)
        lineTo(x + w, y + h - r); arcTo(r, r, 0f, false, true, x + w - r, y + h)
        lineTo(x + r, y + h); arcTo(r, r, 0f, false, true, x, y + h - r)
        lineTo(x, y + r); arcTo(r, r, 0f, false, true, x + r, y); close()
    }

    // Overview: dashboard tiles
    private fun PathBuilder.tiles(i: Float) {
        rr(3f + i, 3f + i, 8f - 2 * i, 10f - 2 * i, 2f); rr(13f + i, 3f + i, 8f - 2 * i, 6f - 2 * i, 2f)
        rr(13f + i, 11f + i, 8f - 2 * i, 10f - 2 * i, 2f); rr(3f + i, 15f + i, 8f - 2 * i, 6f - 2 * i, 2f)
    }
    val overview = icon("overview") { fill { tiles(0f) } }
    val overviewLine = icon("overviewLine") { line { tiles(0.9f) } }

    // Transactions: receipt with lines
    val txns = icon("txns") {
        fill(even = true) {
            rr(4.5f, 2.5f, 15f, 19f, 3f)
            rr(8f, 7.1f, 8f, 1.8f, 0.9f); rr(8f, 11.1f, 8f, 1.8f, 0.9f); rr(8f, 15.1f, 5f, 1.8f, 0.9f)
        }
    }
    val txnsLine = icon("txnsLine") {
        line {
            rr(5.4f, 3.4f, 13.2f, 17.2f, 2.6f)
            moveTo(9f, 8f); lineTo(15f, 8f); moveTo(9f, 12f); lineTo(15f, 12f); moveTo(9f, 16f); lineTo(12.5f, 16f)
        }
    }

    // Review: inbox tray
    val review = icon("review") {
        fill(even = true) {
            rr(3f, 4f, 18f, 16f, 3f)
            moveTo(6.5f, 6.4f); lineTo(17.5f, 6.4f); arcTo(1f, 1f, 0f, false, true, 18.6f, 7.4f)
            lineTo(18.6f, 12.4f); lineTo(15.4f, 12.4f)
            curveTo(14.9f, 14.6f, 9.1f, 14.6f, 8.6f, 12.4f)
            lineTo(5.4f, 12.4f); lineTo(5.4f, 7.4f); arcTo(1f, 1f, 0f, false, true, 6.5f, 6.4f); close()
        }
    }
    val reviewLine = icon("reviewLine") {
        line {
            rr(3.9f, 4.9f, 16.2f, 14.2f, 2.6f)
            moveTo(4f, 13.3f); lineTo(8.3f, 13.3f)
            curveTo(8.8f, 16.1f, 15.2f, 16.1f, 15.7f, 13.3f); lineTo(20f, 13.3f)
        }
    }

    // Insights: pie chart in three pieces
    val insights = icon("insights") {
        fill {
            moveTo(11f, 2.05f); arcTo(10f, 10f, 0f, false, false, 11f, 21.95f); close()
            moveTo(13f, 2.05f); lineTo(13f, 11f); lineTo(21.95f, 11f); arcTo(10f, 10f, 0f, false, false, 13f, 2.05f); close()
            moveTo(13f, 13f); lineTo(21.95f, 13f); arcTo(10f, 10f, 0f, false, true, 13f, 21.95f); close()
        }
    }
    val insightsLine = icon("insightsLine") {
        line {
            moveTo(10.6f, 3.1f); arcTo(9f, 9f, 0f, false, false, 10.6f, 20.9f); close()
            moveTo(13.4f, 3.1f); lineTo(13.4f, 10.6f); lineTo(20.9f, 10.6f); arcTo(9f, 9f, 0f, false, false, 13.4f, 3.1f); close()
            moveTo(13.4f, 13.4f); lineTo(20.9f, 13.4f); arcTo(9f, 9f, 0f, false, true, 13.4f, 20.9f); close()
        }
    }
}
