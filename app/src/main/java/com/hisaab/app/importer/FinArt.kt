package com.hisaab.app.importer

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Reads a finArt backup CSV (semicolon separated, quoted) and turns it into an import plan.
 * Pure Kotlin so it can be tested off-device.
 */
object FinArt {
    data class Acc(val key: String, val name: String, val kind: String, val last4: String?)
    data class Row(
        val type: String, val amountMinor: Long, val ts: Long,
        val from: Acc?, val to: Acc?, val category: String,
        val merchant: String?, val note: String?, val raw: String,
        /** true = finArt picked this up from an SMS; false = typed in by hand */
        val fromSms: Boolean = false,
        /** when the original SMS arrived (for matching against Money Trail's own SMS reads) */
        val smsTs: Long? = null,
        /** finArt id key (type|id|time|amount), stable across old and new raw formats */
        val key: String = "",
    )
    data class Cat(val name: String, val color: Long?, val emoji: String)
    data class Plan(
        val rows: List<Row>, val accounts: List<Acc>, val categories: List<Cat>,
        val rules: List<Pair<String, String>>, val skipped: Map<String, Int>,
    )

    const val EXPENSE = "EXPENSE"; const val INCOME = "INCOME"; const val TRANSFER = "TRANSFER"
    val CASH = Acc("CASH", "Cash", "Cash", null)

    private val emojis = mapOf(
        "groceries" to "🛒", "misc" to "📦", "health" to "💊", "dining" to "🍽️", "fruits & vegetables" to "🥦",
        "bills" to "💡", "kids" to "🧸", "household" to "🏠", "fuel" to "⛽", "shopping" to "🛍️",
        "car maintenance" to "🔧", "leisure" to "🎮", "guest hospitality" to "☕", "travel" to "✈️",
        "gadgets" to "📱", "chicken meat" to "🍗", "grooming" to "💈", "education" to "🎓", "office" to "💼",
        "nazr o niaz" to "🤲", "ai" to "🤖", "food" to "🍔", "transport" to "🚗", "entertainment" to "🎬",
    )
    fun emojiFor(name: String) = emojis[name.trim().lowercase()] ?: "🏷️"

