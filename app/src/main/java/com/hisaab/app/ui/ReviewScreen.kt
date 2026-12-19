@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.hisaab.app.ui


import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Search
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hisaab.app.data.HisaabDao
import com.hisaab.app.data.Rule
import com.hisaab.app.data.Source
import com.hisaab.app.data.Txn
import com.hisaab.app.data.TxnStatus
import com.hisaab.app.data.TxnType
import com.hisaab.app.ingest.Ingest
import kotlinx.coroutines.launch

private enum class Box(val label: String) { New("New"), Dupes("Duplicates"), Done("Reviewed") }

@Composable
fun ReviewScreen(data: AppData, dao: HisaabDao, goCapture: () -> Unit, onEdit: (Txn) -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var box by rememberSaveable { mutableStateOf(Box.New) }
    var toast by remember { mutableStateOf<String?>(null) }
    // What each card currently shows (accounts, category, transfer, remember), so a swipe does exactly that
    val drafts = remember { androidx.compose.runtime.mutableStateMapOf<Long, Draft>() }
    val snack = remember { androidx.compose.material3.SnackbarHostState() }
    var query by rememberSaveable { mutableStateOf("") }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    androidx.activity.compose.BackHandler(enabled = selecting) { selecting = false; selected = emptySet() }
    var confirmDiscard by remember { mutableStateOf(false) }
    val fresh = data.inbox.filter { it.status == TxnStatus.PENDING }
    val dupes = data.inbox.filter { it.status == TxnStatus.DUPLICATE }

    suspend fun approve(t: Txn, accountId: Long?, category: String, remember: Boolean,
                        asTransfer: Boolean = t.type == TxnType.TRANSFER, toAccountId: Long? = t.toAccountId) {
        // Same rule as the Approve button: a transfer needs both accounts, and they must differ
        if (asTransfer && (accountId == null || toAccountId == null || accountId == toAccountId)) return
        val now = System.currentTimeMillis()
        if (asTransfer) {
            val (from, to) = if (t.type == TxnType.INCOME) toAccountId to accountId else accountId to toAccountId
            dao.update(t.copy(status = TxnStatus.CONFIRMED, type = TxnType.TRANSFER, accountId = from, toAccountId = to,
                category = "Transfer", reviewedAt = now))
        } else {
            dao.update(t.copy(status = TxnStatus.CONFIRMED, accountId = accountId, category = category, reviewedAt = now))
        }
        if (remember) {
            if (accountId != null && t.type != TxnType.TRANSFER &&
                data.rules.none { it.kind == Ingest.RULE_SENDER && it.pattern == t.sourceKey }) {
                dao.upsertRule(Rule(kind = Ingest.RULE_SENDER, pattern = t.sourceKey,
                    label = "From ${t.sourceLabel}", accountId = accountId, category = null))
            }
            // "Card bills to <card> are paid from <account>"
            if (asTransfer && t.merchant == "Credit card payment") {
                val (from, to) = if (t.type == TxnType.INCOME) toAccountId to accountId else accountId to toAccountId
                if (from != null && to != null) {
                    data.rules.filter { it.kind == Ingest.RULE_CARD_FROM && it.pattern == to.toString() }.forEach { dao.deleteRule(it.id) }
                    dao.upsertRule(Rule(kind = Ingest.RULE_CARD_FROM, pattern = to.toString(),
                        label = "Card bills to ${data.accountName(to)} are paid from ${data.accountName(from)}", accountId = from, category = null))
                }
            }
            val m = t.merchant?.lowercase()?.takeIf { it.length >= 3 && it != "cash withdrawal" && it != "credit card payment" }
            if (m != null && asTransfer && t.type != TxnType.TRANSFER && toAccountId != null) {
                if (data.rules.none { it.kind == Ingest.RULE_TRANSFER && it.pattern == m })
                    dao.upsertRule(Rule(kind = Ingest.RULE_TRANSFER, pattern = m, label = "“${t.merchant}” is my account",
                        accountId = toAccountId, category = null))
            } else if (m != null && !asTransfer && category != t.category) {
                Ingest.rememberMerchant(dao, t.merchant, category)
            }
        }
    }
    fun reject(t: Txn) = scope.launch { dao.update(t.copy(status = TxnStatus.REJECTED, reviewedAt = System.currentTimeMillis())) }
    fun block(t: Txn) = scope.launch {
        dao.upsertSource(Source(t.sourceKey, t.sourceLabel, t.channel, false,
            data.sources.firstOrNull { it.sourceKey == t.sourceKey }?.seen ?: 1))
        data.inbox.filter { it.sourceKey == t.sourceKey }.forEach {
            dao.update(it.copy(status = TxnStatus.REJECTED, reviewedAt = System.currentTimeMillis()))
        }
    }

    val q = query.trim().lowercase()
    fun matches(t: Txn) = q.isEmpty() || listOfNotNull(t.merchant, t.category, t.sourceLabel, t.raw, amountInput(t.amountMinor),
        data.accountName(t.accountId)).any { it.lowercase().contains(q) }
    val shownList = (when (box) { Box.New -> fresh; Box.Dupes -> dupes; Box.Done -> data.reviewed }).filter(::matches)
    val picked = shownList.filter { it.id in selected }

    TabScreen(snackbar = snack,
        title = if (selecting) "${selected.size} selected" else "Review",
        actions = {
            if (box != Box.Done && shownList.isNotEmpty()) TextButton(onClick = { selecting = !selecting; selected = emptySet() }) {
                Text(if (selecting) "Cancel" else "Select")
            }
            if (!selecting) IconButton(onClick = goCapture) { Icon(androidx.compose.material.icons.Icons.Filled.Settings, "Message tracking settings") }
        },
        bottomBar = {
            if (selecting) BulkBar(
                count = selected.size, data = data, incomeOnly = picked.isNotEmpty() && picked.all { it.type == TxnType.INCOME },
                onApprove = {
                    scope.launch { picked.forEach { approve(it, it.accountId, it.category, false) }; toast = "Approved ${picked.size}"; selecting = false; selected = emptySet() }
                },
                onIgnore = {
                    scope.launch {
                        val now = System.currentTimeMillis()
                        picked.forEach { dao.update(it.copy(status = TxnStatus.REJECTED, reviewedAt = now)) }
                        toast = "Ignored ${picked.size}"; selecting = false; selected = emptySet()
                    }
                },
                onCategory = { cat -> scope.launch { picked.filter { it.type != TxnType.TRANSFER }.forEach { dao.update(it.copy(category = cat)) }; toast = "Set ${picked.size} to $cat" } },
                onAccount = { acc -> scope.launch { picked.forEach { dao.update(it.copy(accountId = acc)) }; toast = "Moved ${picked.size} to ${data.accountName(acc)}" } },
            )
        },
        header = {
            // Full-width tabs, lined up exactly with the search box underneath
            val boxes = Box.entries
            AppTabs(boxes.map { b ->
                val n = when (b) { Box.New -> fresh.size; Box.Dupes -> dupes.size; else -> null }
                if (n != null && n > 0) "${b.label} ${if (n > 999) "999+" else n}" else b.label
            }, boxes.indexOf(box), { box = boxes[it] })
            Spacer(Modifier.height(10.dp))
            SearchField(query, { query = it }, "Search merchant, amount, message", Modifier.fillMaxWidth())
            if (selecting) Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(selected.size == shownList.size && shownList.isNotEmpty(), "Select all ${shownList.size}") {
                    selected = if (selected.size == shownList.size) emptySet() else shownList.map { it.id }.toSet()
                }
            }
        },
        keepHeader = query.isNotEmpty() || selecting,
    ) {
        if (box == Box.New && fresh.isNotEmpty()) tipItem(Tips.REVIEW, "👆",
            "Swipe a card right to approve it or left to ignore it. Tap a card to fix the shop, category or account first. A category you change is remembered for that shop.")
        item {
            Text(
                if (fresh.isEmpty()) "Everything captured from your SMS and app alerts is sorted."
                else "${fresh.size} new from your SMS and app alerts. Swipe right to approve, left to ignore.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!selecting && q.isEmpty() && box == Box.New && fresh.size > 1) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = { scope.launch { fresh.forEach { t -> drafts[t.id]?.let { d -> approve(t, d.acc, d.cat, false, d.asTransfer, d.other) } ?: approve(t, t.accountId, t.category, false) } } },
                        modifier = Modifier.weight(1f).height(48.dp)) {
                        FitText("Approve all ${fresh.size}")
                    }
                    androidx.compose.material3.OutlinedButton(onClick = {
                        scope.launch { val n = Ingest.approveConfident(ctx.applicationContext); toast = if (n == 0) "None meet the confidence rules yet" else "Approved $n confident items" }
                    }, modifier = Modifier.weight(1f).height(48.dp)) { FitText("Approve confident", short = "Approve sure") }
                }
            }
            if (!selecting && q.isEmpty() && box == Box.Dupes && dupes.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.OutlinedButton(onClick = {
                        scope.launch { val n = Ingest.recheckDuplicates(ctx.applicationContext); toast = "$n moved back to New after re-checking" }
                    }, modifier = Modifier.weight(1f).height(48.dp)) { FitText("Re-check") }
                    FilledTonalButton(onClick = { confirmDiscard = true }, modifier = Modifier.weight(1f).height(48.dp)) {
                        FitText("Discard all ${dupes.size}")
                    }
                }
            }
            toast?.let { Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
        }

        val list = shownList
        if (list.isEmpty()) item {
            if (q.isNotEmpty()) Text("Nothing matches “$query”.", Modifier.fillMaxWidth().padding(24.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            else EmptyInbox(box == Box.Done, goCapture)
        }

        items(list, key = { it.id }) { t ->
            androidx.compose.foundation.layout.Box(Modifier.animateItem()) {
                if (selecting) SelectRow(t, data, t.id in selected) {
                    selected = if (t.id in selected) selected - t.id else selected + t.id
                } else when (box) {
                    Box.New -> {
                        val d = drafts[t.id] ?: Draft(t.accountId, t.category, false, t.type == TxnType.TRANSFER, t.toAccountId)
                        SwipeToDecide(
                        canApprove = !d.invalid,
                        onBlocked = { scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar("Choose both the From and To accounts first") } },
                        onApprove = { scope.launch { approve(t, d.acc, d.cat, d.remember, d.asTransfer, d.other) } }, onIgnore = { reject(t) }) {
                        PendingCard(t, data, onDraft = { drafts[t.id] = it },
                            onApprove = { acc, cat, rem, asT, to -> scope.launch { approve(t, acc, cat, rem, asT, to) } },
                            onSplit = { scope.launch { Ingest.split(ctx.applicationContext, t) } },
                            onIgnore = { reject(t) }, onBlock = { block(t) }, onEdit = { onEdit(t) })
                    }
                    }
                    Box.Dupes -> DuplicateCard(t, data, onEdit = { onEdit(t) },
                        onKeep = { scope.launch { dao.update(t.copy(status = TxnStatus.PENDING)) } },
                        onDiscard = { reject(t) })
                    Box.Done -> ReviewedRow(t, data, onOpen = { onEdit(t) }) { scope.launch { dao.update(t.copy(status = TxnStatus.PENDING, reviewedAt = null)) } }
                }
            }
        }
    }
    if (confirmDiscard) AppDialog(
        onDismiss = { confirmDiscard = false }, icon = "🧹", destructive = true,
        title = "Discard ${dupes.size} duplicates?",
        message = "They're removed from Review and never counted. Tip: tap Re-check first so genuine separate payments move back to New.",
        confirmText = "Discard all",
        onConfirm = {
            scope.launch {
                val now = System.currentTimeMillis()
                dupes.forEach { dao.update(it.copy(status = TxnStatus.REJECTED, reviewedAt = now)) }
                confirmDiscard = false; toast = "Discarded ${dupes.size} duplicates"
            }
        },
    )
}

