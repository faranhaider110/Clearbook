@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.hisaab.app.ui

import android.Manifest
import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable as clk
import androidx.compose.ui.draw.clip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.heightIn
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hisaab.app.data.AccountTools
import com.hisaab.app.data.Defaults
import com.hisaab.app.data.HisaabDao
import com.hisaab.app.data.Rule
import com.hisaab.app.data.Settings
import com.hisaab.app.data.Source
import com.hisaab.app.ingest.Ingest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ---------- shared pieces for settings sub-screens ----------

@Composable
fun SectionCard(title: String, subtitle: String? = null, content: @Composable () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            content()
        }
    }
}

@Composable
fun SwitchRow(title: String, sub: String, value: Boolean, onChange: (Boolean) -> Unit, extra: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            extra?.invoke()
        }
        Spacer(Modifier.width(12.dp))
        Switch(value, onChange)
    }
}

/** FilterChip whose selected state is clearly visible on any card colour. */
@Composable
fun ChoiceChip(selected: Boolean, label: String, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(label) },
        leadingIcon = if (selected) ({ Icon(Icons.Filled.Check, null, Modifier.size(16.dp)) }) else null,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}

// ---------------- Rules ----------------

private enum class RuleTab { Merchants, Transfers }

@Composable
fun RulesScreen(data: AppData, dao: HisaabDao, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(RuleTab.Merchants) }
    var query by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var applyGroup by remember { mutableStateOf<List<Rule>?>(null) }
    var confirmPrune by remember { mutableStateOf(false) }
    var candidates by remember { mutableStateOf<List<Pair<com.hisaab.app.data.Txn, com.hisaab.app.data.Txn>>?>(null) }
    var addingTransfer by remember { mutableStateOf(false) }
    val merchants = data.rules.filter { it.kind == Ingest.RULE_MERCHANT }
    val transfers = data.rules.filter { it.kind == Ingest.RULE_TRANSFER }
    val q = query.trim().lowercase()
    val unused = data.rules.filter { it.hits == 0 && it.kind == Ingest.RULE_MERCHANT }

    val rulesList = androidx.compose.foundation.lazy.rememberLazyListState()
    val qr = rememberQuickReturn(rulesList)
    Scaffold(modifier = Modifier.nestedScroll(qr.connection), topBar = { Column {
        SubScreenBar("Rules & matching", onBack)
        QuickHeader(qr, keep = query.isNotEmpty()) {
                val tabs = listOf(RuleTab.Merchants to "Categories ${merchants.size}", RuleTab.Transfers to "Transfers ${transfers.size}")
                AppTabs(tabs.map { it.second }, tabs.indexOfFirst { it.first == tab }, { tab = tabs[it].first })
                Spacer(Modifier.height(10.dp))
                SearchField(query, { query = it }, if (tab == RuleTab.Merchants) "Search merchants or categories" else "Search payees", Modifier.fillMaxWidth())
        }
    } }) { pad ->
        LazyColumn(Modifier.padding(pad), state = rulesList, contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                // Personal counting preference (was on the Settings home)
                SectionCard("How money is counted", "Cash withdrawals count as…") { WithdrawalChoice() }
            }
            if (tab == RuleTab.Merchants) item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("${merchants.size} category rules", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text("When a merchant you've categorised before shows up again, its category is filled in for you.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = {
                                scope.launch { msg = "Updated ${Ingest.applyRulesToInbox(ctx.applicationContext)} items waiting in Review" }
                            }, modifier = Modifier.weight(1f).height(46.dp)) { FitText("Apply to Review") }
                            if (unused.isNotEmpty()) androidx.compose.material3.OutlinedButton(onClick = { confirmPrune = true },
                                modifier = Modifier.weight(1f).height(46.dp)) { FitText("Clean up ${unused.size} unused", short = "Clean up ${unused.size}") }
                        }
                        msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer) }
                    }
                }
            }
            when (tab) {
                RuleTab.Merchants -> {
                    val groups = merchants.filter { q.isEmpty() || it.pattern.contains(q) || (it.category ?: "").lowercase().contains(q) }
                        .groupBy { it.category ?: "?" }.toList().sortedByDescending { it.second.size }
                    if (groups.isEmpty()) item { EmptyRules("No category rules yet. Approve a transaction with “Remember” on to create one.") }
                    items(groups, key = { "g" + it.first }) { (cat, rules) ->
                        MerchantGroup(cat, rules, data, onRemove = { r -> scope.launch { dao.deleteRule(r.id) } },
                            onApplyPast = { applyGroup = rules },
                            onToggle = { on -> scope.launch { rules.forEach { dao.upsertRule(it.copy(enabled = on)) } } })
                    }
                }
                RuleTab.Transfers -> {
                    item {
                        SectionCard("Transfers", "Money moved between your own accounts. It's never counted as spending or income.") {
                            Button(onClick = { addingTransfer = true }, modifier = Modifier.fillMaxWidth().height(46.dp)) { FitText("+ Add transfer rule") }
                            androidx.compose.material3.OutlinedButton(onClick = {
                                scope.launch { candidates = Ingest.findTransferCandidates(ctx.applicationContext); msg = null }
                            }, modifier = Modifier.fillMaxWidth().height(46.dp)) { FitText("Find transfers in past transactions") }
                            msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
                        }
                    }
                    candidates?.let { found ->
                        item {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(if (found.isEmpty()) "No likely transfers found" else "${found.size} likely transfers",
                                    style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                if (found.size > 1) TextButton(onClick = {
                                    scope.launch {
                                        found.forEach { (d, c) -> Ingest.merge(ctx.applicationContext, d, c) }
                                        msg = "Merged ${found.size} transfers"; candidates = emptyList()
                                    }
                                }) { Text("Merge all") }
                            }
                        }
                        items(found, key = { "c" + it.first.id }) { (d, c) ->
                            GroupCard {
                                Text(money(d.amountMinor), style = MaterialTheme.typography.titleMedium)
                                Text("Out of ${data.accountName(d.accountId) ?: d.sourceLabel} · ${dateTimeLabel(d.timestamp)}", style = MaterialTheme.typography.bodySmall)
                                Text("Into ${data.accountName(c.accountId) ?: c.sourceLabel} · ${dateTimeLabel(c.timestamp)}", style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(onClick = {
                                        scope.launch { Ingest.merge(ctx.applicationContext, d, c); candidates = candidates?.filterNot { it.first.id == d.id } }
                                    }, modifier = Modifier.weight(1f)) { FitText("Merge as transfer") }
                                    androidx.compose.material3.OutlinedButton(onClick = { candidates = candidates?.filterNot { it.first.id == d.id } },
                                        modifier = Modifier.weight(1f)) { FitText("Not a transfer") }
                                }
                            }
                        }
                    }
                    val list = transfers.filter { q.isEmpty() || it.pattern.contains(q) }
                    if (list.isEmpty()) item { EmptyRules("No transfer rules yet. Add one above, or in a transaction choose Transfer and keep Remember on.") }
                    else item {
                        SectionCard("Your transfer rules", "Money that matches is moved between your accounts, not counted as income or spending") {
                            list.forEachIndexed { i, r ->
                                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                val from = r.category?.toLongOrNull()?.let { data.accountName(it) } ?: "any account"
                                val what = if (r.pattern.matches(Regex("""\d{3,4}"""))) "account ··${r.pattern}" else r.pattern.titleCase()
                                RuleRow("🔁", "$from ⇄ ${data.accountName(r.accountId) ?: "?"}", "when it mentions $what · used ${r.hits}×", r, null, dao)
                            }
                        }
                    }
                }
            }
        }
    }

    if (addingTransfer) {
        var from by remember { mutableStateOf<Long?>(null) }
        var to by remember { mutableStateOf<Long?>(null) }
        var match by remember { mutableStateOf("") }
        val accs = data.accounts
        val clean = match.trim().removePrefix("··").removePrefix("*").trim()
        AppDialog(onDismiss = { addingTransfer = false }, icon = "🔁", title = "Add a transfer rule",
            message = "Money between two of your accounts isn't income or spending. Tell Money Trail how to spot it.",
            confirmText = "Add rule", confirmEnabled = to != null && clean.length >= 3 && from != to,
            onConfirm = {
                scope.launch {
                    dao.upsertRule(Rule(kind = Ingest.RULE_TRANSFER, pattern = clean.lowercase(),
                        label = "Transfer ${data.accountName(from) ?: "any"} ⇄ ${data.accountName(to)}", accountId = to, category = from?.toString()))
                    addingTransfer = false; msg = "Rule added. New messages that match become transfers."
                }
            }) {
            Text("Messages from", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip(from == null, "Any account") { from = null }
                accs.forEach { a -> ChoiceChip(from == a.id, "${kindEmojiFor(a.kind)} ${a.name}") { from = a.id } }
            }
            Text("that mention", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            OutlinedTextField(match, { match = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                label = { Text("A name or account ending") }, placeholder = { Text("e.g. SYED AIZAZ HASAN or 9263") },
                supportingText = { Text("Your own name as the bank shows it, or the last 4 digits of your other account") })
            Text("are a transfer with", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                accs.filter { it.id != from }.forEach { a -> ChoiceChip(to == a.id, "${kindEmojiFor(a.kind)} ${a.name}") { to = a.id } }
            }
            Text("Works both ways: money sent to it, or received from it.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    applyGroup?.let { rules ->
        var count by remember(rules) { mutableIntStateOf(-1) }
        LaunchedEffect(rules) { count = rules.sumOf { AccountTools.ruleCountPast(ctx.applicationContext, it) } }
        val target = rules.first().let { if (it.kind == Ingest.RULE_MERCHANT) it.category else data.accountName(it.accountId) }
        AppDialog(
            onDismiss = { applyGroup = null }, icon = "⏪",
            title = "Apply to past transactions?",
            message = when {
                count < 0 -> "Checking your history…"
                count == 0 -> "Nothing in your history needs changing."
                else -> "$count existing transactions will be updated to $target."
            },
            confirmText = "Apply", confirmEnabled = count > 0,
            onConfirm = {
                scope.launch {
                    msg = "Updated ${rules.sumOf { AccountTools.applyRuleToPast(ctx.applicationContext, it) }} past transactions"
                    applyGroup = null
                }
            },
        )
    }
    if (confirmPrune) AppDialog(
        onDismiss = { confirmPrune = false }, icon = "🧹", destructive = true,
        title = "Remove ${unused.size} unused rules?",
        message = "These category rules haven't matched any new message yet (most came from the finArt import). Your transactions aren't changed.",
        confirmText = "Remove",
        onConfirm = { scope.launch { unused.forEach { dao.deleteRule(it.id) }; confirmPrune = false; msg = "Removed ${unused.size} unused rules" } },
    )
}

private fun String.titleCase() = split(' ').joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }

@Composable
private fun EmptyRules(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(24.dp), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

@Composable
private fun RuleRow(icon: String, title: String, sub: String, r: Rule, onApplyPast: (() -> Unit)?, dao: HisaabDao) {
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(icon, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(r.enabled, { v -> scope.launch { dao.upsertRule(r.copy(enabled = v)) } })
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
            DropdownMenu(menu, { menu = false }) {
                if (onApplyPast != null) DropdownMenuItem(text = { Text("Apply to past transactions") }, onClick = { menu = false; onApplyPast() })
                DropdownMenuItem(text = { Text("Remove rule", color = MaterialTheme.colorScheme.error) },
                    onClick = { menu = false; scope.launch { dao.deleteRule(r.id) } })
            }
        }
    }
}

@Composable
private fun MerchantGroup(cat: String, rules: List<Rule>, data: AppData, onRemove: (Rule) -> Unit,
                          onApplyPast: () -> Unit, onToggle: (Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val arrow by animateFloatAsState(if (open) 180f else 0f, label = "arrow")
    val c = data.catMap[cat]
    val tint = androidx.compose.ui.graphics.Color(c?.color ?: 0xFF7F8C8D)
    val enabled = rules.any { it.enabled }
    Surface(shape = RoundedCornerShape(20.dp), color = tint.copy(alpha = 0.08f),
        border = androidx.compose.foundation.BorderStroke(1.dp, tint.copy(alpha = 0.22f)), modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp))
                    .then(Modifier), contentAlignment = Alignment.Center) {
                    Surface(shape = RoundedCornerShape(13.dp), color = tint.copy(alpha = 0.22f), modifier = Modifier.size(42.dp)) {
                        Box(contentAlignment = Alignment.Center) { Text(c?.emoji ?: "🏷️", style = MaterialTheme.typography.titleMedium) }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(cat, style = MaterialTheme.typography.titleSmall)
                    Text("${rules.size} merchant${if (rules.size > 1) "s" else ""} · used ${rules.sumOf { it.hits }}×",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(enabled, onToggle)
                Icon(Icons.Filled.ArrowDropDown, null, Modifier.rotate(arrow))
            }
            AnimatedVisibility(open) {
                Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        rules.sortedByDescending { it.hits }.forEach { r ->
                            androidx.compose.material3.InputChip(
                                selected = false, onClick = {},
                                label = { Text(r.pattern.titleCase(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                trailingIcon = {
                                    Icon(Icons.Filled.Close, "Remove",
                                        Modifier.size(16.dp).clickable { onRemove(r) })
                                },
                            )
                        }
                    }
                    TextButton(onClick = onApplyPast, contentPadding = PaddingValues(0.dp)) { Text("Apply these to past transactions") }
                }
            }
        }
    }
}

/** A list of words shown as removable chips, with a field on top to add one. Stored one per line. */
@Composable
private fun WordListEditor(title: String, help: String, value: String, onChange: (String) -> Unit) {
    val words = value.lines().map { it.trim() }.filter { it.isNotEmpty() }
    var draft by remember { mutableStateOf("") }
    var all by remember { mutableStateOf(false) }
    val shown = if (all || words.size <= 8) words else words.take(8)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(draft, { draft = it }, placeholder = { Text("Type a word, then Add") }, singleLine = true,
                modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium)
            TextButton(enabled = draft.isNotBlank(), onClick = {
                val w = draft.trim().lowercase()
                if (w !in words) onChange((words + w).joinToString("\n")); draft = ""
            }) { Text("Add") }
        }
        if (words.isEmpty()) Text("Nothing added.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            shown.forEach { w ->
                androidx.compose.material3.InputChip(selected = false, onClick = { onChange((words - w).joinToString("\n")) },
                    label = { Text(w) },
                    trailingIcon = { Icon(Icons.Filled.Clear, "Remove $w", Modifier.size(16.dp)) })
            }
        }
        if (words.size > 8) TextButton(onClick = { all = !all }, contentPadding = PaddingValues(0.dp)) {
            Text(if (all) "Show fewer" else "Show all ${words.size}")
        }
    }
}

