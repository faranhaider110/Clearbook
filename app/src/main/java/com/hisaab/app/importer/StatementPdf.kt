package com.hisaab.app.importer

import java.util.Calendar

/**
 * Reads the text of a bank statement (taken out of a PDF on the phone) and turns it into transactions.
 * Banks lay statements out differently, so this looks for the common shape: a date, a description and
 * amounts, usually with a running balance. Direction (in or out) is worked out from the balance when
 * there is one, otherwise from Dr/Cr marks, minus signs and words; anything uncertain is marked as a guess.
 */
object StatementPdf {
    data class Row(
        val ts: Long, val amountMinor: Long, val expense: Boolean,
        /** false = direction was guessed from words or column position, so it should be checked. */
        val sure: Boolean, val description: String, val balanceMinor: Long?,
    )
    data class Result(val rows: List<Row>, val newestFirst: Boolean, val unreadable: Int, val bank: String?)

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val isoDate = Regex("""^\s*(\d{4})[/\-.](\d{1,2})[/\-.](\d{1,2})(?!\d)""")
    private val numDate = Regex("""^\s*(\d{1,2})[/\-.](\d{1,2})[/\-.](\d{4}|\d{2})(?!\d)""")
    private val wordDate = Regex("""^\s*(\d{1,2})[ \-/.,]*([A-Za-z]{3})[A-Za-z]*[ \-/.,]+(\d{4}|\d{2})(?!\d)""")
    // "PKR" / "Rs" glued to the number is removed first, so "- PKR550.00" reads as "- 550.00"
    private val currencyRx = Regex("""(?i)(?<![A-Za-z])(?:PKR|RS\.?|₨|USD|AED|SAR|GBP|EUR)\s*(?=[-+]?\s?\d)""")
    // groups: 1 "(", 2 leading sign (- or +, may be followed by a space), 3 whole part, 4 decimals, 5 trailing minus, 6 Dr/Cr
    private val amountRx = Regex("""(?<![\w.,])(\()?(?:([-+])\s?)?(\d{1,3}(?:,\d{3})+|\d+)\.(\d{2})(?![\d])\)?(-)?(?:\s?(CR|DR)(?![A-Za-z]))?""", RegexOption.IGNORE_CASE)
    private val serialRx = Regex("""^\s*\d{1,4}[.)]?\s+(?=\d)""")
    private val anchorRx = Regex("""(?i)opening balance|balance b/?f|brought forward|closing balance|carried forward|balance c/?f|previous balance""")
    private val junkRx = Regex("""(?i)^\s*(page\s*\d+|\d{1,3}\s+\d{1,2}[ \-/][A-Za-z]{3}[ \-/]\d{2,4}|continued|total\b|sub ?total|statement of|account (no|number|title)|printed|generated)""")
    private val BANKS = listOf("HBL" to "hbl|habib bank limited", "Bank Al Habib" to "bank al habib|bah", "MCB" to "\\bmcb\\b", "UBL" to "\\bubl\\b|united bank",
        "Meezan" to "meezan", "Bank Alfalah" to "alfalah", "Allied Bank" to "allied bank|\\babl\\b", "Askari" to "askari", "Faysal" to "faysal",
        "Standard Chartered" to "standard chartered", "JS Bank" to "js bank", "Soneri" to "soneri", "NBP" to "national bank of pakistan|\\bnbp\\b",
        "Easypaisa" to "easypaisa", "JazzCash" to "jazzcash", "SadaPay" to "sadapay", "NayaPay" to "nayapay")

    private class Entry(val ts: Long, var text: String)
    private class Tok(val value: Long, val minus: Boolean, val mark: String?)

    fun detectBank(text: String): String? {
        val head = text.take(4000).lowercase()
        return BANKS.firstOrNull { Regex(it.second).containsMatchIn(head) }?.first
    }

