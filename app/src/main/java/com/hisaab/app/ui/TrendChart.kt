package com.hisaab.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * Smooth income/expense line chart with point labels, an average-spend line and
 * tap/drag-to-select months.
 */
@Composable
fun LineTrendChart(
    stats: List<MonthStat>,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (stats.isEmpty()) return
    val incomeColor = IncomeColor
    val expColor = expenseColor()
    val axis = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val strongLabel = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val measurer = rememberTextMeasurer()
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(stats) { reveal.snapTo(0f); reveal.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }

    val avg = stats.map { it.expense }.average().toLong()
    val showAllLabels = true
    val padL = 30.dp; val padR = 30.dp; val padTop = 26.dp; val padBottom = 26.dp
    val visible = 6f

    androidx.compose.foundation.layout.BoxWithConstraints(modifier.fillMaxWidth()) {
    val viewport = maxWidth
    // width so that exactly 6 months fill the screen; more months scroll sideways
    val contentW = if (stats.size <= visible) viewport
        else (viewport - padL - padR) * ((stats.size - 1) / (visible - 1)) + padL + padR
    val ss = androidx.compose.foundation.rememberScrollState()
    val density = androidx.compose.ui.platform.LocalDensity.current
    LaunchedEffect(ss.maxValue, stats.size) { if (selected == null) ss.scrollTo(ss.maxValue) }
    LaunchedEffect(selected, ss.maxValue) {
        selected?.let { i ->
            with(density) {
                val step = (contentW - padL - padR).toPx() / (stats.size - 1).coerceAtLeast(1)
                val x = padL.toPx() + i * step - viewport.toPx() / 2
                ss.animateScrollTo(x.toInt().coerceIn(0, ss.maxValue))
            }
        }
    }
    // Scale to the months currently on screen, animated as you scroll
    val stepPx = with(density) { (contentW - padL - padR).toPx() } / (stats.size - 1).coerceAtLeast(1)
    val padLpx = with(density) { padL.toPx() }
    val windowMax by androidx.compose.runtime.remember(stats, stepPx) {
        androidx.compose.runtime.derivedStateOf {
            val first = (((ss.value - padLpx) / stepPx).toInt()).coerceIn(0, stats.lastIndex)
            val last = (first + visible.toInt()).coerceAtMost(stats.lastIndex)
            stats.subList(first, last + 1).maxOf { maxOf(it.income, it.expense) }.coerceAtLeast(1L).toFloat()
        }
    }
    val maxV by androidx.compose.animation.core.animateFloatAsState(windowMax * 1.08f, tween(450), label = "scale")
    androidx.compose.foundation.layout.Box(Modifier.horizontalScroll(ss)) {
    Canvas(
        Modifier
            .width(contentW)
            .height(240.dp)
            .pointerInput(stats) {
                detectTapGestures { o ->
                    val step = (size.width - (padL + padR).toPx()) / (stats.size - 1).coerceAtLeast(1)
                    val i = ((o.x - padL.toPx()) / step).roundToInt().coerceIn(0, stats.lastIndex)
                    onSelect(if (selected == i) null else i)
                }
            }
    ) {
        val left = padL.toPx(); val right = size.width - padR.toPx()
        val top = padTop.toPx(); val bottom = size.height - padBottom.toPx()
        val step = (right - left) / (stats.size - 1).coerceAtLeast(1)
        fun x(i: Int) = left + i * step
        // values above the visible scale run off the top instead of flattening everything else
        fun y(v: Long) = (bottom - (bottom - top) * (v / maxV)).coerceAtLeast(top - 18.dp.toPx())

        // Baseline
        drawLine(axis, Offset(left, bottom), Offset(right, bottom), strokeWidth = 1.dp.toPx())

        // Selected-month guide
        selected?.let { drawLine(axis, Offset(x(it), top - 10f), Offset(x(it), bottom), strokeWidth = 1.5.dp.toPx()) }

        fun smooth(values: List<Long>): Path = Path().apply {
            values.forEachIndexed { i, v ->
                if (i == 0) moveTo(x(0), y(v)) else {
                    val mx = (x(i - 1) + x(i)) / 2
                    cubicTo(mx, y(values[i - 1]), mx, y(v), x(i), y(v))
                }
            }
        }
        val incomePath = smooth(stats.map { it.income })
        val expensePath = smooth(stats.map { it.expense })
        val area = Path().apply {
            addPath(expensePath); lineTo(x(stats.lastIndex), bottom); lineTo(x(0), bottom); close()
        }

        clipRect(right = left + (right - left + 40f) * reveal.value) {
            drawPath(area, Brush.verticalGradient(listOf(expColor.copy(alpha = 0.28f), expColor.copy(alpha = 0f)), top, bottom))
            drawPath(incomePath, incomeColor, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            drawPath(expensePath, expColor, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
        }

        // Average line
        val ay = y(avg)
        if (avg < maxV) drawLine(labelColor.copy(alpha = 0.7f), Offset(left, ay), Offset(right, ay), strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))

        // Points + labels
        val small = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        stats.forEachIndexed { i, s ->
            if (x(i) > left + (right - left + 40f) * reveal.value) return@forEachIndexed
            val isSel = selected == i
            val isLast = i == stats.lastIndex
            listOf(Triple(s.income, incomeColor, true), Triple(s.expense, expColor, false)).forEach { (v, c, above) ->
                val p = Offset(x(i), y(v))
                if (isSel || isLast) drawCircle(c.copy(alpha = 0.25f), 10.dp.toPx(), p)
                drawCircle(surface, 5.dp.toPx(), p)
                drawCircle(c, if (isSel || isLast) 5.dp.toPx() else 3.5.dp.toPx(), p)
                if (showAllLabels || isSel || isLast) {
                    val t = measurer.measure(money((v + 50) / 100 * 100).substringAfter(' '), small.copy(color = c))
                    val tx = (p.x - t.size.width / 2).coerceIn(0f, size.width - t.size.width)
                    val incomeAboveExpense = s.income >= s.expense
                    val goUp = if (above) incomeAboveExpense else !incomeAboveExpense
                    val ty = if (goUp) p.y - t.size.height - 6.dp.toPx() else p.y + 6.dp.toPx()
                    drawText(t, topLeft = Offset(tx, ty.coerceIn(0f, size.height - t.size.height)))
                }
            }
            // Month label
            val ml = measurer.measure(s.label, TextStyle(fontSize = 12.sp,
                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal, color = if (isSel) strongLabel else labelColor))
            drawText(ml, topLeft = Offset((x(i) - ml.size.width / 2).coerceIn(0f, size.width - ml.size.width), bottom + 6.dp.toPx()))
        }
    }
    }
    }
}
