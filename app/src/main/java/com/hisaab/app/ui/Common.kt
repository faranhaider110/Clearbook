@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.hisaab.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.draw.drawBehind
import com.hisaab.app.data.Category
import com.hisaab.app.data.Settings
import com.hisaab.app.data.Txn
import com.hisaab.app.data.TxnType
import com.hisaab.app.data.isExpense
import com.hisaab.app.data.isIncome
import com.hisaab.app.data.title
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// ---------- Formatting ----------

val CURRENCIES = listOf(
    "PKR" to "Rs", "USD" to "$", "AED" to "AED", "SAR" to "SAR", "GBP" to "£", "EUR" to "€", "INR" to "₹",
)
val CURRENCY_NAMES = mapOf(
    "PKR" to "Pakistani rupee", "USD" to "US dollar", "AED" to "UAE dirham", "SAR" to "Saudi riyal",
    "GBP" to "British pound", "EUR" to "Euro", "INR" to "Indian rupee",
)

fun money(minor: Long, compact: Boolean = false): String =
    if (minor < 0) "−" + moneyAbs(-minor) else moneyAbs(minor)

private fun moneyAbs(minor: Long): String {
    val v = minor / 100.0
    val num = if (false) {
        val (d, s) = when {
            kotlin.math.abs(v) >= 10_000_000 -> v / 10_000_000 to "Cr"
            kotlin.math.abs(v) >= 100_000 -> v / 100_000 to "L"
            else -> v / 1000 to "K"
        }
        String.format(Locale.US, if (d >= 100) "%.0f%s" else "%.1f%s", d, s)
    } else {
        NumberFormat.getNumberInstance(Locale.US).apply {
            maximumFractionDigits = 2; minimumFractionDigits = 0
        }.format(v)
    }
    val sym = CURRENCIES.firstOrNull { it.first == Settings.currencyCode }?.second ?: Settings.currencyCode
    return when (Settings.currencyMode) {
        "HIDDEN" -> num
        "CODE" -> "${Settings.currencyCode} $num"
        else -> "$sym $num"
    }
}

fun signed(t: Txn) = when {
    t.showsAsOut() -> "−" + money(t.amountMinor)
    t.type == TxnType.INCOME -> "+" + money(t.amountMinor)
    else -> money(t.amountMinor)
}

fun parseAmount(s: String): Long? =
    s.replace(",", "").trim().toBigDecimalOrNull()?.movePointRight(2)?.toLong()?.takeIf { it > 0 }

fun amountInput(minor: Long): String =
    if (minor % 100 == 0L) (minor / 100).toString() else String.format(Locale.US, "%.2f", minor / 100.0)

fun dayLabel(ts: Long): String {
    val today = startOfDay(System.currentTimeMillis())
    val d = startOfDay(ts)
    return when (d) {
        today -> "Today"
        today - 86_400_000L -> "Yesterday"
        else -> SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(Date(ts))
    }
}

fun timeLabel(ts: Long): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ts))
fun dateTimeLabel(ts: Long): String = SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(Date(ts))

