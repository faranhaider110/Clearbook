package com.hisaab.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.luminance
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import com.hisaab.app.data.Account
import com.hisaab.app.data.AppDb
import com.hisaab.app.data.Category
import com.hisaab.app.data.HisaabDao
import com.hisaab.app.data.Rule
import com.hisaab.app.data.Source
import com.hisaab.app.data.Txn

enum class Tab(val label: String) { Overview("Overview"), Activity("Transactions"), Review("Review"), Insights("Insights"), Settings("Settings") }

enum class Sub { Accounts, Categories, Rules, Transfers, Capture, Appearance, Currency, Backup, About }

class AppData(
    val txns: List<Txn>,
    val inbox: List<Txn>,
    val reviewed: List<Txn>,
    val accounts: List<Account>,
    val categories: List<Category>,
    val rules: List<Rule>,
    val sources: List<Source>,
    /** Transactions that have at least one receipt photo. */
    val attached: Set<Long> = emptySet(),
) {
    val catMap = categories.associateBy { it.name }
    val accMap = accounts.associateBy { it.id }
    fun accountName(id: Long?) = id?.let { accMap[it]?.name }
    init {
        Books.cashIds = accounts.filter { it.kind == "Cash" }.map { it.id }.toSet()
        Books.nonIncome = accounts.filter { !it.countsIncome && it.kind != "Cash" }.associate { it.id to it.name }
        Books.names = accounts.associate { it.id to it.name }
        Books.excludedCats = categories.filter { it.excluded }.map { it.name }.toSet()
    }
    val cashId: Long? = accounts.firstOrNull { it.kind == "Cash" }?.id ?: accounts.firstOrNull()?.id
    /** Balance of [a]. With [from]/[to] only that window of transactions counts; [opening] = false leaves out the opening balance. */
    fun balance(a: Account, from: Long = Long.MIN_VALUE, to: Long = Long.MAX_VALUE, opening: Boolean = true) =
        (if (opening) a.openingMinor else 0L) + txns.filter { it.timestamp >= from && it.timestamp < to }.sumOf {
        when {
            // A withdrawal leaves the bank; it lands in Cash unless you count withdrawals as spent
            it.type == "INCOME" && it.category == com.hisaab.app.data.WITHDRAWAL ->
                (if (it.accountId == a.id) -it.amountMinor else 0L) +
                    (if (a.id == cashId && com.hisaab.app.data.Settings.withdrawalModeAt(it.timestamp) != "EXPENSE") it.amountMinor else 0L)
            it.type == "INCOME" && it.accountId == a.id -> it.amountMinor
            it.type == "EXPENSE" && it.accountId == a.id -> -it.amountMinor
            it.type == "TRANSFER" && it.accountId == a.id -> -it.amountMinor
            it.type == "TRANSFER" && it.toAccountId == a.id -> it.amountMinor
            else -> 0L
        }
    }
    /** "HBL → Cash" for transfers, otherwise the account name. */
    fun accountLabel(t: Txn): String? =
        if (t.type == "INCOME" && t.category == com.hisaab.app.data.WITHDRAWAL)
            (if (com.hisaab.app.data.Settings.withdrawalModeAt(t.timestamp) == "EXPENSE") "${accountName(t.accountId) ?: "Bank"} · ATM" else "${accountName(t.accountId) ?: "Bank"} → Cash")
        else if (t.type == "TRANSFER") "${accountName(t.accountId) ?: if (t.merchant == "Credit card payment") "Bank" else "?"} → ${accountName(t.toAccountId) ?: if (t.merchant == "Credit card payment") "Card" else "?"}"
        else accountName(t.accountId)
}

@Composable
fun rememberAppData(dao: HisaabDao): AppData {
    val f1 = remember { dao.confirmed() }; val f2 = remember { dao.inbox() }; val f3 = remember { dao.reviewed() }
    val f4 = remember { dao.accounts() }; val f5 = remember { dao.categories() }; val f6 = remember { dao.rules() }
    val f7 = remember { dao.sources() }; val f8 = remember { dao.attachedTxnIds() }
    val txns by f1.collectAsState(emptyList()); val inbox by f2.collectAsState(emptyList())
    val reviewed by f3.collectAsState(emptyList()); val accounts by f4.collectAsState(emptyList())
    val cats by f5.collectAsState(emptyList()); val rules by f6.collectAsState(emptyList())
    val sources by f7.collectAsState(emptyList()); val attached by f8.collectAsState(emptyList())
    return AppData(txns, inbox, reviewed, accounts, cats, rules, sources, attached.toSet())
}

