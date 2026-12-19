@file:OptIn(ExperimentalMaterial3Api::class)

package com.hisaab.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hisaab.app.data.HisaabDao
import com.hisaab.app.data.Txn
import com.hisaab.app.data.TxnType
import kotlinx.coroutines.launch

@Composable
fun ActivityScreen(
    data: AppData, dao: HisaabDao, onAdd: () -> Unit, onEdit: (Txn) -> Unit,
    openFilter: OpenFilter? = null, onFilterUsed: () -> Unit = {},
) {
    var query by rememberSaveable { mutableStateOf("") }
    var period by rememberSaveable { mutableStateOf(Period.ALL) }
    var type by rememberSaveable { mutableStateOf<String?>(null) }
    var accountIds by remember { mutableStateOf(emptySet<Long>()) }
    var categories by remember { mutableStateOf(emptySet<String>()) }
    var sheet by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf("NEW") }   // NEW / OLD / HIGH / LOW
    var customRange by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    var confirmBulkDelete by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = selecting) { selecting = false; selected = emptySet() }
    var monthOff by rememberSaveable { mutableStateOf<Int?>(0) }   // month shown (0 = this month); null = period/all
    var customLabel by remember { mutableStateOf<String?>(null) }
    var periodSheet by remember { mutableStateOf(false) }
    val snack = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val expanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }

    val q = query.trim().lowercase()
    androidx.compose.runtime.LaunchedEffect(openFilter?.nonce) {
        openFilter?.let { f ->
            // Coming from another screen always opens a fresh list with only the filter that was tapped
            query = f.query; period = Period.ALL; accountIds = emptySet(); sort = "NEW"; type = null
            selecting = false; selected = emptySet(); sheet = false
            categories = f.categories
            // A whole calendar month opens on the month navigator; anything else is a custom range chip
            val off = f.range?.let { r -> (-60..1).firstOrNull { monthStart(it) == r.first && monthStart(it + 1) == r.second } }
            if (f.range == null) { monthOff = null; customRange = null; customLabel = null }
            else if (off != null) { monthOff = off; customRange = null; customLabel = null }
            else { monthOff = null; customRange = f.range; customLabel = f.rangeLabel }
            onFilterUsed()
        }
    }
    val activeRange = customRange ?: monthOff?.let { monthStart(it) to monthStart(it + 1) } ?: period.range()
    val list = data.txns.inRange(activeRange).filter { t ->
        (type == null || (when (type) { "COUNTED" -> t.countsAsIncome(); "WITHDRAW" -> t.category == com.hisaab.app.data.WITHDRAWAL; else -> t.type == type })) &&
            // A cash withdrawal moves money into Cash, so it also belongs to the Cash account
            (accountIds.isEmpty() || t.accountId in accountIds || t.toAccountId in accountIds ||
                (t.category == com.hisaab.app.data.WITHDRAWAL && accountIds.any { it in Books.cashIds })) &&
            (categories.isEmpty() || t.category in categories) &&
            (q.isEmpty() || listOfNotNull(t.merchant, t.note, t.category, data.accountName(t.accountId), t.raw,
                amountInput(t.amountMinor)).any { it.lowercase().contains(q) })
    }
    val filterCount = listOf((monthOff == null && period != Period.ALL) || customRange != null, type != null, accountIds.isNotEmpty(), categories.isNotEmpty(), sort != "NEW").count { it }
    val byAmount = sort == "HIGH" || sort == "LOW"
    val sorted = when (sort) {
        "OLD" -> list.sortedBy { it.timestamp }
        "HIGH" -> list.sortedByDescending { it.amountMinor }
        "LOW" -> list.sortedBy { it.amountMinor }
        else -> list
    }
    val byDay = if (byAmount) emptyMap() else sorted.groupBy { startOfDay(it.timestamp) }
    fun clearAll() { query = ""; period = Period.ALL; monthOff = 0; customRange = null; customLabel = null; type = null; accountIds = emptySet(); categories = emptySet(); sort = "NEW" }

    TabScreen(
        title = if (selecting) "${selected.size} selected" else "Transactions", listState = listState, snackbar = snack,
        actions = {
            if (list.isNotEmpty()) androidx.compose.material3.TextButton(onClick = { selecting = !selecting; selected = emptySet() }) {
                Text(if (selecting) "Cancel" else "Select")
            }
        },
        bottomBar = {
            if (selecting) {
                val picked = list.filter { it.id in selected }
                TxnBulkBar(selected.size, data, allIncome = picked.isNotEmpty() && picked.all { it.type == TxnType.INCOME },
                    anyExcluded = picked.any { it.excluded },
                    onCategory = { c -> scope.launch { picked.filter { it.type != TxnType.TRANSFER }.forEach { dao.update(it.copy(category = c)) }
                        snack.showSnackbar("Set ${picked.size} to $c") } },
                    onAccount = { a -> scope.launch { picked.forEach { dao.update(it.copy(accountId = a)) }
                        snack.showSnackbar("Moved ${picked.size} to ${data.accountName(a)}") } },
                    onExclude = { ex -> scope.launch { picked.forEach { dao.update(it.copy(excluded = ex)) }
                        snack.showSnackbar(if (ex) "${picked.size} excluded from totals" else "${picked.size} included in totals") } },
                    onDelete = { confirmBulkDelete = true })
            }
        },
        fab = {
            if (!selecting) androidx.compose.material3.FloatingActionButton(onClick = onAdd) { Icon(Icons.Filled.Add, "Add transaction") }
        },
        header = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SearchField(query, { query = it }, "Search", Modifier.weight(1f))
                androidx.compose.material3.BadgedBox(badge = {
                    if (filterCount > 0) androidx.compose.material3.Badge { Text("$filterCount") }
                }) {
                    androidx.compose.material3.FilledTonalIconButton(onClick = { sheet = true },
                        modifier = Modifier.size(56.dp).fieldBorder(RoundedCornerShape(18.dp)),
                        shape = RoundedCornerShape(18.dp),
                        colors = androidx.compose.material3.IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = fieldContainer(), contentColor = MaterialTheme.colorScheme.onSurface),
                    ) { Icon(FilterIcon, "Filter & sort") }
                }
            }
        },
        keepHeader = query.isNotEmpty(),
    ) {
        item {
            // Period navigator (defaults to this month). Tap the title to pick any month, a quick period or custom dates.
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.FilledTonalIconButton(onClick = {
                    val cr = customRange
                    if (cr != null) { val n = shiftRange(cr, -1); customRange = n; customLabel = rangeLabel(n) }
                    else { customLabel = null; monthOff = (monthOff ?: 1) - 1 }
                }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous") }
                Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { periodSheet = true }.padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        (customLabel ?: customRange?.let { rangeLabel(it) }
                            ?: monthOff?.let { java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(monthStart(it))) }
                            ?: period.label) + " ▾",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (monthOff != 0 || customRange != null) Text("Back to this month", Modifier.clickable {
                        customRange = null; customLabel = null; monthOff = 0
                    }.padding(2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                val cr = customRange
                androidx.compose.material3.FilledTonalIconButton(
                    enabled = if (cr != null) canShiftForward(cr) else ((monthOff ?: -1) < 0 || monthOff == null),
                    onClick = {
                        if (cr != null) { val n = shiftRange(cr, 1); customRange = n; customLabel = rangeLabel(n) }
                        else { customLabel = null; monthOff = ((monthOff ?: -1) + 1).coerceAtMost(0) }
                    }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next") }
            }
            val chipsShown = categories.isNotEmpty() || type != null
            if (chipsShown) Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                categories.forEach { cname ->
                    androidx.compose.material3.InputChip(selected = true, onClick = { categories = categories - cname },
                        label = { Text("${data.catMap[cname]?.emoji ?: ""} $cname") },
                        trailingIcon = { Icon(Icons.Filled.Clear, "Remove", Modifier.size(16.dp)) })
                }
                type?.let { tp ->
                    androidx.compose.material3.InputChip(selected = true, onClick = { type = null },
                        label = { Text(when (tp) { TxnType.EXPENSE -> "Spent"; "COUNTED" -> "Income"; "WITHDRAW" -> "Cash withdrawals"; TxnType.INCOME -> "Bank credits"; else -> "Transfers" }) },
                        trailingIcon = { Icon(Icons.Filled.Clear, "Remove", Modifier.size(16.dp)) })
                }
            }
        }
        tipItem(Tips.TXNS, "🔎",
            "Search by shop, amount, category or note, and use the filters to narrow it down. Tap any transaction to edit it, or Select to change several at once.")
        item {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Row {
                        Summary("Income", list.income(), incomeText(), Modifier.weight(1f))
                        Summary("Spent", list.expense(), expenseColor(), Modifier.weight(1f))
                        Summary("Net", list.income() - list.expense(), null, Modifier.weight(1f))
                    }
                }
            }
        }
        if (selecting) item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(selected.size == list.size && list.isNotEmpty(), "Select all ${list.size}") {
                    selected = if (selected.size == list.size) emptySet() else list.map { it.id }.toSet()
                }
            }
        }
        if (list.isEmpty()) item {
            Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val fresh = data.txns.isEmpty() && q.isEmpty()
                Text(if (fresh) "🌱" else "🔍", style = MaterialTheme.typography.displayMedium)
                Text(if (fresh) "Nothing here yet" else "No transactions found", style = MaterialTheme.typography.titleMedium)
                if (fresh) Text("Transactions appear as your bank messages arrive and you approve them in Review. Tap Add for cash spending.",
                    Modifier.padding(horizontal = 24.dp, vertical = 6.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                if (filterCount > 0 || q.isNotEmpty()) OutlinedButton(onClick = { clearAll() },
                    modifier = Modifier.padding(top = 12.dp)) { Text("Clear search & filters") }
            }
        }
        if (byAmount && sorted.isNotEmpty()) item(key = "flat") {
            Column(Modifier.animateItem(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sorted.take(300).forEach { t -> key(t.id) {
                    if (selecting) SelectableTxn(t, data, t.id in selected) { selected = if (t.id in selected) selected - t.id else selected + t.id }
                    else TxnRow(t, data.catMap, data.accountLabel(t), t.id in data.attached) { onEdit(t) } } }
            }
        }
        var lastMonth = ""
        byDay.forEach { (day, txns) ->
            val m = java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(day))
            if (m != lastMonth) { lastMonth = m; item(key = "m$day") { MonthDivider(m) } }
            item(key = "d$day") {
                Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp).animateItem()) {
                    Text(dayLabel(day), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    val net = txns.income() - txns.expense()
                    if (net != 0L) Text((if (net > 0) "+" else "") + money(net), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item(key = "g$day") {
                Column(Modifier.animateItem(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    txns.forEach { t -> key(t.id) {
                        if (selecting) SelectableTxn(t, data, t.id in selected) { selected = if (t.id in selected) selected - t.id else selected + t.id }
                        else TxnRow(t, data.catMap, data.accountLabel(t), t.id in data.attached) { onEdit(t) } } }
                }
            }
        }
    }

    if (confirmBulkDelete) {
        val picked = list.filter { it.id in selected }
        AppDialog(
            onDismiss = { confirmBulkDelete = false }, icon = "🗑️", destructive = true,
            title = "Delete ${picked.size} transactions?",
            message = "This can't be undone. To keep them but leave them out of your totals, use Exclude instead.",
            confirmText = "Delete",
            onConfirm = {
                scope.launch { picked.forEach { dao.deleteTxn(it.id) }; confirmBulkDelete = false; selecting = false; selected = emptySet() }
            },
        )
    }

    if (periodSheet) PeriodSheet(
        monthOff = monthOff, preset = period.takeIf { monthOff == null && customRange == null }, custom = customRange != null,
        earliest = data.txns.minOfOrNull { it.timestamp } ?: System.currentTimeMillis(),
        onMonth = { monthOff = it; customRange = null; customLabel = null; periodSheet = false },
        onPreset = { period = it; monthOff = null; customRange = null; customLabel = null; periodSheet = false },
        onCustom = { customRange = it; customLabel = rangeLabel(it); monthOff = null; periodSheet = false },
        onDismiss = { periodSheet = false },
    )

    if (sheet) ModalBottomSheet(onDismissRequest = { sheet = false }) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp).verticalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Filter & sort", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                androidx.compose.material3.TextButton(onClick = { clearAll() }) { Text("Clear all") }
            }
            SectionLabel("Sort by")
            ChipGroup(listOf("NEW", "OLD", "HIGH", "LOW"), { it == sort }, {
                when (it) { "NEW" -> "Newest"; "OLD" -> "Oldest"; "HIGH" -> "Highest amount"; else -> "Lowest amount" }
            }) { sort = it }
            SectionLabel("Date")
            ChipGroup(Period.entries, { monthOff == null && customRange == null && it == period }, { it.label }) {
                period = it; monthOff = null; customRange = null; customLabel = null
            }
            SectionLabel("Type")
            val typeOptions = if (com.hisaab.app.data.Settings.withdrawalsAsIncome)
                listOf(null, TxnType.EXPENSE, "COUNTED", "WITHDRAW", TxnType.INCOME, TxnType.TRANSFER)
            else listOf(null, TxnType.EXPENSE, "COUNTED", "WITHDRAW", TxnType.TRANSFER)
            ChipGroup(typeOptions, { it == type }, {
                when (it) {
                    null -> "Any"; TxnType.EXPENSE -> "Spent"; "COUNTED" -> "Income"; "WITHDRAW" -> "Cash withdrawals"
                    TxnType.INCOME -> "Bank credits (excluded)"; else -> "Transfers (excluded)"
                }
            }) { type = it }
            SectionLabel("Accounts")
            Text(if (accountIds.isEmpty()) "Any account · tap to pick one or more" else "${accountIds.size} selected",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ChipGroup(listOf<Long?>(null) + data.accounts.map { it.id }, { if (it == null) accountIds.isEmpty() else it in accountIds },
                { data.accountName(it) ?: "Any" }) { id ->
                accountIds = if (id == null) emptySet() else if (id in accountIds) accountIds - id else accountIds + id
            }
            SectionLabel("Categories")
            Text(if (categories.isEmpty()) "Any category · tap to pick one or more" else "${categories.size} selected",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            ChipGroup(listOf<String?>(null) + data.categories.map { it.name }, { if (it == null) categories.isEmpty() else it in categories },
                { n -> n?.let { "${data.catMap[it]?.emoji ?: ""} $it" } ?: "Any" }) { n ->
                categories = if (n == null) emptySet() else if (n in categories) categories - n else categories + n
            }
            Spacer(Modifier.size(16.dp))
            androidx.compose.material3.Button(onClick = { sheet = false }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text("Show ${list.size} transactions")
            }
        }
    }
}