// ---------------- Capture ----------------

@Composable
fun CaptureScreen(data: AppData, dao: HisaabDao, perms: Perms, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var days by remember { mutableStateOf<Int?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var skip by remember { mutableStateOf(Settings.skipKeywords) }
    var include by remember { mutableStateOf(Settings.includeKeywords) }
    var linkPrompt by remember { mutableStateOf<Pair<Source, Long?>?>(null) }
    var adding by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { perms.refresh() }

    Scaffold(topBar = { SubScreenBar("Message tracking", onBack) }) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("🔒", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.width(12.dp))
                    Text("Messages are read only on this phone. Money Trail has no internet access, and captured items wait in Review until you approve them.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }

            SectionCard("Import from SMS inbox", "Look back through bank messages already on your phone") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf<Int?>(7, 30, 90, 365, null).forEach { d ->
                        ChoiceChip(days == d, d?.let { "$it days" } ?: "Everything") { days = d }
                    }
                }
                if (!perms.smsGranted) {
                    Button(onClick = { smsLauncher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)) },
                        modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("Allow SMS access") }
                } else Button(enabled = !scanning, modifier = Modifier.fillMaxWidth().height(48.dp), onClick = {
                    scanning = true
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { Ingest.scanSms(ctx.applicationContext, days) }
                        val df = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault())
                        result = "Read ${r.scanned} messages · ${r.added} new · ${r.duplicates} possible duplicates · " +
                            "${r.existing} already recorded · ${r.skipped} filtered out · ${r.notTxn} not transactions" +
                            (r.oldestMessage?.let { "\nOldest message in range: ${df.format(java.util.Date(it))}" } ?: "") +
                            (r.oldestTxn?.let { "\nOldest transaction found: ${df.format(java.util.Date(it))}" } ?: "")
                        scanning = false
                    }
                }) {
                    if (scanning) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    else Text("Scan now")
                }
                result?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }

            SectionCard("Live tracking") {
                SwitchRow("Bank SMS", if (perms.smsGranted) "Permission granted" else "Permission needed",
                    Settings.smsCapture && perms.smsGranted, { v ->
                        Settings.updateSmsCapture(v)
                        if (v && !perms.smsGranted) smsLauncher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS))
                    },
                    extra = if (!perms.smsGranted) ({
                        TextButton(onClick = { smsLauncher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)) },
                            contentPadding = PaddingValues(0.dp)) { Text("Grant permission") }
                    }) else null)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                SwitchRow("App notifications", if (perms.notifEnabled) "Alerts are read as they arrive" else "Notification access is off",
                    Settings.notifCapture && perms.notifEnabled, { v ->
                        Settings.updateNotifCapture(v)
                        if (v && !perms.notifEnabled) ctx.startActivity(Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    },
                    extra = if (!perms.notifEnabled) ({
                        TextButton(onClick = { ctx.startActivity(Intent(AndroidSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                            contentPadding = PaddingValues(0.dp)) { Text("Open notification access") }
                    }) else null)
                if (Settings.notifCapture && perms.notifEnabled) {
                    Text("Which apps can Money Trail read?", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    AppTabs(listOf("Only apps I choose", "Any app"), if (Settings.onlyChosenApps) 0 else 1,
                        { Settings.updateOnlyChosenApps(it == 0) })
                    if (Settings.onlyChosenApps) {
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("🔒", style = MaterialTheme.typography.titleLarge)
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("Reads only ${Settings.allowedApps.size} ${if (Settings.allowedApps.size == 1) "app" else "apps"}",
                                        style = MaterialTheme.typography.titleSmall)
                                    Text("Notifications from every other app are ignored without being read.",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        FilledTonalButton(onClick = { choosing = true }, modifier = Modifier.fillMaxWidth()) { Text("Choose apps") }
                    } else Text("Every app's notifications are checked for money messages. Chats and social apps are always skipped.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            SectionCard("What goes to Review", "Choose which new transactions are added straight to your records") {
                listOf(
                    Triple("SMART", "Smart (recommended)", "Added directly when the account is known, the category is clear and the amount is under your limit. Everything else, including duplicates, waits for review."),
                    Triple("LINKED", "Everything from linked senders", "Added directly whenever the sender is linked to an account."),
                    Triple("OFF", "Review everything", "Nothing is added until you approve it."),
                ).forEach { (k, t, d) ->
                    val sel = Settings.approveMode == k
                    Surface(onClick = { Settings.updateApproveMode(k) }, shape = MaterialTheme.shapes.medium,
                        color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
                        border = if (sel) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.RadioButton(sel, { Settings.updateApproveMode(k) })
                            Column(Modifier.weight(1f)) {
                                Text(t, style = MaterialTheme.typography.titleSmall)
                                Text(d, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
                if (Settings.approveMode == "SMART") {
                    var lim by remember { mutableStateOf(amountInput(Settings.reviewAboveMinor)) }
                    OutlinedTextField(lim, { v -> lim = v; parseAmount(v)?.let { Settings.updateReviewAbove(it) } },
                        label = { Text("Always review amounts above") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
            }

            SectionCard("Filters", "Choose which messages are read as transactions. Changes save as you make them.") {
                WordListEditor("Words to skip",
                    "A message containing any of these words is ignored, for example “offer” or “statement”. This wins over the list below.",
                    skip) { skip = it; Settings.updateSkipKeywords(it) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                WordListEditor("Words to always read",
                    "A message containing any of these words is read even if it looks like a statement or promotion. Usually empty.",
                    include) { include = it; Settings.updateIncludeKeywords(it) }
                TextButton(onClick = {
                    skip = Defaults.skipKeywords.joinToString("\n"); include = ""
                    Settings.updateSkipKeywords(skip); Settings.updateIncludeKeywords("")
                }) { Text("Back to suggested filters") }
            }

            SectionCard("Recent activity", "What the app did with the latest messages. Only the time, the sender and the result are kept, never the message.") {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                androidx.compose.runtime.LaunchedEffect(Unit) { com.hisaab.app.ingest.ActivityLog.show(ctx) }
                val log = com.hisaab.app.ingest.ActivityLog.items
                if (log.isEmpty()) Text("Nothing yet. New SMS and app alerts will appear here with what happened to each.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val fmt = java.text.SimpleDateFormat("d MMM, h:mm a", java.util.Locale.getDefault())
                log.take(25).forEach { e ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text("${fmt.format(java.util.Date(e.ts))} · ${e.source}", style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(e.result, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (log.isNotEmpty()) TextButton(onClick = { com.hisaab.app.ingest.ActivityLog.clear(ctx) }) { Text("Clear activity") }
            }

            val sms = data.sources.filter { it.channel == "SMS" }
            val mail = data.sources.filter { it.sourceKey.startsWith("mail:") }
            val apps = data.sources.filter { it.channel != "SMS" && !it.sourceKey.startsWith("mail:") }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Sources", style = MaterialTheme.typography.titleMedium)
                    Text("Who your money messages come from, and which account each one belongs to",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                FilledTonalButton(onClick = { adding = true }) { Text("+ Add") }
            }
            if (data.sources.isEmpty()) Text("None yet. Scan your inbox, wait for a bank alert, or add one yourself.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (sms.isNotEmpty()) SourceDropdown("💬", "SMS senders", sms, data, dao, onLink = { s, acc -> linkPrompt = s to acc })
            if (mail.isNotEmpty()) SourceDropdown("✉️", "Email senders", mail, data, dao, onLink = { s, acc -> linkPrompt = s to acc })
            if (apps.isNotEmpty()) SourceDropdown("🔔", "Apps", apps, data, dao, onLink = { s, acc -> linkPrompt = s to acc })
            Spacer(Modifier.height(24.dp))
        }
    }

    if (choosing) {
        var picked by remember { mutableStateOf(Settings.allowedApps) }
        AppDialog(onDismiss = { choosing = false }, icon = "🔒", title = "Apps Money Trail can read",
            message = "Tick your bank, wallet and email apps. Everything else is ignored unread.",
            confirmText = "Save", onConfirm = {
                Settings.updateAllowedApps(picked)
                scope.launch {
                    // Keep Sources in step: unticked apps are switched off there too
                    data.sources.filter { it.sourceKey.startsWith("app:") }.forEach { s ->
                        val on = s.sourceKey.removePrefix("app:") in picked
                        if (on != s.enabled) dao.upsertSource(s.copy(enabled = on))
                    }
                }
                choosing = false
            }) {
            AppChooser(emptySet(), picked, multi = true) { (p, _) -> picked = if (p in picked) picked - p else picked + p }
            Text("${picked.size} selected", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (adding) AddSourceDialog(data, onDismiss = { adding = false }) { src, accId ->
        if (src.sourceKey.startsWith("app:")) Settings.allowApp(src.sourceKey.removePrefix("app:"), true)
        scope.launch {
            dao.upsertSource(src)
            if (accId != null) {
                dao.upsertRule(Rule(kind = Ingest.RULE_SENDER, pattern = src.sourceKey, label = "From ${src.label}", accountId = accId, category = null))
                dao.applySenderPast(listOf(src.sourceKey), accId)
                Ingest.applyRulesToInbox(ctx.applicationContext)
            }
            adding = false
        }
    }

    linkPrompt?.let { (src, accId) ->
        var count by remember(src.sourceKey, accId) { mutableIntStateOf(-1) }
        var applyPast by remember(src.sourceKey, accId) { mutableStateOf(true) }
        LaunchedEffect(src.sourceKey, accId) {
            count = if (accId == null) 0 else AccountTools.pastCount(ctx.applicationContext, accId, setOf(src.sourceKey))
        }
        AppDialog(
            onDismiss = { linkPrompt = null }, icon = if (accId == null) "🔗" else "🏦",
            title = if (accId == null) "Unlink ${src.label}?" else "Link ${src.label}",
            message = if (accId == null) "New messages from this sender won't be assigned to an account automatically."
                else "New messages from ${src.label} will go into ${data.accountName(accId)} automatically.",
            confirmText = if (accId == null) "Unlink" else "Link",
            onConfirm = {
                    scope.launch {
                        val existing = data.rules.firstOrNull { it.kind == Ingest.RULE_SENDER && it.pattern == src.sourceKey }
                        if (accId == null) existing?.let { dao.deleteRule(it.id) }
                        else {
                            if (existing == null) dao.upsertRule(Rule(kind = Ingest.RULE_SENDER, pattern = src.sourceKey,
                                label = "From ${src.label}", accountId = accId, category = null))
                            else dao.upsertRule(existing.copy(accountId = accId, enabled = true))
                            if (applyPast && count > 0) dao.applySenderPast(listOf(src.sourceKey), accId)
                            Ingest.applyRulesToInbox(ctx.applicationContext)
                        }
                        linkPrompt = null
                    }
                },
        ) {
            if (count > 0) SwitchRow("Apply to past transactions too", "$count existing transactions will move into ${data.accountName(accId)}",
                applyPast, { applyPast = it })
        }
    }
}

/** Add a sender yourself: an SMS sender ID, an email sender, or one of your installed apps. */
@Composable
internal fun AddSourceDialog(data: AppData, onDismiss: () -> Unit, startKind: Int = 0, onAdd: (Source, Long?) -> Unit) {
    var kind by remember { mutableIntStateOf(startKind) }          // 0 SMS, 1 Email, 2 App
    var name by remember { mutableStateOf("") }
    var pkg by remember { mutableStateOf<Pair<String, String>?>(null) }
    var accId by remember { mutableStateOf<Long?>(null) }
    val existing = data.sources.map { it.sourceKey }.toSet()
    val key = when (kind) { 0 -> "sms:${name.trim()}"; 1 -> "mail:${name.trim().lowercase()}"; else -> pkg?.let { "app:${it.first}" } }
    val ok = key != null && (kind == 2 || name.isNotBlank()) && key !in existing
    AppDialog(
        onDismiss = onDismiss, icon = "➕", title = "Add a source",
        message = "Tell Money Trail about a sender before its first message arrives.",
        confirmText = "Add source", confirmEnabled = ok,
        onConfirm = {
            val src = when (kind) {
                0 -> Source("sms:${name.trim()}", name.trim(), "SMS", true, 0)
                1 -> Source("mail:${name.trim().lowercase()}", "${name.trim()} · Email", "NOTIF", true, 0)
                else -> Source("app:${pkg!!.first}", pkg!!.second, "NOTIF", true, 0)
            }
            onAdd(src, accId)
        },
    ) {
        // 1. What kind of sender
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Triple("💬", "SMS", "Bank texts"), Triple("✉️", "Email", "Alert emails"), Triple("📱", "App", "Bank apps"))
                .forEachIndexed { i, (e, t, sub) ->
                    KindCard(e, t, sub, kind == i, Modifier.weight(1f)) { kind = i; name = ""; pkg = null }
                }
        }
        // 2. Which sender
        when (kind) {
            0, 1 -> OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                label = { Text(if (kind == 0) "Sender ID" else "Sender name") },
                placeholder = { Text(if (kind == 0) "e.g. 8287, HBL, JAZZ" else "e.g. HBL Alerts") },
                supportingText = { Text(if (kind == 0) "Exactly as it shows in your messages app" else "Exactly as it shows in Gmail or your email app") },
                isError = key != null && key in existing && name.isNotBlank(),
                shape = MaterialTheme.shapes.medium)
            else -> AppChooser(existing, pkg?.first) { pkg = it }
        }
        if (key != null && key in existing && (kind == 2 || name.isNotBlank()))
            Text("This one is already in your sources.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        // 3. Which account (optional)
        Text("Goes into", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip(accId == null, "Decide later") { accId = null }
            data.accounts.filter { it.kind != "Cash" }.forEach { a ->
                ChoiceChip(accId == a.id, "${kindEmojiFor(a.kind)} ${a.name}") { accId = a.id }
            }
        }
    }
}

/** A big, clearly selectable card for choosing the kind of source. */
@Composable
private fun KindCard(emoji: String, title: String, sub: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val bg by androidx.compose.animation.animateColorAsState(if (selected) cs.primary.copy(alpha = 0.18f) else cs.surfaceContainerHighest, label = "kindBg")
    Box(modifier.clip(RoundedCornerShape(18.dp)).background(bg)
        .border(if (selected) 2.dp else 1.dp, if (selected) cs.primary else cs.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
        .clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 6.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(emoji, style = MaterialTheme.typography.headlineSmall)
            FitText(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                color = if (selected) cs.primary else cs.onSurface)
            FitText(sub, style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        }
        if (selected) Box(Modifier.align(Alignment.TopEnd).size(18.dp).clip(CircleShape).background(cs.primary), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, null, tint = cs.onPrimary, modifier = Modifier.size(12.dp))
        }
    }
}

private val MONEY_APP = com.hisaab.app.ingest.AppAccess.MONEY_APP

/** Searchable list of installed apps with their icons; banking and payment apps first. */
@Composable
private fun AppChooser(existing: Set<String>, selected: String?, onPick: (Pair<String, String>) -> Unit) =
    AppChooser(existing, if (selected == null) emptySet() else setOf(selected), multi = false, onPick = onPick)

/** [multi]: tick as many apps as you like (for the allowed list). */
@Composable
internal fun AppChooser(existing: Set<String>, selected: Set<String>, multi: Boolean, onPick: (Pair<String, String>) -> Unit) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    val apps by androidx.compose.runtime.produceState(emptyList<Triple<String, String, androidx.compose.ui.graphics.ImageBitmap?>>()) {
        DialogPreview.apps?.let { fake -> value = fake.map { Triple(it.first, it.second, null) }
            .sortedWith(compareBy({ !MONEY_APP.containsMatchIn(it.second) }, { it.second.lowercase() })); return@produceState }
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val pm = ctx.packageManager
            val i = android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(i, 0).distinctBy { it.activityInfo.packageName }
                .filter { it.activityInfo.packageName != ctx.packageName }
                .map { r ->
                    val icon = try { r.loadIcon(pm).toBitmap(96, 96).asImageBitmap() } catch (e: Exception) { null }
                    Triple(r.activityInfo.packageName, r.loadLabel(pm).toString(), icon)
                }
                .sortedWith(compareBy({ !MONEY_APP.containsMatchIn(it.second) }, { it.second.lowercase() }))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SearchField(q, { q = it }, "Search your apps", Modifier.fillMaxWidth(), MaterialTheme.colorScheme.surfaceContainerHighest)
        val shown = apps.filter { q.isBlank() || it.second.contains(q.trim(), true) }
        Column(Modifier.fillMaxWidth().heightIn(min = 140.dp, max = 260.dp).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f)).verticalScroll(rememberScrollState())
            .padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (apps.isEmpty()) Text("Loading your apps…", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            var lastSuggested: Boolean? = null
            shown.forEach { (p, label, icon) ->
                val suggested = MONEY_APP.containsMatchIn(label)
                if (q.isBlank() && suggested != lastSuggested) {
                    Text(if (suggested) "Banking & payments" else "All apps", Modifier.padding(start = 8.dp, top = 6.dp, bottom = 2.dp),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    lastSuggested = suggested
                }
                val added = !multi && "app:$p" in existing
                val sel = p in selected
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(if (sel) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent)
                    .clickable(enabled = !added) { onPick(p to label) }.padding(horizontal = 8.dp, vertical = 8.dp)
                    .alpha(if (added) 0.45f else 1f), verticalAlignment = Alignment.CenterVertically) {
                    if (icon != null) androidx.compose.foundation.Image(icon, null, Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)))
                    else Box(Modifier.size(34.dp).clip(RoundedCornerShape(9.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                        if (added) Text("Already added", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (multi) androidx.compose.material3.Checkbox(sel, { onPick(p to label) })
                    else if (sel) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            if (apps.isNotEmpty() && shown.isEmpty()) Text("No apps match “$q”", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Collapsible list of sources with per-source account link and on/off switch. */
@Composable
private fun SourceDropdown(
    emoji: String, title: String, list: List<Source>, data: AppData, dao: HisaabDao,
    onLink: (Source, Long?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    val arrow by animateFloatAsState(if (open) 180f else 0f, label = "arrow")
    val linked = list.count { s -> data.rules.any { it.kind == Ingest.RULE_SENDER && it.pattern == s.sourceKey } }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(emoji, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("$title · ${list.size}", style = MaterialTheme.typography.titleSmall)
                    Text("$linked linked to an account · ${list.count { !it.enabled }} turned off",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Filled.ArrowDropDown, if (open) "Collapse" else "Expand", Modifier.rotate(arrow))
            }
            AnimatedVisibility(open) {
                Column(Modifier.padding(start = 16.dp, end = 8.dp, bottom = 8.dp)) {
                    list.forEachIndexed { i, s ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        val accId = data.rules.firstOrNull { it.kind == Ingest.RULE_SENDER && it.pattern == s.sourceKey }?.accountId
                        var menu by remember { mutableStateOf(false) }
                        // Tap anywhere on the row to switch the source on or off; the chip sets the account
                        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                            .clickable {
                                if (s.sourceKey.startsWith("app:")) Settings.allowApp(s.sourceKey.removePrefix("app:"), !s.enabled)
                                scope.launch { dao.upsertSource(s.copy(enabled = !s.enabled)) }
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp)
                            .alpha(if (s.enabled) 1f else 0.55f), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(s.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (s.enabled) (if (s.seen == 0) "Added by you · no messages yet" else "${s.seen} messages") else "Off · messages are ignored",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Box {
                                FilterChip(selected = accId != null, onClick = { menu = true },
                                    label = { Text(data.accountName(accId) ?: "Link account", maxLines = 1) },
                                    trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(18.dp)) })
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    data.accounts.filter { it.kind != "Cash" }.forEach { a ->
                                        DropdownMenuItem(text = { Text("${kindEmojiFor(a.kind)}  ${a.name}") },
                                            onClick = { menu = false; onLink(s, a.id) })
                                    }
                                    if (accId != null) DropdownMenuItem(text = { Text("Unlink") }, onClick = { menu = false; onLink(s, null) })
                                }
                            }
                            Spacer(Modifier.width(4.dp))
                            Switch(s.enabled, { v -> scope.launch { dao.upsertSource(s.copy(enabled = v)) } })
                        }
                    }
                }
            }
        }
    }
}
