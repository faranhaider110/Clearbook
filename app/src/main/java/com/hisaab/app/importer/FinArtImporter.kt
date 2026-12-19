package com.hisaab.app.importer

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.hisaab.app.data.Account
import com.hisaab.app.data.AppDb
import com.hisaab.app.data.Category
import com.hisaab.app.data.Defaults
import com.hisaab.app.data.Rule
import com.hisaab.app.data.Txn
import com.hisaab.app.data.TxnStatus
import com.hisaab.app.ingest.Ingest

object FinArtImporter {
    data class Result(
        val imported: Int, val alreadyImported: Int, val matchedCaptured: Int,
        val accountsCreated: Int, val categoriesCreated: Int, val rulesCreated: Int,
        val skipped: Map<String, Int>,
        val doublesRemoved: Int = 0,
    )

    /**
     * Where an SMS exists twice (once from finArt, once from Money Trail's own scan): keep the copy you've
     * already approved; otherwise keep finArt's (it has your categories) and drop the unreviewed scan.
     * Manual finArt entries are never touched.
     */
    suspend fun removeDoubles(dao: com.hisaab.app.data.HisaabDao): Int {
        var n = 0
        for (f in dao.finArtRows()) {
            val tag = FinArt.tag(f.raw) ?: continue
            if (tag.origin != "SMS") continue
            val at = tag.smsTs ?: f.timestamp
            val twin = dao.capturedNear(f.amountMinor, at - Ingest.FINART_MATCH_MS, at + Ingest.FINART_MATCH_MS).firstOrNull() ?: continue
            if (twin.status == TxnStatus.CONFIRMED) {
                if (twin.category == "Other" && f.category != "Other") dao.update(twin.copy(category = f.category))
                dao.deleteTxn(f.id)
            } else {
                dao.update(twin.copy(status = TxnStatus.REJECTED, reviewedAt = System.currentTimeMillis()))
            }
            n++
        }
        return n
    }

    private const val SOURCE = "finart"

    suspend fun import(ctx: Context, uri: Uri): Result {
        val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            ?: error("Couldn't open the file")
        return import(ctx, FinArt.plan(text))
    }

    suspend fun import(ctx: Context, plan: FinArt.Plan): Result {
        val db = AppDb.get(ctx)
        val dao = db.dao()

        var accCreated = 0; var catCreated = 0; var ruleCreated = 0
        var imported = 0; var already = 0; var matched = 0; var doubles = 0

        db.withTransaction {
            // Accounts: reuse by name or last 4 digits, otherwise create
            val existing = dao.accountList().toMutableList()
            val idFor = mutableMapOf<String, Long>()
            for (a in plan.accounts) {
                val found = if (a.key == FinArt.CASH.key) existing.firstOrNull { it.kind == "Cash" }
                else existing.firstOrNull { it.name.equals(a.name, true) }
                    ?: a.last4?.let { l4 -> existing.firstOrNull { it.last4 == l4 && it.kind != "Cash" } }
                val id = found?.id ?: dao.upsertAccount(Account(name = a.name, kind = a.kind, last4 = a.last4, countsIncome = true)).also {
                    existing += Account(it, a.name, a.kind, a.last4); accCreated++
                }
                idFor[a.key] = id
            }

            // Categories: add any that don't exist yet
            val catNames = dao.categoryList().map { it.name.lowercase() }.toMutableSet()
            for (c in plan.categories) if (c.name.lowercase() !in catNames) {
                dao.upsertCategory(Category(c.name, c.emoji, c.color ?: Defaults.colorFor(c.name), false))
                catNames += c.name.lowercase(); catCreated++
            }

            // finArt's merchant → category mappings become Hisaab smart rules
            val rulePatterns = dao.ruleList().filter { it.kind == Ingest.RULE_MERCHANT }.map { it.pattern }.toMutableSet()
            for ((m, c) in plan.rules) if (m !in rulePatterns) {
                dao.upsertRule(Rule(kind = Ingest.RULE_MERCHANT, pattern = m, label = "Mentions “$m” (from finArt)",
                    accountId = null, category = c))
                rulePatterns += m; ruleCreated++
            }

            // Transactions
            val priorImports = dao.finArtRows().associateBy { FinArt.tag(it.raw)?.key }
            for (r in plan.rows) {
                val label = if (r.fromSms) "Imported · bank message" else "Imported · manual"
                // Imported before (old or new format): only refresh its tag, never add it again
                val ex = priorImports[r.key]
                if (ex != null) {
                    if (ex.raw != r.raw || ex.sourceLabel != label) dao.update(ex.copy(raw = r.raw, sourceLabel = label))
                    already++
                    continue
                }
                run {
                    // finArt read this from an SMS that Money Trail has already scanned → keep only one copy
                    val twin = if (r.fromSms) dao.capturedNear(r.amountMinor, (r.smsTs ?: r.ts) - Ingest.FINART_MATCH_MS,
                        (r.smsTs ?: r.ts) + Ingest.FINART_MATCH_MS).firstOrNull() else null
                    if (twin != null) {
                        matched++
                        // borrow finArt's category if Money Trail hadn't worked one out
                        if (twin.category == "Other" && r.category != "Other" && r.type == FinArt.EXPENSE)
                            dao.update(twin.copy(category = r.category))
                    } else {
                        val type = when (r.type) { FinArt.EXPENSE -> "EXPENSE"; FinArt.INCOME -> "INCOME"; else -> "TRANSFER" }
                        val accountId = when (r.type) {
                            FinArt.EXPENSE -> r.from?.let { idFor[it.key] }
                            FinArt.INCOME -> r.to?.let { idFor[it.key] }
                            else -> r.from?.let { idFor[it.key] }
                        }
                        dao.insert(
                            Txn(
                                amountMinor = r.amountMinor, type = type, accountId = accountId,
                                category = r.category, merchant = r.merchant, note = r.note, last4 = null,
                                sourceKey = SOURCE, sourceLabel = label, channel = "IMPORT",
                                status = TxnStatus.CONFIRMED, timestamp = r.ts, raw = r.raw,
                                toAccountId = if (type == "TRANSFER") r.to?.let { idFor[it.key] } else null,
                            )
                        )
                        imported++
                    }
                }
            }
            doubles = removeDoubles(dao)
        }
        return Result(imported, already, matched, accCreated, catCreated, ruleCreated, plan.skipped, doubles)
    }
}
