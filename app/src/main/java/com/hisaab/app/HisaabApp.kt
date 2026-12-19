package com.hisaab.app

import android.app.Application
import com.hisaab.app.data.Settings
import java.io.File
import kotlinx.coroutines.launch

class HisaabApp : Application() {
    override fun onCreate() {
        super.onCreate()
        installCrashCatcher()
        Settings.init(this)
        // Tidy receipt photos left behind by deleted transactions; set up the app allow-list once
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try { com.hisaab.app.ingest.AppAccess.ensureDefaults(this@HisaabApp) } catch (_: Throwable) {}
            try { com.hisaab.app.ingest.Ingest.sweepEmailDuplicates(this@HisaabApp) } catch (_: Throwable) {}
            try { com.hisaab.app.data.Receipts.cleanOrphans(this@HisaabApp) } catch (_: Throwable) {}
        }
        // One-time housekeeping when the parser rules improve
        val sp = getSharedPreferences("hisaab_maint", MODE_PRIVATE)
        val done = sp.getInt("cleanup", 0)
        if (done < 8) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                try {
                    if (done < 1) com.hisaab.app.ingest.Ingest.cleanupInformational(this@HisaabApp)
                    if (done < 2) com.hisaab.app.ingest.Ingest.cleanupCardPayments(this@HisaabApp)
                    if (done < 3) com.hisaab.app.ingest.Ingest.repairParsing(this@HisaabApp)
                    if (done < 5) com.hisaab.app.ingest.Ingest.repairReview(this@HisaabApp)
                    if (done < 6) com.hisaab.app.ingest.Ingest.recategoriseTransfers(this@HisaabApp)
                    if (done < 7) com.hisaab.app.ingest.Ingest.splitCardsAndRecheck(this@HisaabApp)
                    com.hisaab.app.ingest.Ingest.fixCancelled(this@HisaabApp)
                    sp.edit().putInt("cleanup", 8).apply()
                } catch (_: Throwable) {}
            }
        }
    }

    /** Saves the stack trace of any crash so the next launch can show it (no internet, so no remote reporting). */
    private fun installCrashCatcher() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            try {
                File(filesDir, CRASH_FILE).writeText(
                    "Money Trail ${BuildConfigInfo.version} · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}\n\n" +
                        e.stackTraceToString().take(6000)
                )
            } catch (_: Throwable) {}
            previous?.uncaughtException(thread, e)
        }
    }

    companion object {
        const val CRASH_FILE = "last_crash.txt"
    }
}

object BuildConfigInfo {
    const val version = "1.13.9"
}
