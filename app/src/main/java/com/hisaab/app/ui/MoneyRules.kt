package com.hisaab.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hisaab.app.data.Settings

/** The three ways to count a cash withdrawal, explained in one line each. */
val WITHDRAWAL_MODES = listOf(
    Triple("EXPENSE", "💸  As spending", "Money taken out of the bank is spent. All other money coming in is income. Simplest; best if you don't log cash purchases."),
    Triple("CASH", "👛  Moved to Cash", "Your money just moves from the bank into your Cash wallet. Best if you log what you spend in cash."),
    Triple("INCOME", "🏧  As income", "Cash you take out counts as income, on top of the income accounts you chose. For people who budget from cash."),
)

fun withdrawalSummary(data: AppData? = null, mode: String = Settings.withdrawalMode): String {
    val passThrough = data?.accounts?.count { it.kind != "Cash" && !it.countsIncome } ?: 0
    val income = if (passThrough > 0) "Income: ${data!!.accounts.count { it.kind != "Cash" && it.countsIncome }} income accounts" else "Income: all money in"
    return when (mode) {
        "INCOME" -> "$income · withdrawals count as income"
        "CASH" -> "$income · withdrawals move to Cash"
        else -> "$income · withdrawals are spending"
    }
}

/** Selectable cards for the cash-withdrawal rule. */
@Composable
fun WithdrawalChoice(selected: String = Settings.withdrawalMode, onPick: (String) -> Unit = { Settings.updateWithdrawalMode(it) }) {
    val cs = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        WITHDRAWAL_MODES.forEach { (k, title, desc) ->
            val on = selected == k
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(if (on) cs.primary.copy(alpha = 0.14f) else Color.Transparent)
                .border(if (on) 2.dp else 1.dp, if (on) cs.primary else cs.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                .clickable { onPick(k) }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(on, { onPick(k) })
                Spacer(Modifier.width(6.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                    Text(desc, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
            }
        }
        Text("Every other debit is spending. Money moved between your own accounts is never counted.",
            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
    }
}

/** Asked after a rule is changed: apply it to every transaction, or only from today on. */
@Composable
fun ApplyScopeDialog(what: String, onAll: () -> Unit, onFromToday: () -> Unit, onCancel: () -> Unit) {
    com.hisaab.app.ui.AppDialog(onDismiss = onCancel, icon = "🗓️", title = "Apply this change to…",
        confirmText = "All transactions", onConfirm = onAll, dismissText = "Only from today",
        message = "$what\n\nAll transactions re-counts your whole history with the new rule. Only from today keeps older transactions as they were counted.",
        onDismissButton = onFromToday)
}
