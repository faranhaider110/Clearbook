package com.hisaab.app.ingest

import android.content.Context
import android.provider.Telephony
import com.hisaab.app.data.AppDb
import com.hisaab.app.data.Rule
import com.hisaab.app.data.Settings
import com.hisaab.app.data.Source
import com.hisaab.app.data.Txn
import com.hisaab.app.data.TxnStatus
import com.hisaab.app.data.TxnType
import com.hisaab.app.parse.Parser
import com.hisaab.app.parse.Templates
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

object Ingest {
    private const val DEDUPE_WINDOW_MS = 3 * 60 * 1000L
    /** An order email and the bank charge for it can be hours apart. */
    private const val EMAIL_DEDUPE_WINDOW_MS = 6 * 60 * 60 * 1000L
    private val lock = Mutex()

    const val RULE_SENDER = "SENDER"
    const val RULE_MERCHANT = "MERCHANT"
    /** Payee/sender name that is actually one of the user's own accounts. */
    const val RULE_TRANSFER = "TRANSFER"
    /** A message format learned from one of your corrections (see Templates). */
    const val RULE_TEMPLATE = "TEMPLATE"
    /** "Card bills to card <pattern=id> are paid from account <accountId>". */
    const val RULE_CARD_FROM = "CARD_FROM"
    private const val TRANSFER_WINDOW_MS = 30 * 60 * 1000L
    const val FINART_MATCH_MS = 3 * 60 * 1000L

    /** Email apps: their notifications are split by sender. */
    val EMAIL_PACKAGES = setOf(
        "com.google.android.gm", "com.microsoft.office.outlook", "com.yahoo.mobile.client.android.mail",
        "com.samsung.android.email.provider", "ch.protonmail.android", "com.google.android.gm.lite",
    )

    val IGNORED_PACKAGES = setOf(
        "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.facebook.orca",
        "com.facebook.katana", "com.instagram.android", "com.snapchat.android",
        "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms",
        "com.android.systemui", "android", "com.discord", "com.slack", "com.microsoft.teams",
    )

    enum class Outcome { ADDED, DUPLICATE, ALREADY_HAVE, SKIPPED, NOT_TRANSACTION }

