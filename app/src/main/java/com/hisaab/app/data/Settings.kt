package com.hisaab.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Small observable settings store (Compose re-reads values automatically). */
object Settings {
    private lateinit var sp: SharedPreferences

    var smsCapture by mutableStateOf(false); private set
    var notifCapture by mutableStateOf(false); private set
    /** true = only read notifications from [allowedApps]; anything else is dropped unread. */
    var onlyChosenApps by mutableStateOf(true); private set
    var allowedApps by mutableStateOf(emptySet<String>()); private set
    var autoApprove by mutableStateOf(false); private set
    /** OFF = review everything · SMART = add confident ones directly · LINKED = add everything from linked senders */
    var approveMode by mutableStateOf("SMART"); private set
    /** In SMART mode, anything above this still goes to Review. */
    var reviewAboveMinor by mutableStateOf(5_000_000L); private set
    var onboarded by mutableStateOf(false); private set
    /** Optional name shown as a greeting on the home screen. */
    var userName by mutableStateOf(""); private set
    /** Show the balance on each account row (the total is always shown). */
    var showAccountBalances by mutableStateOf(true); private set
    /** true = cash left at the end of a month carries into the next one; false = every month starts at zero. */
    var carryCash by mutableStateOf(true); private set
    var skipKeywords by mutableStateOf(Defaults.skipKeywords.joinToString("\n")); private set
    var includeKeywords by mutableStateOf(""); private set
    var currencyCode by mutableStateOf("PKR"); private set
    var currencyMode by mutableStateOf("SYMBOL"); private set   // SYMBOL / CODE / HIDDEN
    var themeMode by mutableStateOf("SYSTEM"); private set      // SYSTEM / LIGHT / DARK
    var dynamicColor by mutableStateOf(true); private set
    /** true = only money moved into Cash (withdrawals) counts as income; bank credits just update balances. */
    /** How a cash withdrawal counts: "EXPENSE" (money spent), "CASH" (moved into your Cash wallet) or "INCOME" (your money for the month). */
    var withdrawalMode by mutableStateOf("EXPENSE"); private set
    /** The "only cash withdrawals are income" rule: withdrawals are income and other credits are transfers in. */
    val withdrawalsAsIncome get() = withdrawalMode == "INCOME"
    var palette by mutableStateOf("EVERGREEN"); private set          // theme preset id, or "DYNAMIC"
    var accent by mutableStateOf(0L); private set                    // 0 = use the preset's own accent
    var pureBlack by mutableStateOf(false); private set
    var dashOrder by mutableStateOf(""); private set                 // comma-separated section ids
    var dashHidden by mutableStateOf(emptySet<String>()); private set
    /** The welcome tour has been seen (or skipped). */
    var tourDone by mutableStateOf(false); private set
    /** One-time tips already dismissed, by id. */
    var tipsSeen by mutableStateOf(emptySet<String>()); private set

    /** When a rule was changed "only from today": the value it had before, and the moment the new rule starts (0 = no such change). */
    var wmOld by mutableStateOf("CASH"); private set
    var wmSince by mutableStateOf(0L); private set
    /** Same for an account's "Money I earn arrives here" switch: account id → (old value, start of the new rule). */
    var accHist by mutableStateOf(emptyMap<Long, Pair<Boolean, Long>>()); private set
    /** The "which accounts earn your income?" prompt has been answered or dismissed. */
    var incomeAsked by mutableStateOf(false); private set

    fun init(ctx: Context) {
        if (::sp.isInitialized) return
        sp = ctx.getSharedPreferences("hisaab_settings", Context.MODE_PRIVATE)
        // Existing installs (database key already created) keep tracking on; fresh installs start with it off.
        val existing = ctx.getSharedPreferences("hisaab_keys", Context.MODE_PRIVATE).contains("wrapped")
        load(existing)
    }

    /** "Delete everything": clears every saved setting and goes back to the first-run state. */
    fun resetAll() {
        sp.edit().clear().commit()
        load(existing = false)
    }