    fun parse(text: String): Result {
        val lines = text.lines().map { currencyRx.replace(it.replace('\u00A0', ' '), "").trim() }.filter { it.isNotEmpty() }
        // Is 03/04/2024 a 3rd of April (day first, the norm here) or a 4th of March?
        var firstOver12 = false; var secondOver12 = false
        for (l in lines) numDate.find(l)?.let { m ->
            if (m.groupValues[1].toInt() > 12) firstOver12 = true
            if (m.groupValues[2].toInt() > 12) secondOver12 = true
        }
        val useMonthFirst = secondOver12 && !firstOver12

        fun parseDate(line: String): Pair<Long, String>? {
            isoDate.find(line)?.let { m -> return cal(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())?.let { it to line.substring(m.range.last + 1) } }
            numDate.find(line)?.let { m ->
                val a = m.groupValues[1].toInt(); val b = m.groupValues[2].toInt(); val y = year(m.groupValues[3])
                val (d, mo) = if (useMonthFirst) b to a else a to b
                return cal(y, mo, d)?.let { it to line.substring(m.range.last + 1) }
            }
            wordDate.find(line)?.let { m ->
                val mo = MONTHS.indexOf(m.groupValues[2].lowercase()) + 1
                if (mo == 0) return null
                return cal(year(m.groupValues[3]), mo, m.groupValues[1].toInt())?.let { it to line.substring(m.range.last + 1) }
            }
            return null
        }

        val entries = ArrayList<Entry>()
        var cur: Entry? = null
        for (l in lines) {
            // Some banks (NBP, for one) number every row: "1  2026-11-18  RAAST Payment Debit ...". Skip that serial number.
            val d = parseDate(l) ?: serialRx.find(l)?.takeIf { amountRx.containsMatchIn(l) }?.let { parseDate(l.substring(it.range.last + 1)) }
            if (d != null) {
                var rest = d.second
                // a second date straight after the first (value date) is not part of the description
                parseDate(rest.trim())?.let { rest = it.second }
                cur = Entry(d.first, rest.trim()).also { entries += it }
            } else if (cur != null) {
                if (junkRx.containsMatchIn(l)) cur = null else cur.text += " " + l
            }
        }

        class Item(val e: Entry, val toks: List<Tok>, val desc: String, val anchor: Boolean)
        val items = entries.map { e ->
            val toks = amountRx.findAll(e.text).map { m ->
                val v = (m.groupValues[3].replace(",", "") + m.groupValues[4]).toLongOrNull() ?: 0L
                val plus = m.groupValues[2] == "+"
                Tok(v, m.groupValues[2] == "-" || m.groupValues[5] == "-" || m.groupValues[1] == "(",
                    m.groupValues[6].uppercase().ifEmpty { if (plus) "CR" else null })
            }.toList()
            val desc = tidy(amountRx.replace(e.text, " "))
            Item(e, toks, desc, anchorRx.containsMatchIn(e.text))
        }
        val unreadable = items.count { it.toks.isEmpty() && !it.anchor }

        // amount + balance of every item that has them
        class Cand(val item: Item, val amount: Long, val balance: Long?, val idx: Int, val cols: Int)
        val cands = ArrayList<Cand>()
        for (it in items) {
            val t = it.toks
            if (it.anchor) { if (t.isNotEmpty()) cands += Cand(it, 0L, t.last().value, -1, 0); continue }
            if (t.isEmpty()) continue
            if (t.size == 1) { if (t[0].value > 0) cands += Cand(it, t[0].value, null, 0, 1); continue }
            val body = t.dropLast(1)
            val k = body.indexOfFirst { x -> x.value > 0 }
            if (k < 0) continue
            cands += Cand(it, body[k].value, t.last().value, k, body.size)
        }

        // Newest-first or oldest-first? The balance column says which way it adds up.
        fun matches(seq: List<Cand>): Int {
            var n = 0
            for (i in 1 until seq.size) {
                val a = seq[i - 1]; val b = seq[i]
                if (b.item.anchor || a.balance == null || b.balance == null) continue
                if (Math.abs(b.balance - a.balance) == b.amount) n++
            }
            return n
        }
        val fwd = matches(cands); val rev = matches(cands.reversed())
        val newestFirst = rev > fwd
        val chrono = if (newestFirst) cands.reversed() else cands

        val rows = ArrayList<Row>()
        for ((i, c) in chrono.withIndex()) {
            if (c.item.anchor) continue
            val prev = chrono.getOrNull(i - 1)
            val tok = c.item.toks.getOrNull(if (c.idx >= 0) c.idx else 0)
            var expense: Boolean? = null; var sure = false
            if (prev?.balance != null && c.balance != null) {
                val delta = c.balance - prev.balance
                if (Math.abs(delta) == c.amount) { expense = delta < 0; sure = true }
            }
            if (expense == null && tok != null) {
                if (tok.mark != null) { expense = tok.mark == "DR"; sure = true }
                else if (tok.minus) { expense = true; sure = true }
            }
            if (expense == null) {
                val w = c.item.desc.lowercase()
                val out = Regex("""\b(withdrawal|wdl|atm|debit|dr|purchase|payment|paid|pos|bill|charges?|fee|tax|sent|sent to|transfer to|outgoing|ibft out)\b""").containsMatchIn(w)
                val inn = Regex("""\b(salary|deposit|credit|cr|received|receive|incoming|refund|reversal|cashback|profit|interest|transfer from|ibft in)\b""").containsMatchIn(w)
                expense = when {
                    inn && !out -> false
                    out && !inn -> true
                    // debit | credit | balance columns: the first amount column is money out
                    c.cols == 2 && c.idx >= 0 -> c.idx == 0
                    else -> true
                }
            }
            rows += Row(c.item.e.ts, c.amount, expense, sure, c.item.desc, c.balance)
        }
        return Result(rows, newestFirst, unreadable, detectBank(text))
    }

    /** Drops reference numbers and card/IBAN fragments so the description reads like a name. */
    private fun tidy(raw: String): String = raw
        .replace(Regex("""(?i)\bSTAN\s*\(?\d+\)?"""), " ")
        .replace(Regex("""(?i)\bX{2,}\d+\b"""), " ")
        .replace(Regex("""\b[A-Za-z0-9]{14,}\b"""), " ")
        .replace(Regex("\\s+"), " ").trim(' ', '-', '|', ',', ':')

    private fun year(s: String): Int = s.toInt().let { if (s.length == 2) 2000 + it else it }
    private fun cal(y: Int, m: Int, d: Int): Long? {
        if (m !in 1..12 || d !in 1..31 || y < 2000 || y > 2100) return null
        return Calendar.getInstance().apply { clear(); set(y, m - 1, d, 12, 0, 0) }.timeInMillis
    }
}
