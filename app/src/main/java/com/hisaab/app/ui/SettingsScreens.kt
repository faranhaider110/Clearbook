@file:OptIn(ExperimentalMaterial3Api::class)

package com.hisaab.app.ui

import android.Manifest
import android.content.Intent
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.hisaab.app.data.Account
import com.hisaab.app.data.Backup
import com.hisaab.app.data.Category
import com.hisaab.app.data.Defaults
import com.hisaab.app.data.HisaabDao
import com.hisaab.app.data.Settings
import com.hisaab.app.ingest.Ingest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------- Categories: see CategoriesScreen.kt ----------------

// ---------------- Rules & Capture: see RulesCapture.kt ----------------

// ---------------- Currency ----------------

@Composable
fun CurrencyScreen(onBack: () -> Unit) {
    Scaffold(topBar = { SubScreenBar("Currency", onBack) }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp)) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Preview", style = MaterialTheme.typography.labelLarge)
                        Text(money(1_234_500), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    }
                }
                SectionLabel("Show amounts as", Modifier.padding(top = 12.dp))
                ChipGroup(listOf("SYMBOL", "CODE", "HIDDEN"), { it == Settings.currencyMode },
                    { when (it) { "SYMBOL" -> "Symbol"; "CODE" -> "Code"; else -> "Number only" } }) { Settings.updateCurrencyMode(it) }
                SectionLabel("Currency", Modifier.padding(top = 12.dp))
            }
            items(CURRENCIES) { (code, sym) ->
                ListItem(
                    headlineContent = { Text("$code · ${CURRENCY_NAMES[code]}") },
                    trailingContent = { Text(sym) },
                    leadingContent = { RadioButton(code == Settings.currencyCode, { Settings.updateCurrencyCode(code) }) },
                    modifier = Modifier.clickable { Settings.updateCurrencyCode(code) },
                )
            }
        }
    }
}

// ---------------- Backup ----------------