    private fun load(existing: Boolean) {
        smsCapture = sp.getBoolean("smsCapture", existing)
        notifCapture = sp.getBoolean("notifCapture", existing)
        onlyChosenApps = sp.getBoolean("onlyChosenApps", true)
        allowedApps = sp.getStringSet("allowedApps", emptySet())?.toSet() ?: emptySet()
        autoApprove = sp.getBoolean("autoApprove", false)
        approveMode = sp.getString("approveMode", if (autoApprove) "LINKED" else "SMART") ?: "SMART"
        reviewAboveMinor = sp.getLong("reviewAboveMinor", 5_000_000L)
        onboarded = sp.getBoolean("onboarded", existing)
        userName = sp.getString("userName", "") ?: ""
        showAccountBalances = sp.getBoolean("showAccountBalances", true)
        carryCash = sp.getBoolean("carryCash", true)
        skipKeywords = sp.getString("skipKeywords", null) ?: Defaults.skipKeywords.joinToString("\n")
        includeKeywords = sp.getString("includeKeywords", "") ?: ""
        currencyCode = sp.getString("currencyCode", "PKR") ?: "PKR"
        currencyMode = sp.getString("currencyMode", "SYMBOL") ?: "SYMBOL"
        themeMode = sp.getString("themeMode", "SYSTEM") ?: "SYSTEM"
        dynamicColor = sp.getBoolean("dynamicColor", true)
        // Older versions had an on/off switch: on → INCOME, off → EXPENSE. New users start with EXPENSE.
        // New users: withdrawals simply move money from the bank into Cash.
        withdrawalMode = sp.getString("withdrawalMode", null)
            ?: if (!existing) "CASH" else if (sp.getBoolean("withdrawalsAsIncome", true)) "INCOME" else "EXPENSE"
        if (!sp.contains("withdrawalMode")) { val e = sp.edit(); e.putString("withdrawalMode", withdrawalMode); e.apply() }   // so it can't flip on a later launch
        wmOld = sp.getString("wmOld", withdrawalMode) ?: withdrawalMode
        wmSince = sp.getLong("wmSince", 0L)
        accHist = parseHist(sp.getString("accHist", "") ?: "")
        incomeAsked = sp.getBoolean("incomeAsked", false)
        palette = sp.getString("palette", if (sp.getBoolean("dynamicColor", false)) "DYNAMIC" else "EVERGREEN") ?: "EVERGREEN"
        accent = sp.getLong("accent", 0L)
        pureBlack = sp.getBoolean("pureBlack", false)
        dashOrder = sp.getString("dashOrder", "") ?: ""
        dashHidden = sp.getStringSet("dashHidden", emptySet())?.toSet() ?: emptySet()
        tourDone = sp.getBoolean("tourDone", false)
        tipsSeen = sp.getStringSet("tipsSeen", emptySet())?.toSet() ?: emptySet()
    }

    private fun parseHist(raw: String): Map<Long, Pair<Boolean, Long>> = raw.split(";").mapNotNull {
        val p = it.split(":"); if (p.size != 3) null else (p[0].toLongOrNull() ?: return@mapNotNull null) to ((p[1] == "1") to (p[2].toLongOrNull() ?: return@mapNotNull null))
    }.toMap()
    private fun saveHist() { sp.edit().putString("accHist", accHist.entries.joinToString(";") { "${it.key}:${if (it.value.first) 1 else 0}:${it.value.second}" }).apply() }