@Composable
private fun EmptyInbox(reviewed: Boolean, goCapture: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(88.dp)) {
            androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                Text(if (reviewed) "🗂️" else "✨", style = MaterialTheme.typography.displaySmall)
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(if (reviewed) "Nothing reviewed yet" else "You're all caught up", style = MaterialTheme.typography.titleMedium)
        Text("New bank and wallet alerts land here as they arrive.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(14.dp))
        OutlinedButton(onClick = goCapture) { Text("Scan messages & sources") }
    }
}

@Composable
private fun SwipeToDecide(canApprove: Boolean = true, onBlocked: () -> Unit = {}, onApprove: () -> Unit, onIgnore: () -> Unit,
                          content: @Composable () -> Unit) {
    val state = rememberSwipeToDismissBoxState(confirmValueChange = {
        when (it) {
            // Not ready (e.g. a transfer missing an account): spring back instead of approving
            SwipeToDismissBoxValue.StartToEnd -> if (canApprove) { onApprove(); true } else { onBlocked(); false }
            SwipeToDismissBoxValue.EndToStart -> { onIgnore(); true }
            else -> false
        }
    })
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            val toApprove = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            val bg = if (toApprove) IncomeColor.copy(alpha = 0.25f) else MaterialTheme.colorScheme.errorContainer
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxSize().clip(MaterialTheme.shapes.large).background(bg).padding(horizontal = 24.dp),
                contentAlignment = if (toApprove) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (toApprove) Icons.Filled.Check else Icons.Filled.Close, null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (toApprove) "Approve" else "Ignore", fontWeight = FontWeight.SemiBold)
                }
            }
        },
    ) { content() }
}

