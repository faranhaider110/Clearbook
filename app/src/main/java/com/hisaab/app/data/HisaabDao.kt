package com.hisaab.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface HisaabDao {
    // Transactions
    @Query("SELECT * FROM txns WHERE status = 'CONFIRMED' ORDER BY timestamp DESC")
    fun confirmed(): Flow<List<Txn>>

    @Query("SELECT * FROM txns WHERE status IN ('PENDING','DUPLICATE') ORDER BY timestamp DESC")
    fun inbox(): Flow<List<Txn>>

    @Query("SELECT * FROM txns WHERE reviewedAt IS NOT NULL ORDER BY reviewedAt DESC LIMIT 100")
    fun reviewed(): Flow<List<Txn>>

    @Query("SELECT * FROM txns WHERE amountMinor = :amount AND timestamp BETWEEN :from AND :to AND status != 'REJECTED'")
    suspend fun near(amount: Long, from: Long, to: Long): List<Txn>

    @Query("SELECT COUNT(*) FROM txns WHERE raw = :raw AND timestamp = :ts")
    suspend fun exactCount(raw: String, ts: Long): Int

    @Query("SELECT * FROM txns WHERE status = 'PENDING'")
    suspend fun pendingList(): List<Txn>

    @Query("SELECT * FROM txns WHERE pairId = :id LIMIT 1")
    suspend fun pairedWith(id: Long): Txn?

    @Query("SELECT * FROM txns WHERE status = 'CONFIRMED' AND type IN ('EXPENSE','INCOME') ORDER BY timestamp")
    suspend fun confirmedSimple(): List<Txn>

    @Query("SELECT id FROM accounts WHERE kind = 'Cash' ORDER BY id LIMIT 1")
    suspend fun cashAccountId(): Long?

    @Query("SELECT * FROM txns")
    suspend fun allTxns(): List<Txn>

    @Insert suspend fun insert(t: Txn): Long
    @Insert suspend fun insertAll(t: List<Txn>): List<Long>
    @Update suspend fun update(t: Txn)

    @Query("DELETE FROM txns WHERE id = :id")
    suspend fun deleteTxn(id: Long)

    // ---- Receipt attachments ----
    @Query("SELECT * FROM attachments WHERE txnId = :txnId ORDER BY addedAt")
    fun attachmentsFor(txnId: Long): Flow<List<Attachment>>

    @Query("SELECT DISTINCT txnId FROM attachments")
    fun attachedTxnIds(): Flow<List<Long>>

    @Query("SELECT * FROM attachments")
    suspend fun allAttachments(): List<Attachment>

    @Insert
    suspend fun insertAttachment(a: Attachment): Long

    @Query("DELETE FROM attachments WHERE id = :id")
    suspend fun deleteAttachment(id: Long)

    @Query("SELECT id FROM txns")
    suspend fun allTxnIds(): List<Long>

    @Query("UPDATE txns SET accountId = NULL WHERE accountId = :accountId")
    suspend fun detachAccount(accountId: Long)

    @Query("UPDATE txns SET toAccountId = NULL WHERE toAccountId = :accountId")
    suspend fun detachToAccount(accountId: Long)

    // Applying rules to past transactions
    @Query("SELECT COUNT(*) FROM txns WHERE sourceKey IN (:keys) AND type != 'TRANSFER' AND status != 'REJECTED' AND status != 'MERGED' AND (accountId IS NULL OR accountId != :acc)")
    suspend fun countSenderPast(keys: List<String>, acc: Long): Int

    @Query("UPDATE txns SET accountId = :acc WHERE sourceKey IN (:keys) AND type != 'TRANSFER' AND status != 'REJECTED' AND status != 'MERGED'")
    suspend fun applySenderPast(keys: List<String>, acc: Long): Int

    @Query("SELECT COUNT(*) FROM txns WHERE type = 'EXPENSE' AND status IN ('CONFIRMED','PENDING') AND category != :cat AND (LOWER(IFNULL(merchant,'')) LIKE '%' || :p || '%' OR LOWER(raw) LIKE '%' || :p || '%')")
    suspend fun countMerchantPast(p: String, cat: String): Int

    @Query("UPDATE txns SET category = :cat WHERE type = 'EXPENSE' AND status IN ('CONFIRMED','PENDING') AND (LOWER(IFNULL(merchant,'')) LIKE '%' || :p || '%' OR LOWER(raw) LIKE '%' || :p || '%')")
    suspend fun applyMerchantPast(p: String, cat: String): Int

    @Query("SELECT * FROM txns WHERE sourceKey = 'finart' AND amountMinor = :amount AND raw LIKE 'finArt|SMS|%'")
    suspend fun finArtSmsByAmount(amount: Long): List<Txn>

    @Query("SELECT * FROM txns WHERE sourceKey = 'finart'")
    suspend fun finArtRows(): List<Txn>

    @Query("SELECT * FROM txns WHERE channel IN ('SMS','NOTIF') AND amountMinor = :amount AND timestamp BETWEEN :from AND :to AND status NOT IN ('REJECTED','MERGED')")
    suspend fun capturedNear(amount: Long, from: Long, to: Long): List<Txn>

    /** Every recorded transaction (SMS, manual, imported, pending or approved) with this amount in a time range. */
    @Query("SELECT * FROM txns WHERE amountMinor = :amount AND timestamp BETWEEN :from AND :to AND status NOT IN ('REJECTED','MERGED','DUPLICATE')")
    suspend fun anyNear(amount: Long, from: Long, to: Long): List<Txn>

    // Merging accounts
    @Query("UPDATE txns SET accountId = :into WHERE accountId = :from")
    suspend fun moveTxnAccount(from: Long, into: Long)

    @Query("UPDATE txns SET toAccountId = :into WHERE toAccountId = :from")
    suspend fun moveTxnToAccount(from: Long, into: Long)

    @Query("UPDATE rules SET accountId = :into WHERE accountId = :from")
    suspend fun moveRules(from: Long, into: Long)

    @Query("DELETE FROM txns WHERE type = 'TRANSFER' AND accountId IS NOT NULL AND accountId = toAccountId")
    suspend fun deleteSelfTransfers()

    @Query("UPDATE txns SET type = 'EXPENSE', category = 'Transfer', toAccountId = NULL WHERE type = 'TRANSFER' AND toAccountId = :acc")
    suspend fun transfersToExpense(acc: Long)

    // Accounts
    @Query("SELECT * FROM accounts ORDER BY name")
    fun accounts(): Flow<List<Account>>

    @Query("SELECT * FROM accounts")
    suspend fun accountList(): List<Account>

    @Upsert suspend fun upsertAccount(a: Account): Long

    @Query("DELETE FROM accounts WHERE id = :id")
    suspend fun deleteAccount(id: Long)

    // Category rename
    @Query("UPDATE txns SET category = :to WHERE category = :from")
    suspend fun renameTxnCategory(from: String, to: String)

    @Query("UPDATE rules SET category = :to WHERE category = :from")
    suspend fun renameRuleCategory(from: String, to: String)

    // Categories
    @Query("SELECT * FROM categories ORDER BY isIncome, name")
    fun categories(): Flow<List<Category>>

    @Query("SELECT * FROM categories")
    suspend fun categoryList(): List<Category>

    @Query("SELECT category AS name, COUNT(*) AS n FROM txns WHERE status != 'REJECTED' GROUP BY category")
    suspend fun categoryUsage(): List<CatUse>

    @Upsert suspend fun upsertCategory(c: Category)
    @Upsert suspend fun upsertCategories(c: List<Category>)

    @Query("DELETE FROM categories WHERE name = :name")
    suspend fun deleteCategory(name: String)

    // Rules
    @Query("SELECT * FROM rules ORDER BY kind DESC, label")
    fun rules(): Flow<List<Rule>>

    @Query("SELECT * FROM rules WHERE enabled = 1")
    suspend fun enabledRules(): List<Rule>

    @Query("SELECT * FROM rules")
    suspend fun ruleList(): List<Rule>

    @Upsert suspend fun upsertRule(r: Rule): Long

    @Query("DELETE FROM rules WHERE id = :id")
    suspend fun deleteRule(id: Long)

    @Query("UPDATE rules SET hits = hits + 1 WHERE id = :id")
    suspend fun hitRule(id: Long)

    // Sources
    @Query("SELECT * FROM sources ORDER BY seen DESC")
    fun sources(): Flow<List<Source>>

    @Query("SELECT * FROM sources")
    suspend fun sourceList(): List<Source>

    @Query("SELECT * FROM sources WHERE sourceKey = :key")
    suspend fun source(key: String): Source?

    @Upsert suspend fun upsertSource(s: Source)

    // Restore
    @Query("DELETE FROM txns") suspend fun clearTxns()
    @Query("DELETE FROM attachments") suspend fun clearAttachments()
    @Query("DELETE FROM accounts") suspend fun clearAccounts()
    @Query("DELETE FROM categories") suspend fun clearCategories()
    @Query("DELETE FROM rules") suspend fun clearRules()
    @Query("DELETE FROM sources") suspend fun clearSources()
    @Insert suspend fun insertAccounts(a: List<Account>)
    @Insert suspend fun insertRules(r: List<Rule>)
    @Insert suspend fun insertSources(s: List<Source>)
}
