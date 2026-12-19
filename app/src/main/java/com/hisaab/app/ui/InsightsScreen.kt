package com.hisaab.app.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hisaab.app.data.isExpense
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.TextButton
import java.util.Locale

@Composable
fun InsightsScreen(data: AppData, showTxns: (OpenFilter) -> Unit = {}, openMonth: Pair<Int, Long>? = null, onOpened: () -> Unit = {}) {
    var period by rememberSaveable { mutableStateOf(Period.THIS_MONTH) }
    var monthOff by rememberSaveable { mutableStateOf<Int?>(0) }   // a single month (0 = this month), or null = use period chip
    var cs by rememberSaveable { mutableStateOf(0L) }   // custom range start / end (0 = none)
    var ce by rememberSaveable { mutableStateOf(0L) }
    val custom = if (cs > 0L) cs to ce else null
    var periodSheet by remember { mutableStateOf(false) }
    // Coming from Overview → Details: show that month, not the one Insights had before
    androidx.compose.runtime.LaunchedEffect(openMonth?.second) {
        openMonth?.let { monthOff = it.first; cs = 0L; ce = 0L; onOpened() }
    }
    var sel by remember { mutableStateOf<Int?>(null) }
    val key = "$period|$monthOff|$cs|$ce"
    var catSelName by rememberSaveable(key) { mutableStateOf<String?>(null) }

    val r = custom ?: monthOff?.let { monthStart(it) to monthStart(it + 1) } ?: period.range()
    val prevRange = custom?.let { c -> addDays(c.first, -rangeDays(c)) to c.first } ?: monthOff?.let { monthStart(it - 1) to monthStart(it - 1) + (minOf(System.currentTimeMillis(), r.second) - r.first) }
        ?: period.previous()
    val periodName = custom?.let { rangeLabel(it) } ?: monthOff?.let { java.text.SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(java.util.Date(r.first)) }
        ?: period.label
    val base = data.txns
    val cur = base.inRange(r)
    val prev = prevRange?.let { base.inRange(it) }
    val income = cur.income(); val expense = cur.expense()
    val pIncome = prev?.income(); val pExpense = prev?.expense()
    val days = run {
        val start = if (monthOff == null && custom == null && period == Period.ALL) (cur.minOfOrNull { it.timestamp } ?: System.currentTimeMillis()) else r.first
        val end = minOf(System.currentTimeMillis(), r.second)
        ((end - start) / 86_400_000L + 1).coerceAtLeast(1)
    }
    val savings = if (income > 0) ((income - expense) * 100 / income) else null
    val histMonths = remember(data.txns) {
        val first = data.txns.minOfOrNull { it.timestamp } ?: System.currentTimeMillis()
        val a = java.util.Calendar.getInstance().apply { timeInMillis = first }
        val b = java.util.Calendar.getInstance()
        ((b.get(java.util.Calendar.YEAR) - a.get(java.util.Calendar.YEAR)) * 12 +
            b.get(java.util.Calendar.MONTH) - a.get(java.util.Calendar.MONTH) + 1).coerceIn(6, 36)
    }
    val stats = remember(data.txns, histMonths) { monthStats(base, histMonths) }
    var showAllCats by remember(key) { mutableStateOf(false) }
    var showAllMerchants by remember(key) { mutableStateOf(false) }
    // highlight the chosen month in the chart
    sel = monthOff?.let { o -> (stats.lastIndex + o).takeIf { it in stats.indices } }
    val cats = categoryTotals(cur)
    val donutCats = cats
    val catSel: Int? = catSelName?.let { n -> donutCats.indexOfFirst { it.first == n }.takeIf { it >= 0 } }
    val spendTotal = cats.sumOf { it.second }.coerceAtLeast(1)
    /** Show items until they cover 90% of the total (each at least 2%), never fewer than [min]. */
    fun <T> topCut(list: List<T>, amount: (T) -> Long, min: Int, max: Int): Int {
        var acc = 0L; var n = 0
        for (x in list) {
            if (n >= max) break
            if (n >= min && (acc >= spendTotal * 0.9 || amount(x) * 100 < spendTotal * 2)) break
            acc += amount(x); n++
        }
        return n.coerceAtMost(list.size)
    }
    data class Merch(val name: String, val amount: Long, val count: Int, val category: String)
    val merchants = cur.filter { it.countsAsExpense() && !it.merchant.isNullOrBlank() }
        .groupBy { cleanName(it.merchant!!).lowercase() }
        .map { (_, v) -> Merch(cleanName(v.first().merchant!!), v.sumOf { it.amountMinor }, v.size,
            v.groupingBy { it.category }.eachCount().maxByOrNull { it.value }!!.key) }
        .sortedByDescending { it.amount }

    if (periodSheet) PeriodSheet(
        monthOff = monthOff, preset = period.takeIf { monthOff == null && custom == null }, custom = custom != null,
        earliest = data.txns.minOfOrNull { it.timestamp } ?: System.currentTimeMillis(),
        onMonth = { monthOff = it; cs = 0L; ce = 0L; periodSheet = false },
        onPreset = { period = it; monthOff = null; cs = 0L; ce = 0L; periodSheet = false },
        onCustom = { cs = it.first; ce = it.second; monthOff = null; periodSheet = false },
        onDismiss = { periodSheet = false },
    )

    TabScreen(title = "Insights") {
        item {
            // Period navigator: tap the title to pick any month, a quick period or custom dates
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.FilledTonalIconButton(onClick = {
                    if (custom != null) { val n = shiftRange(custom, -1); cs = n.first; ce = n.second } else monthOff = (monthOff ?: 0) - 1
                }) {
                    androidx.compose.material3.Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous")
                }
                Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { periodSheet = true }.padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(periodName + " ▾", style = MaterialTheme.typography.titleMedium)
                    Text(if (custom != null) "${rangeDays(custom)} days · custom range" else
                        java.text.SimpleDateFormat("d MMM", Locale.getDefault()).format(java.util.Date(r.first.coerceAtLeast(cur.minOfOrNull { it.timestamp } ?: r.first))) +
                        " – " + java.text.SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(java.util.Date(minOf(System.currentTimeMillis(), r.second - 1))),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                androidx.compose.material3.FilledTonalIconButton(
                    onClick = { if (custom != null) { val n = shiftRange(custom, 1); cs = n.first; ce = n.second } else monthOff = (monthOff ?: 0) + 1 },
                    enabled = if (custom != null) canShiftForward(custom) else (monthOff ?: 0) < 0) {
                    androidx.compose.material3.Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next")
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Period.M3, Period.M6, Period.YEAR, Period.THIS_YEAR, Period.ALL).forEach { p ->
                    FilterChip(monthOff == null && custom == null && p == period, { period = p; monthOff = null; cs = 0L; ce = 0L }, { Text(p.label) })
                }
                FilterChip(custom != null, { periodSheet = true }, { Text("📅 Custom") })
            }
        }
        tipItem(Tips.INSIGHTS, "📈",
            "Tap the date at the top to pick any month or your own dates, or use the arrows. The small ▲▼ figures compare with the period before. Tap a category or place to see what's behind it.")
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("Income", money(income), pIncome?.let { pctChange(income, it) }, Modifier.weight(1f), IncomeColor, upIsGood = true)
                Tile("Spent", money(expense), pExpense?.let { pctChange(expense, it) }, Modifier.weight(1f), expenseColor(), upIsGood = false)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("Net", money(income - expense), null, Modifier.weight(1f), null, true)
                Tile("Per day", money((expense / days) / 100 * 100), null, Modifier.weight(1f), null, true)
                Tile(if ((savings ?: 0) < 0) "Overspent" else "Saved", savings?.let { if (it < 0) "${-it}%" else "$it%" } ?: "–", null, Modifier.weight(1f), null, true)
            }
            if (prev != null) Text(if (custom != null) "Figures compare with the ${rangeDays(custom)} days just before." else if (monthOff != null) "Arrows compare with the same days of the previous month." else "Arrows compare with the ${period.label.lowercase(Locale.getDefault())} before.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp))
        }
        item {
            GroupCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Money in vs out", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Legend("In", IncomeColor); Spacer(Modifier.width(10.dp)); Legend("Out", expenseColor())
                    }
                    val s = sel?.let { stats[it] }
                    Text(if (s == null) "Tap a month to see it in detail" else s.label,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(10.dp))
                    MonthBars(stats, sel, { i -> monthOff = i - stats.lastIndex; cs = 0L; ce = 0L })
                }
            }
        }
        if (cats.isNotEmpty()) item {
            GroupCard {
                CardTitle("Spending mix")
                androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Donut(donutCats.map { it.second to (data.catMap[it.first]?.color ?: 0xFF7F8C8D) }, size = 210.dp,
                        selected = catSel, onSelect = { i -> catSelName = i?.let { donutCats.getOrNull(it)?.first } }) {
                        val c = catSel?.let { donutCats.getOrNull(it) }
                        if (c == null) {
                            Text("${cats.size} categories", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            AnimatedMoney(donutCats.sumOf { it.second }, MaterialTheme.typography.titleLarge, compact = true)
                        } else {
                            Text("${data.catMap[c.first]?.emoji ?: ""} ${c.first}", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                            Text(money(c.second, compact = true), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
                                color = Color(data.catMap[c.first]?.color ?: 0xFF7F8C8D))
                            Text("${c.third} txns · ${c.second * 100 / donutCats.sumOf { it.second }.coerceAtLeast(1)}%",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        if (cats.isNotEmpty()) item {
            GroupCard(padding = 10.dp) {
                val prevCats = prev?.let { categoryTotals(it).associate { c -> c.first to c.second } }
                val cut = topCut(cats, { it.second }, 6, 12)
                val shown = if (showAllCats) cats else cats.take(cut)
                CardTitle("By category", Modifier.padding(start = 6.dp, top = 6.dp)) {
                    Text("Tap to see transactions", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 6.dp))
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    shown.forEachIndexed { i, (name, amt, n) ->
                        val c = data.catMap[name]
                        val tint = Color(c?.color ?: 0xFF7F8C8D)
                        val isSel = catSelName == name
                        androidx.compose.material3.Surface(
                            onClick = { showTxns(OpenFilter(setOf(name), r, periodName)) },
                            shape = RoundedCornerShape(16.dp),
                            color = tint.copy(alpha = if (isSel) 0.2f else 0.08f),
                        ) {
                            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                CategoryBadge(c?.emoji ?: "📦", c?.color ?: 0xFF7F8C8D, 38)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis)
                                        Text(money(amt), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("$n txn${if (n > 1) "s" else ""} · ${pctLabel(amt, spendTotal)}",
                                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        prevCats?.get(name)?.let { pctChange(amt, it) }?.let { d ->
                                            Text("  $d", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
                                                color = if (d.startsWith("▲")) MaterialTheme.colorScheme.error else IncomeColor)
                                        }
                                    }
                                    Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(5.dp)
                                        .clip(RoundedCornerShape(3.dp)).background(tint.copy(alpha = 0.15f))) {
                                        Box(Modifier.fillMaxWidth((amt.toFloat() / cats.first().second).coerceIn(0.02f, 1f)).height(5.dp)
                                            .clip(RoundedCornerShape(3.dp)).background(tint))
                                    }
                                }
                            }
                        }
                    }
                }
                if (cats.size > cut) TextButton(onClick = { showAllCats = !showAllCats }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (showAllCats) "Show top ${cut} only" else "Show all ${cats.size} categories · ${cats.size - cut} smaller")
                }
            }
        }
        if (merchants.isNotEmpty()) item {
            GroupCard(padding = 10.dp) {
                val cut = topCut(merchants, { it.amount }, 5, 10)
                val shown = if (showAllMerchants) merchants.take(40) else merchants.take(cut)
                CardTitle("Top places & people", Modifier.padding(start = 6.dp, top = 6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    shown.forEachIndexed { i, m ->
                        val c = data.catMap[m.category]
                        val tint = Color(c?.color ?: 0xFF7F8C8D)
                        androidx.compose.material3.Surface(
                            onClick = { showTxns(OpenFilter(range = r, rangeLabel = periodName, query = m.name)) },
                            shape = RoundedCornerShape(16.dp), color = tint.copy(alpha = 0.08f),
                            border = androidx.compose.foundation.BorderStroke(1.dp, tint.copy(alpha = 0.18f)),
                        ) {
                            Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(contentAlignment = Alignment.TopStart) {
                                    CategoryBadge(c?.emoji ?: "📦", c?.color ?: 0xFF7F8C8D, 40)
                                    androidx.compose.material3.Surface(shape = CircleShape, color = tint,
                                        modifier = Modifier.size(18.dp).offset((-5).dp, (-5).dp)) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text("${i + 1}", style = MaterialTheme.typography.labelSmall, color = Color.White,
                                                fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(m.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${m.category} · ${m.count} time${if (m.count > 1) "s" else ""} · ${pctLabel(m.amount, spendTotal)}",
                                        style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(money(m.amount), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                if (merchants.size > cut) TextButton(onClick = { showAllMerchants = !showAllMerchants }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (showAllMerchants) "Show top $cut only" else "Show more · ${merchants.size - cut} others")
                }
                Text("Showing places that make up most of your spending (each 2% or more).",
                    Modifier.fillMaxWidth().padding(6.dp), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        if (cur.isEmpty()) item {
            Text("No transactions in this period.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Tile(label: String, value: String, delta: String?, modifier: Modifier, color: Color?, upIsGood: Boolean) {
    androidx.compose.material3.Surface(modifier, shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                color = color ?: MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (delta != null) {
                val up = delta.startsWith("▲")
                Text(delta, style = MaterialTheme.typography.labelSmall,
                    color = if (up == upIsGood) IncomeColor else MaterialTheme.colorScheme.error)
            }
        }
    }
}