@Composable
private fun DirectionTile(t: Txn) {
    val (icon, color) = when {
        t.category == com.hisaab.app.data.WITHDRAWAL -> "🏧" to IncomeColor
        t.type == TxnType.INCOME -> "↓" to IncomeColor
        t.type == TxnType.EXPENSE -> "↑" to MaterialTheme.colorScheme.error
        else -> "⇄" to MaterialTheme.colorScheme.tertiary
    }
    Surface(shape = MaterialTheme.shapes.medium, color = color.copy(alpha = 0.16f), modifier = Modifier.size(48.dp)) {
        androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
            Text(icon, style = MaterialTheme.typography.titleLarge, color = color, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SmallBadge(text: String, container: Color, content: Color) {
    Surface(shape = CircleShape, color = container) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall,
            color = content, fontWeight = FontWeight.SemiBold)
    }
}

/** A chip that opens a dropdown of options. */
@Composable
private fun <T> MenuChip(label: String, highlight: Boolean, options: List<T>, text: (T) -> String, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    androidx.compose.foundation.layout.Box {
        FilterChip(selected = highlight, onClick = { open = true }, label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            trailingIcon = { Text("▾", style = MaterialTheme.typography.labelSmall) })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(text(o)) }, onClick = { onPick(o); open = false }) }
        }
    }
}