@Composable
fun BackupScreen(data: AppData, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf<String?>(null) }
    var withReceipts by remember { mutableStateOf(false) }
    var lockIt by remember { mutableStateOf(false) }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    // "Delete data": null = closed, false = transactions only, true = everything
    var deleting by remember { mutableStateOf<Boolean?>(null) }
    var typed by remember { mutableStateOf("") }
    val pwOk = !lockIt || (pw.length >= 6 && pw == pw2)
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            busy = true
            msg = try {
                withContext(Dispatchers.IO) { Backup.export(ctx.applicationContext, uri, withReceipts, pw.takeIf { lockIt }) }
                if (lockIt) "Backup saved and locked ✓  Keep the password safe: without it the file can't be opened." else "Backup saved ✓"
            } catch (e: Exception) { "Backup failed: ${e.message}" }
            busy = false
        }
    }
    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            msg = try { "Exported ${withContext(Dispatchers.IO) { Backup.exportCsv(ctx.applicationContext, uri) }} transactions to a spreadsheet ✓" }
            catch (e: Exception) { "Export failed: ${e.message}" }
        }
    }
    // A Money Trail backup that was picked: its text, whether it still needs a password, and the unlocked contents
    var backupText by remember { mutableStateOf<String?>(null) }
    var backupRoot by remember { mutableStateOf<org.json.JSONObject?>(null) }
    var openPw by remember { mutableStateOf("") }
    var openErr by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    var importResult by remember { mutableStateOf<String?>(null) }
    // One import entry point: the file's format is detected automatically
    var finPlan by remember { mutableStateOf<com.hisaab.app.importer.FinArt.Plan?>(null) }
    var walletPlan by remember { mutableStateOf<com.hisaab.app.importer.WalletCsv.Plan?>(null) }
    var walletCutoff by remember { mutableStateOf<Long?>(null) }
    var csvTable by remember { mutableStateOf<com.hisaab.app.importer.GenericCsv.Table?>(null) }
    fun finish(text: String) { importResult = text; importing = false }
    // Bank statement (PDF)
    var stmtUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var stmtNeedsPw by remember { mutableStateOf(false) }
    var stmtPw by remember { mutableStateOf("") }
    var stmtErr by remember { mutableStateOf<String?>(null) }
    var stmt by remember { mutableStateOf<com.hisaab.app.importer.StatementPdf.Result?>(null) }
    var stmtAccount by remember { mutableStateOf<com.hisaab.app.data.Account?>(null) }
    var stmtBusy by remember { mutableStateOf(false) }
    fun readStatement(uri: android.net.Uri, password: String?) {
        scope.launch {
            stmtBusy = true; stmtErr = null; importResult = null
            try {
                val text = com.hisaab.app.importer.StatementImporter.readText(ctx.applicationContext, uri, password)
                val r = withContext(Dispatchers.Default) { com.hisaab.app.importer.StatementPdf.parse(text) }
                stmtNeedsPw = false
                if (r.rows.isEmpty()) importResult =
                    if (text.trim().length < 80) "This PDF has no readable text. It looks like a scanned picture, which Money Trail can't read. Download the statement again from your bank's app or website instead of taking a photo or scan."
                    else "Money Trail could read the text in this PDF but couldn't recognise transaction rows in it. Its layout is new to Money Trail. Please share a copy with the developer (hide names and numbers) so support for this bank can be added."
                else {
                    stmt = r
                    stmtAccount = r.bank?.let { b -> data.accounts.firstOrNull { it.name.contains(b, true) } }
                        ?: data.accounts.firstOrNull { it.kind != "Cash" }
                }
            } catch (e: com.hisaab.app.importer.StatementImporter.NeedsPassword) { stmtNeedsPw = true; stmtPw = ""
            } catch (e: com.hisaab.app.importer.StatementImporter.WrongPassword) { stmtNeedsPw = true; stmtErr = "That password didn't open the PDF"
            } catch (e: Exception) { stmtNeedsPw = false; importResult = "Couldn't read that PDF: ${e.message}" }
            stmtBusy = false
        }
    }
    val pickStatement = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { stmtUri = uri; readStatement(uri, null) }
    }
    val pickImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            importResult = null
            try {
                val text = withContext(Dispatchers.IO) { Backup.read(ctx.applicationContext, uri) }
                val info = Backup.inspect(text)
                if (info.isBackup) {
                    openPw = ""; openErr = null
                    if (info.locked) backupText = text
                    else backupRoot = withContext(Dispatchers.Default) { Backup.open(text) }
                    return@launch
                }
                when (com.hisaab.app.importer.ImportFormat.detect(text)) {
                    com.hisaab.app.importer.ImportFormat.Kind.FINART ->
                        finPlan = withContext(Dispatchers.Default) { com.hisaab.app.importer.FinArt.plan(text) }
                    com.hisaab.app.importer.ImportFormat.Kind.WALLET -> {
                        walletPlan = withContext(Dispatchers.Default) { com.hisaab.app.importer.WalletCsv.plan(text) }
                        walletCutoff = withContext(Dispatchers.IO) { com.hisaab.app.importer.WalletImporter.overlapCutoff(ctx.applicationContext) }
                    }
                    com.hisaab.app.importer.ImportFormat.Kind.GENERIC ->
                        csvTable = withContext(Dispatchers.Default) { com.hisaab.app.importer.GenericCsv.read(text) }
                }
            } catch (e: Exception) { importResult = "Couldn't read that file: ${e.message}" }
        }
    }
    val pickTypes = arrayOf("application/json", "text/*", "text/csv", "text/comma-separated-values", "application/octet-stream", "*/*")

    if (stmtNeedsPw) AppDialog(onDismiss = { stmtNeedsPw = false }, icon = "🔑", title = "This PDF is locked",
        message = "Banks often lock statements with a password, such as your CNIC number or date of birth. Check your bank's email for the hint.",
        confirmText = "Open", confirmEnabled = stmtPw.isNotEmpty() && !stmtBusy,
        onConfirm = { stmtUri?.let { readStatement(it, stmtPw) } }) {
        PasswordField(stmtPw, { stmtPw = it; stmtErr = null }, "PDF password", error = stmtErr)
    }
    stmt?.let { r ->
        val ins = r.rows.count { !it.expense }; val outs = r.rows.size - ins
        val guessed = r.rows.count { !it.sure }
        val df = SimpleDateFormat("d MMM yyyy", Locale.getDefault())
        val from = r.rows.minOf { it.ts }; val to = r.rows.maxOf { it.ts }
        AppDialog(onDismiss = { stmt = null }, icon = "🏦", title = "Import statement",
            confirmText = "Import ${r.rows.size}", confirmEnabled = stmtAccount != null && !importing,
            onConfirm = {
                importing = true
                scope.launch {
                    val res = withContext(Dispatchers.IO) { com.hisaab.app.importer.StatementImporter.import(ctx.applicationContext, r.rows, stmtAccount?.id) }
                    stmt = null
                    finish(buildString {
                        append("✅ Added ${res.imported} transactions from the statement.")
                        if (res.toCheck > 0) append("\n${res.toCheck} are waiting in Review because the direction wasn't clear.")
                        if (res.duplicates > 0) append("\n${res.duplicates} match transactions already in Money Trail (same amount and day), so they were marked as possible duplicates. Check them in Review.")
                        if (res.already > 0) append("\n${res.already} were imported before and skipped.")
                    })
                }
            }) {
            Text("Found ${r.rows.size} transactions from ${df.format(Date(from))} to ${df.format(Date(to))}: $ins money in, $outs money out." +
                (if (r.bank != null) " Looks like a ${r.bank} statement." else ""), style = MaterialTheme.typography.bodyMedium)
            Picker("Put them in this account", stmtAccount?.name ?: "Choose…", data.accounts, { it.name }, { stmtAccount = it })
            if (guessed > 0) Text("For $guessed of them the statement doesn't make clear if money came in or went out. They'll wait in Review so you can check.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
            Text("Preview", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            r.rows.take(5).forEach { row ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(row.description.ifBlank { "Transaction" }, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(df.format(Date(row.ts)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text((if (row.expense) "−" else "+") + money(row.amountMinor), fontWeight = FontWeight.SemiBold)
                }
            }
            if (r.rows.size > 5) Text("…and ${r.rows.size - 5} more", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Nothing is saved until you tap Import. Importing the same statement twice adds nothing new.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    Scaffold(topBar = { SubScreenBar("Backup & import", onBack) }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Money Trail never uploads anything. Save a backup file to your phone, Google Drive or a USB stick, especially before uninstalling or changing phones.",
                style = MaterialTheme.typography.bodyMedium)
            GroupCard {
                Text("💾  Back up", style = MaterialTheme.typography.titleMedium)
                Text("Everything: transactions, accounts, categories, rules and settings.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(4.dp))
                if (data.attached.isNotEmpty()) SwitchRow("Include receipt photos",
                    "${data.attached.size} transactions have photos. Including them makes the file much larger.", withReceipts, { withReceipts = it })
                SwitchRow("Lock with a password", "Nobody can open the file without it. If you forget it, the backup can't be recovered.", lockIt, { lockIt = it })
                if (lockIt) {
                    PasswordField(pw, { pw = it }, "Password (at least 6 characters)")
                    PasswordField(pw2, { pw2 = it }, "Type it again",
                        error = if (pw2.isNotEmpty() && pw2 != pw) "Passwords don't match" else null)
                    Spacer(Modifier.height(8.dp))
                }
                Button(enabled = pwOk && !busy, onClick = {
                    save.launch("moneytrail-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".json")
                }, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                    if (busy) CircularProgressIndicator(Modifier.height(18.dp).width(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    else Text(if (lockIt) "Save locked backup" else "Save backup file")
                }
            }
            GroupCard {
                Text("♻️  Restore or import", style = MaterialTheme.typography.titleMedium)
                Text("Pick a Money Trail backup to restore it, or a file from another money app or a bank statement (CSV) to import. The file type is recognised automatically and nothing is saved until you confirm. Importing the same file twice never adds duplicates.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(enabled = !importing, onClick = { pickImport.launch(pickTypes) },
                    modifier = Modifier.fillMaxWidth().height(50.dp)) {
                    if (importing) CircularProgressIndicator(Modifier.height(18.dp).width(18.dp), strokeWidth = 2.dp)
                    else Text("Choose a file")
                }
            }
            GroupCard {
                Text("🏦  Bank statement (PDF)", style = MaterialTheme.typography.titleMedium)
                Text("Download a statement from your bank's app or website and pick it here. It's read on this phone only. Anything with the same amount and day as a transaction already in Money Trail, including ones you added by hand, is marked as a possible duplicate. Anything unclear waits in Review.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                FilledTonalButton(enabled = !stmtBusy, onClick = { pickStatement.launch(arrayOf("application/pdf")) },
                    modifier = Modifier.fillMaxWidth().height(50.dp)) {
                    if (stmtBusy) CircularProgressIndicator(Modifier.height(18.dp).width(18.dp), strokeWidth = 2.dp)
                    else Text("Choose a statement PDF")
                }
            }
            importResult?.let { GroupCard { Text(it, style = MaterialTheme.typography.bodyMedium) } }
            GroupCard {
                Text("📊  Spreadsheet (CSV)", style = MaterialTheme.typography.titleMedium)
                Text("A simple table for Excel, Google Sheets or another app. It's for reading, not a full backup.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { saveCsv.launch("moneytrail-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".csv") },
                    modifier = Modifier.fillMaxWidth().height(50.dp)) { Text("Export to CSV") }
            }
            GroupCard {
                Text("🗑️  Delete data", style = MaterialTheme.typography.titleMedium)
                Text("Remove what Money Trail has stored on this phone. This can't be undone, so save a backup first if you might want it back.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { typed = ""; deleting = false }, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                    Text("Delete transactions only")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { typed = ""; deleting = true }, modifier = Modifier.fillMaxWidth().height(50.dp),
                    colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                    Text("Delete everything")
                }
            }
            msg?.let { GroupCard { Text(it, style = MaterialTheme.typography.bodyMedium) } }
            if (!lockIt) Text("Tip: a backup without a password can be read by anyone who gets the file, so keep it somewhere private.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    deleting?.let { everything ->
        AppDialog(
            onDismiss = { deleting = null }, icon = "🗑️", destructive = true,
            title = if (everything) "Delete everything?" else "Delete all transactions?",
            message = if (everything)
                "This removes every transaction, account, category, rule, receipt photo and setting. Money Trail goes back to how it was when you first installed it."
            else "This removes all ${data.txns.size + data.inbox.size} transactions (including the ones waiting in Review) and their receipt photos. Your accounts, categories, rules and settings stay, and balances go back to their opening amounts.",
            confirmText = "Delete", confirmEnabled = !everything || typed.trim().equals("DELETE", true),
            onConfirm = {
                deleting = null
                scope.launch {
                    val n = try { withContext(Dispatchers.IO) { Backup.wipe(ctx.applicationContext, everything) } } catch (e: Exception) { -1 }
                    msg = if (n < 0) "Couldn't delete the data. Nothing was changed." else if (everything) "Everything was deleted." else "$n transactions deleted."
                }
            },
        ) {
            OutlinedButton(onClick = { save.launch("moneytrail-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".json") },
                modifier = Modifier.fillMaxWidth()) { Text("Save a backup first") }
            if (everything) OutlinedTextField(typed, { typed = it }, label = { Text("Type DELETE to confirm") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
    }

    backupText?.let { text ->
        AppDialog(
            onDismiss = { backupText = null }, icon = "🔒", title = "Locked backup",
            message = "Enter the password this backup was saved with.",
            confirmText = "Unlock", confirmEnabled = openPw.isNotEmpty(),
            onConfirm = {
                scope.launch {
                    try {
                        backupRoot = withContext(Dispatchers.Default) { Backup.open(text, openPw) }
                        backupText = null
                    } catch (e: Backup.WrongPassword) { openErr = "Wrong password. Try again." }
                    catch (e: Exception) { openErr = "Couldn't open it: ${e.message}" }
                }
            },
        ) { PasswordField(openPw, { openPw = it; openErr = null }, "Password", error = openErr) }
    }

    backupRoot?.let { root ->
        RestoreChoice(root, onDismiss = { backupRoot = null }) { merge ->
            backupRoot = null; importing = true
            scope.launch {
                finish(try {
                    val r = withContext(Dispatchers.IO) { Backup.restore(ctx.applicationContext, root, merge) }
                    if (merge) "✅ Added ${r.added} transactions from the backup." + (if (r.skipped > 0) "\n${r.skipped} were already here." else "")
                    else "✅ Restored ${r.added} transactions. Everything now matches the backup."
                } catch (e: Exception) { "Restore failed: ${e.message}" })
            }
        }
    }

    finPlan?.let { plan ->
        val fromSms = plan.rows.count { it.fromSms }
        val df = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault())
        AppDialog(
            onDismiss = { finPlan = null }, icon = "📥", title = "Import transactions",
            message = "${plan.rows.size} transactions · ${df.format(java.util.Date(plan.rows.first().ts))} – ${df.format(java.util.Date(plan.rows.last().ts))}\n" +
                "$fromSms came from bank messages · ${plan.rows.size - fromSms} were entered by hand\n" +
                "${plan.accounts.size} accounts · ${plan.categories.size} categories · ${plan.rules.size} merchant rules",
            confirmText = "Import",
            onConfirm = {
                finPlan = null; importing = true
                scope.launch {
                    finish(try {
                        val r = withContext(Dispatchers.IO) { com.hisaab.app.importer.FinArtImporter.import(ctx.applicationContext, plan) }
                        buildString {
                            append("✅ Imported ${r.imported} transactions.\n")
                            if (r.alreadyImported > 0) append("${r.alreadyImported} were already in Money Trail.\n")
                            if (r.matchedCaptured > 0) append("${r.matchedCaptured} skipped: the same bank message was already read.\n")
                            if (r.doublesRemoved > 0) append("${r.doublesRemoved} double entries cleaned up.\n")
                            append("New: ${r.accountsCreated} accounts, ${r.categoriesCreated} categories, ${r.rulesCreated} rules.")
                            if (r.skipped.isNotEmpty()) append("\n\nLeft out on purpose:\n" + r.skipped.entries.joinToString("\n") { "• ${it.value} ${it.key}" })
                        }
                    } catch (e: Exception) { "Import failed: ${e.message}" })
                }
            },
        ) {
            if (plan.skipped.isNotEmpty()) Text("Left out on purpose: " + plan.skipped.entries.joinToString { "${it.value} ${it.key}" },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    walletPlan?.let { plan ->
        WalletPreview(plan, walletCutoff, data, onDismiss = { walletPlan = null }) { map ->
            walletPlan = null; importing = true
            scope.launch {
                finish(try {
                    val r = withContext(Dispatchers.IO) { com.hisaab.app.importer.WalletImporter.import(ctx.applicationContext, plan, map) }
                    buildString {
                        append("✅ Imported ${r.imported} transactions.\n")
                        append("${r.mirrorsIgnored} balancing incomes ignored.\n")
                        if (r.already > 0) append("${r.already} were already in Money Trail.\n")
                        if (r.skippedOverlap > 0) append("${r.skippedOverlap} skipped: that period is already covered by an earlier import.\n")
                        if (r.duplicates > 0) append("${r.duplicates} match bank messages you already have, so they're in Review → Duplicates.\n")
                        append("New: ${r.accountsCreated} accounts, ${r.categoriesCreated} categories.")
                    }
                } catch (e: Exception) { "Import failed: ${e.message}" })
            }
        }
    }

    csvTable?.let { table ->
        CsvPreview(table, data, onDismiss = { csvTable = null }) { rows, acc ->
            csvTable = null; importing = true
            scope.launch {
                finish(try {
                    val r = withContext(Dispatchers.IO) { com.hisaab.app.importer.GenericImporter.import(ctx.applicationContext, rows, acc) }
                    buildString {
                        append("✅ Imported ${r.imported} transactions.\n")
                        if (r.already > 0) append("${r.already} were already in Money Trail.\n")
                        if (r.duplicates > 0) append("${r.duplicates} match bank messages you already have, so they're in Review → Duplicates.\n")
                        append("New: ${r.accountsCreated} accounts, ${r.categoriesCreated} categories.")
                    }
                } catch (e: Exception) { "Import failed: ${e.message}" })
            }
        }
    }

}

@Composable
fun PasswordField(value: String, onChange: (String) -> Unit, label: String, error: String? = null) {
    var show by remember { mutableStateOf(false) }
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, isError = error != null,
        supportingText = error?.let { { Text(it) } },
        visualTransformation = if (show) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = { TextButton(onClick = { show = !show }) { Text(if (show) "Hide" else "Show") } },
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
}

/** Merge or replace, with a short summary of what's in the backup. */
@Composable
fun RestoreChoice(root: org.json.JSONObject, onDismiss: () -> Unit, onPick: (merge: Boolean) -> Unit) {
    var merge by remember { mutableStateOf(true) }
    val n = root.optJSONArray("txns")?.length() ?: 0
    val accounts = root.optJSONArray("accounts")?.length() ?: 0
    val at = root.optLong("exportedAt", 0).takeIf { it > 0 }?.let { SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(Date(it)) }
    AppDialog(
        onDismiss = onDismiss, icon = "♻️", title = "Restore backup",
        message = "$n transactions · $accounts accounts" + (at?.let { "\nSaved $it" } ?: ""),
        confirmText = if (merge) "Merge" else "Replace", destructive = !merge,
        onConfirm = { onPick(merge) },
    ) {
        OptionCard(merge, "Merge", "Add only what's missing. Nothing already in Money Trail is changed or removed. Best when moving to a new phone that has already read some messages.") { merge = true }
        Spacer(Modifier.height(8.dp))
        OptionCard(!merge, "Replace", "Delete everything here and put the backup in its place, settings included.") { merge = false }
    }
}

@Composable
private fun OptionCard(selected: Boolean, title: String, sub: String, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    androidx.compose.material3.Surface(onClick = onClick, shape = MaterialTheme.shapes.large,
        color = if (selected) c.primaryContainer else c.surfaceContainerHigh,
        border = if (selected) androidx.compose.foundation.BorderStroke(2.dp, c.primary) else null,
        modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            RadioButton(selected, onClick)
            Column(Modifier.padding(start = 4.dp, top = 10.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
            }
        }
    }
}

// ---------------- About ----------------

@Composable
fun AboutScreen(onBack: () -> Unit) {
    Scaffold(topBar = { SubScreenBar("About", onBack) }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Money Trail", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Version ${com.hisaab.app.BuildConfigInfo.version}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("A private expense tracker. Bank SMS and app alerts are read on this phone, stored in an encrypted database, and never leave the device. The app has no internet permission at all.")
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = { Settings.resetTips() }, modifier = Modifier.fillMaxWidth().height(50.dp)) { Text("Show the welcome tour and tips again") }
            OutlinedButton(onClick = { Settings.updateOnboarded(false) }, modifier = Modifier.fillMaxWidth().height(50.dp)) { Text("Run the setup again") }
        }
    }
}


// ---------------- Transfers ----------------

@Composable
fun TransfersScreen(data: AppData, dao: HisaabDao, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var candidates by remember { mutableStateOf<List<Pair<com.hisaab.app.data.Txn, com.hisaab.app.data.Txn>>?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    val transfers = data.txns.filter { it.type == "TRANSFER" }

    Scaffold(topBar = { SubScreenBar("Transfer matching", onBack) }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                GroupCard {
                    Text("How transfers work", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text("Moving money between your own accounts isn't spending, so transfers only move balances. If “Count only withdrawals as income” is on, money moved into Cash counts as income.\n\n" +
                        "• Bank → wallet: when a debit and a credit for the same amount arrive within 30 minutes from different accounts, Money Trail merges them into one transfer.\n" +
                        "• ATM withdrawals become a transfer from your bank into Cash.\n" +
                        "• Sending to your own name: in Review, mark it as a transfer and tick Remember; future ones are detected automatically.",
                        style = MaterialTheme.typography.bodyMedium)
                }
            }
            item {
                Button(onClick = {
                    scope.launch { candidates = Ingest.findTransferCandidates(ctx.applicationContext); msg = null }
                }, modifier = Modifier.fillMaxWidth()) { Text("Scan history for transfers") }
                msg?.let { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
            }
            candidates?.let { list ->
                item {
                    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (list.isEmpty()) "No likely transfers found" else "${list.size} likely transfers",
                            style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (list.size > 1) TextButton(onClick = {
                            scope.launch {
                                list.forEach { (d, c) -> Ingest.merge(ctx.applicationContext, d, c) }
                                msg = "Merged ${list.size} transfers"; candidates = emptyList()
                            }
                        }) { Text("Merge all") }
                    }
                }
                items(list, key = { it.first.id }) { (d, c) ->
                    GroupCard {
                        Text(money(d.amountMinor), style = MaterialTheme.typography.titleMedium)
                        Text("Out of ${data.accountName(d.accountId) ?: d.sourceLabel} · ${dateTimeLabel(d.timestamp)}",
                            style = MaterialTheme.typography.bodySmall)
                        Text("Into ${data.accountName(c.accountId) ?: c.sourceLabel} · ${dateTimeLabel(c.timestamp)}",
                            style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                        androidx.compose.foundation.layout.Row {
                            FilledTonalButton(onClick = {
                                scope.launch { Ingest.merge(ctx.applicationContext, d, c); candidates = candidates?.filterNot { it.first.id == d.id } }
                            }) { Text("Merge as transfer") }
                            Spacer(Modifier.width(8.dp))
                            TextButton(onClick = { candidates = candidates?.filterNot { it.first.id == d.id } }) { Text("Not a transfer") }
                        }
                    }
                }
            }
            if (transfers.isNotEmpty()) {
                item { SectionLabel("Recent transfers") }
                items(transfers.take(30), key = { "t" + it.id }) { t ->
                    ListItem(
                        headlineContent = { Text(data.accountLabel(t) ?: "Transfer") },
                        supportingContent = { Text(dateTimeLabel(t.timestamp)) },
                        trailingContent = { Text(money(t.amountMinor), fontWeight = FontWeight.SemiBold) },
                    )
                }
            }
        }
    }
}


@Composable
private fun WalletPreview(
    plan: com.hisaab.app.importer.WalletCsv.Plan, cutoff: Long?, data: AppData,
    onDismiss: () -> Unit, onConfirm: (Map<String, String>) -> Unit,
) {
    val df = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault())
    val defaults = com.hisaab.app.importer.WalletCsv.DEFAULT_MAP
    var map by remember { mutableStateOf(plan.categoryCounts.keys.associateWith { defaults[it] ?: it }) }
    val targets = (data.categories.filter { !it.isIncome }.map { it.name } + map.values).distinct().sorted()
    val skipped = cutoff?.let { c -> plan.rows.count { it.ts >= c } } ?: 0
    AppDialog(
        onDismiss = onDismiss, icon = "👛",
        title = "Import transactions",
        message = "${plan.first?.let { df.format(java.util.Date(it)) }} – ${plan.last?.let { df.format(java.util.Date(it)) }}\n" +
            "${plan.rows.count { it.expense }} expenses · ${plan.rows.count { !it.expense }} incomes · ${plan.mirrorsIgnored} balancing incomes ignored" +
            (if (skipped > 0) "\n$skipped from ${cutoff?.let { df.format(java.util.Date(it)) }} onward skipped (already covered by an earlier import)" else ""),
        confirmText = "Import",
        onConfirm = { onConfirm(map) },
    ) {
        Text("Accounts", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        plan.accounts.entries.sortedByDescending { it.value }.forEach { (w, n) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(w, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text("→ ${com.hisaab.app.importer.WalletCsv.accountName(w)} · $n", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text("Categories · tap to change", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        plan.categoryCounts.entries.sortedByDescending { it.value }.forEach { (w, n) ->
            var open by remember { mutableStateOf(false) }
            val target = map[w] ?: w
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(w, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                    Text("$n entries", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                androidx.compose.foundation.layout.Box {
                    androidx.compose.material3.FilterChip(selected = true, onClick = { open = true },
                        label = { Text("${data.catMap[target]?.emoji ?: "🆕"} $target", maxLines = 1) })
                    androidx.compose.material3.DropdownMenu(open, { open = false }) {
                        targets.forEach { t ->
                            androidx.compose.material3.DropdownMenuItem(text = { Text("${data.catMap[t]?.emoji ?: "🆕"}  $t") },
                                onClick = { map = map + (w to t); open = false })
                        }
                        if (w !in targets) androidx.compose.material3.DropdownMenuItem(text = { Text("🆕  Keep as “$w”") },
                            onClick = { map = map + (w to w); open = false })
                    }
                }
            }
        }
        Text("🆕 = a new category will be created.", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}


/** Column picker + preview for any other CSV. */
@Composable
private fun CsvPreview(
    table: com.hisaab.app.importer.GenericCsv.Table, data: AppData,
    onDismiss: () -> Unit, onConfirm: (List<com.hisaab.app.importer.GenericCsv.Row>, Long?) -> Unit,
) {
    val G = com.hisaab.app.importer.GenericCsv
    var m by remember { mutableStateOf(G.guess(table)) }
    var acc by remember { mutableStateOf<Long?>(data.cashId) }
    val parsed = remember(m) { runCatching { G.parse(table, m) } }
    val rows = parsed.getOrNull().orEmpty()
    val df = java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault())
    val cols = listOf<Int?>(null) + table.header.indices
    fun colName(i: Int?) = i?.let { table.header.getOrNull(it)?.ifBlank { "Column ${it + 1}" } } ?: "—"
    @Composable fun pick(label: String, value: Int?, allowNone: Boolean, set: (Int?) -> Unit) {
        Picker(label, colName(value), if (allowNone) cols else table.header.indices.toList(), { colName(it) }, { set(it) })
    }
    AppDialog(
        onDismiss = onDismiss, icon = "📄", title = "Import transactions",
        message = if (rows.isEmpty()) parsed.exceptionOrNull()?.message ?: "Match the columns below so transactions can be read."
            else "${rows.size} transactions · ${df.format(java.util.Date(rows.first().ts))} – ${df.format(java.util.Date(rows.last().ts))}\n" +
                "${rows.count { it.expense }} spent · ${rows.count { !it.expense }} received",
        confirmText = "Import", confirmEnabled = rows.isNotEmpty(),
        onConfirm = { onConfirm(rows, acc) },
    ) {
        Text("Columns", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        pick("Date", m.date, false) { m = m.copy(date = it ?: 0) }
        if (m.debit != null || m.credit != null) {
            pick("Money out (debit)", m.debit, true) { m = m.copy(debit = it) }
            pick("Money in (credit)", m.credit, true) { m = m.copy(credit = it) }
            TextButton(onClick = { m = m.copy(amount = m.debit ?: 0, debit = null, credit = null) }) { Text("Use a single amount column instead") }
        } else {
            pick("Amount (negative = spent)", m.amount, false) { m = m.copy(amount = it) }
            pick("Type (optional)", m.type, true) { m = m.copy(type = it) }
            TextButton(onClick = { m = m.copy(amount = null, debit = m.amount ?: 0, credit = null) }) { Text("Use separate debit / credit columns") }
        }
        pick("Description (optional)", m.note, true) { m = m.copy(note = it) }
        pick("Category (optional)", m.category, true) { m = m.copy(category = it) }
        pick("Account (optional)", m.account, true) { m = m.copy(account = it) }
        if (m.account == null) Picker("Put everything in", data.accountName(acc) ?: "No account",
            listOf<Long?>(null) + data.accounts.map { it.id }, { data.accountName(it) ?: "No account" }, { acc = it })
        if (rows.isNotEmpty()) {
            Text("Preview", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            rows.takeLast(3).reversed().forEach { r ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.note ?: r.category ?: "—", style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        Text(df.format(java.util.Date(r.ts)), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text((if (r.expense) "−" else "+") + money(r.amountMinor), fontWeight = FontWeight.SemiBold,
                        color = if (r.expense) MaterialTheme.colorScheme.error else IncomeColor)
                }
            }
        }
    }
}
