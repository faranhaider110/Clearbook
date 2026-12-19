@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.hisaab.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.hisaab.app.data.HisaabDao
import com.hisaab.app.data.Txn
import com.hisaab.app.data.TxnStatus
import com.hisaab.app.data.TxnType
import com.hisaab.app.parse.Parser
import com.hisaab.app.ingest.Ingest
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Add (existing == null) or edit a transaction. */
/** An earlier merchant or note offered while typing. */
private class Suggest(val text: String, val isMerchant: Boolean, val count: Int, val category: String?)

@Composable
fun TxnEditor(existing: Txn?, data: AppData, dao: HisaabDao, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var amount by remember { mutableStateOf(existing?.let { amountInput(it.amountMinor) } ?: "") }
    var type by remember { mutableStateOf(existing?.type ?: TxnType.EXPENSE) }
    var accountId by remember { mutableStateOf(existing?.accountId ?: data.cashId) }
    var toAccountId by remember { mutableStateOf(existing?.toAccountId
        ?: (if (existing?.category == com.hisaab.app.data.WITHDRAWAL) data.cashId else null)
        ?: data.accounts.firstOrNull { it.id != data.cashId }?.id) }
    var category by remember { mutableStateOf(existing?.category ?: "Other") }
    var merchant by remember { mutableStateOf(existing?.merchant ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var ts by remember { mutableStateOf(existing?.timestamp ?: System.currentTimeMillis()) }
    var excluded by remember { mutableStateOf(existing?.excluded ?: false) }
    var menu by remember { mutableStateOf(false) }
    var paste by remember { mutableStateOf("") }
    var pickDate by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingReceipts by remember { mutableStateOf(emptyList<String>()) }
    var savedOk by remember { mutableStateOf(false) }
    // Photos taken for a new transaction that was then cancelled are removed again
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { if (!savedOk) pendingReceipts.forEach { com.hisaab.app.data.Receipts.delete(ctx.applicationContext, it) } }
    }

    val cats = data.categories.filter {
        when (type) { TxnType.INCOME -> it.isIncome; TxnType.EXPENSE -> !it.isIncome; else -> true }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    fun save() {
        val minor = parseAmount(amount)
        if (minor == null) { error = "Enter an amount"; return }
        if (type == TxnType.TRANSFER && (accountId == null || toAccountId == null || accountId == toAccountId)) {
            error = "Pick two different accounts for the transfer"; return
        }
        scope.launch {
            if (existing == null) {
                val newId = dao.insert(
                    Txn(
                        amountMinor = minor, type = type, accountId = accountId, category = category,
                        merchant = merchant.ifBlank { null }, note = note.ifBlank { null }, last4 = null,
                        sourceKey = "manual", sourceLabel = "Manual", channel = "MANUAL",
                        status = TxnStatus.CONFIRMED, timestamp = ts, raw = paste,
                        toAccountId = if (type == TxnType.TRANSFER) toAccountId else null,
                        excluded = excluded,
                    )
                )
                pendingReceipts.forEach { dao.insertAttachment(com.hisaab.app.data.Attachment(txnId = newId, fileName = it, addedAt = System.currentTimeMillis())) }
                savedOk = true
            } else {
                // You corrected what the reader got wrong: learn this sender's message format
                val changedMeaning = minor != existing.amountMinor || merchant.ifBlank { null } != existing.merchant ||
                    (type != existing.type && type != TxnType.TRANSFER && existing.type != TxnType.TRANSFER)
                if (changedMeaning && (existing.channel == "SMS" || existing.channel == "NOTIF") && existing.raw.isNotBlank() && type != TxnType.TRANSFER) {
                    com.hisaab.app.parse.Templates.learn(existing.raw, minor, type == TxnType.EXPENSE, merchant.ifBlank { null })?.let { l ->
                        val mine = dao.ruleList().filter { it.kind == Ingest.RULE_TEMPLATE && it.label.startsWith(existing.sourceKey + "|") }
                        mine.firstOrNull { it.pattern == l.regex }?.let { dao.deleteRule(it.id) }
                        mine.sortedBy { it.id }.dropLast(7).forEach { dao.deleteRule(it.id) }   // keep the 8 most recent per sender
                        dao.upsertRule(com.hisaab.app.data.Rule(kind = Ingest.RULE_TEMPLATE, pattern = l.regex,
                            label = com.hisaab.app.parse.Templates.encode(existing.sourceKey, l), accountId = null, category = null))
                    }
                }
                // A new category for a shop is remembered for its next transactions too
                if (category != existing.category && type != TxnType.TRANSFER && existing.channel != "MANUAL")
                    Ingest.rememberMerchant(dao, merchant.ifBlank { null }, category)
                dao.update(existing.copy(amountMinor = minor, type = type, accountId = accountId, category = category,
                    merchant = merchant.ifBlank { null }, note = note.ifBlank { null }, timestamp = ts,
                    toAccountId = if (type == TxnType.TRANSFER) toAccountId else null, excluded = excluded))
            }
            onClose()
        }
    }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (existing == null) "New transaction" else "Edit transaction", style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f))
                androidx.compose.foundation.layout.Box {
                    androidx.compose.material3.IconButton(onClick = { menu = true }) {
                        Icon(androidx.compose.material.icons.Icons.Filled.MoreVert, "More options")
                    }
                    androidx.compose.material3.DropdownMenu(menu, { menu = false }) {
                        androidx.compose.material3.DropdownMenuItem(
                            text = { Text(if (excluded) "Include in totals" else "Exclude from totals") },
                            onClick = { excluded = !excluded; menu = false })
                    }
                }
            }
            if (existing != null && existing.channel != "MANUAL") TipCard(Tips.EDIT, "✨",
                "Fix anything the reader got wrong. A new category is remembered for this shop, and a corrected amount or name teaches Money Trail this sender's message format.")
            if (excluded) Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Excluded from totals. It's kept, but not counted anywhere.", style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f))
                    TextButton(onClick = { excluded = false }) { Text("Undo") }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple(TxnType.EXPENSE, "Expense", "↑") to MaterialTheme.colorScheme.error,
                    Triple(TxnType.INCOME, "Income", "↓") to IncomeColor,
                    Triple(TxnType.TRANSFER, "Transfer", "⇄") to androidx.compose.ui.graphics.Color(0xFF4D96FF),
                ).forEach { (t, col) ->
                    val (k, l, icon) = t
                    val sel = type == k
                    val bg by androidx.compose.animation.animateColorAsState(if (sel) col else col.copy(alpha = 0.12f), label = "typeBg")
                    Surface(
                        onClick = {
                            type = k
                            if (k == TxnType.TRANSFER) category = "Transfer"
                            else if (data.catMap[category]?.isIncome != (k == TxnType.INCOME))
                                category = if (k == TxnType.INCOME) "Received" else "Other"
                        },
                        shape = RoundedCornerShape(16.dp), color = bg,
                        border = BorderStroke(1.5.dp, col.copy(alpha = if (sel) 1f else 0.35f)),
                        modifier = Modifier.weight(1f).height(52.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            Text(icon, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                                color = if (sel) androidx.compose.ui.graphics.Color.White else col)
                            Spacer(Modifier.width(6.dp))
                            Text(l, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1,
                                color = if (sel) androidx.compose.ui.graphics.Color.White else col)
                        }
                    }
                }
            }

            // Big amount entry
            val tint = when (type) { TxnType.EXPENSE -> MaterialTheme.colorScheme.error; TxnType.INCOME -> IncomeColor
                else -> MaterialTheme.colorScheme.onSurface }
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(CURRENCIES.firstOrNull { it.first == com.hisaab.app.data.Settings.currencyCode }?.second ?: "",
                        style = MaterialTheme.typography.headlineSmall, color = tint)
                    Spacer(Modifier.width(8.dp))
                    BasicTextField(
                        value = amount, onValueChange = { v -> if (v.all { it.isDigit() || it == '.' || it == ',' }) { amount = v; error = null } },
                        textStyle = MaterialTheme.typography.displaySmall.copy(color = tint),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        cursorBrush = SolidColor(tint), singleLine = true,
                        modifier = Modifier.weight(1f).padding(vertical = 10.dp),
                        decorationBox = { inner ->
                            if (amount.isEmpty()) Text("0", style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                            inner()
                        },
                    )
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

            // Category tiles
            if (type != TxnType.TRANSFER) Text("Category", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            if (type != TxnType.TRANSFER) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                cats.forEach { c ->
                    val selected = c.name == category
                    Surface(
                        onClick = { category = c.name },
                        shape = MaterialTheme.shapes.medium,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier.width(76.dp),
                    ) {
                        Column(Modifier.padding(vertical = 10.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(c.emoji, style = MaterialTheme.typography.titleLarge)
                            Text(c.name, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            // Account chips
            Text(if (type == TxnType.TRANSFER) "From" else "Account", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                data.accounts.forEach { a ->
                    FilterChip(selected = accountId == a.id, onClick = { accountId = a.id },
                        label = { Text("${kindEmojiFor(a.kind)} ${a.name}") })
                }
                if (type != TxnType.TRANSFER) FilterChip(selected = accountId == null, onClick = { accountId = null }, label = { Text("None") })
            }
            if (type == TxnType.TRANSFER) {
                Text("To", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    data.accounts.filter { it.id != accountId }.forEach { a ->
                        FilterChip(selected = toAccountId == a.id, onClick = { toAccountId = a.id },
                            label = { Text("${kindEmojiFor(a.kind)} ${a.name}") })
                    }
                }
                Text("Transfers move money between your accounts and don't count as spending or income.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // One pool of earlier merchants and notes feeds both fields
            var focused by remember { mutableStateOf(0) }   // 1 = merchant, 2 = note
            val pool = remember(data.txns) {
                val m = data.txns.filter { !it.merchant.isNullOrBlank() }.groupBy { it.merchant!!.trim() }
                    .map { (k, v) -> Suggest(k, true, v.size, v.groupingBy { it.category }.eachCount().maxByOrNull { e -> e.value }?.key) }
                val n = data.txns.mapNotNull { it.note?.trim() }
                    .filter { it.isNotEmpty() && it.length <= 80 && !it.startsWith("Please check") && !it.startsWith("Amount may") }
                    .groupBy { it }.map { (k, v) -> Suggest(k, false, v.size, null) }
                m + n
            }
            fun suggestions(text: String): List<Suggest> {
                val q = text.trim().lowercase()
                if (q.isEmpty()) return emptyList()
                return pool.filter { sg ->
                    val l = sg.text.lowercase()
                    l != q && (l.startsWith(q) || l.contains(" $q") || l.contains("-$q") || l.contains("/$q"))
                }.distinctBy { it.text.lowercase() }
                    .sortedWith(compareByDescending<Suggest> { it.text.lowercase().startsWith(q) }.thenByDescending { it.count })
                    .take(6)
            }
            @Composable fun SuggestionRow(text: String, onPick: (Suggest) -> Unit) {
                val list = suggestions(text)
                if (list.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    list.forEach { sg ->
                        androidx.compose.material3.SuggestionChip(onClick = { onPick(sg) },
                            label = { Text((if (sg.isMerchant) "🏪 " else "📝 ") + sg.text, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) })
                    }
                }
            }
            OutlinedTextField(merchant, { merchant = it }, label = { Text("Merchant / payee") },
                singleLine = true, modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) focused = 1 else if (focused == 1) focused = 0 },
                shape = MaterialTheme.shapes.medium)
            if (focused == 1) SuggestionRow(merchant) { sg ->
                merchant = sg.text
                // A shop you have used before brings its usual category, unless you already picked one
                val cat = sg.category
                if (sg.isMerchant && cat != null && category == "Other" && type != TxnType.TRANSFER && data.catMap[cat]?.isIncome == (type == TxnType.INCOME)) category = cat
            }
            OutlinedTextField(note, { note = it }, label = { Text("Note") },
                modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.isFocused) focused = 2 else if (focused == 2) focused = 0 },
                shape = MaterialTheme.shapes.medium)
            if (focused == 2) SuggestionRow(note) { sg -> note = sg.text }
            existing?.notCountedReason()?.let { why ->
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)) {
                    Row(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text("ℹ️", modifier = Modifier.padding(end = 8.dp))
                        Text("Not in your totals. $why", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            ReceiptsSection(existing?.id, dao, pendingReceipts) { pendingReceipts = it }
            AssistChip(onClick = { pickDate = true },
                label = { Text(SimpleDateFormat("EEE, d MMM yyyy · h:mm a", Locale.getDefault()).format(Date(ts))) },
                leadingIcon = { Icon(Icons.Filled.DateRange, null) })

            if (existing == null) {
                var showPaste by remember { mutableStateOf(false) }
                TextButton(onClick = { showPaste = !showPaste }) { Text(if (showPaste) "Hide message paste" else "Fill from a bank message…") }
                if (showPaste) {
                    OutlinedTextField(paste, { paste = it }, minLines = 2, modifier = Modifier.fillMaxWidth(),
                        label = { Text("Paste SMS or notification text") }, shape = MaterialTheme.shapes.medium)
                    FilledTonalButton(enabled = paste.isNotBlank(), onClick = {
                        val p = Parser.parse(paste) ?: Parser.parseLoose(paste)
                        if (p == null) error = "No amount found in that message" else {
                            error = null
                            amount = amountInput(p.amountMinor)
                            type = if (p.isDebit) TxnType.EXPENSE else TxnType.INCOME
                            merchant = p.merchant ?: merchant
                            category = Parser.guessCategory(paste, p.isDebit)
                            p.last4?.let { l4 -> data.accounts.firstOrNull { it.last4 == l4 }?.let { accountId = it.id } }
                        }
                    }) { Text("Fill fields") }
                }
            } else if (existing.raw.isNotBlank() && existing.channel != "MANUAL") {
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Original message · ${existing.sourceLabel}", style = MaterialTheme.typography.labelMedium)
                        Text(existing.raw, style = MaterialTheme.typography.bodySmall)
                        existing.note?.takeIf { it.startsWith("Please check") || it.startsWith("Amount may") }?.let {
                            Text("⚠ $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(top = 6.dp))
                        }
                        Text("Fix anything wrong above and save: Money Trail learns this sender's format.",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp))
                        TextButton(onClick = { shareMisread(ctx, existing) }, contentPadding = PaddingValues(0.dp)) { Text("Report a misread") }
                    }
                }
            }

            if (existing != null && existing.type == TxnType.TRANSFER && existing.channel != "MANUAL") {
                TextButton(onClick = { scope.launch { Ingest.split(ctx.applicationContext, existing); onClose() } }) {
                    Text("Not a transfer? Split it back into a normal transaction")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (existing != null) OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.height(52.dp)) {
                    Icon(Icons.Filled.Delete, "Delete", tint = MaterialTheme.colorScheme.error)
                }
                Button(onClick = { save() }, modifier = Modifier.weight(1f).height(52.dp)) {
                    Text(if (existing == null) "Add transaction" else "Save changes")
                }
            }
        }
    }

    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = ts)
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { utcDay ->
                        val old = Calendar.getInstance().apply { timeInMillis = ts }
                        val picked = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcDay }
                        ts = Calendar.getInstance().apply {
                            set(picked.get(Calendar.YEAR), picked.get(Calendar.MONTH), picked.get(Calendar.DAY_OF_MONTH),
                                old.get(Calendar.HOUR_OF_DAY), old.get(Calendar.MINUTE), 0)
                        }.timeInMillis
                    }
                    pickDate = false
                }) { Text("OK") }
            },
        ) { DatePicker(state) }
    }

    if (confirmDelete && existing != null) {
        AppDialog(
            onDismiss = { confirmDelete = false },
            icon = "🗑️", destructive = true,
            title = "Delete this transaction?",
            message = "${signed(existing)} · ${existing.merchant ?: existing.category}\nThis can't be undone.",
            confirmText = "Delete",
            onConfirm = { scope.launch {
                dao.deleteTxn(existing.id)
                com.hisaab.app.data.Receipts.cleanOrphans(ctx.applicationContext)
                confirmDelete = false; onClose()
            } },
        )
    }
}