/** The choices showing on a review card. */
data class Draft(val acc: Long?, val cat: String, val remember: Boolean, val asTransfer: Boolean, val other: Long?) {
    val invalid get() = asTransfer && (acc == null || other == null || acc == other)
}

@Composable
private fun PendingCard(
    t: Txn, data: AppData, onDraft: (Draft) -> Unit = {},
    onApprove: (Long?, String, Boolean, Boolean, Long?) -> Unit, onSplit: () -> Unit,
    onIgnore: () -> Unit, onBlock: () -> Unit, onEdit: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val detectedTransfer = t.type == TxnType.TRANSFER
    var acc by remember(t.id, t.accountId) { mutableStateOf(t.accountId) }
    var other by remember(t.id, t.toAccountId) { mutableStateOf(t.toAccountId) }
    var cat by remember(t.id, t.category) { mutableStateOf(t.category) }
    var asTransfer by remember(t.id, t.type, detectedTransfer) { mutableStateOf(detectedTransfer) }
    var rememberIt by remember(t.id) { mutableStateOf(true) }
    var showRaw by remember(t.id) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val cats = data.categories.filter { it.isIncome == (t.type == TxnType.INCOME) }
    val ruleAccount = data.rules.any { it.kind == Ingest.RULE_SENDER && it.pattern == t.sourceKey && it.enabled }
    val ruleCategory = t.merchant?.lowercase()?.let { m -> data.rules.any { it.kind == Ingest.RULE_MERCHANT && m.contains(it.pattern) } } == true
    val needsLook = !asTransfer && (acc == null || cat == "Other")
    androidx.compose.runtime.LaunchedEffect(acc, cat, rememberIt, asTransfer, other) { onDraft(Draft(acc, cat, rememberIt, asTransfer, other)) }

    Card(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = c.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp)) {
            // Status line
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.layout.Box(Modifier.size(8.dp).clip(CircleShape).background(c.primary))
                Spacer(Modifier.width(6.dp))
                Text(dateTimeLabel(t.timestamp), style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant,
                    modifier = Modifier.weight(1f))
                SmallBadge(when (t.channel) { "SMS" -> "SMS"; "NOTIF" -> "App alert"; else -> t.channel.lowercase() },
                    c.secondaryContainer, c.onSecondaryContainer)
                androidx.compose.foundation.layout.Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(if (showRaw) "Hide original message" else "Show original message") },
                            onClick = { showRaw = !showRaw; menu = false })
                        if (!detectedTransfer) DropdownMenuItem(text = { Text(if (asTransfer) "Not a transfer" else "Mark as transfer…") },
                            onClick = { asTransfer = !asTransfer; if (asTransfer && other == null) other = data.cashId?.takeIf { it != acc }; menu = false })
                        DropdownMenuItem(text = { Text("Block ${t.sourceLabel}") }, onClick = { onBlock(); menu = false })
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            // Main line
            Row(verticalAlignment = Alignment.CenterVertically) {
                DirectionTile(t)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.merchant ?: t.sourceLabel, style = MaterialTheme.typography.titleMedium, maxLines = 1,
                        overflow = TextOverflow.Ellipsis)
                    Text(if (t.type == TxnType.INCOME) "Received via ${t.sourceLabel}" else "via ${t.sourceLabel}",
                        style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1)
                }
                Text(signed(t), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = amountColor(t))
            }
            Spacer(Modifier.height(12.dp))

            // Chips
            if (asTransfer) {
                if (detectedTransfer) SmallBadge(
                    if (t.merchant == "Cash withdrawal") "Cash withdrawal → Cash" else "Detected transfer between your accounts",
                    c.tertiaryContainer, c.onTertiaryContainer)
                Spacer(Modifier.height(8.dp))
                val incoming = t.type == TxnType.INCOME
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MenuChip("${if (incoming) "Into" else "From"}: ${data.accountName(acc) ?: "choose"}", acc != null,
                        data.accounts.map { it.id }, { data.accountName(it) ?: "" }) { acc = it }
                    Text("→", color = c.onSurfaceVariant)
                    MenuChip("${if (incoming) "From" else "To"}: ${data.accountName(other) ?: "choose"}", other != null,
                        data.accounts.map { it.id }.filter { it != acc }, { data.accountName(it) ?: "" }) { other = it }
                }
            } else {
                Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    MenuChip("${data.catMap[cat]?.emoji ?: "🏷️"} $cat", cat != "Other", cats, { "${it.emoji}  ${it.name}" }) { cat = it.name }
                    MenuChip("${kindEmojiFor(data.accounts.firstOrNull { it.id == acc }?.kind ?: "")} ${data.accountName(acc) ?: "No account"}",
                        acc != null, listOf<Long?>(null) + data.accounts.map { it.id }, { data.accountName(it) ?: "No account" }) { acc = it }
                }
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (cat == com.hisaab.app.data.WITHDRAWAL) SmallBadge(when (com.hisaab.app.data.Settings.withdrawalMode) {
                            "INCOME" -> "Cash withdrawal · counted as income"; "CASH" -> "Cash withdrawal · moves to Cash"; else -> "Cash withdrawal · counted as spending"
                        }, IncomeColor.copy(alpha = 0.18f), IncomeColor)
                    if (needsLook) SmallBadge(if (acc == null) "⚠ Pick an account" else "⚠ Pick a category", Color(0xFFFFC94D).copy(alpha = 0.22f), warnColor())
                }
                // What the reader wasn't sure about
                t.note?.takeIf { it.startsWith("Please check") || it.startsWith("Amount may") }?.let {
                    Text("⚠ $it", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = warnColor())
                }
            }
            if (ruleAccount || ruleCategory) {
                Spacer(Modifier.height(6.dp))
                Text("✨ Pre-filled by your " + listOfNotNull("account".takeIf { ruleAccount }, "category".takeIf { ruleCategory }).joinToString(" & ") + " rule",
                    style = MaterialTheme.typography.labelMedium, color = c.primary)
            }

            AnimatedVisibility(showRaw) {
                Surface(shape = MaterialTheme.shapes.small, color = c.surfaceContainerHigh, modifier = Modifier.padding(top = 10.dp)) {
                    Text(t.raw, Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp).clickable { rememberIt = !rememberIt }) {
                Text(if (asTransfer && !detectedTransfer) "Remember this payee as my account" else "Remember for next time",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                Switch(rememberIt, { rememberIt = it }, modifier = Modifier.padding(vertical = 0.dp))
            }

            val invalid = asTransfer && (acc == null || other == null || acc == other)
            val pad = PaddingValues(horizontal = 10.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(enabled = !invalid, onClick = { onApprove(acc, cat, rememberIt, asTransfer, other) },
                    modifier = Modifier.weight(1.2f).height(46.dp), contentPadding = pad) {
                    Icon(Icons.Filled.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); FitText("Approve")
                }
                OutlinedButton(onClick = onEdit, modifier = Modifier.weight(1f).height(46.dp), contentPadding = pad) {
                    FitText("Edit")
                }
                OutlinedButton(onClick = if (detectedTransfer) onSplit else onIgnore, modifier = Modifier.weight(1f).height(46.dp), contentPadding = pad) {
                    FitText(if (detectedTransfer) "Split" else "Ignore")
                }
            }
        }
    }
}

