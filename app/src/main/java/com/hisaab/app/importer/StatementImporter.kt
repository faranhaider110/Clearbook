package com.hisaab.app.importer

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.hisaab.app.data.AppDb
import com.hisaab.app.data.Txn
import com.hisaab.app.data.TxnStatus
import com.hisaab.app.data.TxnType
import com.hisaab.app.data.WITHDRAWAL
import com.hisaab.app.data.title
import com.hisaab.app.ingest.Ingest
import com.hisaab.app.parse.Parser
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Bank statement PDFs: the text is read on the phone, nothing leaves it. */
object StatementImporter {
    const val SOURCE = "statement"
    class NeedsPassword : Exception("This PDF is locked with a password")
    class WrongPassword : Exception("That password didn't open the PDF")

    /** Text of every page, in reading order. Throws NeedsPassword / WrongPassword for locked files. */
    suspend fun readText(ctx: Context, uri: Uri, password: String?): String = withContext(Dispatchers.IO) {
        PDFBoxResourceLoader.init(ctx.applicationContext)
        val input = ctx.contentResolver.openInputStream(uri) ?: throw IllegalStateException("Couldn't open the file")
        input.use { ins ->
            val doc = try { PDDocument.load(ins, password ?: "") }
            catch (e: InvalidPasswordException) { throw if (password.isNullOrEmpty()) NeedsPassword() else WrongPassword() }
            doc.use { d ->
                val stripper = PDFTextStripper().apply { sortByPosition = true }
                stripper.getText(d)
            }
        }
    }

    data class Result(val imported: Int, val toCheck: Int, val duplicates: Int, val already: Int)

    private const val DAY = 86_400_000L
    private fun dayOf(ts: Long) = java.util.Calendar.getInstance().apply {
        timeInMillis = ts; set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
        set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    /** Could this already recorded transaction be the same money movement as the statement row? (amount is already equal) */
    fun sameMovement(t: Txn, r: StatementPdf.Row, accountId: Long?): Boolean {
        val dayDiff = Math.abs(dayOf(t.timestamp) - dayOf(r.ts)) / DAY
        // Same day always; the day after only for a message, because banks often post the next day
        if (!(dayDiff == 0L || (dayDiff == 1L && (t.channel == "SMS" || t.channel == "NOTIF")))) return false
        return when {
            t.type == TxnType.TRANSFER ->
                if (r.expense) accountId == null || t.accountId == null || t.accountId == accountId
                else accountId == null || t.toAccountId == null || t.toAccountId == accountId
            r.expense -> (t.type == TxnType.EXPENSE || (t.type == TxnType.INCOME && t.category == WITHDRAWAL)) &&
                (accountId == null || t.accountId == null || t.accountId == accountId)
            else -> t.type == TxnType.INCOME && t.category != WITHDRAWAL &&
                (accountId == null || t.accountId == null || t.accountId == accountId)
        }
    }

    /**
     * Every row is compared with everything already recorded (messages, manual entries, other imports, pending or approved):
     * same amount, same day (or the next day for a message), same direction and account. Each existing transaction can
     * explain only one statement row, so two real payments of the same amount are not both thrown away.
     * Matches are saved as possible duplicates for you to confirm; rows whose direction was a guess wait in Review.
     */
    suspend fun import(ctx: Context, rows: List<StatementPdf.Row>, accountId: Long?): Result {
        val db = AppDb.get(ctx.applicationContext); val dao = db.dao()
        var imported = 0; var check = 0; var dups = 0; var already = 0
        db.withTransaction {
            val rules = dao.ruleList().filter { it.kind == Ingest.RULE_MERCHANT && it.enabled && it.category != null }
            val used = HashSet<Long>()          // existing transactions that already explain a statement row
            val batchRaws = HashSet<String>()   // rows added by this very import (never compared with each other)
            val seen = HashMap<String, Int>()
            for (r in rows.sortedBy { it.ts }) {
                val base = "statement|${r.ts}|${r.amountMinor}|${if (r.expense) "out" else "in"}|${r.description}"
                val n = (seen[base] ?: 0) + 1; seen[base] = n
                val raw = if (n == 1) base else "$base|#$n"       // two identical payments on one day stay two rows
                if (dao.exactCount(raw, r.ts) > 0) { already++; continue }
                val cash = r.expense && Regex("""(?i)\b(atm|cash withdrawal|cash wdl|cash w/d)\b""").containsMatchIn(r.description)
                val type = if (r.expense && !cash) TxnType.EXPENSE else TxnType.INCOME
                val category = when {
                    cash -> WITHDRAWAL
                    !r.expense -> "Received"
                    else -> rules.firstOrNull { r.description.lowercase().contains(it.pattern) }?.category ?: Parser.guessCategory(r.description, true)
                }
                val twin = dao.anyNear(r.amountMinor, r.ts - 2 * DAY, r.ts + 2 * DAY)
                    .filter { it.id !in used && it.raw !in batchRaws && sameMovement(it, r, accountId) }
                    .minByOrNull { Math.abs(dayOf(it.timestamp) - dayOf(r.ts)) * 10 + Math.abs(it.timestamp - r.ts) / DAY }
                if (twin != null) used += twin.id
                val status = when { twin != null -> TxnStatus.DUPLICATE; r.sure -> TxnStatus.CONFIRMED; else -> TxnStatus.PENDING }
                dao.insert(Txn(
                    amountMinor = r.amountMinor, type = type, accountId = accountId, category = category,
                    merchant = com.hisaab.app.ui.cleanName(r.description).take(60).ifBlank { null },
                    note = when {
                        twin != null -> "Same amount and day as “${twin.title()}” already in Money Trail"
                        !r.sure -> "Please check: the statement doesn't say clearly if this was money in or out"
                        else -> null
                    },
                    last4 = null, sourceKey = SOURCE, sourceLabel = "Imported · bank statement", channel = "IMPORT",
                    status = status, timestamp = r.ts, raw = raw,
                    reviewedAt = if (status == TxnStatus.CONFIRMED) System.currentTimeMillis() else null,
                ))
                batchRaws += raw
                when (status) { TxnStatus.DUPLICATE -> dups++; TxnStatus.PENDING -> check++; else -> imported++ }
            }
        }
        return Result(imported, check, dups, already)
    }
}
