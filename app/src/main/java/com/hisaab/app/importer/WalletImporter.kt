package com.hisaab.app.importer

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.hisaab.app.data.Account
import com.hisaab.app.data.AppDb
import com.hisaab.app.data.Category
import com.hisaab.app.data.Defaults
import com.hisaab.app.data.Txn
import com.hisaab.app.data.TxnStatus

object WalletImporter {
    const val SOURCE = "wallet"

    data class Result(
        val imported: Int, val already: Int, val duplicates: Int, val skippedOverlap: Int,
        val mirrorsIgnored: Int, val accountsCreated: Int, val categoriesCreated: Int,
    )

    private val NEW_EMOJI = mapOf("Gifts" to "🎁", "Smoking" to "🚬", "Society" to "🏘️", "Family" to "👪")

    suspend fun read(ctx: Context, uri: Uri): WalletCsv.Plan {
        val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: error("Couldn't open the file")
        return WalletCsv.plan(text)
    }

    /** First finArt date: Wallet entries from then on are covered by finArt/SMS and are skipped. */
    suspend fun overlapCutoff(ctx: Context): Long? = AppDb.get(ctx).dao().finArtRows().minOfOrNull { it.timestamp }

    suspend fun import(ctx: Context, plan: WalletCsv.Plan, categoryMap: Map<String, String>): Result {
        val db = AppDb.get(ctx); val dao = db.dao()
        var imported = 0; var already = 0; var dups = 0; var overlap = 0; var accCreated = 0; var catCreated = 0
        val cutoff = overlapCutoff(ctx)
        db.withTransaction {
            // Accounts: reuse by name, otherwise create
            val existing = dao.accountList().toMutableList()
            val idFor = mutableMapOf<String, Long>()
            for (w in plan.accounts.keys) {
                val name = WalletCsv.accountName(w)
                val found = existing.firstOrNull { it.name.equals(name, true) }
                    ?: existing.firstOrNull { it.name.substringBefore(" ••").equals(name, true) }
                idFor[w] = found?.id ?: dao.upsertAccount(Account(name = name, kind = WalletCsv.accountKind(w), last4 = null, countsIncome = true))
                    .also { existing += Account(it, name, WalletCsv.accountKind(w), null); accCreated++ }
            }
            // Categories
            val have = dao.categoryList().map { it.name.lowercase() }.toMutableSet()
            for (target in categoryMap.values.toSet() + "Received") if (target.lowercase() !in have) {
                val income = target == "Received"
                dao.upsertCategory(Category(target, NEW_EMOJI[target] ?: FinArt.emojiFor(target), Defaults.colorFor(target), income))
                have += target.lowercase(); catCreated++
            }
            // Transactions
            for (r in plan.rows) {
                if (cutoff != null && r.ts >= cutoff) { overlap++; continue }
                if (dao.exactCount(r.raw, r.ts) > 0) { already++; continue }
                val type = if (r.expense) "EXPENSE" else "INCOME"
                // Same payment already read from SMS (you scanned far back)? Let you decide in Review.
                val twin = dao.capturedNear(r.amountMinor, r.ts - 86_400_000L, r.ts + 86_400_000L).any { it.type == type }
                dao.insert(
                    Txn(
                        amountMinor = r.amountMinor, type = type, accountId = idFor[r.account],
                        category = if (r.expense) categoryMap[r.walletCategory] ?: r.walletCategory else "Received",
                        merchant = null, note = r.note, last4 = null,
                        sourceKey = SOURCE, sourceLabel = "Imported · manual", channel = "IMPORT",
                        status = if (twin) TxnStatus.DUPLICATE else TxnStatus.CONFIRMED, timestamp = r.ts, raw = r.raw,
                        reviewedAt = if (twin) null else System.currentTimeMillis(),
                    )
                )
                if (twin) dups++ else imported++
            }
        }
        return Result(imported, already, dups, overlap, plan.mirrorsIgnored, accCreated, catCreated)
    }
}
