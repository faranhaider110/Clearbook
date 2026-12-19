@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.hisaab.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hisaab.app.data.Account
import com.hisaab.app.data.AccountTools
import com.hisaab.app.data.HisaabDao
import com.hisaab.app.data.Settings
import kotlinx.coroutines.launch

// ---------------- Settings home ----------------

@Composable
fun SettingsScreen(data: AppData, go: (Sub) -> Unit) {
    val c = MaterialTheme.colorScheme
    var countingOpen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var scopeFor by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    scopeFor?.let { mode ->
        ApplyScopeDialog("Cash withdrawals will count as: " + WITHDRAWAL_MODES.first { it.first == mode }.second.trim() + ".",
            onAll = { Settings.changeWithdrawalMode(mode, false); scopeFor = null },
            onFromToday = { Settings.changeWithdrawalMode(mode, true); scopeFor = null },
            onCancel = { scopeFor = null })
    }
    if (countingOpen) {
        var pick by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(Settings.withdrawalMode) }
        val earning = data.accounts.count { it.kind != "Cash" && it.countsIncome }
        val passThrough = data.accounts.count { it.kind != "Cash" && !it.countsIncome }
        AppDialog(onDismiss = { countingOpen = false }, icon = "🧮", title = "How money is counted",
            confirmText = "Save", dismissText = "Close",
            onConfirm = { if (pick != Settings.withdrawalMode) scopeFor = pick; countingOpen = false }) {
            Text("Income", style = MaterialTheme.typography.titleSmall, color = c.primary)
            Text("Money coming into an income account counts as income. Everything else that comes in is shown as “money in” and is not counted. " +
                (if (passThrough == 0) "Right now all your accounts count." else "$earning of your accounts count, $passThrough don't."),
                style = MaterialTheme.typography.bodySmall)
            androidx.compose.material3.OutlinedButton(onClick = { countingOpen = false; go(Sub.Accounts) }, modifier = Modifier.fillMaxWidth()) {
                Text("Choose income accounts")
            }
            Text("Spending", style = MaterialTheme.typography.titleSmall, color = c.primary, modifier = Modifier.padding(top = 6.dp))
            Text("Money going out counts as spending. Money you move between your own accounts never counts.", style = MaterialTheme.typography.bodySmall)
            Text("Cash withdrawals", style = MaterialTheme.typography.titleSmall, color = c.primary, modifier = Modifier.padding(top = 6.dp))
            WithdrawalChoice(pick) { pick = it }
        }
    }
    TabScreen(title = "Settings") {
        // Header
        item {
            Box(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge)
                    .background(Brush.linearGradient(listOf(c.primaryContainer, c.tertiaryContainer))).padding(20.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(56.dp).clip(MaterialTheme.shapes.medium)) {
                            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.hisaab.app.R.drawable.ic_launcher_background), null,
                                Modifier.matchParentSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.hisaab.app.R.drawable.ic_launcher_foreground), null,
                                Modifier.matchParentSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                        }
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("Money Trail", style = MaterialTheme.typography.titleLarge, color = c.onPrimaryContainer)
                            Text("Private · offline · encrypted", style = MaterialTheme.typography.bodySmall,
                                color = c.onPrimaryContainer.copy(alpha = 0.8f))
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row {
                        HeaderStat("${data.txns.size}", "transactions", Modifier.weight(1f))
                        HeaderStat("${data.accounts.size}", "accounts", Modifier.weight(1f))
                        HeaderStat("${data.rules.size}", "smart rules", Modifier.weight(1f))
                    }
                }
            }
        }
        // Quick tiles
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile("🏦", "Accounts", "${data.accounts.size} linked", Color(0xFF3D8BFD), Modifier.weight(1f)) { go(Sub.Accounts) }
                    QuickTile("🏷️", "Categories", "${data.categories.size} total", Color(0xFFF2A33A), Modifier.weight(1f)) { go(Sub.Categories) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickTile("📡", "Message tracking", if (Settings.smsCapture || Settings.notifCapture) "Active" else "Paused",
                        Color(0xFF2FB58A), Modifier.weight(1f)) { go(Sub.Capture) }
                    QuickTile("🎨", "Appearance", PALETTES.firstOrNull { it.id == Settings.palette }?.name ?: "Wallpaper",
                        Color(0xFFA77BF3), Modifier.weight(1f)) { go(Sub.Appearance) }
                }
            }
        }
        item {
            Group("Sorting & counting") {
                NavRow("🧮", Color(0xFF22C3C9), "How money is counted", withdrawalSummary(data)) { countingOpen = true }
                Divider()
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile("💵", Color(0xFF3D8BFD))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Carry cash forward", style = MaterialTheme.typography.bodyLarge)
                        Text(if (Settings.carryCash) "Cash left at the end of a month moves into the next month"
                             else "Each month starts with zero cash in hand",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(Settings.carryCash, { Settings.updateCarryCash(it) })
                }
                Divider()
                NavRow("✨", Color(0xFFE5677A), "Rules & matching", "Auto-categories and transfers between your accounts") { go(Sub.Rules) }
            }
        }
        item {
            Group("Data & display") {
                NavRow("💾", Color(0xFF2FB58A), "Backup & import", "Back up, restore, or import transactions") { go(Sub.Backup) }
                Divider()
                NavRow("💱", Color(0xFFF2A33A), "Currency", "${Settings.currencyCode} · ${Settings.currencyMode.lowercase()}") { go(Sub.Currency) }
                Divider()
                NavRow("🔒", Color(0xFF8C9BB8), "About & privacy", "Version ${com.hisaab.app.BuildConfigInfo.version}") { go(Sub.About) }
            }
        }
    }
}