/** A request to open Transactions with a pre-set filter (from a chart, wheel, list or merchant). */
data class OpenFilter(
    val categories: Set<String> = emptySet(),
    val range: Pair<Long, Long>? = null,
    val rangeLabel: String? = null,
    val query: String = "",
    val countedOnly: Boolean = false,
    val nonce: Long = System.nanoTime(),
)

class Perms(val notifEnabled: Boolean, val smsGranted: Boolean, val refresh: () -> Unit)

@Composable
fun HisaabRoot(perms: Perms) {
    val ctx = LocalContext.current
    val dao = remember { AppDb.get(ctx.applicationContext).dao() }
    val data = rememberAppData(dao)
    var tab by rememberSaveable { mutableStateOf(Tab.Overview) }
    var sub by rememberSaveable { mutableStateOf<Sub?>(null) }
    var editing by remember { mutableStateOf<Txn?>(null) }
    var adding by remember { mutableStateOf(false) }
    var openFilter by remember { mutableStateOf<OpenFilter?>(null) }
    // Overview → Details opens Insights on the month being viewed (month offset, nonce)
    var insightsOpen by remember { mutableStateOf<Pair<Int, Long>?>(null) }
    // When a chart or category jumps you to Transactions, Back takes you to where you came from
    var cameFrom by rememberSaveable { mutableStateOf<Tab?>(null) }
    val showTxns: (OpenFilter) -> Unit = { f ->
        openFilter = f
        if (tab != Tab.Activity) cameFrom = tab
        tab = Tab.Activity
    }
    // Keeps each tab's own state (selected month, period, scroll position) while you visit other tabs
    val tabStates = androidx.compose.runtime.saveable.rememberSaveableStateHolder()

    // Read straight from settings, so "Delete everything" sends you back to the first-run screens
    if (!com.hisaab.app.data.Settings.onboarded) { OnboardingScreen(perms) { sub = null; tab = Tab.Overview }; return }
    if (!com.hisaab.app.data.Settings.tourDone) { WelcomeTour { sub = null; tab = Tab.Overview }; return }

    BackHandler(enabled = sub != null) { sub = null }
    BackHandler(enabled = sub == null && tab != Tab.Overview) {
        val back = cameFrom.takeIf { tab == Tab.Activity }
        cameFrom = null
        tab = back ?: Tab.Overview
    }

    AnimatedContent(
        targetState = sub, label = "sub",
        transitionSpec = {
            if (targetState != null) (slideInHorizontally { it / 3 } + fadeIn()) togetherWith fadeOut()
            else fadeIn() togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
        },
    ) { s ->
    if (s != null) GradientScreen {
        val back = { sub = null }
        when (s) {
            Sub.Accounts -> AccountsScreen(data, dao, back)
            Sub.Categories -> CategoriesScreen(data, dao, back)
            Sub.Rules -> RulesScreen(data, dao, back)
            Sub.Transfers -> TransfersScreen(data, dao, back)
            Sub.Capture -> CaptureScreen(data, dao, perms, back)
            Sub.Appearance -> AppearanceScreen(back)
            Sub.Currency -> CurrencyScreen(back)
            Sub.Backup -> BackupScreen(data, back)
            Sub.About -> AboutScreen(back)
        }
    } else {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                BottomNav(tab, data.inbox.size) { cameFrom = null; tab = it }
            },
        ) { pad ->
            AnimatedContent(
                targetState = tab, label = "tab", modifier = Modifier.fillMaxSize().padding(pad),
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
            ) { current ->
                tabStates.SaveableStateProvider(current.name) {
                when (current) {
                    Tab.Overview -> OverviewScreen(
                        data, perms,
                        onAdd = { adding = true }, onEdit = { editing = it },
                        goTab = { cameFrom = null; tab = it }, goSub = { sub = it }, showTxns = showTxns,
                        goInsights = { off -> insightsOpen = off to System.nanoTime(); cameFrom = null; tab = Tab.Insights },
                    )
                    Tab.Activity -> ActivityScreen(data, dao, onAdd = { adding = true }, onEdit = { editing = it },
                        openFilter = openFilter, onFilterUsed = { openFilter = null })
                    Tab.Review -> ReviewScreen(data, dao, goCapture = { sub = Sub.Capture }, onEdit = { editing = it })
                    Tab.Insights -> InsightsScreen(data, showTxns, openMonth = insightsOpen, onOpened = { insightsOpen = null })
                    Tab.Settings -> SettingsScreen(data) { sub = it }
                }
                }
            }
        }
    }
    }

    if (adding) TxnEditor(null, data, dao) { adding = false }
    editing?.let { t -> TxnEditor(t, data, dao) { editing = null } }
}

