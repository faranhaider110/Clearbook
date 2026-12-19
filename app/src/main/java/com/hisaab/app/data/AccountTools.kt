package com.hisaab.app.data

import android.content.Context
import androidx.room.withTransaction
import com.hisaab.app.importer.FinArt
import com.hisaab.app.ingest.Ingest

/** Merging, tidying and sender-linking for accounts. */
object AccountTools {

    private fun baseName(a: Account) = a.name.substringBefore(" ••").trim()
    private fun isPlaceholder(a: Account) = baseName(a).equals("Account", true)

    /** Groups of accounts that are really the same bank (e.g. "ALFALAH ••6561", "ALFALAH ••4579", "Bank Alfalah"). */
    fun duplicateGroups(accounts: List<Account>): List<List<Account>> =
        accounts.filter { it.kind != "Cash" && !isPlaceholder(it) }
            .groupBy { FinArt.normalizeBank(baseName(it).removePrefix("Bank ").let { n -> if (n.equals("Alfalah", true)) "ALFALAH" else n }) }
            .values.filter { it.size > 1 }

    fun placeholders(accounts: List<Account>) = accounts.filter { isPlaceholder(it) }

    suspend fun merge(ctx: Context, from: Account, into: Account) {
        val db = AppDb.get(ctx); val dao = db.dao()
        db.withTransaction {
            dao.moveTxnAccount(from.id, into.id); dao.moveTxnToAccount(from.id, into.id); dao.moveRules(from.id, into.id)
            dao.upsertAccount(into.copy(openingMinor = into.openingMinor + from.openingMinor))
            dao.deleteAccount(from.id)
            dao.deleteSelfTransfers()
        }
    }

    /** Deletes accounts; their transactions stay (without an account), sender links are removed. */
    suspend fun delete(ctx: Context, accounts: List<Account>) {
        val db = AppDb.get(ctx); val dao = db.dao()
        db.withTransaction {
            val rules = dao.ruleList()
            for (a in accounts) {
                dao.detachAccount(a.id); dao.detachToAccount(a.id)
                rules.filter { it.accountId == a.id }.forEach { dao.deleteRule(it.id) }
                dao.deleteAccount(a.id)
            }
        }
    }

    /** One account per bank: merges duplicates and removes "Account ••1234" placeholders. Returns accounts removed. */
    suspend fun tidy(ctx: Context): Int {
        val db = AppDb.get(ctx); val dao = db.dao()
        var removed = 0
        db.withTransaction {
            val all = dao.accountList()
            for (group in duplicateGroups(all)) {
                val key = FinArt.normalizeBank(baseName(group.first()))
                val target = group.firstOrNull { !it.name.contains("••") } ?: group.first()
                val name = FinArt.friendlyBankName(key, baseName(target))
                dao.upsertAccount(target.copy(name = name, last4 = null,
                    openingMinor = group.sumOf { it.openingMinor }))
                for (a in group) if (a.id != target.id) {
                    dao.moveTxnAccount(a.id, target.id); dao.moveTxnToAccount(a.id, target.id); dao.moveRules(a.id, target.id)
                    dao.deleteAccount(a.id); removed++
                }
            }
            for (p in placeholders(dao.accountList())) {
                dao.transfersToExpense(p.id); dao.detachAccount(p.id)
                dao.deleteAccount(p.id); removed++
            }
            dao.deleteSelfTransfers()
            // Single-word bank names get friendly names too
            dao.accountList().filter { it.kind != "Cash" && !it.name.contains("••") }.forEach { a ->
                val nice = FinArt.friendlyBankName(FinArt.normalizeBank(a.name), a.name)
                if (nice != a.name) dao.upsertAccount(a.copy(name = nice))
            }
        }
        return removed
    }

    /** Sender keys (e.g. "sms:8287", "app:com.hbl...") currently linked to this account. */
    fun linkedSenders(rules: List<Rule>, accountId: Long) =
        rules.filter { it.kind == Ingest.RULE_SENDER && it.accountId == accountId }.map { it.pattern }.toSet()

    suspend fun pastCount(ctx: Context, accountId: Long, keys: Set<String>): Int =
        if (keys.isEmpty()) 0 else AppDb.get(ctx).dao().countSenderPast(keys.toList(), accountId)

    /** Applies any rule to existing transactions. Returns how many changed. */
    suspend fun applyRuleToPast(ctx: Context, r: Rule): Int {
        val dao = AppDb.get(ctx).dao()
        return when (r.kind) {
            Ingest.RULE_SENDER -> r.accountId?.let { dao.applySenderPast(listOf(r.pattern), it) } ?: 0
            Ingest.RULE_MERCHANT -> r.category?.let { dao.applyMerchantPast(r.pattern, it) } ?: 0
            else -> 0
        }
    }

    suspend fun ruleCountPast(ctx: Context, r: Rule): Int {
        val dao = AppDb.get(ctx).dao()
        return when (r.kind) {
            Ingest.RULE_SENDER -> r.accountId?.let { dao.countSenderPast(listOf(r.pattern), it) } ?: 0
            Ingest.RULE_MERCHANT -> r.category?.let { dao.countMerchantPast(r.pattern, it) } ?: 0
            else -> 0
        }
    }

    suspend fun setSenders(ctx: Context, accountId: Long, keys: Set<String>, labels: Map<String, String>, applyPast: Boolean = false) {
        val dao = AppDb.get(ctx).dao()
        val rules = dao.ruleList().filter { it.kind == Ingest.RULE_SENDER }
        // unlink removed
        rules.filter { it.accountId == accountId && it.pattern !in keys }.forEach { dao.deleteRule(it.id) }
        // link (or move) chosen
        for (k in keys) {
            val existing = rules.firstOrNull { it.pattern == k }
            val label = "From ${labels[k] ?: k.substringAfter(':')}"
            if (existing == null) dao.upsertRule(Rule(kind = Ingest.RULE_SENDER, pattern = k, label = label, accountId = accountId, category = null))
            else if (existing.accountId != accountId) dao.upsertRule(existing.copy(accountId = accountId, enabled = true))
        }
        if (applyPast && keys.isNotEmpty()) dao.applySenderPast(keys.toList(), accountId)
        Ingest.applyRulesToInbox(ctx)
    }
}
