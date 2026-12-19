@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.hisaab.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.room.withTransaction
import androidx.compose.ui.platform.LocalContext
import com.hisaab.app.data.AppDb
import com.hisaab.app.data.Category
import com.hisaab.app.data.HisaabDao
import kotlinx.coroutines.launch

private val ICONS = listOf(
    "🛒", "🍽️", "🍔", "☕", "🥦", "🍗", "🍰", "⛽", "🚗", "🚕", "✈️", "🏠", "💡", "📱", "💻", "🎮",
    "🎬", "🛍️", "👕", "💈", "💊", "🏥", "🎓", "📚", "🧸", "👪", "🎁", "🤲", "🕌", "💼", "🏢", "🔧",
    "🐾", "🏋️", "⚽", "🧾", "💳", "🏦", "💰", "📈", "🔁", "📦", "🏷️", "🧹", "🌱", "🚌", "🍼", "💍",
)
private val COLORS = listOf(
    0xFFE76F51, 0xFFF4A261, 0xFFE9C46A, 0xFFC9B458, 0xFF6BCB77, 0xFF3FA66B, 0xFF2A9D8F, 0xFF00A6A6, 0xFF22B5D8,
    0xFF4D96FF, 0xFF5C6BC0, 0xFF8E7DBE, 0xFFA66CDB, 0xFFD65DB1, 0xFFE5677A, 0xFFB5838D, 0xFF9C6644, 0xFF7F8C8D,
)

@Composable
fun CategoriesScreen(data: AppData, dao: HisaabDao, onBack: () -> Unit) {
    var tab by remember { mutableStateOf(false) }   // false = spending, true = income
    var editing by remember { mutableStateOf<Category?>(null) }
    var adding by remember { mutableStateOf(false) }
    val month = data.txns.inRange(Period.THIS_MONTH.range())
    val list = data.categories.filter { it.isIncome == tab }
        .sortedByDescending { c -> month.filter { it.category == c.name }.sumOf { it.amountMinor } }

    Scaffold(
        topBar = { SubScreenBar("Categories", onBack) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = { adding = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New category") })
        },
    ) { pad ->
        LazyVerticalGrid(
            GridCells.Fixed(2), Modifier.padding(pad),
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 100.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(span = { GridItemSpan(2) }) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(false to "Spending · ${data.categories.count { !it.isIncome }}", true to "Income · ${data.categories.count { it.isIncome }}")
                        .forEachIndexed { i, (k, l) ->
                            SegmentedButton(tab == k, { tab = k }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(l) }
                        }
                }
            }
            items(list, key = { it.name }) { c ->
                val tint = Color(c.color)
                val count = data.txns.count { it.category == c.name }
                val spent = month.filter { it.category == c.name }.sumOf { it.amountMinor }
                Surface(
                    onClick = { editing = c }, shape = RoundedCornerShape(20.dp),
                    color = tint.copy(alpha = 0.10f), border = BorderStroke(1.dp, tint.copy(alpha = 0.25f)),
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(tint.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center) { Text(c.emoji, style = MaterialTheme.typography.titleLarge) }
                        Spacer(Modifier.height(12.dp))
                        Text(c.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (c.excluded) "$count · not counted" else "$count transactions", style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Text(if (spent > 0) "${money(spent)} this month" else "Nothing this month",
                            style = MaterialTheme.typography.labelMedium, color = if (spent > 0) tint else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
        }
    }
    if (adding) CategoryEditor(null, tab, data, dao) { adding = false }
    editing?.let { CategoryEditor(it, it.isIncome, data, dao) { editing = null } }
}

@Composable
private fun CategoryEditor(c: Category?, incomeDefault: Boolean, data: AppData, dao: HisaabDao, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(c?.name ?: "") }
    var emoji by remember { mutableStateOf(c?.emoji ?: "🏷️") }
    var color by remember { mutableStateOf(c?.color ?: COLORS[4]) }
    var income by remember { mutableStateOf(c?.isIncome ?: incomeDefault) }
    var excluded by remember { mutableStateOf(c?.excluded ?: false) }
    var deleting by remember { mutableStateOf(false) }
    val clash = data.categories.any { it.name.equals(name.trim(), true) && it.name != c?.name }
    val used = c?.let { cat -> data.txns.count { it.category == cat.name } } ?: 0

    if (!deleting) AppDialog(
        onDismiss = onClose,
        icon = emoji,
        title = if (c == null) "New category" else "Edit category",
        confirmText = "Save",
        confirmEnabled = name.isNotBlank() && !clash,
        onConfirm = {
            val newName = name.trim()
            scope.launch {
                val db = AppDb.get(ctx)
                db.withTransaction {
                    val d = db.dao()
                    d.upsertCategory(Category(newName, emoji, color, income, excluded))
                    if (c != null && c.name != newName) {
                        d.renameTxnCategory(c.name, newName); d.renameRuleCategory(c.name, newName); d.deleteCategory(c.name)
                    }
                }
                onClose()
            }
        },
    ) {
        OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.medium, isError = clash,
            supportingText = {
                Text(if (clash) "A category with this name already exists"
                else if (c != null && used > 0 && name.trim() != c.name) "Renaming updates $used transactions and their rules" else "")
            })
        Text("Icon", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        IconPicker(emoji, Color(color)) { emoji = it }
        Text("Colour", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            COLORS.forEach { col ->
                Box(Modifier.size(32.dp).clip(CircleShape).background(Color(col)).clickable { color = col },
                    contentAlignment = Alignment.Center) {
                    if (col == color) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf(false to "Spending", true to "Income").forEachIndexed { i, (k, l) ->
                SegmentedButton(income == k, { income = k }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(l) }
            }
        }
        SwitchRow("Don't count in totals",
            "For things like loans, reimbursements or money you pass on. Entries in this category are shown dimmed and left out of income, spending and charts.",
            excluded, { excluded = it })
        if (c != null) TextButton(onClick = { deleting = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Delete category", color = MaterialTheme.colorScheme.error)
        }
    }

    if (deleting && c != null) {
        val others = data.categories.filter { it.name != c.name && it.isIncome == c.isIncome }
        var moveTo by remember { mutableStateOf(others.firstOrNull { it.name == "Other" } ?: others.firstOrNull()) }
        AppDialog(
            onDismiss = { deleting = false },
            icon = "🗑️", destructive = true,
            title = "Delete ${c.name}?",
            message = if (used > 0) "$used transactions use this category. Choose where to move them." else "No transactions use this category.",
            confirmText = "Delete",
            confirmEnabled = used == 0 || moveTo != null,
            onConfirm = {
                scope.launch {
                    moveTo?.let { if (used > 0) { dao.renameTxnCategory(c.name, it.name); dao.renameRuleCategory(c.name, it.name) } }
                    dao.deleteCategory(c.name); onClose()
                }
            },
        ) {
            if (used > 0) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                others.forEach { o -> ChoiceChip(moveTo?.name == o.name, "${o.emoji} ${o.name}") { moveTo = o } }
            }
        }
    }
}