@Composable
private fun key(id: Long, content: @Composable () -> Unit) = androidx.compose.runtime.key(id) { content() }

@Composable
private fun Summary(label: String, value: Long, color: androidx.compose.ui.graphics.Color?, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
        val len = money(value).length
        AnimatedMoney(value, (if (len > 13) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall).copy(fontWeight = FontWeight.Bold),
            color ?: MaterialTheme.colorScheme.onSecondaryContainer, compact = true)
    }
}


@Composable
private fun SelectableTxn(t: Txn, data: AppData, checked: Boolean, onToggle: () -> Unit) {
    Box {
        TxnRow(t, data.catMap, data.accountLabel(t), t.id in data.attached, onClick = onToggle)
        Surface(
            shape = androidx.compose.foundation.shape.CircleShape,
            color = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
            border = androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary),
            modifier = Modifier.align(Alignment.TopStart).padding(4.dp).size(22.dp),
        ) {
            if (checked) Box(contentAlignment = Alignment.Center) {
                Icon(androidx.compose.material.icons.Icons.Filled.Check, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}

@Composable
private fun TxnBulkBar(
    count: Int, data: AppData, allIncome: Boolean, anyExcluded: Boolean,
    onCategory: (String) -> Unit, onAccount: (Long) -> Unit, onExclude: (Boolean) -> Unit, onDelete: () -> Unit,
) {
    var catMenu by remember { mutableStateOf(false) }
    var accMenu by remember { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 6.dp, shadowElevation = 12.dp,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    OutlinedButton(enabled = count > 0, onClick = { catMenu = true }, modifier = Modifier.fillMaxWidth().height(44.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)) { Text("Category ▾", maxLines = 1) }
                    androidx.compose.material3.DropdownMenu(catMenu, { catMenu = false }) {
                        data.categories.filter { it.isIncome == allIncome }.forEach { c ->
                            androidx.compose.material3.DropdownMenuItem(text = { Text("${c.emoji}  ${c.name}") }, onClick = { catMenu = false; onCategory(c.name) })
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    OutlinedButton(enabled = count > 0, onClick = { accMenu = true }, modifier = Modifier.fillMaxWidth().height(44.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp)) { Text("Account ▾", maxLines = 1) }
                    androidx.compose.material3.DropdownMenu(accMenu, { accMenu = false }) {
                        data.accounts.forEach { a ->
                            androidx.compose.material3.DropdownMenuItem(text = { Text("${kindEmojiFor(a.kind)}  ${a.name}") }, onClick = { accMenu = false; onAccount(a.id) })
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = count > 0, onClick = onDelete, modifier = Modifier.weight(1f).height(48.dp),
                    colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Text("Delete", maxLines = 1)
                }
                androidx.compose.material3.Button(enabled = count > 0, onClick = { onExclude(!anyExcluded) }, modifier = Modifier.weight(1.4f).height(48.dp)) {
                    Text(if (anyExcluded) "Include in totals" else "Exclude from totals", maxLines = 1)
                }
            }
        }
    }
}
