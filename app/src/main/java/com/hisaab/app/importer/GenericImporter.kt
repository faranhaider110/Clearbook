package com.hisaab.app.importer

import android.content.Context
import androidx.room.withTransaction
import com.hisaab.app.data.Account
import com.hisaab.app.data.AppDb
import com.hisaab.app.data.Category
import com.hisaab.app.data.Defaults
import com.hisaab.app.data.Txn
import com.hisaab.app.data.TxnStatus
import com.hisaab.app.parse.Parser

object GenericImporter {
    const val SOURCE = "csv"
    data class Result(val imported: Int, val already: Int, val duplicates: Int, val accountsCreated: Int, val categoriesCreated: Int)

    /** [defaultAccountId] is used for rows without an account column/value. */
    suspend fun import(ctx: Context, rows: List<GenericCsv.Row>, defaultAccountId: Long?): Result {
        val db = AppDb.get(ctx); val dao = db.dao()
        var imported = 0; var already = 0; var dups = 0; var accCreated = 0; var catCreated = 0
        db.withTransaction {
            val accounts = dao.accountList().toMutableList()
            val cats = dao.categoryList().toMutableList()
            val rules = dao.ruleList().filter { it.kind == com.hisaab.app.ingest.Ingest.RULE_MERCHANT && it.enabled && it.category != null }
            for (r in rows) {
                if (dao.exactCount(r.raw, r.ts) > 0) { already++; continue }
                val accId = r.account?.let { name ->
                    accounts.firstOrNull { it.name.equals(name, true) }?.id
                        ?: dao.upsertAccount(Account(name = name, kind = "Bank", last4 = null, countsIncome = true)).also {
                            accounts += Account(it, name, "Bank", null); accCreated++
                        }
                } ?: defaultAccountId
                val category = when {
                    !r.expense -> "Received"
                    r.category != null -> cats.firstOrNull { it.name.equals(r.category, true) }?.name
                        ?: r.category.also {
                            dao.upsertCategory(Category(it, FinArt.emojiFor(it), Defaults.colorFor(it), false))
                            cats += Category(it, FinArt.emojiFor(it), Defaults.colorFor(it), false); catCreated++
                        }
                    else -> r.note?.lowercase()?.let { n -> rules.firstOrNull { n.contains(it.pattern) }?.category }
                        ?: Parser.guessCategory(r.note.orEmpty(), true)
                }
                val type = if (r.expense) "EXPENSE" else "INCOME"
                val twin = dao.capturedNear(r.amountMinor, r.ts - 86_400_000L, r.ts + 86_400_000L).any { it.type == type }
                dao.insert(Txn(
                    amountMinor = r.amountMinor, type = type, accountId = accId, category = category,
                    merchant = r.note?.let { com.hisaab.app.ui.cleanName(it) }?.take(60), note = null, last4 = null,
                    sourceKey = SOURCE, sourceLabel = "Imported · manual", channel = "IMPORT",
                    status = if (twin) TxnStatus.DUPLICATE else TxnStatus.CONFIRMED, timestamp = r.ts, raw = r.raw,
                    reviewedAt = if (twin) null else System.currentTimeMillis(),
                ))
                if (twin) dups++ else imported++
            }
        }
        return Result(imported, already, dups, accCreated, catCreated)
    }
}
