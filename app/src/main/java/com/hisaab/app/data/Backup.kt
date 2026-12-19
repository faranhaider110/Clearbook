package com.hisaab.app.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.room.withTransaction
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Backup files the user saves wherever they like (no cloud involved).
 * A file is plain JSON, or the same JSON locked with a password (PBKDF2 + AES-GCM).
 */
object Backup {
    class WrongPassword : Exception("That password doesn't open this backup")

    /** What a picked file turned out to be. */
    data class Info(val isBackup: Boolean, val locked: Boolean)

    data class Result(val added: Int, val skipped: Int)

    // ---------- writing ----------

    /** [withReceipts]: also put receipt photos in the file (much larger). [password]: lock the file. */
    suspend fun export(ctx: Context, uri: Uri, withReceipts: Boolean = false, password: String? = null) {
        val json = build(ctx, withReceipts).toString(if (password.isNullOrEmpty()) 2 else 0)
        val out = if (password.isNullOrEmpty()) json else lock(json, password).toString()
        ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(out.toByteArray()) } ?: error("Could not open file")
    }

    private suspend fun build(ctx: Context, withReceipts: Boolean): JSONObject {
        val dao = AppDb.get(ctx).dao()
        val photos = if (withReceipts) dao.allAttachments().groupBy { it.txnId } else emptyMap()
        val root = JSONObject()
        root.put("app", "hisaab").put("version", 4).put("exportedAt", System.currentTimeMillis())
        root.put("txns", JSONArray().apply {
            dao.allTxns().forEach { t ->
                put(JSONObject().put("id", t.id).put("amountMinor", t.amountMinor).put("type", t.type)
                    .put("accountId", t.accountId ?: JSONObject.NULL).put("category", t.category)
                    .put("merchant", t.merchant ?: JSONObject.NULL).put("note", t.note ?: JSONObject.NULL)
                    .put("last4", t.last4 ?: JSONObject.NULL).put("sourceKey", t.sourceKey)
                    .put("sourceLabel", t.sourceLabel).put("channel", t.channel).put("status", t.status)
                    .put("timestamp", t.timestamp).put("raw", t.raw)
                    .put("reviewedAt", t.reviewedAt ?: JSONObject.NULL)
                    .put("toAccountId", t.toAccountId ?: JSONObject.NULL)
                    .put("pairId", t.pairId ?: JSONObject.NULL)
                    .put("excluded", t.excluded)
                    .apply {
                        photos[t.id]?.let { list ->
                            put("receipts", JSONArray().apply {
                                list.forEach { a -> Receipts.jpeg(ctx, a.fileName)?.let { put(Base64.encodeToString(it, Base64.NO_WRAP)) } }
                            })
                        }
                    })
            }
        })
        root.put("accounts", JSONArray().apply {
            dao.accountList().forEach { a ->
                put(JSONObject().put("id", a.id).put("name", a.name).put("kind", a.kind)
                    .put("last4", a.last4 ?: JSONObject.NULL).put("openingMinor", a.openingMinor).put("countsIncome", a.countsIncome))
            }
        })
        root.put("categories", JSONArray().apply {
            dao.categoryList().forEach { c ->
                put(JSONObject().put("name", c.name).put("emoji", c.emoji).put("color", c.color).put("isIncome", c.isIncome).put("excluded", c.excluded))
            }
        })
        root.put("rules", JSONArray().apply {
            dao.ruleList().forEach { r ->
                put(JSONObject().put("kind", r.kind).put("pattern", r.pattern).put("label", r.label)
                    .put("accountId", r.accountId ?: JSONObject.NULL).put("category", r.category ?: JSONObject.NULL)
                    .put("enabled", r.enabled).put("hits", r.hits))
            }
        })
        root.put("sources", JSONArray().apply {
            dao.sourceList().forEach { s ->
                put(JSONObject().put("sourceKey", s.sourceKey).put("label", s.label)
                    .put("channel", s.channel).put("enabled", s.enabled).put("seen", s.seen))
            }
        })
        root.put("settings", JSONObject(Settings.export()))
        return root
    }

    /** A spreadsheet of counted and waiting transactions, for Excel / Google Sheets / other apps. */
    suspend fun exportCsv(ctx: Context, uri: Uri): Int {
        val dao = AppDb.get(ctx).dao()
        val acc = dao.accountList().associate { it.id to it.name }
        val df = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val tf = SimpleDateFormat("HH:mm", Locale.US)
        val rows = dao.allTxns().filter { it.status == TxnStatus.CONFIRMED || it.status == TxnStatus.PENDING }.sortedBy { it.timestamp }
        fun cell(s: String?) = (s ?: "").replace("\r", " ").replace("\n", " ").let {
            if (it.any { c -> c == ',' || c == '"' } || it.startsWith(" ")) "\"" + it.replace("\"", "\"\"") + "\"" else it
        }
        fun amount(minor: Long) = java.math.BigDecimal(minor).movePointLeft(2).toPlainString()
        val sb = StringBuilder("﻿")
        sb.append("Date,Time,Type,Amount,Currency,Account,To account,Category,Merchant,Note,Status,Counted\n")
        rows.forEach { t ->
            val type = when {
                t.isWithdrawal() -> "Cash withdrawal"
                t.type == TxnType.EXPENSE -> "Expense"
                t.type == TxnType.INCOME -> "Income"
                else -> "Transfer"
            }
            sb.append(listOf(df.format(Date(t.timestamp)), tf.format(Date(t.timestamp)), type,
                (if (t.type == TxnType.EXPENSE) "-" else "") + amount(t.amountMinor), Settings.currencyCode,
                t.accountId?.let { acc[it] }, t.toAccountId?.let { acc[it] }, t.category, t.merchant, t.note,
                if (t.status == TxnStatus.PENDING) "In review" else "Approved", if (t.excluded) "No" else "Yes",
            ).joinToString(",") { cell(it) }).append('\n')
        }
        ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(sb.toString().toByteArray()) } ?: error("Could not open file")
        return rows.size
    }

    // ---------- deleting data ----------

    /**
     * [everything] false: removes transactions and receipt photos only; accounts, categories, rules and settings stay.
     * [everything] true: removes all of it and puts Money Trail back to its first-run state.
     * Returns how many transactions were removed.
     */
    suspend fun wipe(ctx: Context, everything: Boolean): Int {
        val db = AppDb.get(ctx)
        val dao = db.dao()
        val photos = dao.allAttachments()
        val count = dao.allTxns().size
        db.withTransaction {
            dao.clearAttachments(); dao.clearTxns()
            if (everything) { dao.clearAccounts(); dao.clearCategories(); dao.clearRules(); dao.clearSources() }
        }
        photos.forEach { Receipts.delete(ctx, it.fileName) }
        Receipts.cleanOrphans(ctx)
        if (everything) {
            AppDb.reseed(db)
            Settings.resetAll()
        }
        return count
    }

    // ---------- password lock ----------

    private const val ITER = 150_000

    private fun key(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITER, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(bytes, "AES")
    }

    private fun lock(json: String, password: String): JSONObject {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes)
        val iv = ByteArray(12).also(rnd::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, iv))
        val data = c.doFinal(json.toByteArray())
        fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
        return JSONObject().put("app", "clearbook-locked").put("version", 1).put("kdf", "PBKDF2WithHmacSHA256")
            .put("iter", ITER).put("salt", b64(salt)).put("iv", b64(iv)).put("data", b64(data))
    }

    private fun unlock(o: JSONObject, password: String): String {
        fun b(k: String) = Base64.decode(o.getString(k), Base64.NO_WRAP)
        val salt = b("salt")
        val spec = PBEKeySpec(password.toCharArray(), salt, o.optInt("iter", ITER), 256)
        val k = SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, b("iv")))
        return try { c.doFinal(b("data")).decodeToString() } catch (e: javax.crypto.AEADBadTagException) { throw WrongPassword() }
    }

    // ---------- reading ----------

    fun read(ctx: Context, uri: Uri): String =
        ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: error("Could not read file")

    /** Is this text a Money Trail backup, and does it need a password? */
    fun inspect(text: String): Info {
        val t = text.trimStart('﻿', ' ', '\n', '\r', '\t')
        if (!t.startsWith("{")) return Info(false, false)
        val app = try { JSONObject(t).optString("app") } catch (e: Exception) { return Info(false, false) }
        return when (app) { "hisaab" -> Info(true, false); "clearbook-locked" -> Info(true, true); else -> Info(false, false) }
    }

    /** Turns file text into backup JSON, unlocking it first when needed. */
    fun open(text: String, password: String? = null): JSONObject {
        val o = JSONObject(text.trimStart('﻿'))
        val root = if (o.optString("app") == "clearbook-locked") {
            require(!password.isNullOrEmpty()) { "This backup is locked with a password" }
            JSONObject(unlock(o, password))
        } else o
        require(root.optString("app") == "hisaab") { "This isn't a Money Trail backup file" }
        return root
    }

    private fun JSONObject.str(k: String): String? = if (!has(k) || isNull(k)) null else optString(k)
    private fun JSONObject.lng(k: String): Long? = if (!has(k) || isNull(k)) null else getLong(k)
    private fun JSONArray?.objs() = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }

    private fun txnOf(it: JSONObject, acc: (Long?) -> Long?) = Txn(0, it.getLong("amountMinor"), it.getString("type"), acc(it.lng("accountId")),
        it.getString("category"), it.str("merchant"), it.str("note"), it.str("last4"), it.getString("sourceKey"),
        it.getString("sourceLabel"), it.getString("channel"), it.getString("status"),
        it.getLong("timestamp"), it.getString("raw"), it.lng("reviewedAt"),
        acc(it.lng("toAccountId")), null, it.optBoolean("excluded", false))

    /**
     * [merge] false: everything in Money Trail is replaced by the backup.
     * [merge] true: only what's missing is added; nothing already here is changed or removed.
     */
    suspend fun restore(ctx: Context, root: JSONObject, merge: Boolean): Result {
        val db = AppDb.get(ctx)
        val dao = db.dao()
        val tx = root.optJSONArray("txns").objs()
        val receipts = tx.map { o -> o.optJSONArray("receipts")?.let { a -> (0 until a.length()).map { a.getString(it) } } }
        val oldIds = tx.map { it.lng("id") }
        val pairs = tx.map { it.lng("pairId") }
        val backupAccounts = root.optJSONArray("accounts").objs().map {
            Account(it.getLong("id"), it.getString("name"), it.getString("kind"), it.str("last4"), it.optLong("openingMinor", 0), it.optBoolean("countsIncome", true))
        }
        val categories = root.optJSONArray("categories").objs().map {
            Category(it.getString("name"), it.getString("emoji"), it.getLong("color"), it.getBoolean("isIncome"), it.optBoolean("excluded", false))
        }
        val rulesRaw = root.optJSONArray("rules").objs()
        val sources = root.optJSONArray("sources").objs().map {
            Source(it.getString("sourceKey"), it.getString("label"), it.getString("channel"), it.optBoolean("enabled", true), it.optInt("seen", 0))
        }

        // Indexes (into the backup's list) of transactions that will be written, and their new ids
        val written = mutableListOf<Int>()
        lateinit var newIds: List<Long>
        var skipped = 0
        val oldPhotos = if (merge) emptyList() else dao.allAttachments()

        db.withTransaction {
            if (!merge) {
                dao.clearTxns(); dao.clearAccounts(); dao.clearCategories(); dao.clearRules(); dao.clearSources(); dao.clearAttachments()
                dao.insertAccounts(backupAccounts); dao.upsertCategories(categories)
                dao.insertRules(rulesRaw.map { ruleOf(it) { id -> id } }); dao.insertSources(sources)
                written += tx.indices
                newIds = dao.insertAll(tx.map { txnOf(it) { id -> id } })
            } else {
                // Accounts: reuse one that's clearly the same (name, or kind + last 4), otherwise add it
                val have = dao.accountList().toMutableList()
                val accMap = HashMap<Long, Long>()
                backupAccounts.forEach { a ->
                    val same = have.firstOrNull { it.name.equals(a.name, true) }
                        ?: a.last4?.let { l -> have.firstOrNull { it.kind == a.kind && it.last4 == l } }
                    accMap[a.id] = same?.id ?: dao.upsertAccount(a.copy(id = 0)).also { have += a.copy(id = it) }
                }
                val map: (Long?) -> Long? = { it?.let { id -> accMap[id] } }
                val catNames = dao.categoryList().map { it.name.lowercase() }.toSet()
                dao.upsertCategories(categories.filter { it.name.lowercase() !in catNames })
                val ruleKeys = dao.ruleList().map { "${it.kind}|${it.pattern.lowercase()}" }.toSet()
                dao.insertRules(rulesRaw.map { ruleOf(it, map) }.filter { "${it.kind}|${it.pattern.lowercase()}" !in ruleKeys }.distinctBy { "${it.kind}|${it.pattern.lowercase()}" })
                val srcKeys = dao.sourceList().map { it.sourceKey }.toSet()
                dao.insertSources(sources.filter { it.sourceKey !in srcKeys })
                val fresh = mutableListOf<Txn>()
                tx.forEachIndexed { i, o ->
                    val t = txnOf(o, map)
                    if (dao.exactCount(t.raw, t.timestamp) > 0) skipped++
                    else { written += i; fresh += t }
                }
                newIds = dao.insertAll(fresh)
            }
            // Re-link merged transfer halves to their new ids
            val idMap = HashMap<Long, Long>()
            written.forEachIndexed { k, i -> oldIds[i]?.let { idMap[it] = newIds[k] } }
            if (written.any { pairs[it] != null }) {
                val byId = dao.allTxns().associateBy { it.id }
                written.forEachIndexed { k, i ->
                    val p = pairs[i]?.let { idMap[it] } ?: return@forEachIndexed
                    byId[newIds[k]]?.let { dao.update(it.copy(pairId = p)) }
                }
            }
        }
        oldPhotos.forEach { Receipts.delete(ctx, it.fileName) }
        written.forEachIndexed { k, i ->
            receipts[i]?.forEach { b64 ->
                val name = Receipts.saveJpeg(ctx, Base64.decode(b64, Base64.NO_WRAP))
                dao.insertAttachment(Attachment(txnId = newIds[k], fileName = name, addedAt = System.currentTimeMillis()))
            }
        }
        if (!merge) root.optJSONObject("settings")?.let { s ->
            Settings.updateSmsCapture(s.optBoolean("smsCapture", true))
            Settings.updateNotifCapture(s.optBoolean("notifCapture", true))
            Settings.updateAutoApprove(s.optBoolean("autoApprove", false))
            Settings.updateApproveMode(s.optString("approveMode", "SMART"))
            Settings.updateReviewAbove(s.optLong("reviewAboveMinor", 5_000_000L))
            Settings.updateSkipKeywords(s.optString("skipKeywords", Settings.skipKeywords))
            Settings.updateIncludeKeywords(s.optString("includeKeywords", ""))
            Settings.updateCurrencyCode(s.optString("currencyCode", "PKR"))
            Settings.updateCurrencyMode(s.optString("currencyMode", "SYMBOL"))
            Settings.updateWithdrawalMode(s.optString("withdrawalMode", "").ifBlank { if (s.optBoolean("withdrawalsAsIncome", true)) "INCOME" else "EXPENSE" })
        }
        return Result(written.size, skipped)
    }

    /** Transfer rules keep the "from" account id in category, card rules keep the card id in pattern: remap those too. */
    private fun ruleOf(it: JSONObject, acc: (Long?) -> Long?): Rule {
        val kind = it.getString("kind")
        fun idText(s: String?) = s?.toLongOrNull()?.let { id -> acc(id)?.toString() } ?: s
        val pattern = if (kind == "CARD_FROM") idText(it.getString("pattern"))!! else it.getString("pattern")
        val category = if (kind == "TRANSFER") idText(it.str("category")) else it.str("category")
        return Rule(0, kind, pattern, it.getString("label"), acc(it.lng("accountId")), category, it.optBoolean("enabled", true), it.optInt("hits", 0))
    }
}
