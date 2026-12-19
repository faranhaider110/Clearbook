package com.hisaab.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object TxnType {
    const val EXPENSE = "EXPENSE"
    const val INCOME = "INCOME"
    const val TRANSFER = "TRANSFER"
}

object TxnStatus {
    const val PENDING = "PENDING"
    const val DUPLICATE = "DUPLICATE"
    const val CONFIRMED = "CONFIRMED"
    const val REJECTED = "REJECTED"
    /** The incoming half of a transfer that was merged into the outgoing half. */
    const val MERGED = "MERGED"
}

@Entity(tableName = "txns", indices = [Index("timestamp"), Index("status"), Index("sourceKey")])
data class Txn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amountMinor: Long,
    val type: String,
    val accountId: Long?,
    val category: String,
    val merchant: String?,
    val note: String?,
    val last4: String?,
    val sourceKey: String,
    val sourceLabel: String,
    val channel: String,          // SMS / NOTIF / MANUAL
    val status: String,
    val timestamp: Long,
    val raw: String,
    val reviewedAt: Long? = null,
    /** For TRANSFER: the account money went into (accountId is where it came from). */
    val toAccountId: Long? = null,
    /** For MERGED rows: id of the transfer they were merged into. */
    val pairId: Long? = null,
    /** You chose to leave this out of all totals (shown dimmed). */
    @androidx.room.ColumnInfo(defaultValue = "0") val excluded: Boolean = false,
)

fun Txn.isTransfer() = type == TxnType.TRANSFER
const val WITHDRAWAL = "Cash withdrawal"
/** ATM / cash withdrawal: stored as INCOME with the bank as account; money moves bank → Cash. */
fun Txn.isWithdrawal() = type == TxnType.INCOME && category == WITHDRAWAL
fun Txn.isExpense() = type == TxnType.EXPENSE
fun Txn.isIncome() = type == TxnType.INCOME
fun Txn.title() = merchant?.takeIf { it.isNotBlank() } ?: note?.takeIf { it.isNotBlank() } ?: category

@Entity(tableName = "accounts")
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: String,             // Bank / Wallet / Cash / Card
    val last4: String?,
    val openingMinor: Long = 0,
    /** Money coming in here counts as income. New accounts start as expense accounts (off); you turn it on for the ones you earn into. */
    @androidx.room.ColumnInfo(defaultValue = "1") val countsIncome: Boolean = false,
)

@Entity(tableName = "categories")
data class Category(
    @PrimaryKey val name: String,
    val emoji: String,
    val color: Long,
    val isIncome: Boolean,
    /** Transactions in this category are never counted in totals (e.g. loans, reimbursements). */
    @androidx.room.ColumnInfo(defaultValue = "0") val excluded: Boolean = false,
)

/** SENDER rule: sourceKey == pattern → account. MERCHANT rule: text contains pattern → category. */
@Entity(tableName = "rules")
data class Rule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val pattern: String,
    val label: String,
    val accountId: Long?,
    val category: String?,
    val enabled: Boolean = true,
    val hits: Int = 0,
)

/** Every SMS sender / app that has produced a transaction-looking message. */
@Entity(tableName = "sources")
data class Source(
    @PrimaryKey val sourceKey: String,
    val label: String,
    val channel: String,
    val enabled: Boolean = true,
    val seen: Int = 0,
)

/** How many transactions use each category (for picking the user's own name for a guessed category). */
data class CatUse(val name: String, val n: Int)

/** A receipt photo attached to a transaction (the image itself is stored encrypted, see Receipts). */
@Entity(tableName = "attachments", indices = [Index("txnId")])
data class Attachment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val txnId: Long,
    val fileName: String,
    val addedAt: Long,
)
