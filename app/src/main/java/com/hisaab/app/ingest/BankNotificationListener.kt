package com.hisaab.app.ingest

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class BankNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (pkg == packageName || pkg in Ingest.IGNORED_PACKAGES) return
        // Only email apps are noted in the activity log when dropped (nothing else is recorded about other apps)
        val isMail = pkg in Ingest.EMAIL_PACKAGES
        fun note(why: String) { if (isMail) ActivityLog.add(applicationContext, appLabel(pkg), why) }
        // Privacy: apps you haven't chosen are dropped here, before a single word is read
        if (com.hisaab.app.data.Settings.onlyChosenApps && com.hisaab.app.data.Settings.allowListReady() &&
            pkg !in com.hisaab.app.data.Settings.allowedApps) { note("Not read: this app is not in your chosen apps"); return }
        val n = sbn.notification ?: return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) { note("Skipped: group summary notification"); return }
        if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return

        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (body.isBlank()) { note("Skipped: notification had no text"); return }
        val text = if (title.isBlank()) body else "$title. $body"
        val app = appLabel(pkg)
        // Email apps: each email sender (HBL Alerts, Daraz…) is its own source, like an SMS sender
        val sender = title.trim()
        val (key, label) = if (pkg in Ingest.EMAIL_PACKAGES && sender.isNotEmpty())
            "mail:${sender.lowercase()}" to "$sender · $app"
        else "app:$pkg" to app

        scope.launch { Ingest.handle(applicationContext, key, label, "NOTIF", text, sbn.postTime) }
    }

    private fun appLabel(pkg: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (e: Exception) {
        pkg
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
