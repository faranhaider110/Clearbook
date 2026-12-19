package com.hisaab.app.ingest

import android.content.Context
import android.content.Intent
import com.hisaab.app.data.AppDb
import com.hisaab.app.data.Settings

/** Which apps Money Trail may read notifications from (when "Only apps I choose" is on). */
object AppAccess {
    /** Banking, wallet and payment apps, by name. */
    val MONEY_APP = Regex(
        "bank|pay|wallet|cash|easypaisa|jazzcash|sadapay|nayapay|upaisa|finance|meezan|alfalah|hbl|ubl|mcb|faysal|askari|allied|habib|" +
            "standard chartered|js |konnect|zindigi|keenu|raast|card|mobilink|bankislami|dubai islamic|soneri|silk|summit|samba",
        RegexOption.IGNORE_CASE)

    /** Installed apps you can open: package to name. */
    fun launcherApps(ctx: Context): List<Pair<String, String>> {
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(i, 0).map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first != ctx.packageName }.distinctBy { it.first }
    }

    /**
     * First run: start the allowed list with the apps you already track, your email apps,
     * and any banking or payment apps on the phone, so nothing you rely on goes quiet.
     */
    suspend fun ensureDefaults(ctx: Context) {
        if (Settings.allowListReady()) return
        val tracked = AppDb.get(ctx).dao().sourceList()
            .filter { it.enabled && it.sourceKey.startsWith("app:") }.map { it.sourceKey.removePrefix("app:") }
        val installed = launcherApps(ctx)
        val email = installed.map { it.first }.filter { it in Ingest.EMAIL_PACKAGES }
        val money = installed.filter { MONEY_APP.containsMatchIn(it.second) || MONEY_APP.containsMatchIn(it.first) }.map { it.first }
        Settings.updateAllowedApps((tracked + email + money).toSet())
    }
}
