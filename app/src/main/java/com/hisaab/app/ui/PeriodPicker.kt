@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.hisaab.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

// ---------- Helpers shared by Transactions and Insights ----------

/** [ts] moved by [days] calendar days (daylight saving safe). */
fun addDays(ts: Long, days: Int): Long = Calendar.getInstance().apply { timeInMillis = ts; add(Calendar.DAY_OF_YEAR, days) }.timeInMillis

/** Number of calendar days in a [start, end) range. */
fun rangeDays(r: Pair<Long, Long>): Int = ((r.second - r.first + 3_600_000L) / 86_400_000L).toInt().coerceAtLeast(1)

/** The same range moved forward (+1) or back (-1) by its own length; it never reaches past today. */
fun shiftRange(r: Pair<Long, Long>, dir: Int): Pair<Long, Long> {
    val n = rangeDays(r) * dir
    val tomorrow = addDays(startOfDay(System.currentTimeMillis()), 1)
    return addDays(r.first, n) to minOf(addDays(r.second, n), tomorrow)
}

/** Can the range still move forward (does the next one start on or before today)? */
fun canShiftForward(r: Pair<Long, Long>): Boolean = addDays(r.first, rangeDays(r)) <= startOfDay(System.currentTimeMillis())

/** "5 Oct to 18 Nov 2026" (the end of [r] is exclusive). */
fun rangeLabel(r: Pair<Long, Long>): String {
    val a = Calendar.getInstance().apply { timeInMillis = r.first }
    val b = Calendar.getInstance().apply { timeInMillis = (r.second - 1).coerceAtLeast(r.first) }
    val loc = Locale.getDefault()
    val d = java.text.SimpleDateFormat("d MMM", loc)
    val dy = java.text.SimpleDateFormat("d MMM yyyy", loc)
    val sameYear = a.get(Calendar.YEAR) == b.get(Calendar.YEAR)
    return when {
        a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR) && sameYear -> dy.format(b.time)
        sameYear -> d.format(a.time) + " to " + dy.format(b.time)
        else -> dy.format(a.time) + " to " + dy.format(b.time)
    }
}

private fun utcToLocalDay(utc: Long): Long {
    val u = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utc }
    return Calendar.getInstance().apply { clear(); set(u.get(Calendar.YEAR), u.get(Calendar.MONTH), u.get(Calendar.DAY_OF_MONTH)) }.timeInMillis
}

private fun todayAsUtc(): Long {
    val l = Calendar.getInstance()
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear(); set(l.get(Calendar.YEAR), l.get(Calendar.MONTH), l.get(Calendar.DAY_OF_MONTH))
    }.timeInMillis
}

/** Presets offered in the sheet, in this order. This month and Last month are handled as calendar months. */
private val presets = listOf(Period.M3, Period.M6, Period.YEAR, Period.THIS_YEAR, Period.ALL)

/**
 * One picker for both tabs: quick periods, any single month from a grid, or a custom range from a calendar.
 * [monthOff] is the month now shown (0 = this month, -1 = last month ...), [preset] the quick period now shown,
 * [custom] is true while a custom range is shown. [earliest] is the date of the oldest transaction.
 */
@Composable
fun PeriodSheet(
    monthOff: Int?, preset: Period?, custom: Boolean, earliest: Long,
    onMonth: (Int) -> Unit, onPreset: (Period) -> Unit, onCustom: (Pair<Long, Long>) -> Unit, onDismiss: () -> Unit,
) {
    val now = Calendar.getInstance()
    val nowY = now.get(Calendar.YEAR); val nowM = now.get(Calendar.MONTH)
    val firstY = Calendar.getInstance().apply { timeInMillis = earliest.coerceAtMost(System.currentTimeMillis()) }.get(Calendar.YEAR)
    var year by remember { mutableIntStateOf(
        monthOff?.let { Calendar.getInstance().apply { timeInMillis = monthStart(it) }.get(Calendar.YEAR) } ?: nowY) }
    var picking by remember { mutableStateOf(false) }
    val c = MaterialTheme.colorScheme

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp).verticalScroll(rememberScrollState())) {
            Text("Choose a period", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(14.dp))

            Text("Quick periods", style = MaterialTheme.typography.labelLarge, color = c.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(monthOff == 0 && !custom, { onMonth(0) }, { Text("This month") })
                FilterChip(monthOff == -1 && !custom, { onMonth(-1) }, { Text("Last month") })
                presets.forEach { p ->
                    FilterChip(monthOff == null && !custom && preset == p, { onPreset(p) }, { Text(p.label) })
                }
            }

            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { year-- }, enabled = year > firstY) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous year") }
                Text("$year", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                IconButton(onClick = { year++ }, enabled = year < nowY) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next year") }
            }
            val names = java.text.DateFormatSymbols.getInstance().shortMonths
            for (row in 0 until 4) {
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (col in 0 until 3) {
                        val m = row * 3 + col
                        val off = (year - nowY) * 12 + (m - nowM)
                        val enabled = off <= 0 && monthStart(off + 1) > earliest
                        FilterChip(
                            selected = monthOff == off && !custom, onClick = { onMonth(off) }, enabled = enabled,
                            label = { Text(names[m], Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            FilledTonalButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(if (custom) "Change custom range" else "Custom range")
            }
            Text("Pick a first and last day on the calendar, from a few days to several months.",
                Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
        }
    }

    if (picking) {
        val today = remember { todayAsUtc() }
        val state = rememberDateRangePickerState(selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= today
            override fun isSelectableYear(year: Int) = year <= nowY
        })
        // Full-screen calendar: a fixed-height dialog squashed the title and overlapped the buttons on small phones
        val fmt = remember { java.text.SimpleDateFormat("d MMM yyyy", Locale.getDefault()).apply { timeZone = TimeZone.getTimeZone("UTC") } }
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { picking = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(Modifier.fillMaxSize(), color = c.surface) {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { picking = false }) { Icon(Icons.Filled.Close, "Close") }
                        Text("Select dates", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                        TextButton(enabled = state.selectedStartDateMillis != null, onClick = {
                            val st = state.selectedStartDateMillis ?: return@TextButton
                            val en = state.selectedEndDateMillis ?: st
                            val x = utcToLocalDay(minOf(st, en)); val y = addDays(utcToLocalDay(maxOf(st, en)), 1)
                            picking = false
                            onCustom(x to y)
                        }) { Text("Show", style = MaterialTheme.typography.titleMedium) }
                    }
                    DateRangePicker(
                        state, Modifier.weight(1f), title = null, showModeToggle = false,
                        headline = {
                            val st = state.selectedStartDateMillis; val en = state.selectedEndDateMillis
                            Text(
                                when {
                                    st == null -> "Pick the first day"
                                    en == null -> "${fmt.format(java.util.Date(st))} to …"
                                    else -> "${fmt.format(java.util.Date(st))} to ${fmt.format(java.util.Date(en))}"
                                },
                                Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp),
                                style = MaterialTheme.typography.titleMedium, maxLines = 1,
                            )
                        },
                    )
                }
            }
        }
    }
}