@Composable private fun HeaderStat(value: String, label: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f))
    }
}

@Composable private fun IconTile(emoji: String, tint: Color, size: Int = 40) {
    Surface(shape = MaterialTheme.shapes.small, color = tint.copy(alpha = 0.18f), modifier = Modifier.size(size.dp)) {
        Box(contentAlignment = Alignment.Center) { Text(emoji, style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable private fun QuickTile(emoji: String, title: String, sub: String, tint: Color, modifier: Modifier, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.padding(16.dp)) {
            IconTile(emoji, tint, 44)
            Spacer(Modifier.height(14.dp))
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable private fun Group(title: String, content: @Composable () -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp))
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.padding(vertical = 4.dp)) { content() }
        }
    }
}

@Composable private fun Divider() =
    HorizontalDivider(Modifier.padding(start = 70.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

@Composable private fun NavRow(emoji: String, tint: Color, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        IconTile(emoji, tint)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------- Accounts ----------------

private fun kindEmoji(k: String) = kindEmojiFor(k)

@Composable
fun AccountsScreen(data: AppData, dao: HisaabDao, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<Account?>(null) }
    var adding by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    val dupGroups = AccountTools.duplicateGroups(data.accounts)
    val placeholders = AccountTools.placeholders(data.accounts)
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<Long>()) }
    var mergeTarget by remember { mutableStateOf<Account?>(null) }
    var showMerge by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val picked = data.accounts.filter { it.id in selected }
    androidx.activity.compose.BackHandler(enabled = selecting) { selecting = false; selected = emptySet() }

    // Adding or editing an account is a full screen, not a popup
    if (adding) { AccountForm(null, data, dao) { adding = false }; return }
    editing?.let { AccountForm(it, data, dao) { editing = null }; return }

    Scaffold(
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = { Text(if (selecting) "${selected.size} selected" else "Accounts") },
                navigationIcon = {
                    androidx.compose.material3.IconButton(onClick = {
                        if (selecting) { selecting = false; selected = emptySet() } else onBack()
                    }) { Icon(if (selecting) Icons.Filled.Close
                        else Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    TextButton(onClick = { selecting = !selecting; selected = emptySet() }) { Text(if (selecting) "Cancel" else "Select") }
                },
            )
        },
        floatingActionButton = { if (!selecting) FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, "Add account") } },
        bottomBar = {
            if (selecting) androidx.compose.material3.BottomAppBar {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(enabled = selected.size >= 2, onClick = { mergeTarget = picked.firstOrNull { it.kind != "Cash" } ?: picked.first(); showMerge = true },
                        modifier = Modifier.weight(1f).height(48.dp)) { Text("Merge ${if (selected.size >= 2) selected.size else ""}") }
                    androidx.compose.material3.OutlinedButton(enabled = selected.isNotEmpty() && picked.none { it.kind == "Cash" && it.id == data.cashId },
                        onClick = { confirmDelete = true }, modifier = Modifier.weight(1f).height(48.dp),
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                        Text("Delete")
                    }
                }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(18.dp)) {
                        Text("Total balance", style = MaterialTheme.typography.labelLarge)
                        Text(money(data.accounts.sumOf { data.balance(it) }), style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold)
                        Text("Opening balances plus approved transactions", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Show each account's balance", style = MaterialTheme.typography.bodyLarge)
                            Text("The total above stays visible", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(Settings.showAccountBalances, { Settings.updateShowAccountBalances(it) })
                    }
                }
            }
            if (dupGroups.isNotEmpty() || placeholders.isNotEmpty()) item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    shape = MaterialTheme.shapes.large) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Tidy up accounts", style = MaterialTheme.typography.titleMedium)
                        Text(buildString {
                            if (dupGroups.isNotEmpty()) append("These look like the same bank: " +
                                dupGroups.joinToString("; ") { g -> g.joinToString(", ") { it.name } } + ". ")
                            if (placeholders.isNotEmpty()) append("${placeholders.size} unknown “Account ••” entries can be removed (their transfers become excluded money-out).")
                        }, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = {
                            scope.launch { msg = "Merged into one account per bank (${AccountTools.tidy(ctx.applicationContext)} removed)." }
                        }) { Text("Merge to one account per bank") }
                    }
                }
            }
            msg?.let { item { Text(it, style = MaterialTheme.typography.bodySmall) } }
            if (!selecting && data.accounts.size > 1) item {
                Text("Tap an account to edit · tap Select to merge or delete several",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(data.accounts, key = { it.id }) { a ->
                val senders = AccountTools.linkedSenders(data.rules, a.id)
                val isSel = a.id in selected
                Card(onClick = {
                    if (selecting) selected = if (isSel) selected - a.id else selected + a.id else editing = a
                }, shape = MaterialTheme.shapes.large,
                    border = if (isSel) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                    colors = CardDefaults.cardColors(containerColor = if (isSel) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerLow)) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (selecting) {
                            androidx.compose.material3.Checkbox(isSel, { selected = if (isSel) selected - a.id else selected + a.id })
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(kindEmoji(a.kind), style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                (if (a.kind != "Cash" && !a.countsIncome) "Not for income · " else "") +
                                if (senders.isEmpty()) (if (a.kind == "Cash") "Cash in hand" else "No sender linked · tap to link")
                                else "Sender: " + senders.joinToString { k -> data.sources.firstOrNull { it.sourceKey == k }?.label ?: k.substringAfter(':') },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (senders.isEmpty() && a.kind != "Cash") MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(if (Settings.showAccountBalances) money(data.balance(a)) else "••••", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    if (showMerge && picked.size >= 2) AppDialog(
        onDismiss = { showMerge = false }, icon = "🔀",
        title = "Merge ${picked.size} accounts",
        message = "Pick the account to keep. Transactions, linked senders, rules and opening balances from the others move into it.",
        confirmText = "Merge", confirmEnabled = mergeTarget != null,
        onConfirm = {
            val target = mergeTarget
            if (target != null) scope.launch {
                picked.filter { it.id != target.id }.forEach { AccountTools.merge(ctx.applicationContext, it, target) }
                msg = "Merged ${picked.size - 1} account(s) into ${target.name}."
                showMerge = false; selecting = false; selected = emptySet()
            }
        },
    ) {
        picked.forEach { a ->
            val sel = mergeTarget?.id == a.id
            Surface(onClick = { mergeTarget = a }, shape = MaterialTheme.shapes.medium,
                color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                border = if (sel) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(kindEmoji(a.kind), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.name, style = MaterialTheme.typography.bodyLarge)
                        Text(if (sel) "Keep this one" else if (Settings.showAccountBalances) money(data.balance(a)) else "••••", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (sel) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }

    if (confirmDelete) {
        val txnCount = data.txns.count { it.accountId in selected || it.toAccountId in selected }
        AppDialog(
            onDismiss = { confirmDelete = false }, icon = "🗑️", destructive = true,
            title = "Delete ${picked.size} account${if (picked.size > 1) "s" else ""}?",
            message = picked.joinToString { it.name } + "\n\n" +
                (if (txnCount > 0) "$txnCount transactions are linked. They're kept without an account. Use Merge instead to keep them under another account."
                else "No transactions are linked."),
            confirmText = "Delete",
            onConfirm = {
                scope.launch {
                    AccountTools.delete(ctx.applicationContext, picked)
                    msg = "Deleted ${picked.size} account(s)."
                    confirmDelete = false; selecting = false; selected = emptySet()
                }
            },
        )
    }
}

/** Add or edit an account: a full screen with the Save button always visible at the bottom. */
@Composable
internal fun AccountForm(a: Account?, data: AppData, dao: HisaabDao, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(a?.name ?: "") }
    var kind by remember { mutableStateOf(a?.kind ?: "Bank") }
    var opening by remember { mutableStateOf(a?.let { amountInput(it.openingMinor) } ?: "0") }
    var senders by remember { mutableStateOf(a?.let { AccountTools.linkedSenders(data.rules, it.id) } ?: emptySet()) }
    // New accounts start as expense accounts; switch this on for the account your income arrives in
    var earns by remember { mutableStateOf(a?.countsIncome ?: false) }
    var manual by remember { mutableStateOf("") }
    var mergeInto by remember { mutableStateOf<Account?>(null) }
    var pastCount by remember { mutableStateOf(0) }
    var applyPast by remember { mutableStateOf(true) }
    var askScope by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler { onClose() }
    androidx.compose.runtime.LaunchedEffect(senders) {
        pastCount = AccountTools.pastCount(ctx.applicationContext, a?.id ?: -1L, senders)
    }
    val labels = data.sources.associate { it.sourceKey to it.label }
    val ownerOf = data.rules.filter { it.kind == com.hisaab.app.ingest.Ingest.RULE_SENDER }.associate { it.pattern to it.accountId }

    fun save(fromTodayOnly: Boolean?) {
        val open = opening.replace(",", "").toBigDecimalOrNull()?.movePointRight(2)?.toLong() ?: 0L
        scope.launch {
            val nowEarns = earns || kind == "Cash"
            val newId = dao.upsertAccount(Account(a?.id ?: 0, name.trim(), kind, a?.last4, open, countsIncome = nowEarns))
            if (a != null && fromTodayOnly != null) Settings.noteAccountIncomeChange(a.id, a.countsIncome, nowEarns, fromTodayOnly)
            Settings.markIncomeAsked()
            val id = a?.id ?: newId
            AccountTools.setSenders(ctx.applicationContext, id, if (kind == "Cash") emptySet() else senders, labels,
                applyPast = applyPast && pastCount > 0)
            onClose()
        }
    }
    if (askScope) ApplyScopeDialog(
        "“${name.trim()}” will " + (if (earns || kind == "Cash") "now count" else "no longer count") + " money coming in as income.",
        onAll = { askScope = false; save(false) }, onFromToday = { askScope = false; save(true) }, onCancel = { askScope = false })

    Scaffold(
        containerColor = Color.Transparent,
        topBar = { SubScreenBar(if (a == null) "New account" else "Edit account", onClose) },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Button(enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp), onClick = {
                    val nowEarns = earns || kind == "Cash"
                    if (a != null && a.countsIncome != nowEarns) askScope = true else save(null)
                }) { Text("Save account") }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            OutlinedTextField(name, { name = it }, label = { Text("Account name") }, placeholder = { Text("e.g. Bank Alfalah") },
                singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium)
            Text("Type", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Bank", "Wallet", "Card", "Cash").forEach { k -> ChoiceChip(kind == k, "${kindEmoji(k)} $k") { kind = k } }
            }
            OutlinedTextField(opening, { opening = it }, label = { Text("Opening balance") }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))

            if (kind != "Cash") {
                Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(Modifier.fillMaxWidth().clickable { earns = !earns }.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Money I earn arrives here", style = MaterialTheme.typography.titleSmall)
                            Text(if (earns) "Money coming in counts as income. Turn this off for an account you only use to pass money on."
                                else "Money coming in is shown as “money in” but not counted as income. Spending is still counted. Turn this on for the account your income arrives in.",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(earns, { earns = it })
                    }
                }

                Text("Linked senders", style = MaterialTheme.typography.titleMedium)
                Text("Messages from these senders are put in this account automatically.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                // Adding comes first, so nobody has to scroll past a long list
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(manual, { manual = it.trim() }, label = { Text("Add SMS sender, e.g. 8287") },
                        singleLine = true, modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium)
                    TextButton(enabled = manual.isNotBlank(), onClick = { senders = senders + "sms:$manual"; manual = "" }) { Text("Add") }
                }
                if (pastCount > 0) Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(Modifier.fillMaxWidth().clickable { applyPast = !applyPast }.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Apply to past transactions too", style = MaterialTheme.typography.bodyMedium)
                            Text("$pastCount existing transactions from these senders will move into this account",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(applyPast, { applyPast = it })
                    }
                }
                Text("Linked to this account", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                if (senders.isEmpty()) Text("None yet. Add a sender above or pick one below.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    senders.toList().forEach { k ->
                        FilterChip(selected = true, onClick = { senders = senders - k },
                            label = { Text((if (k.startsWith("sms:")) "💬 " else "🔔 ") + (labels[k] ?: k.substringAfter(':')), maxLines = 1, overflow = TextOverflow.Ellipsis) })
                    }
                }
                val others = data.sources.map { it.sourceKey }.filter { it !in senders }.distinct()
                if (others.isNotEmpty()) {
                    Text("Other senders seen on this phone", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        others.forEach { k ->
                            val owner = ownerOf[k]?.takeIf { it != a?.id }?.let { data.accountName(it) }
                            FilterChip(selected = false, onClick = { senders = senders + k },
                                label = { Text((if (k.startsWith("sms:")) "💬 " else "🔔 ") + (labels[k] ?: k.substringAfter(':')) +
                                    (owner?.let { " · in $it" } ?: ""), maxLines = 1, overflow = TextOverflow.Ellipsis) })
                        }
                    }
                }
            }

            if (a != null) {
                HorizontalDivider()
                val others = data.accounts.filter { it.id != a.id }
                Picker("Merge into another account", mergeInto?.name ?: "Choose…", others, { it.name }, { mergeInto = it })
                mergeInto?.let { target ->
                    FilledTonalButton(onClick = {
                        scope.launch { AccountTools.merge(ctx.applicationContext, a, target); onClose() }
                    }) { Text("Move everything into ${target.name}") }
                }
                TextButton(onClick = {
                    scope.launch { AccountTools.delete(ctx.applicationContext, listOf(a)); onClose() }
                }) { Text("Delete account", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

@Suppress("unused") @Composable private fun unusedInput() = InputChip(false, {}, { Text("") })