    /** RFC-4180-style parser with ';' delimiter. Handles quotes, doubled quotes and newlines in fields. */
    fun parseCsv(text: String, delim: Char = ';'): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val f = StringBuilder()
        var inQ = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inQ) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { f.append('"'); i++ } else inQ = false
                } else f.append(c)
            } else when (c) {
                '"' -> inQ = true
                delim -> { row.add(f.toString()); f.clear() }
                '\r' -> {}
                '\n' -> { row.add(f.toString()); f.clear(); rows.add(row); row = mutableListOf() }
                else -> f.append(c)
            }
            i++
        }
        if (f.isNotEmpty() || row.isNotEmpty()) { row.add(f.toString()); rows.add(row) }
        return rows
    }

    private val dateRx = Regex("""^\d{1,2}-[A-Z]{3}-\d{4}$""")

    fun plan(text: String): Plan {
        val all = parseCsv(text.removePrefix("\uFEFF"))
        val headerIdx = all.indexOfFirst { it.firstOrNull() == "date" && it.contains("time_in_millis") }
        require(headerIdx >= 0) { "This doesn't look like a finArt backup (no header row found)" }
        val h = all[headerIdx].withIndex().associate { it.value to it.index }
        fun List<String>.get(col: String) = h[col]?.let { getOrNull(it) }?.trim().orEmpty()

        val data = all.drop(headerIdx + 1)
        val txRows = data.filter { dateRx.matches(it.firstOrNull().orEmpty()) }
        val extra = data.filter { !dateRx.matches(it.firstOrNull().orEmpty()) && it.size > 9 }

        val accounts = linkedMapOf<String, Acc>()
        // One account per bank (= per SMS sender). Card/account digits and payer account numbers are ignored.
        fun acc(bankRaw: String, @Suppress("UNUSED_PARAMETER") last4Raw: String = ""): Acc {
            val bank = bankRaw.trim()
            if (bank.equals("cash", true) || bank.equals("account", true) || bank.isEmpty()) return CASH.also { accounts[it.key] = it }
            val key = normalizeBank(bank)
            return accounts.getOrPut(key) {
                val kind = when (key) { "JAZZCASH", "EASYPAISA", "SADAPAY", "NAYAPAY", "COUPON" -> "Wallet"; else -> "Bank" }
                Acc(key, friendlyBankName(key, bank), kind, null)
            }
        }
        // last 4 digits the user's own banks use (from expenses/withdrawals/card payments, not incoming payer numbers)
        val ownLast4 = txRows.filter { it.get("type") in setOf("EXPENSE", "ATMWDL", "Credit Card Payment", "TRANSFER") }
            .mapNotNull { r -> r.get("account").takeIf { it.length == 4 && it.all(Char::isDigit) }?.let { it to r.get("bank_name") } }
            .toMap()
        fun accByLast4(last4: String): Acc? = ownLast4[last4]?.let { acc(it) }

        // Accounts listed in the backup (section code 4)
        extra.filter { it[9] == "4" }.forEach { acc(it.getOrElse(5) { "" }, it.getOrElse(6) { "" }) }

        // Custom categories (section code 6): name in col 1, ARGB int colour in col 2
        val catColors = extra.filter { it[9] == "6" }.mapNotNull { r ->
            val name = r.getOrElse(1) { "" }; val col = r.getOrElse(2) { "" }.toLongOrNull()
            if (name.isBlank() || col == null) null else name to (col and 0xFFFFFFFFL)
        }.toMap()

        // Merchant → category mappings (section code 5)
        val rules = extra.filter { it[9] == "5" }.mapNotNull { r ->
            val m = r.getOrElse(1) { "" }.trim(); val c = r.getOrElse(2) { "" }.trim()
            if (m.length < 3 || c.isEmpty() || c.equals("TRANSFER", true) || c.equals("INCOME", true) || c.equals("EXPENSE", true)) null else m.lowercase() to c
        }.distinctBy { it.first }

        val skipped = mutableMapOf<String, Int>()
        fun skip(why: String) { skipped[why] = (skipped[why] ?: 0) + 1 }

        fun minor(s: String): Long? = s.toBigDecimalOrNullSafe()?.abs()?.movePointRight(2)?.setScale(0, RoundingMode.HALF_UP)?.toLong()
        fun clean(s: String) = s.trim().takeIf { it.isNotEmpty() && !it.equals("Not added yet.", true) }


        val out = mutableListOf<Row>()
        val atm = mutableListOf<Row>()
        val ccPayments = mutableListOf<Row>()
        val pending = mutableListOf<Pair<String, List<String>>>()   // rows needing a second pass

        for (r in txRows) {
            val type = r.get("type")
            val amt = minor(r.get("amount")) ?: run { skip("unreadable amount"); null } ?: continue
            if (amt == 0L) { skip("zero amount"); continue }
            val ts = r.get("time_in_millis").toLongOrNull() ?: run { skip("no timestamp"); null } ?: continue
            val bank = r.get("bank_name"); val last4 = r.get("account")
            val note = clean(r.get("note"))
            val cat = r.get("category")
            val cur = r.get("currency").takeIf { it.isNotEmpty() && it != "PKR" }
            val details = r.get("merchant_details").replace("\\n", " ").trim()
            val viaSms = r.get("sms_id").let { it.isNotEmpty() && it != "0" && it != "-1" }
            val smsTs = r.get("sms_time_stamp").toLongOrNull()?.takeIf { viaSms && it > 0 }
            val key = "$type|${r.get("id")}|$ts|$amt"
            val raw = "finArt|${if (viaSms) "SMS" else "MANUAL"}|$key|${smsTs ?: 0}" + (if (details.isNotEmpty()) " · $details" else "")
            val extraNote = listOfNotNull(cur?.let { "Original currency: $it" }).joinToString().ifEmpty { null }
            when (type) {
                "EXPENSE", "WALLET EXPENSE" -> out += Row(EXPENSE, amt, ts, acc(bank, last4), null,
                    cat.takeIf { it.isNotEmpty() && !it.equals("EXPENSE", true) } ?: "Other", note, extraNote, raw, viaSms, smsTs, key)
                "WALLET RECHARGE" -> out += Row(EXPENSE, amt, ts, acc(bank, last4), null, "Bills", note ?: "Mobile recharge", details.ifEmpty { null }, raw, viaSms, smsTs, key)
                "Cash Transfer" -> out += Row(EXPENSE, amt, ts, CASH, null, "Other", note, details.ifEmpty { null }, raw, viaSms, smsTs, key)
                "WALLET TRANSFER IN" -> out += Row(INCOME, amt, ts, null, acc(bank, last4), "Received", note, null, raw, viaSms, smsTs, key)
                "INCOME" -> out += Row(INCOME, amt, ts, null, acc(bank, last4), "Received", note ?: "Income", null, raw, viaSms, smsTs, key)
                "CASHRCVD", "Unknown Income" -> out += Row(INCOME, amt, ts, null, CASH, "Received", note ?: "Cash received", null, raw, viaSms, smsTs, key)
                "TRANSFER" -> {
                    val target = Regex("""(\d{4})\s*$""").find(r.get("note"))?.groupValues?.get(1)?.let { accByLast4(it) }
                    val from = acc(bank, last4)
                    out += if (target != null && target.key != from.key)
                        Row(TRANSFER, amt, ts, from, target, "Transfer", null, details.ifEmpty { null }, raw, viaSms, smsTs, key)
                    else // sent to an account that isn't one of yours in finArt: money out, kept out of totals
                        Row(EXPENSE, amt, ts, from, null, "Transfer", r.get("note").ifBlank { null }?.let { "Sent to $it" }, details.ifEmpty { null }, raw, viaSms, smsTs, key)
                }
                "ATMWDL" -> Row(INCOME, amt, ts, null, acc(bank, last4), "Cash withdrawal", "Cash withdrawal", null, raw, viaSms, smsTs, key).also { out += it; atm += it }
                "Credit Card Payment" -> Row(TRANSFER, amt, ts, null, acc(bank, last4), "Transfer", "Credit card payment", null, raw, viaSms, smsTs, key)
                    .also { out += it; ccPayments += it }
                "PAYMENT RECEIPT", "Cash Transfer Income" -> pending += type to r
                "Carry in", "Carry out" -> skip("monthly cash carry-over entries")
                "BILL" -> skip("credit card statements")
                else -> skip("unknown type '$type'")
            }
        }

        val day = 86_400_000L
        for ((type, r) in pending) {
            val amt = minor(r.get("amount")) ?: continue
            val ts = r.get("time_in_millis").toLongOrNull() ?: continue
            val viaSms = r.get("sms_id").let { it.isNotEmpty() && it != "0" && it != "-1" }
            val smsTs = r.get("sms_time_stamp").toLongOrNull()?.takeIf { viaSms && it > 0 }
            val key = "$type|${r.get("id")}|$ts|$amt"
            val raw = "finArt|${if (viaSms) "SMS" else "MANUAL"}|$key|${smsTs ?: 0}"
            when (type) {
                "PAYMENT RECEIPT" -> {
                    // Same payment already recorded as "Credit Card Payment"?
                    if (ccPayments.any { it.amountMinor == amt && kotlin.math.abs(it.ts - ts) <= 5 * day }) { skip("card payments already recorded"); continue }
                    val bank = r.get("bank_name")
                    out += Row(TRANSFER, amt, ts, null, acc(bank), "Transfer", "Credit card payment", null, raw, viaSms, smsTs, key)
                }
                "Cash Transfer Income" -> {
                    // finArt's cash-side copy of an ATM withdrawal: keep only if there's no matching ATMWDL
                    if (atm.any { it.amountMinor == amt && kotlin.math.abs(it.ts - ts) <= 2 * day }) { skip("cash side of ATM withdrawals (already counted)"); continue }
                    out += Row(INCOME, amt, ts, null, null, "Cash withdrawal", "Cash withdrawal",
                        clean(r.get("note")), raw, viaSms, smsTs, key)
                }
            }
        }

        val usedCats = out.filter { it.type == EXPENSE }.map { it.category }.toSet() + rules.map { it.second }
        val cats = usedCats.filter { it.isNotBlank() }.map { Cat(it, catColors[it], emojiFor(it)) }
        return Plan(out.sortedBy { it.ts }, accounts.values.toList(), cats, rules, skipped)
    }

    data class Tag(val key: String, val origin: String?, val smsTs: Long?)
    /** Reads the finArt key/origin back from a stored raw string (works for old untagged imports too). */
    fun tag(raw: String): Tag? {
        if (!raw.startsWith("finArt|")) return null
        val parts = raw.substringBefore(" · ").split('|')
        return if (parts.getOrNull(1) == "SMS" || parts.getOrNull(1) == "MANUAL")
            Tag(parts.subList(2, 6).joinToString("|"), parts[1], parts.getOrNull(6)?.toLongOrNull()?.takeIf { it > 0 })
        else Tag(parts.subList(1, 5).joinToString("|"), null, null)
    }

    /** Same bank under different labels → one key. */
    fun normalizeBank(b: String): String = when (val u = b.trim().uppercase()) {
        "FBL", "FAYSAL", "FAYSAL BANK" -> "FAYSAL BANK"
        "ALFALAH", "BANK ALFALAH", "BAFL" -> "ALFALAH"
        "STANCHART", "SCB", "STANDARD CHARTERED" -> "STANCHART"
        "ABL", "ALLIED", "ALLIED BANK" -> "ABL"
        "JS BANK", "JSBL" -> "JS BANK"
        "MCB", "MCB BANK" -> "MCB"
        "UBL", "UBL BANK" -> "UBL"
        else -> u
    }

    fun friendlyBankName(key: String, original: String): String = when (key) {
        "ALFALAH" -> "Bank Alfalah"; "STANCHART" -> "Standard Chartered"; "ABL" -> "Allied Bank"
        "FAYSAL BANK" -> "Faysal Bank"; "JAZZCASH" -> "JazzCash"; "EASYPAISA" -> "Easypaisa"; "JS BANK" -> "JS Bank"
        "NBP" -> "NBP"; "HBL" -> "HBL"; "MEEZAN" -> "Meezan Bank"; "COUPON" -> "Coupon"
        else -> original.trim()
    }

    private fun String.toBigDecimalOrNullSafe(): BigDecimal? = try { BigDecimal(trim()) } catch (e: Exception) { null }
}