@Composable
private fun DuplicateCard(t: Txn, data: AppData, onEdit: () -> Unit, onKeep: () -> Unit, onDiscard: () -> Unit) {
    val c = MaterialTheme.colorScheme
    var open by remember(t.id) { mutableStateOf(false) }
    val match = remember(t.id, data.txns, data.inbox) { Ingest.matchFor(t, data.txns + data.inbox) }
    Card(onClick = { open = !open }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = c.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DirectionTile(t); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.merchant ?: t.sourceLabel, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${t.sourceLabel} · ${dateTimeLabel(t.timestamp)}", style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                }
                Text(signed(t), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = amountColor(t))
            }
            Spacer(Modifier.height(10.dp))
            Surface(shape = MaterialTheme.shapes.medium, color = c.tertiaryContainer) {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text("Looks like the same payment as", style = MaterialTheme.typography.labelMedium, color = c.onTertiaryContainer)
                    if (match != null) Text(
                        "${match.merchant ?: match.category} · ${match.sourceLabel} · ${dateTimeLabel(match.timestamp)}",
                        style = MaterialTheme.typography.titleSmall, color = c.onTertiaryContainer, maxLines = 2)
                    else Text("an earlier entry (now removed)", style = MaterialTheme.typography.bodySmall, color = c.onTertiaryContainer)
                }
            }
            AnimatedVisibility(open) {
                Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("This message", style = MaterialTheme.typography.labelMedium, color = c.primary)
                    Surface(shape = MaterialTheme.shapes.small, color = c.surfaceContainerHigh) {
                        Text(t.raw, Modifier.fillMaxWidth().padding(10.dp), style = MaterialTheme.typography.bodySmall)
                    }
                    if (match != null && match.raw.isNotBlank() && !match.raw.startsWith("finArt|")) {
                        Text("Matched message", style = MaterialTheme.typography.labelMedium, color = c.primary)
                        Surface(shape = MaterialTheme.shapes.small, color = c.surfaceContainerHigh) {
                            Text(match.raw, Modifier.fillMaxWidth().padding(10.dp), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            Text(if (open) "Tap to hide messages" else "Tap to see both messages", Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.labelSmall, color = c.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            val pad = PaddingValues(horizontal = 10.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onDiscard, modifier = Modifier.weight(1f).height(46.dp), contentPadding = pad) { FitText("Discard") }
                OutlinedButton(onClick = onKeep, modifier = Modifier.weight(1.2f).height(46.dp), contentPadding = pad) { FitText("Keep separate") }
                OutlinedButton(onClick = onEdit, modifier = Modifier.weight(0.8f).height(46.dp), contentPadding = pad) { FitText("Edit") }
            }
        }
    }
}

@Composable
private fun ReviewedRow(t: Txn, data: AppData, onOpen: () -> Unit, onUndo: () -> Unit) {
    val ok = t.status == TxnStatus.CONFIRMED
    Surface(onClick = onOpen, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (ok) "✅" else "🚫")
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("${signed(t)} · ${t.merchant ?: t.category}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text((if (ok) "Approved" else "Ignored") + " · ${data.catMap[t.category]?.emoji ?: ""} ${t.category} · ${dateTimeLabel(t.timestamp)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onUndo) { Text("Undo") }
        }
    }
}