    /** Midnight at the start of today: a rule changed "only from today" applies to transactions dated from here on. */
    fun startOfToday(): Long = java.util.Calendar.getInstance().apply {
        set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** The withdrawal rule that applied on the day of a transaction. */
    fun withdrawalModeAt(ts: Long): String = if (wmSince > 0 && ts < wmSince) wmOld else withdrawalMode
    /** Did the "Money I earn arrives here" switch of this account say yes on that day? */
    fun accountEarnsAt(id: Long, ts: Long, now: Boolean): Boolean = accHist[id]?.let { if (ts < it.second) it.first else now } ?: now
    /** True if this transaction still follows a rule from before a "only from today" change. */
    fun followsOldRule(ts: Long, accountId: Long?): Boolean = (wmSince > 0 && ts < wmSince) || (accountId != null && accHist[accountId]?.let { ts < it.second } == true)

    /** Change how cash withdrawals count. fromTodayOnly keeps earlier transactions on the old rule. */
    fun changeWithdrawalMode(v: String, fromTodayOnly: Boolean) {
        val old = withdrawalMode
        if (fromTodayOnly && v != old) { wmOld = old; wmSince = startOfToday() } else { wmSince = 0L; wmOld = v }
        sp.edit().putString("wmOld", wmOld).putLong("wmSince", wmSince).apply()
        updateWithdrawalMode(v)
    }
    /** Called after an account's income switch was saved. All transactions: forget any older rule. Only from today: remember what it was. */
    fun noteAccountIncomeChange(id: Long, old: Boolean, new: Boolean, fromTodayOnly: Boolean) {
        accHist = if (fromTodayOnly && old != new) accHist + (id to (old to startOfToday())) else accHist - id
        saveHist()
    }

    fun markIncomeAsked() { incomeAsked = true; sp.edit().putBoolean("incomeAsked", true).apply() }
    fun finishTour() { tourDone = true; sp.edit().putBoolean("tourDone", true).apply() }
    fun tipSeen(id: String) { tipsSeen = tipsSeen + id; sp.edit().putStringSet("tipsSeen", tipsSeen).apply() }
    /** "Show tips again": the tour and every tip come back. */
    fun resetTips() { tourDone = false; tipsSeen = emptySet(); sp.edit().putBoolean("tourDone", false).putStringSet("tipsSeen", emptySet()).apply() }

    fun updateSmsCapture(v: Boolean) { smsCapture = v; sp.edit().putBoolean("smsCapture", v).apply() }
    fun updateOnlyChosenApps(v: Boolean) { onlyChosenApps = v; sp.edit().putBoolean("onlyChosenApps", v).apply() }
    fun updateAllowedApps(v: Set<String>) { allowedApps = v; sp.edit().putStringSet("allowedApps", v).apply() }
    fun allowApp(pkg: String, on: Boolean) = updateAllowedApps(if (on) allowedApps + pkg else allowedApps - pkg)
    /** Has the allow-list been set up yet (first launch of 1.7.2)? */
    fun allowListReady() = sp.contains("allowedApps")
    fun updateNotifCapture(v: Boolean) { notifCapture = v; sp.edit().putBoolean("notifCapture", v).apply() }
    fun updateAutoApprove(v: Boolean) { autoApprove = v; sp.edit().putBoolean("autoApprove", v).apply() }
    fun updateApproveMode(v: String) { approveMode = v; sp.edit().putString("approveMode", v).apply() }
    fun updateReviewAbove(v: Long) { reviewAboveMinor = v; sp.edit().putLong("reviewAboveMinor", v).apply() }
    fun updateShowAccountBalances(v: Boolean) { showAccountBalances = v; sp.edit().putBoolean("showAccountBalances", v).apply() }
    fun updateCarryCash(v: Boolean) { carryCash = v; sp.edit().putBoolean("carryCash", v).apply() }
    fun updateUserName(v: String) { userName = v; sp.edit().putString("userName", v).apply() }
    fun updateOnboarded(v: Boolean) { onboarded = v; sp.edit().putBoolean("onboarded", v).apply() }
    fun updateSkipKeywords(v: String) { skipKeywords = v; sp.edit().putString("skipKeywords", v).apply() }
    fun updateIncludeKeywords(v: String) { includeKeywords = v; sp.edit().putString("includeKeywords", v).apply() }
    fun updateCurrencyCode(v: String) { currencyCode = v; sp.edit().putString("currencyCode", v).apply() }
    fun updateCurrencyMode(v: String) { currencyMode = v; sp.edit().putString("currencyMode", v).apply() }

    fun updateThemeMode(v: String) { themeMode = v; sp.edit().putString("themeMode", v).apply() }
    fun updateDynamicColor(v: Boolean) { dynamicColor = v; sp.edit().putBoolean("dynamicColor", v).apply() }

    fun updateWithdrawalMode(v: String) { withdrawalMode = v; sp.edit().putString("withdrawalMode", v).apply() }
    fun updateWithdrawalsAsIncome(v: Boolean) = updateWithdrawalMode(if (v) "INCOME" else "EXPENSE")

    fun updatePalette(v: String) { palette = v; sp.edit().putString("palette", v).apply() }
    fun updateAccent(v: Long) { accent = v; sp.edit().putLong("accent", v).apply() }
    fun updatePureBlack(v: Boolean) { pureBlack = v; sp.edit().putBoolean("pureBlack", v).apply() }

    fun updateDashOrder(v: List<String>) { dashOrder = v.joinToString(","); sp.edit().putString("dashOrder", dashOrder).apply() }
    fun updateDashHidden(v: Set<String>) { dashHidden = v; sp.edit().putStringSet("dashHidden", v).apply() }

    /** Whole word / phrase, ignoring capitals and extra spaces ("win" no longer matches "wing"). */
    fun matchesAny(text: String, phrases: List<String>): Boolean {
        if (phrases.isEmpty()) return false
        val t = text.lowercase().replace(Regex("\\s+"), " ")
        return phrases.any { ph ->
            val q = ph.replace(Regex("\\s+"), " ")
            Regex("(?<![a-z0-9])" + Regex.escape(q) + "(?![a-z0-9])").containsMatchIn(t)
        }
    }
    fun keywordList(s: String) = s.lines().map { it.trim().lowercase() }.filter { it.isNotEmpty() }

    fun export(): Map<String, Any> = mapOf(
        "smsCapture" to smsCapture, "notifCapture" to notifCapture, "autoApprove" to autoApprove, "approveMode" to approveMode, "reviewAboveMinor" to reviewAboveMinor,
        "skipKeywords" to skipKeywords,
        "includeKeywords" to includeKeywords, "currencyCode" to currencyCode, "currencyMode" to currencyMode,
        "themeMode" to themeMode, "dynamicColor" to dynamicColor, "withdrawalsAsIncome" to withdrawalsAsIncome, "withdrawalMode" to withdrawalMode,
        "palette" to palette, "accent" to accent, "pureBlack" to pureBlack,
    )
}