/** The bottom tab bar: coloured outline icons, the selected tab filled with a tinted pill. */
@Composable
fun BottomNav(tab: Tab, inboxCount: Int, onTab: (Tab) -> Unit) {
    // On very narrow screens or with large system text, "Transactions" can't fit under its icon,
    // so that one tab is labelled "History" (decided once for the whole bar, so it never flips between taps).
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val narrow = cfg.screenWidthDp / cfg.fontScale < 340f
    Column {
        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp) {
            Tab.entries.forEach { t ->
                val on = tab == t
                val tc = tabColor(t, MaterialTheme.colorScheme.background.luminance() < 0.5f)
                val scale by androidx.compose.animation.core.animateFloatAsState(
                    if (on) 1.08f else 1f, androidx.compose.animation.core.spring(dampingRatio = 0.5f), label = "navIcon")
                NavigationBarItem(
                    selected = on,
                    onClick = { onTab(t) },
                    label = { FitText(if (t == Tab.Activity && narrow) "History" else t.label, minScale = 0.7f,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp,
                            fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Medium)) },
                    icon = {
                        val ic = @Composable {
                            Icon(iconFor(t, on), t.label, Modifier.size(24.dp).graphicsLayer { scaleX = scale; scaleY = scale },
                                tint = if (on) tc else tc.copy(alpha = 0.72f))
                        }
                        if (t == Tab.Review && inboxCount > 0) {
                            BadgedBox(badge = {
                                Badge(containerColor = MaterialTheme.colorScheme.error) {
                                    Text(if (inboxCount > 99) "99+" else inboxCount.toString())
                                }
                            }) { ic() }
                        } else ic()
                    },
                    colors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                        indicatorColor = tc.copy(alpha = 0.16f),
                        selectedIconColor = tc,
                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
            }
        }
    }
}

/** Each tab has its own calm accent (deeper shades in light mode so they stay readable). */
private fun tabColor(t: Tab, dark: Boolean): androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color(
    when (t) {
        Tab.Overview -> if (dark) 0xFF3CC795 else 0xFF0E8A62      // emerald, the Money Trail colour
        Tab.Activity -> if (dark) 0xFF6AA4F2 else 0xFF2462C4      // blue
        Tab.Review -> if (dark) 0xFFF0B455 else 0xFFB4741A        // amber
        Tab.Insights -> if (dark) 0xFFA990F7 else 0xFF6A4CCB      // violet
        Tab.Settings -> if (dark) 0xFF9AA8BA else 0xFF56637A      // slate
    }
)

private fun iconFor(t: Tab, on: Boolean): ImageVector = when (t) {
    Tab.Overview -> if (on) NavIcons.overview else NavIcons.overviewLine
    Tab.Activity -> if (on) NavIcons.txns else NavIcons.txnsLine
    Tab.Review -> if (on) NavIcons.review else NavIcons.reviewLine
    Tab.Insights -> if (on) NavIcons.insights else NavIcons.insightsLine
    Tab.Settings -> if (on) Icons.Filled.Settings else Icons.Outlined.Settings
}