@Suppress("unused") private val keepDivider = @Composable { HorizontalDivider() }


@Composable
private fun SelectRow(t: Txn, data: AppData, checked: Boolean, onToggle: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Surface(onClick = onToggle, shape = MaterialTheme.shapes.large,
        color = if (checked) c.primaryContainer else c.surfaceContainerLow,
        border = if (checked) androidx.compose.foundation.BorderStroke(2.dp, c.primary) else null,
        modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Checkbox(checked, { onToggle() })
            DirectionTile(t)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.merchant ?: t.sourceLabel, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${data.catMap[t.category]?.emoji ?: ""} ${t.category} · ${data.accountName(t.accountId) ?: "No account"} · ${dateTimeLabel(t.timestamp)}",
                    style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Text(signed(t), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = amountColor(t))
        }
    }
}

/** Actions for the selected items in Review. */
@Composable
private fun BulkBar(
    count: Int, data: AppData, incomeOnly: Boolean,
    onApprove: () -> Unit, onIgnore: () -> Unit, onCategory: (String) -> Unit, onAccount: (Long) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    var catMenu by remember { mutableStateOf(false) }
    var accMenu by remember { mutableStateOf(false) }
    Surface(color = c.surfaceContainerHigh, tonalElevation = 6.dp, shadowElevation = 12.dp,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                    OutlinedButton(enabled = count > 0, onClick = { catMenu = true }, modifier = Modifier.fillMaxWidth().height(44.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Category ▾", maxLines = 1) }
                    DropdownMenu(catMenu, { catMenu = false }) {
                        data.categories.filter { it.isIncome == incomeOnly }.forEach { cat ->
                            DropdownMenuItem(text = { Text("${cat.emoji}  ${cat.name}") }, onClick = { catMenu = false; onCategory(cat.name) })
                        }
                    }
                }
                androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                    OutlinedButton(enabled = count > 0, onClick = { accMenu = true }, modifier = Modifier.fillMaxWidth().height(44.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Account ▾", maxLines = 1) }
                    DropdownMenu(accMenu, { accMenu = false }) {
                        data.accounts.forEach { a ->
                            DropdownMenuItem(text = { Text("${kindEmojiFor(a.kind)}  ${a.name}") }, onClick = { accMenu = false; onAccount(a.id) })
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = count > 0, onClick = onIgnore, modifier = Modifier.weight(1f).height(50.dp)) {
                    Text("Ignore $count", maxLines = 1)
                }
                Button(enabled = count > 0, onClick = onApprove, modifier = Modifier.weight(1.4f).height(50.dp)) {
                    Icon(Icons.Filled.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); FitText("Approve $count")
                }
            }
        }
    }
}