    suspend fun handle(ctx: Context, key: String, label: String, channel: String, text: String, ts: Long): Outcome {
        val who = if (key.startsWith("sms:")) key.removePrefix("sms:") else label
        fun log(why: String) = ActivityLog.add(ctx, who, why)
        if (channel == "SMS" && !Settings.smsCapture) { log("Skipped: SMS reading is switched off"); return Outcome.SKIPPED }
        if (channel == "NOTIF" && !Settings.notifCapture) { log("Skipped: app alert reading is switched off"); return Outcome.SKIPPED }
        val lower = text.lowercase()
        // Your filters are checked first: "Skip" always wins, "Always read" bypasses the built-in filters.
        if (Settings.matchesAny(text, Settings.keywordList(Settings.skipKeywords))) { log("Skipped: it contains one of your words to skip"); return Outcome.SKIPPED }
        val force = Settings.matchesAny(text, Settings.keywordList(Settings.includeKeywords))
        // A format you've taught for this sender wins; otherwise the general reader
        val taught = AppDb.get(ctx).dao().enabledRules().filter { it.kind == RULE_TEMPLATE }
            .mapNotNull { r -> Templates.decode(r.pattern, r.label)?.takeIf { it.first == key }?.second }
        val p = taught.firstNotNullOfOrNull { Templates.read(text, it) }
            ?: Parser.parse(text, force) ?: run { log("Not read as a transaction"); return Outcome.NOT_TRANSACTION }

        val dao = AppDb.get(ctx).dao()
        return lock.withLock {
            if (dao.exactCount(text, ts) > 0) { log("Already have this message"); return@withLock Outcome.ALREADY_HAVE }
            // Already in the books from a finArt import that came from this same SMS → skip it entirely
            if (dao.finArtSmsByAmount(p.amountMinor).any { f ->
                    val sts = com.hisaab.app.importer.FinArt.tag(f.raw)?.smsTs ?: f.timestamp
                    kotlin.math.abs(sts - ts) <= FINART_MATCH_MS
                }) { log("Already have it (imported earlier)"); return@withLock Outcome.ALREADY_HAVE }
            val src = dao.source(key)
            if (src?.enabled == false) { log("Skipped: this sender is turned off"); return@withLock Outcome.SKIPPED }

            // A cancelled card transaction undoes the earlier charge: cancel that charge instead of adding anything new
            val week = 7L * 24 * 60 * 60 * 1000
            fun sameCharge(o: Txn) = o.type == TxnType.EXPENSE && o.amountMinor == p.amountMinor &&
                o.status != TxnStatus.REJECTED && o.status != TxnStatus.MERGED &&
                (p.last4 == null || o.last4 == null || o.last4 == p.last4)
            if (p.cancelled) {
                dao.upsertSource(Source(key, label, channel, true, (src?.seen ?: 0) + 1))
                val original = dao.near(p.amountMinor, ts - week, ts).filter(::sameCharge).maxByOrNull { it.timestamp }
                val stamp = java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(ts))
                original?.let { dao.update(it.copy(status = TxnStatus.REJECTED, reviewedAt = System.currentTimeMillis(), note = "Cancelled by the bank on $stamp")) }
                // Keep the cancellation on record (not counted), so a charge that arrives later is cancelled too
                dao.insert(Txn(amountMinor = p.amountMinor, type = TxnType.INCOME, accountId = null, category = "Other",
                    merchant = p.merchant, note = if (original != null) "Cancelled an earlier charge" else "Cancellation (no earlier charge found)",
                    last4 = p.last4, sourceKey = key, sourceLabel = label, channel = channel, status = TxnStatus.REJECTED,
                    timestamp = ts, raw = text, reviewedAt = System.currentTimeMillis()))
                log("Cancelled an earlier charge")
                return@withLock Outcome.ADDED
            }
            dao.upsertSource(Source(key, label, channel, true, (src?.seen ?: 0) + 1))

            var type = if (p.isDebit) TxnType.EXPENSE else TxnType.INCOME
            val rules = dao.enabledRules()
            val senderRule = rules.firstOrNull { it.kind == RULE_SENDER && it.pattern == key }
            // An alert email from your bank (e.g. "myABL") belongs to that bank's account
            val mailBank = if (key.startsWith("mail:")) Parser.bankOf(label.substringBefore(" · "))?.first else null
            // Your account/card number in the message beats the sender link (one bank can send card and account alerts)
            // Two accounts can share an ending (e.g. two cards both ending 4579): then the sender link and the bank name decide
            var accountId = p.last4?.let { l4 ->
                val same = dao.accountList().filter { it.last4 == l4 }
                when {
                    same.size == 1 -> same[0].id
                    same.isEmpty() -> null
                    else -> same.firstOrNull { it.id == senderRule?.accountId }?.id
                        ?: same.firstOrNull { a -> p.bank != null && a.name.contains(bankWord(p.bank), true) }?.id
                }
            }
                ?: senderRule?.accountId
                ?: mailBank?.let { b -> dao.accountList().firstOrNull { it.kind != "Card" && it.name.contains(b, true) }?.id }
                ?: autoAccount(dao, key, label, p, text)
            var toAccountId: Long? = null
            val merchantRule = matchMerchant(rules, p.merchant, lower)
            // "Money between account A and my account B when the message mentions this name / ··ending" rules
            val transferRule = rules.firstOrNull { r ->
                r.kind == RULE_TRANSFER && r.accountId != null && r.accountId != accountId &&
                    (r.category == null || r.category == accountId?.toString()) &&
                    (if (r.pattern.matches(Regex("""\d{3,4}""")))
                        p.otherLast4?.endsWith(r.pattern) == true || Regex("""[*xX•.]{2,}\d*${r.pattern}\b""").containsMatchIn(text)
                    else p.merchant?.lowercase()?.contains(r.pattern) == true || lower.contains(r.pattern))
            }
            senderRule?.let { dao.hitRule(it.id) }
            var category = merchantRule?.category
                ?: resolveCategory(dao, if (p.person && p.isDebit) "Sent to people" else Parser.guessCategory(text, p.isDebit))

            when {
                // ATM / cash withdrawal: counted as income, account = the bank in the SMS (money moves bank → Cash)
                p.cashWithdrawal -> {
                    type = TxnType.INCOME; category = com.hisaab.app.data.WITHDRAWAL
                }
                // Credit card bill payment: bank → card, excluded from spending (card purchases already counted)
                p.cardPayment -> {
                    type = TxnType.TRANSFER; category = "Transfer"
                    val all = dao.accountList()
                    val cards = all.filter { it.kind == "Card" }
                    val card = (cards.firstOrNull { p.last4 != null && it.last4 == p.last4 }
                        ?: cards.firstOrNull { c -> p.bank != null && c.name.contains(bankWord(p.bank), true) }
                        ?: cards.singleOrNull())?.id
                    if (p.isDebit) toAccountId = card ?: toAccountId
                    else {
                        // The card company says "payment received": money went INTO the card, from your usual paying account
                        toAccountId = card ?: accountId?.takeIf { id -> all.any { it.id == id && it.kind == "Card" } } ?: accountId
                        accountId = rules.firstOrNull { it.kind == RULE_CARD_FROM && it.pattern == toAccountId.toString() }?.accountId
                    }
                }
                // Payee is one of my own accounts
                transferRule != null -> {
                    dao.hitRule(transferRule.id)
                    category = "Transfer"
                    if (p.isDebit) { type = TxnType.TRANSFER; toAccountId = transferRule.accountId }
                    else { type = TxnType.TRANSFER; toAccountId = accountId; accountId = transferRule.accountId }
                }
                else -> merchantRule?.let { dao.hitRule(it.id) }
            }

            val incomplete = Parser.maybeIncomplete(text)
            val probe = Txn(amountMinor = p.amountMinor, type = type, accountId = accountId, category = category,
                merchant = p.merchant ?: if (key.startsWith("mail:")) label.substringBefore(" · ") else null,
                note = if (incomplete) "Amount may be incomplete. Check the email for the full total." else null,
                last4 = p.last4, sourceKey = key, sourceLabel = label,
                channel = channel, status = TxnStatus.PENDING, timestamp = ts, raw = text)
            val dup = dao.near(p.amountMinor, ts - EMAIL_DEDUPE_WINDOW_MS, ts + EMAIL_DEDUPE_WINDOW_MS).any { isDuplicate(probe, it) }
            val confident = merchantRule != null || transferRule != null || p.cashWithdrawal || p.cardPayment ||
                (category != "Other" && category != "Received")
            val accountKnown = accountId != null || (type == TxnType.TRANSFER && toAccountId != null)
            // Order/receipt emails need a look unless you've linked that sender to an account
            val unlinkedEmail = key.startsWith("mail:") && senderRule == null
            val status = when {
                dup -> TxnStatus.DUPLICATE
                incomplete || unlinkedEmail || p.confidence < 0.6f -> TxnStatus.PENDING
                Settings.approveMode == "LINKED" && senderRule != null -> TxnStatus.CONFIRMED
                Settings.approveMode == "SMART" && accountKnown && confident &&
                    p.amountMinor <= Settings.reviewAboveMinor -> TxnStatus.CONFIRMED
                else -> TxnStatus.PENDING
            }
            val newTxn = Txn(
                amountMinor = p.amountMinor, type = type, accountId = accountId, category = category,
                merchant = p.merchant ?: if (key.startsWith("mail:")) label.substringBefore(" · ") else null,
                note = when {
                    incomplete -> "Amount may be incomplete. Check the email for the full total."
                    p.confidence < 0.6f && p.notes.isNotEmpty() -> "Please check: " + p.notes.joinToString("; ").lowercase()
                    else -> null
                },
                last4 = p.last4, sourceKey = key,
                sourceLabel = label, channel = channel, status = status, timestamp = ts, raw = text,
                reviewedAt = if (status == TxnStatus.CONFIRMED) System.currentTimeMillis() else null,
                toAccountId = toAccountId,
            )
            // Was this charge already cancelled (the cancellation message was read first)?
            val cancelledLater = type == TxnType.EXPENSE && dao.near(p.amountMinor, ts, ts + week).any {
                it.status == TxnStatus.REJECTED && it.note?.startsWith("Cancellation") == true &&
                    (p.last4 == null || it.last4 == null || it.last4 == p.last4)
            }
            val id = dao.insert(if (cancelledLater) newTxn.copy(status = TxnStatus.REJECTED, reviewedAt = System.currentTimeMillis(),
                note = "Cancelled by the bank") else newTxn)
            if (!dup && type != TxnType.TRANSFER && !p.cashWithdrawal && !p.cardPayment) tryPair(dao, newTxn.copy(id = id))
            if (!dup && p.cardPayment) matchCardPayment(dao, newTxn.copy(id = id))
            log(when {
                cancelledLater -> "Cancelled by the bank"
                dup -> "Duplicate, see the Duplicates tab"
                status == TxnStatus.CONFIRMED -> "Added to your transactions"
                else -> "Sent to Review"
            })
            if (dup) Outcome.DUPLICATE else Outcome.ADDED
        }
    }

    // ---------------- Transfers ----------------

    /** If an opposite-direction txn with the same amount arrived from another account recently, merge them into one transfer. */
    private suspend fun tryPair(dao: com.hisaab.app.data.HisaabDao, t: Txn) {
        val opposite = if (t.type == TxnType.EXPENSE) TxnType.INCOME else TxnType.EXPENSE
        val other = dao.near(t.amountMinor, t.timestamp - TRANSFER_WINDOW_MS, t.timestamp + TRANSFER_WINDOW_MS)
            .filter {
                it.id != t.id && it.type == opposite && it.category != com.hisaab.app.data.WITHDRAWAL &&
                    (it.status == TxnStatus.PENDING || it.status == TxnStatus.CONFIRMED) &&
                    it.sourceKey != t.sourceKey &&
                    (it.accountId == null || t.accountId == null || it.accountId != t.accountId)
            }
            .minByOrNull { kotlin.math.abs(it.timestamp - t.timestamp) } ?: return
        if (t.type == TxnType.EXPENSE) mergeInto(dao, t, other) else mergeInto(dao, other, t)
    }

    private suspend fun mergeInto(dao: com.hisaab.app.data.HisaabDao, debit: Txn, credit: Txn) {
        val bothConfirmed = debit.status == TxnStatus.CONFIRMED && credit.status == TxnStatus.CONFIRMED
        dao.update(debit.copy(
            type = TxnType.TRANSFER, toAccountId = credit.accountId, category = "Transfer",
            status = if (bothConfirmed) TxnStatus.CONFIRMED else TxnStatus.PENDING,
            reviewedAt = if (bothConfirmed) debit.reviewedAt else null,
        ))
        dao.update(credit.copy(status = TxnStatus.MERGED, pairId = debit.id, reviewedAt = null))
    }

    /** Public merge used by "Find transfers". */
    suspend fun merge(ctx: Context, debit: Txn, credit: Txn) = lock.withLock { mergeInto(AppDb.get(ctx).dao(), debit, credit) }

    /** Undo a detected transfer: back to a normal expense (and restore the incoming half if there was one). */
    suspend fun split(ctx: Context, transfer: Txn) {
        val dao = AppDb.get(ctx).dao()
        lock.withLock {
            dao.pairedWith(transfer.id)?.let { dao.update(it.copy(status = transfer.status, pairId = null, reviewedAt = transfer.reviewedAt)) }
            dao.update(transfer.copy(
                type = TxnType.EXPENSE, toAccountId = null,
                category = Parser.guessCategory(transfer.raw, true).let { if (it == "Transfer") "Other" else it },
            ))
        }
    }

    /** Pairs of already-approved transactions that look like transfers between your accounts. */
    suspend fun findTransferCandidates(ctx: Context): List<Pair<Txn, Txn>> {
        val list = AppDb.get(ctx).dao().confirmedSimple()
        val used = mutableSetOf<Long>()
        val out = mutableListOf<Pair<Txn, Txn>>()
        list.filter { it.type == TxnType.EXPENSE }.forEach { d ->
            val c = list.filter {
                it.type == TxnType.INCOME && it.category != com.hisaab.app.data.WITHDRAWAL && it.id !in used && it.amountMinor == d.amountMinor &&
                    kotlin.math.abs(it.timestamp - d.timestamp) <= TRANSFER_WINDOW_MS &&
                    it.sourceKey != d.sourceKey &&
                    (it.accountId == null || d.accountId == null || it.accountId != d.accountId)
            }.minByOrNull { kotlin.math.abs(it.timestamp - d.timestamp) }
            if (c != null) { used += c.id; out += d to c }
        }
        return out
    }

    /**
     * New users: create the account a bank message is about (named after the bank, with its ending) and link the
     * sender to it, so money lands in the right place without any setup. Reuses an account with the same name or
     * ending instead of making a duplicate. Promo/telecom senders never get here (their messages aren't transactions).
     */
    private suspend fun autoAccount(dao: com.hisaab.app.data.HisaabDao, key: String, label: String, p: Parser.Parsed, text: String): Long? {
        if (key.startsWith("mail:") || p.confidence < 0.6f) return null
        val bank = p.bank?.let { it to (p.bankKind ?: "Bank") }
            ?: if (key.startsWith("app:")) Parser.bankOf(label) else null
        // A card alert ("card (04579) used for…") belongs to a card account, separate from the bank account
        val isCard = p.last4 != null && Regex("""(?i)\bcard\b[^0-9]{0,25}?\d*?${p.last4}\b""").containsMatchIn(text) &&
            !Regex("""(?i)debit\s*card""").containsMatchIn(text)
        val base = bank?.first ?: if (p.last4 != null) (if (isCard) "Card" else "Account") else return null
        val name = when {
            isCard -> "$base${if (base == "Card") "" else " Card"} ··${p.last4}"
            bank == null -> "$base ··${p.last4}"
            else -> base
        }
        val kind = when {
            bank?.second == "Wallet" -> "Wallet"
            isCard || p.cardPayment -> "Card"
            else -> "Bank"
        }
        val accounts = dao.accountList()
        val found = accounts.firstOrNull { it.name.equals(name, true) }
            ?: accounts.firstOrNull { !isCard && bank != null && it.kind != "Card" && it.name.contains(bank.first, true) }
        val id = found?.id ?: dao.upsertAccount(com.hisaab.app.data.Account(name = name, kind = kind, last4 = p.last4))
        if (found != null && found.last4 == null && p.last4 != null) dao.upsertAccount(found.copy(last4 = p.last4))
        // Remember the sender for next time, only for senders whose messages don't carry an account number
        // (otherwise the number itself routes each message, and one sender can't swallow card + account alerts)
        if ((key.startsWith("sms:") || key.startsWith("app:")) && p.last4 == null)
            dao.upsertRule(Rule(kind = RULE_SENDER, pattern = key, label = "From ${label.substringBefore(" · ")}", accountId = id, category = null))
        return id
    }

    /**
     * A card bill payment usually produces two messages: the bank says "paid to your credit card" and the card company
     * says "payment received". Join them into one transfer (bank → card) instead of two, filling in whichever side was missing.
     */
    private suspend fun matchCardPayment(dao: com.hisaab.app.data.HisaabDao, t: Txn) {
        val window = 3L * 24 * 60 * 60 * 1000
        val other = dao.near(t.amountMinor, t.timestamp - window, t.timestamp + window).firstOrNull {
            it.id != t.id && it.type == TxnType.TRANSFER && it.merchant == "Credit card payment" &&
                it.status != TxnStatus.MERGED && it.status != TxnStatus.REJECTED &&
                (it.accountId == null || t.accountId == null || it.accountId == t.accountId) &&
                (it.toAccountId == null || t.toAccountId == null || it.toAccountId == t.toAccountId)
        } ?: return
        val keep = if (other.status == TxnStatus.CONFIRMED) other else t
        val drop = if (keep.id == t.id) other else t
        dao.update(keep.copy(accountId = keep.accountId ?: drop.accountId, toAccountId = keep.toAccountId ?: drop.toAccountId))
        dao.update(drop.copy(status = TxnStatus.MERGED, pairId = keep.id))
    }

    /**
     * One-time (1.8.1): a card that was set up as a plain bank account (e.g. "Bank Alfalah" holding only card alerts)
     * becomes a Card account, and a separate bank account with the plain name is created, so paying the card from
     * the bank is a real transfer between two accounts. Transfers approved with a missing side go back to Review.
     */
    suspend fun splitCardsAndRecheck(ctx: Context): Int {
        val dao = AppDb.get(ctx).dao()
        var n = 0
        lock.withLock {
            val txns = dao.allTxns()
            for (a in dao.accountList().filter { it.kind == "Bank" }) {
                val msgs = txns.filter { it.accountId == a.id && (it.channel == "SMS" || it.channel == "NOTIF") && it.type != TxnType.TRANSFER }
                if (msgs.size < 3) continue
                val cardEnds = msgs.mapNotNull { m -> Regex("""(?i)\bcard\b[^0-9]{0,25}?\d*?(\d{4})\b""").find(m.raw)?.groupValues?.get(1) }
                if (cardEnds.size < msgs.size * 0.8) continue                       // mostly card alerts?
                val last4 = cardEnds.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
                dao.upsertAccount(a.copy(name = "${a.name} Card${last4?.let { " ··$it" } ?: ""}", kind = "Card", last4 = last4 ?: a.last4))
                if (dao.accountList().none { it.name.equals(a.name, true) })
                    dao.upsertAccount(com.hisaab.app.data.Account(name = a.name, kind = "Bank", last4 = null))
                n++
            }
            dao.allTxns().filter { it.type == TxnType.TRANSFER && it.status == TxnStatus.CONFIRMED &&
                (it.channel == "SMS" || it.channel == "NOTIF") && (it.accountId == null || it.toAccountId == null) }.forEach {
                dao.update(it.copy(status = TxnStatus.PENDING, reviewedAt = null, note = "Choose the From account to finish this transfer")); n++
            }
        }
        return n
    }

    /** Every start: an email still waiting in Review that matches a bank message is moved to Duplicates. */
    suspend fun sweepEmailDuplicates(ctx: Context): Int {
        val dao = AppDb.get(ctx).dao()
        var n = 0
        lock.withLock {
            val senderKeys = dao.enabledRules().filter { it.kind == RULE_SENDER }.map { it.pattern }.toSet()
            dao.pendingList().filter { it.sourceKey.startsWith("mail:") }.forEach { e ->
                val match = dao.near(e.amountMinor, e.timestamp - EMAIL_DEDUPE_WINDOW_MS, e.timestamp + EMAIL_DEDUPE_WINDOW_MS)
                    .any { it.id != e.id && !it.sourceKey.startsWith("mail:") && isDuplicate(e, it) }
                if (match) { dao.update(e.copy(status = TxnStatus.DUPLICATE)); n++ }
            }
        }
        return n
    }

    /** One-time (1.8.2): cancellations that were recorded as spending are undone, and so are the charges they cancelled. */
    suspend fun fixCancelled(ctx: Context): Int {
        val dao = AppDb.get(ctx).dao()
        var n = 0
        lock.withLock {
            val all = dao.allTxns()
            all.filter { (it.channel == "SMS" || it.channel == "NOTIF") && it.status != TxnStatus.REJECTED && it.status != TxnStatus.MERGED }
                .mapNotNull { t -> Parser.parse(t.raw, true)?.takeIf { it.cancelled }?.let { t to it } }
                .forEach { (c, p) ->
                    dao.update(c.copy(status = TxnStatus.REJECTED, type = TxnType.INCOME, note = "Cancelled an earlier charge",
                        reviewedAt = System.currentTimeMillis())); n++
                    all.filter { it.id != c.id && it.type == TxnType.EXPENSE && it.amountMinor == c.amountMinor &&
                        it.status != TxnStatus.REJECTED && it.timestamp in (c.timestamp - 7L * 24 * 60 * 60 * 1000)..c.timestamp &&
                        (p.last4 == null || it.last4 == null || it.last4 == p.last4) }
                        .maxByOrNull { it.timestamp }?.let { dao.update(it.copy(status = TxnStatus.REJECTED, note = "Cancelled by the bank")); n++ }
                }
        }
        return n
    }

    /** The distinctive word of a bank's name: "Bank Alfalah" → "Alfalah", "Faysal Bank" → "Faysal", "HBL" → "HBL". */
    fun bankWord(bank: String) = bank.split(' ').filter { it.lowercase() !in setOf("bank", "of", "al", "the") }
        .maxByOrNull { it.length } ?: bank

    /** Same kind of spending, different names people use for it. */
    private val SYNONYMS = listOf(
        listOf("Food", "Dining", "Eating out", "Restaurants", "Food & Dining"),
        listOf("Sent to people", "Transfers to people", "People", "Family & friends"),
        listOf("Fuel", "Petrol", "Car fuel", "Gas"),
        listOf("Car maintenance", "Vehicle maintenance", "Car service", "Car repair", "Car", "Vehicle", "Maintenance", "Auto"),
        listOf("Bills", "Utilities", "Bills & Utilities"),
        listOf("Groceries", "Grocery"),
        listOf("Transport", "Travel", "Transportation"),
        listOf("Health", "Medical", "Healthcare", "Pharmacy"),
        listOf("Shopping", "Clothing", "Clothes"),
    )

    /** Turn a guessed category into the name you actually use for it most (e.g. "Food" → "Dining"). */
    suspend fun resolveCategory(dao: com.hisaab.app.data.HisaabDao, guess: String): String {
        val existing = dao.categoryList().map { it.name }
        val group = SYNONYMS.firstOrNull { g -> g.any { it.equals(guess, true) } }
            ?: return existing.firstOrNull { it.equals(guess, true) } ?: if (guess == "Transfer") guess else "Other"
        val usage = dao.categoryUsage().associate { it.name.lowercase() to it.n }
        return existing.filter { n -> group.any { it.equals(n, true) } }
            .maxByOrNull { usage[it.lowercase()] ?: 0 } ?: "Other"
    }

    /** One-time (1.8.0): money sent to / received from people is no longer guessed as "Transfer" (only your own accounts are). */
    suspend fun recategoriseTransfers(ctx: Context): Int {
        val dao = AppDb.get(ctx).dao()
        var n = 0
        lock.withLock {
            dao.allTxns().filter { it.status == TxnStatus.PENDING && it.category == "Transfer" && it.type != TxnType.TRANSFER &&
                (it.channel == "SMS" || it.channel == "NOTIF") }.forEach { t ->
                dao.update(t.copy(category = if (t.type == TxnType.EXPENSE) resolveCategory(dao, "Sent to people") else resolveCategory(dao, "Received"),
                    merchant = Parser.parse(t.raw, true)?.merchant ?: t.merchant)); n++
            }
        }
        return n
    }

    /** One-time (1.6.2): tidy Review items: numeric/blank merchant re-read; Other/Food re-guessed. */
    suspend fun repairReview(ctx: Context): Int {
        val dao = AppDb.get(ctx).dao()
        var n = 0
        lock.withLock {
            dao.allTxns().filter { (it.channel == "SMS" || it.channel == "NOTIF") && it.status != TxnStatus.REJECTED && it.status != TxnStatus.MERGED }.forEach { t ->
                val pending = t.status == TxnStatus.PENDING
                val badName = t.merchant.isNullOrBlank() || t.merchant.trim().matches(Regex("""[\d.:\s]+"""))
                if (!pending && !badName) return@forEach
                val p = Parser.parse(t.raw, true) ?: return@forEach
                // Approved entries: only a number-only name is fixed; everything you set stays.
                val merchant = if (badName && !p.merchant.isNullOrBlank()) p.merchant else t.merchant
                val category = if (pending && t.type == TxnType.EXPENSE && (t.category == "Other" || t.category == "Food")) {
                    val rule = matchMerchant(dao.enabledRules(), merchant, t.raw.lowercase())
                    rule?.category ?: resolveCategory(dao, Parser.guessCategory(t.raw, true)).let { if (it == "Transfer") t.category else it }
                } else t.category
                if (merchant != t.merchant || category != t.category) { dao.update(t.copy(merchant = merchant, category = category)); n++ }
            }
        }
        return n
    }

    /** "Next time this shop is in category X": adds the rule, or updates it if you'd taught a different one. */
    suspend fun rememberMerchant(dao: com.hisaab.app.data.HisaabDao, merchant: String?, category: String) {
        val m = merchant?.lowercase()?.trim()?.takeIf { it.length >= 3 && it != "cash withdrawal" && it != "credit card payment" } ?: return
        val existing = dao.ruleList().firstOrNull { it.kind == RULE_MERCHANT && it.pattern == m }
        if (existing == null) dao.upsertRule(Rule(kind = RULE_MERCHANT, pattern = m, label = "Mentions “$merchant”", accountId = null, category = category))
        else if (existing.category != category) dao.upsertRule(existing.copy(category = category, enabled = true))
    }

    private fun matchMerchant(rules: List<Rule>, merchant: String?, lowerText: String): Rule? =
        rules.firstOrNull {
            it.kind == RULE_MERCHANT && it.category != null &&
                ((merchant?.lowercase()?.contains(it.pattern) == true) || lowerText.contains(it.pattern))
        }

    /** Re-applies the current rules to everything waiting in the review inbox. Returns how many changed. */
    suspend fun applyRulesToInbox(ctx: Context): Int {
        val dao = AppDb.get(ctx).dao()
        val rules = dao.enabledRules()
        var changed = 0
        lock.withLock {
            dao.pendingList().forEach { t ->
                val acc = rules.firstOrNull { it.kind == RULE_SENDER && it.pattern == t.sourceKey }?.accountId ?: t.accountId
                val cat = matchMerchant(rules, t.merchant, t.raw.lowercase())?.category ?: t.category
                if (acc != t.accountId || cat != t.category) {
                    dao.update(t.copy(accountId = acc, category = cat)); changed++
                }
            }
        }
        return changed
    }

    data class ScanResult(
        val scanned: Int, val added: Int, val duplicates: Int, val existing: Int, val skipped: Int,
        val oldestMessage: Long? = null, val oldestTxn: Long? = null, val notTxn: Int = 0,
    )

    suspend fun scanSms(ctx: Context, days: Int?): ScanResult {
        val since = if (days == null) 0L else System.currentTimeMillis() - days * 86_400_000L
        var scanned = 0; var added = 0; var dups = 0; var existing = 0; var skipped = 0
        var oldestMsg: Long? = null; var oldestTxn: Long? = null; var notTxn = 0
        ctx.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} > ?", arrayOf(since.toString()), "${Telephony.Sms.DATE} ASC"
        )?.use { c ->
            while (c.moveToNext()) {
                val addr = c.getString(0) ?: continue
                val body = c.getString(1) ?: continue
                scanned++
                val at = c.getLong(2)
                if (oldestMsg == null) oldestMsg = at
                val out = handle(ctx, "sms:$addr", addr, "SMS", body, at)
                if (out != Outcome.NOT_TRANSACTION && oldestTxn == null) oldestTxn = at
                when (out) {
                    Outcome.ADDED -> added++
                    Outcome.DUPLICATE -> dups++
                    Outcome.ALREADY_HAVE -> existing++
                    Outcome.SKIPPED -> skipped++
                    Outcome.NOT_TRANSACTION -> notTxn++
                }
            }
        }
        return ScanResult(scanned, added, dups, existing, skipped, oldestMsg, oldestTxn, notTxn)
    }

    /** Converts already-captured credit card bill payments from expense/income to an excluded transfer. */
    suspend fun cleanupCardPayments(ctx: Context): Int {
        val dao = AppDb.get(ctx).dao()
        var n = 0
        lock.withLock {
            dao.allTxns().filter {
                (it.channel == "SMS" || it.channel == "NOTIF") && it.type != TxnType.TRANSFER &&
                    it.status != TxnStatus.REJECTED && it.status != TxnStatus.MERGED && Parser.isCardPayment(it.raw)
            }.forEach { t ->
                dao.update(
                    if (t.type == TxnType.EXPENSE) t.copy(type = TxnType.TRANSFER, category = "Transfer", merchant = "Credit card payment")
                    else t.copy(type = TxnType.TRANSFER, category = "Transfer", merchant = "Credit card payment",
                        toAccountId = t.accountId, accountId = null)
                ); n++
            }
        }
        return n
    }

    /** Marks already-captured statements/bill reminders as not-a-transaction. Returns how many. */
    /**
     * One-time repair (1.6.1): bring back purchase alerts that the 1.6.0 statement rule hid (they go to Review),
     * and turn bill / installment payments that were saved as income into expenses.
     */
    suspend fun repairParsing(ctx: Context): Int {
        val dao = AppDb.get(ctx).dao()
        var n = 0
        lock.withLock {
            dao.allTxns().filter { it.channel == "SMS" || it.channel == "NOTIF" }.forEach { t ->
                when {
                    t.status == TxnStatus.REJECTED && Parser.wasWronglyHidden(t.raw) -> {
                        dao.update(t.copy(status = TxnStatus.PENDING, reviewedAt = null)); n++
                    }
                    t.type == TxnType.INCOME && t.category != com.hisaab.app.data.WITHDRAWAL && Parser.isBillPaid(t.raw) -> {
                        val p = Parser.parse(t.raw, true)
                        dao.update(t.copy(type = TxnType.EXPENSE, category = Parser.guessCategory(t.raw, true),
                            merchant = t.merchant ?: p?.merchant)); n++
                    }
                }
            }
        }
        return n
    }

    suspend fun cleanupInformational(ctx: Context): Int {
        val dao = AppDb.get(ctx).dao()
        var n = 0
        lock.withLock {
            dao.allTxns().filter {
                (it.channel == "SMS" || it.channel == "NOTIF") && it.status != TxnStatus.REJECTED &&
                    it.status != TxnStatus.MERGED && Parser.isInformational(it.raw)
            }.forEach { dao.update(it.copy(status = TxnStatus.REJECTED, reviewedAt = System.currentTimeMillis())); n++ }
        }
        return n
    }

    /**
     * Is [a] the same money movement as [b], just reported twice (SMS + app alert, or SMS + import)?
     * Only then. Two different payments of the same amount, e.g. fuel at a pump and a transfer to another
     * account a minute later, are kept separate.
     */
    fun isDuplicate(a: Txn, b: Txn): Boolean {
        if (a.id != 0L && a.id == b.id) return false
        if (b.status == TxnStatus.REJECTED || b.status == TxnStatus.MERGED) return false
        if (a.amountMinor != b.amountMinor) return false
        // Bank statement rows only carry a date, so they are compared by day. Two statement rows are separate payments.
        if (a.sourceKey == "statement" || b.sourceKey == "statement") {
            if (a.sourceKey == b.sourceKey) return false
            val (st, other) = if (a.sourceKey == "statement") a to b else b to a
            val row = com.hisaab.app.importer.StatementPdf.Row(st.timestamp, st.amountMinor, st.type == TxnType.EXPENSE || st.category == com.hisaab.app.data.WITHDRAWAL, true, "", null)
            return com.hisaab.app.importer.StatementImporter.sameMovement(other, row, st.accountId)
        }
        val emailPair = a.sourceKey.startsWith("mail:") != b.sourceKey.startsWith("mail:")
        if (kotlin.math.abs(a.timestamp - b.timestamp) > if (emailPair) EMAIL_DEDUPE_WINDOW_MS else DEDUPE_WINDOW_MS) return false
        if (a.raw.isNotBlank() && a.raw == b.raw) return true                         // literally the same message
        val sameDirection = a.type == b.type || a.type == TxnType.TRANSFER || b.type == TxnType.TRANSFER
        if (!sameDirection) return false
        // A bank sends one SMS per transaction: two different SMS from the same sender = two transactions.
        if (a.channel == b.channel && a.sourceKey == b.sourceKey) return false
        // An email alert and a bank SMS/app alert for the same amount, same direction, close in time: the same payment.
        // Emails often lack the shop name or account, so those aren't compared (a different card number still counts).
        if (emailPair) return !(a.last4 != null && b.last4 != null && a.last4 != b.last4)
        // Different known accounts or card numbers = different transactions.
        if (a.accountId != null && b.accountId != null && a.accountId != b.accountId) return false
        if (a.last4 != null && b.last4 != null && a.last4 != b.last4) return false
        // Different payees (only comparable when both came from messages).
        val live = setOf("SMS", "NOTIF")
        if (a.channel in live && b.channel in live && !similarPayee(a.merchant, b.merchant)) return false
        return true
    }

    private fun similarPayee(x: String?, y: String?): Boolean {
        if (x.isNullOrBlank() || y.isNullOrBlank()) return true
        fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9 ]"), " ").split(' ').filter { it.length >= 3 }.toSet()
        val a = norm(x); val b = norm(y)
        if (a.isEmpty() || b.isEmpty()) return true
        return a.intersect(b).isNotEmpty()
    }

    /** Re-checks everything in the Duplicates tab with the current rules. Returns how many moved back to Review. */
    suspend fun recheckDuplicates(ctx: Context): Int {
        val dao = AppDb.get(ctx).dao()
        var n = 0
        lock.withLock {
            val all = dao.allTxns()
            all.filter { it.status == TxnStatus.DUPLICATE }.forEach { d ->
                val stillDup = all.any { o -> o.id != d.id && o.status != TxnStatus.DUPLICATE && isDuplicate(d, o) }
                if (!stillDup) { dao.update(d.copy(status = TxnStatus.PENDING)); n++ }
            }
        }
        return n
    }

    /** The transaction a duplicate most likely repeats (for showing side by side). */
    fun matchFor(d: Txn, pool: List<Txn>): Txn? =
        pool.filter { it.id != d.id && it.status != TxnStatus.DUPLICATE && isDuplicate(d, it) }
            .minByOrNull { kotlin.math.abs(it.timestamp - d.timestamp) }

    /** Approves pending items that meet the Smart rules (known account, confident category, under the limit). */
    suspend fun approveConfident(ctx: Context): Int {
        val dao = AppDb.get(ctx).dao()
        var n = 0
        lock.withLock {
            dao.pendingList().filter {
                val accountsOk = if (it.type == TxnType.TRANSFER)
                    it.accountId != null && it.toAccountId != null && it.accountId != it.toAccountId
                else it.accountId != null
                // Anything the reader flagged ("Please check…", "Amount may be incomplete…") stays for you to look at
                val flagged = it.note?.startsWith("Please check") == true || it.note?.startsWith("Amount may") == true ||
                    it.note?.startsWith("Choose the From") == true
                accountsOk && !flagged && it.category != "Other" && it.amountMinor <= Settings.reviewAboveMinor
            }.forEach { dao.update(it.copy(status = TxnStatus.CONFIRMED, reviewedAt = System.currentTimeMillis())); n++ }
        }
        return n
    }

    private fun compatible(a: String?, b: String?) = a == null || b == null || a == b
}
