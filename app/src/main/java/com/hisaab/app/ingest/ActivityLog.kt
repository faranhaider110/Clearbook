package com.hisaab.app.ingest

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * A short on-device record of what the app did with each notification or SMS it saw: time, where it came from and the
 * result. It never stores the message text or any amount. Kept to the latest [MAX] entries.
 */
object ActivityLog {
    data class Entry(val ts: Long, val source: String, val result: String)
    private const val MAX = 60
    private const val PREFS = "money_trail_activity"
    private val lock = Any()
    var items by mutableStateOf(emptyList<Entry>()); private set
    private var loaded = false

    private fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("log", "") ?: ""
        items = raw.lines().mapNotNull { l ->
            val p = l.split('\t'); if (p.size == 3) p[0].toLongOrNull()?.let { Entry(it, p[1], p[2]) } else null
        }
    }

    fun show(ctx: Context) = synchronized(lock) { load(ctx) }

    fun add(ctx: Context, source: String, result: String) = synchronized(lock) {
        load(ctx)
        val clean = { s: String -> s.replace('\t', ' ').replace('\n', ' ').take(60) }
        items = (listOf(Entry(System.currentTimeMillis(), clean(source), clean(result))) + items).take(MAX)
        val e = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        e.putString("log", items.joinToString("\n") { "${it.ts}\t${it.source}\t${it.result}" })
        e.apply()
    }

    fun clear(ctx: Context) = synchronized(lock) {
        load(ctx); items = emptyList()
        val e = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit(); e.putString("log", ""); e.apply()
    }
}
