package com.hisaab.app.importer

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Locale

/** Any CSV of transactions (other apps, bank statements). Columns are guessed, then confirmed by you. */
object GenericCsv {
    data class Table(val delimiter: Char, val header: List<String>, val rows: List<List<String>>)

    data class Mapping(
        val date: Int, val amount: Int?,           // single signed amount column…
        val debit: Int? = null, val credit: Int? = null, // …or separate debit/credit columns
        val type: Int? = null, val category: Int? = null, val note: Int? = null, val account: Int? = null,
    )

    data class Row(val expense: Boolean, val amountMinor: Long, val ts: Long, val category: String?, val note: String?,
                   val account: String?, val raw: String)

    fun read(text: String): Table {
        val clean = text.removePrefix("﻿")
        val first = clean.lineSequence().firstOrNull { it.isNotBlank() } ?: error("The file is empty")
        val delim = listOf(',', ';', '\t', '|').maxByOrNull { d -> first.count { it == d } } ?: ','
        val all = FinArt.parseCsv(clean, delim).filter { r -> r.any { it.isNotBlank() } }
        require(all.size >= 2) { "No transactions found in this file" }
        return Table(delim, all[0].map { it.trim() }, all.drop(1))
    }

    /** First column whose header contains one of [words] as a whole word (so "Description" never matches "cr"). */
    private fun idx(h: List<String>, vararg words: String, except: Set<Int> = emptySet()): Int? {
        for (w in words) {
            val rx = Regex("(^|[^a-z])" + Regex.escape(w) + "($|[^a-z])")
            val i = h.indexOfFirst { c -> rx.containsMatchIn(c.lowercase()) }
            if (i >= 0 && i !in except) return i
        }
        return null
    }

    fun guess(t: Table): Mapping {
        val h = t.header
        val date = idx(h, "date", "time", "posted", "value dt", "txn dt") ?: 0
        val debit = idx(h, "debit", "withdrawal", "withdrawals", "paid out", "dr")
        val credit = idx(h, "credit", "deposit", "deposits", "paid in", "cr")
        val amount = idx(h, "amount", "amt", "sum", except = setOf(date))
        return Mapping(
            date = date,
            amount = if (debit != null && credit != null && debit != credit) null else amount,
            debit = if (debit != null && credit != null && debit != credit) debit else null,
            credit = if (debit != null && credit != null && debit != credit) credit else null,
            type = idx(h, "type", "direction", "dr/cr"),
            category = idx(h, "category", "categ"),
            note = idx(h, "note", "description", "narration", "details", "memo", "payee", "merchant", "particular", "remarks"),
            account = idx(h, "account", "wallet", "bank"),
        )
    }

    private val formats = listOf(
        "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd", "yyyy/MM/dd",
        "dd/MM/yyyy HH:mm:ss", "dd/MM/yyyy HH:mm", "dd/MM/yyyy", "dd-MM-yyyy HH:mm", "dd-MM-yyyy", "dd.MM.yyyy",
        "dd-MMM-yyyy", "dd MMM yyyy", "d MMM yyyy", "dd-MMM-yy", "MM/dd/yyyy", "MMM dd, yyyy", "d/M/yyyy", "d/M/yy",
    )

    /** Picks the date format that reads the most sample values. */
    fun dateFormat(t: Table, col: Int): String? = formats.maxByOrNull { f ->
        val df = SimpleDateFormat(f, Locale.ENGLISH).apply { isLenient = false }
        t.rows.take(40).count { r -> r.getOrNull(col)?.trim()?.let { v -> runCatching { df.parse(v) }.getOrNull() != null } == true }
    }?.takeIf { f ->
        val df = SimpleDateFormat(f, Locale.ENGLISH).apply { isLenient = false }
        t.rows.take(40).any { r -> runCatching { df.parse(r.getOrNull(col)?.trim().orEmpty()) }.getOrNull() != null }
    }

    private fun num(s: String?): BigDecimal? {
        val v = s?.replace(Regex("[^0-9.\\-()]"), "")?.trim().orEmpty()
        if (v.isEmpty() || v == "-") return null
        val neg = v.startsWith("(") && v.endsWith(")")
        return runCatching { BigDecimal(v.trim('(', ')')) }.getOrNull()?.let { if (neg) it.negate() else it }
    }

    fun parse(t: Table, m: Mapping): List<Row> {
        val fmt = dateFormat(t, m.date) ?: error("Couldn't understand the dates in “${t.header.getOrNull(m.date)}”")
        val df = SimpleDateFormat(fmt, Locale.ENGLISH).apply { isLenient = false }
        val expenseWords = Regex("exp|debit|\\bdr\\b|withdraw|out|paid|spend", RegexOption.IGNORE_CASE)
        return t.rows.mapNotNull { r ->
            fun c(i: Int?) = i?.let { r.getOrNull(it) }?.trim()?.ifBlank { null }
            val ts = runCatching { df.parse(c(m.date) ?: return@mapNotNull null)!!.time }.getOrNull() ?: return@mapNotNull null
            val (value, expense) = if (m.amount != null) {
                val v = num(c(m.amount)) ?: return@mapNotNull null
                val typed = c(m.type)?.let { expenseWords.containsMatchIn(it) }
                v.abs() to (typed ?: (v.signum() < 0))
            } else {
                val d = num(c(m.debit)); val cr = num(c(m.credit))
                when {
                    d != null && d.signum() != 0 -> d.abs() to true
                    cr != null && cr.signum() != 0 -> cr.abs() to false
                    else -> return@mapNotNull null
                }
            }
            val minor = value.movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
            if (minor == 0L) return@mapNotNull null
            val note = c(m.note)
            Row(expense, minor, ts, c(m.category), note, c(m.account),
                "csv|${c(m.date)}|$minor|${if (expense) "E" else "I"}|${note.orEmpty()}|${c(m.category).orEmpty()}")
        }.sortedBy { it.ts }
    }
}

/** Works out which kind of export a file is. */
object ImportFormat {
    enum class Kind { FINART, WALLET, GENERIC }
    fun detect(text: String): Kind {
        val head = text.removePrefix("﻿").lineSequence().take(3).joinToString("\n").lowercase()
        return when {
            "time_in_millis" in head && "mapping_code" in head -> Kind.FINART
            head.startsWith("account;category;currency;amount") || ("ref_currency_amount" in head && "payment_type" in head) -> Kind.WALLET
            else -> Kind.GENERIC
        }
    }
}
