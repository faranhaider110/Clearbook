@file:OptIn(ExperimentalMaterial3Api::class)

package com.hisaab.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hisaab.app.data.Txn
import com.hisaab.app.data.Settings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OverviewScreen(
    data: AppData, perms: Perms,
    onAdd: () -> Unit, onEdit: (Txn) -> Unit, goTab: (Tab) -> Unit, goSub: (Sub) -> Unit,
    showTxns: (OpenFilter) -> Unit = {},
    goInsights: (Int) -> Unit = { goTab(Tab.Insights) },
) {
    var offset by rememberSaveable { mutableIntStateOf(0) }   // 0 = this month, -1 = last month …
    val listState = rememberLazyListState()

    val range = monthStart(offset) to monthStart(offset + 1)
    val month = data.txns.inRange(range)
    val spent = month.expense()
    val earned = month.income()
    // Compare with the same number of days into the previous month
    val elapsed = if (offset == 0) System.currentTimeMillis() - range.first else range.second - range.first
    val prevSpent = data.txns.inRange(monthStart(offset - 1) to monthStart(offset - 1) + elapsed).expense()
    val delta = pctChange(spent, prevSpent)
    val prevIncome = data.txns.inRange(monthStart(offset - 1) to monthStart(offset - 1) + elapsed).income()
    val incDelta = pctChange(earned, prevIncome)
    val dfmt = SimpleDateFormat("d MMM", Locale.getDefault())
    val mfmt = SimpleDateFormat("MMM", Locale.getDefault())
    val nowRef = if (offset == 0) System.currentTimeMillis() else range.second - 1
    val periodLabel = if (offset == 0) "1 – ${dfmt.format(Date(nowRef))}" else SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(range.first))
    // e.g. "Rs 138,014 by 14 Oct" (same point last month) or "Rs 120,000 in Sep"
    val prevYear = java.util.Calendar.getInstance().apply { timeInMillis = monthStart(offset - 1) }.get(java.util.Calendar.YEAR)
    val prevFmt = if (prevYear == java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)) mfmt else SimpleDateFormat("MMM yyyy", Locale.getDefault())
    val compareLabel = if (offset == 0) "by ${dfmt.format(Date(monthStart(-1) + elapsed))}" else "in ${prevFmt.format(Date(monthStart(offset - 1)))}"
    val cats = categoryTotals(month)
    // Full history (6–36 months) so the chart can scroll back
    val histMonths = remember(data.txns) {
        val first = data.txns.minOfOrNull { it.timestamp } ?: System.currentTimeMillis()
        val a = java.util.Calendar.getInstance().apply { timeInMillis = first }
        val b = java.util.Calendar.getInstance()
        ((b.get(java.util.Calendar.YEAR) - a.get(java.util.Calendar.YEAR)) * 12 +
            b.get(java.util.Calendar.MONTH) - a.get(java.util.Calendar.MONTH) + 1).coerceIn(6, 36)
    }
    val stats = remember(data.txns, histMonths) { monthStats(data.txns, histMonths) }
    // The chart's selected point IS the dashboard month
    val sel: Int? = (stats.lastIndex + offset).takeIf { it in stats.indices }
    // Remember the selected category by NAME, so it stays selected when its position in the list changes.
    var selName by rememberSaveable(offset) { mutableStateOf<String?>(null) }
    val catSel: Int? = selName?.let { n -> cats.indexOfFirst { it.first == n }.takeIf { it >= 0 } }
    val selTxns = selName?.let { n -> month.filter { it.countsAsExpense() && it.category == n } }
    val monthName = SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(range.first))


    val sections: Map<String, @Composable () -> Unit> = mapOf(
        "HERO" to {
          Column {
            val c = MaterialTheme.colorScheme
            Box(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge)
                    .background(Brush.linearGradient(listOf(c.primary, c.tertiary)))
                    .padding(22.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Spent", style = MaterialTheme.typography.labelLarge, color = c.onPrimary.copy(alpha = 0.85f),
                            modifier = Modifier.weight(1f))
                        Pill(periodLabel, c.onPrimary.copy(alpha = 0.18f), c.onPrimary)
                    }
                    AnimatedMoney(spent, MaterialTheme.typography.displaySmall, c.onPrimary)
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider(color = c.onPrimary.copy(alpha = 0.2f))
                    Spacer(Modifier.height(12.dp))
                    Row {
                        Column(Modifier.weight(1f)) {
                            Text("Income", style = MaterialTheme.typography.labelMedium, color = c.onPrimary.copy(alpha = 0.8f))
                            AnimatedMoney(earned, MaterialTheme.typography.titleLarge, c.onPrimary)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("Left over", style = MaterialTheme.typography.labelMedium, color = c.onPrimary.copy(alpha = 0.8f))
                            AnimatedMoney(earned - spent, MaterialTheme.typography.titleLarge, c.onPrimary)
                        }
                    }
                }
            }
            // Cash in hand for the month shown: the running balance up to its end, or only that month's cash movements
            val cashAccounts = data.accounts.filter { it.kind == "Cash" }
            val carry = Settings.carryCash
            CompareStrip(spent, prevSpent, offset, monthStart(offset - 1) + elapsed,
                cash = if (cashAccounts.isEmpty()) null else cashAccounts.sumOf {
                    if (carry) data.balance(it, to = range.second) else data.balance(it, from = range.first, to = range.second, opening = false)
                },
                cashNote = if (!carry) "This month only" else if (offset != 0) "At the end of the month" else null,
                onCash = { goSub(Sub.Accounts) })
          }
        },
        "SPENDING" to {
            GroupCard {
                CardTitle("Spending by category") { TextButton(onClick = { goInsights(offset) }) { Text("Details") } }
                if (cats.isEmpty()) {
                    Text("No spending recorded for $monthName.", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val total = spent.coerceAtLeast(1)
                    val parts = cats.map { it.second to (data.catMap[it.first]?.color ?: 0xFF7F8C8D) }
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Donut(parts, size = 210.dp, selected = catSel, onSelect = { i -> selName = i?.let { cats.getOrNull(it)?.first } }) {
                            val cs = catSel?.let { cats.getOrNull(it) }
                            AnimatedContent(targetState = cs, label = "donutCenter",
                                transitionSpec = { fadeIn() togetherWith fadeOut() }) { c ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    if (c == null) {
                                        Text("Total spent", style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        AnimatedMoney(spent, MaterialTheme.typography.titleLarge)
                                        Text("${cats.size} categories", style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    } else {
                                        val cat = data.catMap[c.first]
                                        Text("${cat?.emoji ?: ""} ${c.first}", style = MaterialTheme.typography.labelLarge, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis)
                                        Text(money(c.second), style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color(cat?.color ?: 0xFF7F8C8D))
                                        Text("${pctLabel(c.second, total)} · ${c.third} txns", style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    // All categories, scrollable inside the card
                    val legendScroll = androidx.compose.foundation.rememberScrollState()
                    Box {
                        Column(Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(legendScroll)) {
                            cats.forEachIndexed { i, (name, amt, _) ->
                                val c = data.catMap[name]
                                LegendRow(c?.emoji ?: "📦", c?.color ?: 0xFF7F8C8D, name, money(amt), 0,
                                    selected = catSel == i, dimmed = catSel != null && catSel != i,
                                    onClick = { selName = if (catSel == i) null else cats.getOrNull(i)?.first }, pctText = pctLabel(amt, total))
                            }
                        }
                        if (legendScroll.maxValue > 0 && legendScroll.value < legendScroll.maxValue) Box(
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(36.dp).background(
                                Brush.verticalGradient(listOf(androidx.compose.ui.graphics.Color.Transparent,
                                    MaterialTheme.colorScheme.surfaceContainerLow)))
                        )
                    }
                    if (cats.size > 6) Text("Scroll for all ${cats.size} categories", Modifier.fillMaxWidth().padding(top = 4.dp),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        },
        "TREND" to {
            GroupCard {
                CardTitle("Income vs spending")
                val st = sel?.let { stats.getOrNull(it) }
                AnimatedContent(targetState = st, label = "trend", transitionSpec = { fadeIn() togetherWith fadeOut() }) { m ->
                    if (m == null) Text("Tap a month to view it · swipe for earlier months",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else Text(m.label, style = MaterialTheme.typography.titleSmall)
                }
                Spacer(Modifier.height(4.dp))
                LineTrendChart(stats, sel, { i -> offset = (i ?: stats.lastIndex) - stats.lastIndex })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Legend("Spending", expenseColor()); Spacer(Modifier.width(14.dp))
                    Legend("Income", IncomeColor); Spacer(Modifier.width(14.dp))
                    Text("- - avg spend ${money(stats.map { it.expense }.average().toLong(), compact = true)}",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        "RECENT" to {
            GroupCard(padding = 8.dp) {
                val selCat = selName?.let { data.catMap[it] }
                CardTitle(
                    if (selName == null) "Recent"
                    else "${selCat?.emoji ?: ""} $selName · ${selTxns?.size ?: 0}",
                    Modifier.padding(start = 8.dp, top = 8.dp),
                ) {
                    if (selName != null) {
                        TextButton(onClick = { selName = null }) { Text("Clear") }
                        TextButton(onClick = { selName?.let { n -> showTxns(OpenFilter(setOf(n), range, monthName)) } }) { Text("View all") }
                    } else TextButton(onClick = { showTxns(OpenFilter(range = range, rangeLabel = monthName)) }) { Text("View all") }
                }
                if (selName != null) Text(
                    "${money(selTxns?.sumOf { it.amountMinor } ?: 0)} in $monthName",
                    Modifier.padding(start = 8.dp, bottom = 4.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val shown = selTxns ?: month.ifEmpty { data.txns }.take(8)
                if (shown.isEmpty()) Text(
                    "Nothing yet. Approve captured transactions in Review, or tap Add.",
                    Modifier.padding(8.dp), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    shown.take(if (selName != null) 20 else 8).forEach { t -> TxnRow(t, data.catMap, data.accountLabel(t), t.id in data.attached) { onEdit(t) } }
                }
            }
        },
    )
    var arranging by rememberSaveable { mutableStateOf(false) }
    TabScreen(
        title = com.hisaab.app.data.Settings.userName.trim().let { if (it.isEmpty()) "Money Trail" else "Hi, $it" },
        listState = listState,
        actions = {
            // While arranging, the Done button under the list closes it, so no tick up here
            if (!arranging) androidx.compose.material3.IconButton(onClick = { arranging = true }) {
                Icon(Icons.Filled.Edit, "Arrange dashboard")
            }
        },
        fab = {
            if (!arranging) androidx.compose.material3.FloatingActionButton(onClick = onAdd) {
                Icon(Icons.Filled.Add, "Add transaction")
            }
        },
    ) {
        // Month switcher (not needed while arranging the dashboard)
        if (!arranging) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(onClick = { offset-- }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
                AnimatedContent(
                    targetState = monthName, modifier = Modifier.weight(1f), label = "month",
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                ) { m ->
                    Text(m, style = MaterialTheme.typography.titleMedium, modifier = Modifier.fillMaxWidth(),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                FilledTonalIconButton(onClick = { offset++ }, enabled = offset < 0) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month")
                }
            }
        }

        if (!arranging) tipItem(Tips.OVERVIEW, "📊",
            "Tap a slice of the chart or any category to see those transactions. Tap ✏️ at the top to rearrange or hide sections.")
        // One plain question, only once there are several bank accounts to choose between
        if (!arranging && !Settings.incomeAsked && data.accounts.count { it.kind != "Cash" } >= 2) item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("💼", style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Where does your income arrive?", style = MaterialTheme.typography.titleSmall)
                            Text("You have several accounts. Tell Money Trail which ones receive your salary or earnings, so money you only pass on isn't counted as income.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                        androidx.compose.material3.TextButton(onClick = { Settings.markIncomeAsked() }) { Text("Not now") }
                        androidx.compose.material3.Button(onClick = { goSub(Sub.Accounts) }) { Text("Choose accounts") }
                    }
                }
            }
        }
        // Setup / review prompts
        if (!arranging && !perms.notifEnabled && !perms.smsGranted) item {
            Card(onClick = { goSub(Sub.Capture) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("⚡", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Turn on message tracking", style = MaterialTheme.typography.titleSmall)
                        Text("Read bank SMS and app alerts, privately on this phone", style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                }
            }
        }
        if (arranging) item(key = "arrange") { ArrangeDashboard { arranging = false } }
        else Dashboard.order(Settings.dashOrder).filter { it !in Settings.dashHidden }.forEach { sec ->
            item(key = sec) { androidx.compose.foundation.layout.Box(Modifier.animateItem()) { sections[sec]?.invoke() } }
        }
    }
}

fun kindEmojiFor(k: String) = when (k) { "Bank" -> "🏦"; "Wallet" -> "📱"; "Card" -> "💳"; else -> "💵" }

@Composable
fun Legend(label: String, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.Canvas(Modifier.size(10.dp)) { drawCircle(color) }
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}


/** "▲ 35%  ·  Rs 138,014 by 14 Oct" — percentage plus the actual amount it's compared with. */
@Composable
private fun CompareLine(delta: String?, prev: Long, label: String, upIsGood: Boolean, ink: androidx.compose.ui.graphics.Color, small: Boolean = false) {
    if (delta == null && prev == 0L) {
        Text("Nothing $label to compare", style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = 0.7f))
        return
    }
    val up = delta?.startsWith("▲") == true
    val good = up == upIsGood
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
        if (delta != null) {
            Surface(shape = MaterialTheme.shapes.small,
                color = if (good) androidx.compose.ui.graphics.Color(0xFF1E7A4C).copy(alpha = 0.55f)
                else androidx.compose.ui.graphics.Color(0xFFB3261E).copy(alpha = 0.55f)) {
                Text(delta, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), color = androidx.compose.ui.graphics.Color.White,
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(8.dp))
        }
        Text("vs ${money(prev)} $label", color = ink.copy(alpha = 0.85f),
            style = if (small) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}


/** Chip on its own line, caption underneath: used for every small stat in the summary card so they line up. */
@Composable
private fun StatFooter(chip: String?, good: Boolean, caption: String, ink: androidx.compose.ui.graphics.Color) {
    Column(Modifier.padding(top = 6.dp)) {
        Surface(shape = MaterialTheme.shapes.small,
            color = if (chip == null) androidx.compose.ui.graphics.Color.Transparent
            else if (good) androidx.compose.ui.graphics.Color(0xFF1E7A4C).copy(alpha = 0.55f)
            else androidx.compose.ui.graphics.Color(0xFFB3261E).copy(alpha = 0.55f)) {
            Text(chip ?: " ", Modifier.padding(horizontal = 8.dp, vertical = 2.dp), color = androidx.compose.ui.graphics.Color.White,
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
        }
        Text(caption, Modifier.padding(top = 4.dp), color = ink.copy(alpha = 0.85f), style = MaterialTheme.typography.labelSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}


/**
 * A tidy strip under the hero card: spending compared with last month (one line of label, one line of detail, the change
 * as a pill on the right) and, when there is a Cash account, the cash still in hand.
 */
@Composable
private fun CompareStrip(spent: Long, prev: Long, offset: Int, elapsedEnd: Long, cash: Long?, cashNote: String?, onCash: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val prevName = SimpleDateFormat("MMMM", Locale.getDefault()).format(Date(monthStart(offset - 1)))
    val up = spent > prev
    val tone = when {
        prev == 0L || spent == prev -> c.onSurfaceVariant
        up -> c.error
        else -> incomeText()
    }
    val pct = if (prev > 0) kotlin.math.abs((spent - prev) * 100 / prev) else null
    val title = if (offset == 0) "Spending vs last month" else "Spending vs $prevName"
    val detail = when {
        prev == 0L -> "Nothing recorded last month to compare yet"
        offset == 0 -> "${money(prev)} by ${SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(elapsedEnd))} last month"
        else -> "${money(prev)} in $prevName"
    }
    Surface(shape = MaterialTheme.shapes.large, color = c.surfaceContainerLow, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(12.dp))
                if (prev > 0) Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(50), color = tone.copy(alpha = 0.14f)) {
                    Text(if (spent == prev) "No change" else (if (up) "↑ " else "↓ ") + "$pct%",
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold, color = tone, maxLines = 1, softWrap = false)
                }
            }
            if (cash != null) {
                HorizontalDivider(color = c.outlineVariant.copy(alpha = 0.5f))
                Row(Modifier.fillMaxWidth().clickable(onClick = onCash).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Cash in hand", style = MaterialTheme.typography.titleSmall)
                        if (cashNote != null) Text(cashNote, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                    }
                    Text(money(cash), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = c.onSurfaceVariant)
                }
            }
        }
    }
}