fun startOfDay(ts: Long): Long = Calendar.getInstance().apply {
    timeInMillis = ts; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

fun monthStart(offset: Int = 0): Long = Calendar.getInstance().apply {
    timeInMillis = startOfDay(System.currentTimeMillis()); set(Calendar.DAY_OF_MONTH, 1); add(Calendar.MONTH, offset)
}.timeInMillis

/** Midnight on 1 January, [offset] years from this one. */
fun yearStart(offset: Int = 0): Long = Calendar.getInstance().apply {
    timeInMillis = startOfDay(System.currentTimeMillis()); set(Calendar.DAY_OF_YEAR, 1); add(Calendar.YEAR, offset)
}.timeInMillis

// ---------- Periods ----------

enum class Period(val label: String) {
    THIS_MONTH("This month"), LAST_MONTH("Last month"), M3("3 months"), M6("6 months"), YEAR("12 months"), THIS_YEAR("This year"), ALL("All time");

    /** [start, end) */
    fun range(): Pair<Long, Long> {
        val end = monthStart(1)
        return when (this) {
            THIS_MONTH -> monthStart(0) to end
            LAST_MONTH -> monthStart(-1) to monthStart(0)
            M3 -> monthStart(-2) to end
            M6 -> monthStart(-5) to end
            YEAR -> monthStart(-11) to end
            THIS_YEAR -> yearStart(0) to end
            ALL -> 0L to Long.MAX_VALUE
        }
    }

    /** Same-length period just before, for comparisons. */
    fun previous(): Pair<Long, Long>? = when (this) {
        THIS_MONTH -> monthStart(-1) to monthStart(-1) + (System.currentTimeMillis() - monthStart(0))
        LAST_MONTH -> monthStart(-2) to monthStart(-1)
        M3 -> monthStart(-5) to monthStart(-2)
        M6 -> monthStart(-11) to monthStart(-5)
        YEAR -> monthStart(-23) to monthStart(-11)
        THIS_YEAR -> yearStart(-1) to yearStart(-1) + (System.currentTimeMillis() - yearStart(0))
        ALL -> null
    }
}

fun List<Txn>.inRange(r: Pair<Long, Long>) = filter { it.timestamp >= r.first && it.timestamp < r.second }
fun List<Txn>.expense() = filter { it.countsAsExpense() }.sumOf { it.amountMinor }
/** Ids of Cash-type accounts, kept current by AppData. */
object Books {
    @Volatile var cashIds: Set<Long> = emptySet()
    /** Accounts you turned "Money I earn arrives here" off for (id → name). Credits there are money in, not income. */
    @Volatile var nonIncome: Map<Long, String> = emptyMap()
    @Volatile var names: Map<Long, String> = emptyMap()
    /** Categories marked "Don't count in totals". */
    @Volatile var excludedCats: Set<String> = emptySet()
    /** Did money coming into this account count as income on that day? Follows "only from today" changes. */
    fun earns(accountId: Long, ts: Long): Boolean = Settings.accountEarnsAt(accountId, ts, accountId !in nonIncome)
}

/** Left out of totals by you: per transaction, or through its category. */
fun Txn.userExcluded(): Boolean = excluded || category in Books.excludedCats

/** The withdrawal rule that applied on this transaction's day. */
private fun Txn.wmode() = Settings.withdrawalModeAt(timestamp)
private fun Txn.isWithdrawal() = type == TxnType.INCOME && category == com.hisaab.app.data.WITHDRAWAL

/**
 * Income: money coming into an income account (the account switch works in every mode),
 * plus cash withdrawals when the rule is "as income". Withdrawals otherwise never count as income.
 */
fun Txn.countsAsIncome(): Boolean = !userExcluded() && type == TxnType.INCOME && (
    if (isWithdrawal()) wmode() == "INCOME"
    else accountId == null || Books.earns(accountId, timestamp))

fun Txn.countsAsExpense(): Boolean = !userExcluded() && (
    (type == TxnType.EXPENSE && category != "Transfer") || (isWithdrawal() && wmode() == "EXPENSE"))

/** A withdrawal counted as spending is shown with a minus, like any expense. */
fun Txn.showsAsOut() = type == TxnType.EXPENSE || (isWithdrawal() && wmode() == "EXPENSE")

/** Why a transaction isn't in the totals, in plain words (null if it is counted). */
fun Txn.notCountedReason(): String? {
    val base = when {
        isCounted() -> return null
        excluded -> "You chose to leave this out of totals."
        userExcluded() -> "Its category is set to “Don't count in totals”."
        type == TxnType.TRANSFER -> "Money moved between your own accounts isn't income or spending."
        isWithdrawal() -> "Cash withdrawals are set to “Moved to Cash”: your money just changed pockets. Change this in Settings → How money is counted."
        type == TxnType.INCOME && accountId != null -> {
            val n = Books.names[accountId] ?: "this account"
            "Money came into $n, which isn't set as an income account. To count it, turn on “Money I earn arrives here” for that account (Settings → Accounts), or move this to an income account."
        }
        else -> "Not counted in totals."
    }
    return if (Settings.followsOldRule(timestamp, accountId)) "$base (This transaction still follows the rule you had before you changed it.)" else base
}
/** Only counted income/expenses are highlighted and totalled; everything else is shown dimmed. */
fun Txn.isCounted(): Boolean = countsAsIncome() || countsAsExpense()

fun List<Txn>.income() = filter { it.countsAsIncome() }.sumOf { it.amountMinor }

data class MonthStat(val label: String, val income: Long, val expense: Long)

fun monthStats(txns: List<Txn>, months: Int = 6): List<MonthStat> {
    val fmt = SimpleDateFormat("MMM", Locale.getDefault())
    val fmtYear = SimpleDateFormat("MMM ''yy", Locale.getDefault())
    val thisYear = Calendar.getInstance().get(Calendar.YEAR)
    return (months - 1 downTo 0).map { i ->
        val r = monthStart(-i) to monthStart(-i + 1)
        val m = txns.inRange(r)
        val y = Calendar.getInstance().apply { timeInMillis = r.first }.get(Calendar.YEAR)
        MonthStat((if (y == thisYear) fmt else fmtYear).format(Date(r.first)), m.income(), m.expense())
    }
}

fun pctChange(now: Long, before: Long): String? {
    if (before == 0L) return null
    val p = ((now - before) * 100.0 / before)
    return (if (p >= 0) "▲ " else "▼ ") + String.format(Locale.US, "%.0f%%", kotlin.math.abs(p))
}

// ---------- Colors ----------

val IncomeColor = Color(0xFF2E9E5B)
@Composable fun expenseColor() = MaterialTheme.colorScheme.error
@Composable fun amountColor(t: Txn) = when {
    t.countsAsExpense() -> expenseColor()
    t.countsAsIncome() -> incomeText()
    else -> MaterialTheme.colorScheme.onSurfaceVariant
}

// ---------- Components ----------

@Composable
fun SubScreenBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
    )
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(top = 8.dp, bottom = 4.dp),
    )
}