/** Shares a masked copy of a message that was read wrongly, so the reader can be improved. Nothing is sent automatically. */
private fun shareMisread(ctx: android.content.Context, t: Txn) {
    var msg = t.raw
    // Hide personal details: your name, other people's names, and long numbers (keep the last 2 digits)
    msg = msg.replace(Regex("""(?i)\b(dear)\s+[A-Z][A-Za-z.' ]{1,40}?(?=,|\s+(?:your|an|a|the|pkr|rs)\b)"""), "$1 [NAME]")
    t.merchant?.takeIf { it.split(' ').size in 2..5 && it.none(Char::isDigit) }?.let { msg = msg.replace(it, "[PERSON]", ignoreCase = true) }
    msg = msg.replace(Regex("""\d{4,}""")) { m -> "•".repeat(m.value.length - 2) + m.value.takeLast(2) }
    val text = buildString {
        appendLine("Money Trail misread report")
        appendLine("Sender: ${t.sourceLabel}")
        appendLine("Read as: ${if (t.type == TxnType.INCOME) "money in" else if (t.type == TxnType.EXPENSE) "money out" else t.type.lowercase()} · ${money(t.amountMinor)} · ${t.merchant ?: "no payee"}")
        appendLine()
        appendLine("Message (personal details hidden):")
        appendLine(msg)
    }
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
        .putExtra(android.content.Intent.EXTRA_SUBJECT, "Money Trail misread report").putExtra(android.content.Intent.EXTRA_TEXT, text)
    ctx.startActivity(android.content.Intent.createChooser(send, "Report a misread").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
}
