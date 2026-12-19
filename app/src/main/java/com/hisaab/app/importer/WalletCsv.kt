package com.hisaab.app.importer

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Reads a "Wallet by BudgetBakers" CSV export (semicolon separated) into an import plan.
 * Pure Kotlin so it can be tested off-device.
 */
object WalletCsv {
    data class Row(
        val expense: Boolean, val amountMinor: Long, val ts: Long,
        val account: String, val walletCategory: String, val note: String?, val raw: String,
    )
    data class Plan(
        val rows: List<Row>,
        /** "mirror" incomes: same amount as an expense on the same account within a day */
        val mirrorsIgnored: Int,
        val categoryCounts: Map<String, Int>,
        val accounts: Map<String, Int>,
        val first: Long?, val last: Long?,
    )

    /** Wallet category → Money Trail category (null = keep the Wallet name as a new category). */
    val DEFAULT_MAP: Map<String, String> = mapOf(
        "Groceries" to "Groceries", "Sabzi/Fruits" to "Fruits & Vegetables", "Uncommon Expenses" to "Misc",
        "Drug-store, chemist" to "Health", "Hoteling, Eating Outside" to "Dining", "Others" to "Other", "Other" to "Other",
        "Missing" to "Other", "Clothes & shoes" to "Shopping", "Fuel" to "Fuel", "Services" to "Household",
        "Electric/Gas" to "Bills", "Kids" to "Kids", "Wellness, beauty" to "Grooming", "Maintenance, repairs" to "Household",
        "Bills" to "Bills", "Chicken/Meat" to "Chicken Meat", "Medical Fee" to "Health", "Car Repairs" to "Car Maintenance",
        "Medicine" to "Health", "Home Functions" to "Guest Hospitality", "Life & Entertainment" to "Leisure",
        "Gifts" to "Gifts", "Gifts, joy" to "Gifts", "Charity, gifts" to "Gifts", "Car Maintenance" to "Car Maintenance",
        "Electronics, accessories" to "Gadgets", "Holiday, trips, hotels" to "Travel", "Health care, doctor" to "Health",
        "Accessories" to "Shopping", "Taxi" to "Transport", "Internet" to "Bills", "Shopping" to "Shopping",
        "Health and beauty" to "Grooming", "Jewels, accessories" to "Shopping", "Healthcare" to "Health",
        "Culture, sport events" to "Leisure", "Bike Maintenance" to "Car Maintenance", "Bike Repairs" to "Car Maintenance",
        "Vehicle" to "Car Maintenance", "Education, development" to "Education", "Kitchen" to "Household",
        "Furniture" to "Household", "Home Maintenance" to "Household", "Free time" to "Leisure", "Kharcha" to "Misc",
        "Ammi" to "Family", "Alcohol, tobacco" to "Smoking", "Society" to "Society",
    )

    /** Wallet account name → account name used in Money Trail. */
    fun accountName(w: String): String = when (w.trim().uppercase()) {
        "NBP" -> "NBP"; "JS" -> "JS Bank"; "SC" -> "Standard Chartered"; else -> w.trim()
    }
    fun accountKind(w: String): String = when (w.trim().uppercase()) {
        "NBP", "JS", "SC", "SAVINGS", "SAVINGS LHR" -> "Bank"; else -> "Wallet"
    }

    fun plan(text: String): Plan {
        val lines = FinArt.parseCsv(text.removePrefix("﻿"))
        require(lines.isNotEmpty()) { "The file is empty" }
        val h = lines[0].withIndex().associate { it.value.trim() to it.index }
        require("account" in h && "amount" in h && "date" in h && "type" in h) { "This doesn't look like a Wallet export (missing columns)" }
        fun List<String>.get(c: String) = h[c]?.let { getOrNull(it) }?.trim().orEmpty()
        val df = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

        data class R(val expense: Boolean, val minor: Long, val ts: Long, val acc: String, val cat: String, val note: String?, val raw: String, val transfer: Boolean)
        val parsed = lines.drop(1).filter { it.size >= h.size - 2 && it.get("date").isNotEmpty() }.mapIndexedNotNull { idx, r ->
            val amount = try { BigDecimal(r.get("amount")) } catch (e: Exception) { return@mapIndexedNotNull null }
            val minor = amount.abs().movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
            if (minor == 0L) return@mapIndexedNotNull null
            val ts = try { df.parse(r.get("date"))!!.time } catch (e: Exception) { return@mapIndexedNotNull null }
            val expense = r.get("type").equals("Expenses", true) || amount.signum() < 0
            val labels = r.get("labels").split('|').map { it.trim() }.filter { it.isNotEmpty() }
            val note = listOfNotNull(r.get("note").ifBlank { null }, labels.takeIf { it.isNotEmpty() }?.joinToString(", "))
                .joinToString(" · ").ifBlank { null }
            val raw = "wallet|${r.get("date")}|${r.get("account")}|${r.get("category")}|$minor|${if (expense) "E" else "I"}|${r.get("note")}"
            R(expense, minor, ts, r.get("account"), r.get("category"), note, raw, r.get("transfer").equals("true", true))
        }.filter { !it.transfer }

        // Mirror incomes: you logged the same amount as income and expense on the same account
        val day = 86_400_000L
        val expenses = parsed.filter { it.expense }
        val used = HashSet<Int>()
        val mirrors = HashSet<R>()
        parsed.filter { !it.expense }.sortedBy { it.ts }.forEach { inc ->
            val best = expenses.withIndex()
                .filter { (i, e) -> i !in used && e.minor == inc.minor && e.acc == inc.acc && kotlin.math.abs(e.ts - inc.ts) <= day }
                .minByOrNull { (_, e) -> kotlin.math.abs(e.ts - inc.ts) }
            if (best != null) { used += best.index; mirrors += inc }
        }
        val kept = parsed.filter { it !in mirrors }
        val rows = kept.map { Row(it.expense, it.minor, it.ts, it.acc, it.cat, it.note, it.raw) }.sortedBy { it.ts }
        return Plan(
            rows, mirrors.size,
            rows.filter { it.expense }.groupingBy { it.walletCategory }.eachCount(),
            rows.groupingBy { it.account }.eachCount(),
            rows.minOfOrNull { it.ts }, rows.maxOfOrNull { it.ts },
        )
    }

    @Suppress("unused") private fun unused(x: BigDecimal) = x
}