@Composable
fun CategoryBadge(emoji: String, color: Long, size: Int = 40) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size / 3).dp)).background(Color(color).copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) { Text(emoji, fontSize = (size * 0.45).sp) }
}

@Composable
fun TxnRow(t: Txn, cats: Map<String, Category>, accountName: String?, attached: Boolean = false, onClick: () -> Unit) {
    val c = cats[t.category]
    val isTransfer = t.type == TxnType.TRANSFER
    val tint = Color(if (isTransfer) 0xFF4D96FF else c?.color ?: 0xFF7F8C8D)
    val counted = t.isCounted()
    val base = MaterialTheme.colorScheme.surfaceContainerLow
    androidx.compose.material3.Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (counted) tint.copy(alpha = 0.10f).compositeOver(base) else base,
        border = androidx.compose.foundation.BorderStroke(1.dp, tint.copy(alpha = if (counted) 0.25f else 0.10f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp).alpha(if (counted) 1f else if (isDark()) 0.55f else 0.78f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(tint.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center) {
                Text(when {
                    t.category == com.hisaab.app.data.WITHDRAWAL -> "🏧"
                    isTransfer -> "🔁"
                    else -> c?.emoji ?: "📦"
                }, fontSize = 19.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text((if (isTransfer && t.merchant == null) "Transfer" else t.title()) + if (attached) "  📎" else "",
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(timeLabel(t.timestamp), accountName ?: t.category.takeIf { it != t.title() }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(signed(t), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = amountColor(t))
                Text(when {
                        isTransfer -> "Transfer"
                        counted -> t.category
                        t.userExcluded() -> "Excluded by you"
                        t.category == com.hisaab.app.data.WITHDRAWAL -> "Moved to Cash"
                        t.type == TxnType.INCOME -> "Not income"
                        else -> "Excluded"
                    },
                    style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium,
                    color = if (counted) readableOn(tint, base, 4.5f) else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

/** "November 2026" pill with hairlines on either side. */
@Composable
fun MonthDivider(label: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
        androidx.compose.material3.Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
            modifier = Modifier.padding(horizontal = 10.dp)) {
            Text(label, Modifier.padding(horizontal = 14.dp, vertical = 5.dp), style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary)
        }
        androidx.compose.material3.HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
fun <T> Picker(label: String, current: String, options: List<T>, text: (T) -> String, onPick: (T) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedCard(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(current, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(Icons.Filled.ArrowDropDown, null)
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o ->
                DropdownMenuItem(text = { Text(text(o)) }, onClick = { onPick(o); open = false })
            }
        }
    }
}

@Composable
fun <T> ChipGroup(options: List<T>, selected: (T) -> Boolean, label: (T) -> String, onClick: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> FilterChip(selected = selected(o), onClick = { onClick(o) }, label = { Text(label(o)) }) }
    }
}

/** Grouped income/expense bars per month, 6 per screen, scrollable, scaled to what's on screen. */
@Composable
fun MonthBars(stats: List<MonthStat>, selected: Int?, onSelect: (Int) -> Unit, showIncome: Boolean = true) {
    if (stats.isEmpty()) return
    val inc = IncomeColor
    val exp = expenseColor()
    val grid = MaterialTheme.colorScheme.outlineVariant
    val grow = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(stats.size) {
        grow.snapTo(0f); grow.animateTo(1f, androidx.compose.animation.core.tween(700, easing = androidx.compose.animation.core.FastOutSlowInEasing))
    }
    val visible = 6
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val slotW = maxWidth / visible
        val contentW = if (stats.size <= visible) maxWidth else slotW * stats.size
        val ss = androidx.compose.foundation.rememberScrollState()
        val density = androidx.compose.ui.platform.LocalDensity.current
        val slotPx = with(density) { slotW.toPx() }
        val viewPx = with(density) { maxWidth.toPx() }
        androidx.compose.runtime.LaunchedEffect(ss.maxValue, selected) {
            if (selected == null) ss.scrollTo(ss.maxValue)
            else ss.animateScrollTo(((selected + 0.5f) * slotPx - viewPx / 2).toInt().coerceIn(0, ss.maxValue))
        }
        val windowMax by remember(stats, slotPx) {
            androidx.compose.runtime.derivedStateOf {
                val first = (ss.value / slotPx).toInt().coerceIn(0, stats.lastIndex)
                val last = (first + visible).coerceAtMost(stats.lastIndex)
                stats.subList(first, last + 1).maxOf { maxOf(it.expense, if (showIncome) it.income else 0) }.coerceAtLeast(1L).toFloat()
            }
        }
        val max by androidx.compose.animation.core.animateFloatAsState(windowMax * 1.05f,
            androidx.compose.animation.core.tween(450), label = "barScale")
        Box(Modifier.horizontalScroll(ss)) {
            Column(Modifier.width(contentW)) {
                Box(Modifier.fillMaxWidth().height(160.dp)) {
                    Canvas(Modifier.fillMaxWidth().height(160.dp)) {
                        val slot = size.width / stats.size
                        for (g in 1..3) {
                            val y = size.height * g / 4f
                            drawLine(grid.copy(alpha = 0.5f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                        }
                        stats.forEachIndexed { i, s ->
                            val dim = selected != null && selected != i
                            val alpha = if (dim) 0.45f else 1f
                            val barW = slot * if (showIncome) 0.26f else 0.5f
                            val gap = 4.dp.toPx()
                            val x0 = i * slot + (slot - barW * (if (showIncome) 2 else 1) - (if (showIncome) gap else 0f)) / 2
                            fun bar(x: Float, v: Long, c: Color) {
                                val h = (size.height * v / max * grow.value).coerceAtMost(size.height)
                                drawRoundRect(c.copy(alpha = alpha), Offset(x, size.height - h), Size(barW, h), CornerRadius(10f, 10f))
                            }
                            if (showIncome) { bar(x0, s.income, inc); bar(x0 + barW + gap, s.expense, exp) }
                            else bar(x0, s.expense, exp)
                        }
                    }
                    Row(Modifier.fillMaxWidth().height(160.dp)) {
                        stats.indices.forEach { i -> Box(Modifier.weight(1f).height(160.dp).clickable { onSelect(i) }) }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    stats.forEachIndexed { i, s ->
                        Text(
                            s.label, Modifier.weight(1f), textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected == i) FontWeight.ExtraBold else FontWeight.Normal,
                            color = if (selected == i) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** One horizontal bar split by category share. */
@Composable
fun ShareBar(parts: List<Pair<Long, Long>>) {
    val total = parts.sumOf { it.first }.coerceAtLeast(1)
    Canvas(Modifier.fillMaxWidth().height(14.dp).clip(CircleShape)) {
        var x = 0f
        parts.forEach { (v, c) ->
            val w = size.width * v / total
            drawRect(Color(c), Offset(x, 0f), Size(w, size.height))
            x += w
        }
    }
}

fun categoryTotals(txns: List<Txn>, expense: Boolean = true): List<Triple<String, Long, Int>> =
    txns.filter { if (expense) it.countsAsExpense() else it.countsAsIncome() }
        .groupBy { it.category }
        .map { (k, v) -> Triple(k, v.sumOf { it.amountMinor }, v.size) }
        .sortedByDescending { it.second }

val InsightsIcon: ImageVector by lazy {
    ImageVector.Builder("Insights", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(4f, 20f); lineTo(4f, 12f); lineTo(8f, 12f); lineTo(8f, 20f); close()
            moveTo(10f, 20f); lineTo(10f, 6f); lineTo(14f, 6f); lineTo(14f, 20f); close()
            moveTo(16f, 20f); lineTo(16f, 9f); lineTo(20f, 9f); lineTo(20f, 20f); close()
        }
    }.build()
}

val ReviewIcon: ImageVector by lazy {
    ImageVector.Builder("Review", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
            moveTo(4f, 4f); lineTo(20f, 4f); lineTo(20f, 20f); lineTo(4f, 20f); close()
            moveTo(6f, 13f); lineTo(6f, 18f); lineTo(18f, 18f); lineTo(18f, 13f); lineTo(15f, 13f)
            lineTo(14f, 15f); lineTo(10f, 15f); lineTo(9f, 13f); close()
        }
    }.build()
}


val FilterIcon: ImageVector by lazy {
    ImageVector.Builder("Filter", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(3f, 5f); lineTo(21f, 5f); lineTo(21f, 7f); lineTo(3f, 7f); close()
            moveTo(6f, 11f); lineTo(18f, 11f); lineTo(18f, 13f); lineTo(6f, 13f); close()
            moveTo(10f, 17f); lineTo(14f, 17f); lineTo(14f, 19f); lineTo(10f, 19f); close()
        }
    }.build()
}


/** "23%", or "<1%" for small non-zero shares. */
fun pctLabel(part: Long, total: Long): String {
    if (total <= 0 || part <= 0) return "0%"
    val p = part * 100 / total
    return if (p == 0L) "<1%" else "$p%"
}

/** Merchant names from SMS often have runs of spaces ("IMTIAZ STORES      LAHORE"). */
fun cleanName(s: String) = s.replace(Regex("\\s+"), " ").trim()

/**
 * One-line text that shrinks itself (down to [minScale]) instead of being cut off,
 * so labels stay whole on small phones and with large system font sizes.
 */
@androidx.compose.runtime.Composable
fun FitText(
    text: String,
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    style: androidx.compose.ui.text.TextStyle = androidx.compose.material3.LocalTextStyle.current,
    color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified,
    minScale: Float = 0.68f,
    /** Shorter wording used only when [text] still doesn't fit at the smallest size. */
    short: String? = null,
) {
    val merged = androidx.compose.material3.LocalTextStyle.current.merge(style)
    val base = merged.fontSize.takeIf { it != androidx.compose.ui.unit.TextUnit.Unspecified } ?: 14.sp
    val ink = when {
        color != androidx.compose.ui.graphics.Color.Unspecified -> color
        merged.color != androidx.compose.ui.graphics.Color.Unspecified -> merged.color
        else -> androidx.compose.material3.LocalContentColor.current
    }
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val laid = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    fun full(t: String = text) = measurer.measure(t, merged.copy(fontSize = base), maxLines = 1, softWrap = false)
    androidx.compose.ui.layout.Layout(
        modifier = modifier
            .drawBehind { laid.value?.let { drawText(it, color = ink, topLeft = androidx.compose.ui.geometry.Offset((size.width - it.size.width) / 2f, (size.height - it.size.height) / 2f)) } }
            .semantics { contentDescription = text },
        measurePolicy = object : androidx.compose.ui.layout.MeasurePolicy {
            override fun androidx.compose.ui.layout.MeasureScope.measure(
                measurables: List<androidx.compose.ui.layout.Measurable>, constraints: androidx.compose.ui.unit.Constraints,
            ): androidx.compose.ui.layout.MeasureResult {
                var t = text
                var f = full()
                if (short != null && constraints.hasBoundedWidth && f.size.width * minScale > constraints.maxWidth) { t = short; f = full(short) }
                val fits = !constraints.hasBoundedWidth || f.size.width <= constraints.maxWidth
                val r = if (fits) f else {
                    val sc = (constraints.maxWidth.toFloat() / f.size.width * 0.98f).coerceAtLeast(minScale)
                    measurer.measure(t, merged.copy(fontSize = base * sc), maxLines = 1, softWrap = false,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        constraints = androidx.compose.ui.unit.Constraints(maxWidth = constraints.maxWidth))
                }
                laid.value = r
                return layout(r.size.width.coerceIn(constraints.minWidth, constraints.maxWidth),
                    r.size.height.coerceIn(constraints.minHeight, constraints.maxHeight)) {}
            }
            override fun androidx.compose.ui.layout.IntrinsicMeasureScope.minIntrinsicWidth(
                measurables: List<androidx.compose.ui.layout.IntrinsicMeasurable>, height: Int) = (full().size.width * minScale).toInt()
            override fun androidx.compose.ui.layout.IntrinsicMeasureScope.maxIntrinsicWidth(
                measurables: List<androidx.compose.ui.layout.IntrinsicMeasurable>, height: Int) = full().size.width
            override fun androidx.compose.ui.layout.IntrinsicMeasureScope.minIntrinsicHeight(
                measurables: List<androidx.compose.ui.layout.IntrinsicMeasurable>, width: Int) = full().size.height
            override fun androidx.compose.ui.layout.IntrinsicMeasureScope.maxIntrinsicHeight(
                measurables: List<androidx.compose.ui.layout.IntrinsicMeasurable>, width: Int) = full().size.height
        },
    )
}
