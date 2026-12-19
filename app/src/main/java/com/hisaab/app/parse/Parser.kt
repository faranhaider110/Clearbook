package com.hisaab.app.parse

import java.math.BigDecimal

/** Extracts a transaction from a bank SMS / notification text. Pure Kotlin, runs fully on-device. */
object Parser {

    data class Parsed(
        val amountMinor: Long,   // paisa, to avoid floating point errors
        val isDebit: Boolean,
        val merchant: String?,
        /** The ending of YOUR account or card in the message (never the other person's). */
        val last4: String?,
        val cashWithdrawal: Boolean = false,
        val cardPayment: Boolean = false,
        /** 0..1: how sure the reader is. Low-confidence messages wait in Review. */
        val confidence: Float = 1f,
        /** Why confidence is low, shown on the Review card. */
        val notes: List<String> = emptyList(),
        /** The other side's account ending (e.g. "from ALI, IBAN ***6065"). */
        val otherLast4: String? = null,
        /** Bank or wallet named in the message, e.g. "Bank Alfalah", "Easypaisa". */
        val bank: String? = null,
        val bankKind: String? = null,
        /** Money sent to / received from a person (Raast, IBFT, "sent to NAME"). */
        val person: Boolean = false,
        /** The bank cancelled an earlier card transaction ("…has been cancelled"): it undoes that charge. */
        val cancelled: Boolean = false,
    )

    private val IC = setOf(RegexOption.IGNORE_CASE)

    /** A real one-time code in the message ("OTP is 123456", "482913 is your code"), not just a "never share your OTP" warning. */
    private val otp = Regex("""\b(?:otp|one[- ]?time (?:password|pin|code)|verification code|passcode|security code)\b\D{0,20}\b\d{4,8}\b|\b\d{4,8}\b\D{0,12}\b(?:is|as) your\s+(?:otp|code|pin|one[- ]?time)""", IC)
    /** Nothing actually moved. */
    private val failed = Regex("""\b(declined|failed|unsuccessful|could not be processed|not been processed|no amount has been|has not been debited|insufficient (?:balance|funds))\b""", IC)
    private val promo = Regex("""\b(offer|discount|win|avail|apply now|limited time|get up ?to|upto|t&c|t&cs)\b|%\s*off""", IC)
    /** Statements, bill reminders, due-date notices, balance alerts: informational, not money moving. */
    private val informational = Regex(
        """\b(statement|amount due|total due|min(imum)?\.? amount|min(imum)? due|due date|payment due|bill (is )?generated|""" +
        """bill amount|is due|due on|overdue|please pay|kindly pay|outstanding (amount|balance)|credit limit|available limit|""" +
        """ignore,? if (already )?paid|ignore if paid|balance (is|enquiry|inquiry)|e-?statement)\b""", IC)
    /** Paying off a credit card bill: money moving to the card, not new spending (the purchases were already counted). */
    private val cardPay = Regex(
        """(payment|paid|repayment|bill)\b.{0,60}\b(credit\s*card|cc\b|card\s*(ending|no\.?|#|\*{2,}|x{2,})|card bill|noor flexi|flexi card)""" +
        """|\b(credit\s*card|card\s*(ending|no\.?|#)\s*[\dx*]+)\b.{0,60}\b(payment|repayment|has been paid|paid|settled|received|credited)""" +
        """|\b(received|credited|deposited)\b.{0,40}\b(against|towards|to|in|into) your\b.{0,30}\b(credit\s*card|flexi card|card ending)""" +
        """|card payment settled|cc payment|credit card bill""", IC)
    private val purchaseOnCard = Regex("""\b(charged|spent|purchase[d]?|transaction)\b.{0,25}\bat\b|\bat\b.{2,40}\bon\b.{0,20}\bcard\b""", IC)
    fun isCardPayment(text: String): Boolean {
        val t = text.replace('\n', ' ')
        if (!cardPay.containsMatchIn(t)) return false
        if (Regex("""debit\s*card""", IC).containsMatchIn(t) && !Regex("""credit\s*card""", IC).containsMatchIn(t)) return false
        return !purchaseOnCard.containsMatchIn(t)
    }

    fun norm(text: String) = text.replace('\n', ' ').replace(Regex("\\s{2,}"), " ").trim()
    /** A statement / reminder / balance notice, and not a purchase alert that merely mentions the remaining limit. */
    fun isInformational(text: String): Boolean {
        val t = norm(text)
        // A balance or limit line tacked onto a real transaction doesn't make it a statement
        return informational.containsMatchIn(t) && !purchaseWords.containsMatchIn(t) && !moneyMoved.containsMatchIn(t)
    }
    /** Clear "money moved" wording; used to keep real transactions that also mention a balance or limit. */
    private val moneyMoved = Regex("""\b(received from|you received|you have received|credited (?:to|in|into) your|has been credited|debited from|has been debited|is debited|sent to|you sent|transferred (?:to|from)|withdrawn|cash withdrawal|spent (?:at|on)|paid to|used for)\b""", IC)
    /** Would the old (1.6.0) rule have hidden this purchase alert? Used once to restore them. */
    fun wasWronglyHidden(text: String): Boolean {
        val t = norm(text)
        return informational.containsMatchIn(t) && purchaseWords.containsMatchIn(t)
    }

    // ---------- 1. Clean up the text so every way of writing money looks the same ----------
    /** "PKR.3,100", "Rs3100", "Rs. 3,100.00", "3,100 PKR" → "PKR 3100.00"-style tokens the scorer understands. */
    fun canon(raw: String): String {
        var t = norm(raw).replace(' ', ' ')
        t = t.replace(Regex("""(?i)\b(?:pkr|rs|rupees?)\s*[.:]?\s*(?=\d)"""), "PKR ")
        t = t.replace(Regex("""(?i)(\d[\d,]*(?:\.\d{1,2})?)\s*(?:pkr|rs\.?|rupees)\b"""), "PKR $1")
        t = t.replace(Regex("""(?i)\b(amount|amt)\s*[:=]?\s*(?=\d)"""), "$1 PKR ")          // "Amount: 1,750.00"
        t = t.replace(Regex("""(\d[\d,]*(?:\.\d{1,2})?)/-"""), "$1")                           // "Rs.11,000/-"
        t = t.replace(Regex("""(?i)\bwww\.([a-z0-9-]+)\.(?:com|pk|net|org|co)(?:\.pk)?\b"""), "$1")   // "WWW.DARAZ.PK" → "DARAZ"
        t = t.replace(Regex("""(?i)\b[a-z0-9-]+(?:\.[a-z0-9-]+)+/\S*"""), " ")                          // "g.co/helppay#GB" (help links)
        t = t.replace(Regex("""(?i)\b([a-z0-9-]+)\.(?:com|pk)\b"""), "$1")
        return t
    }

    private val money = Regex("""PKR\s*(\d[\d,]*(?:\.\d{1,2})?)""")
    private val amount = Regex("""(?:PKR|Rs)\.?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""", IC)
    private val totalAmount = Regex("""(?<![a-z])(?:grand\s*total|order\s*total|total\s*(?:amount|payable|paid|due)?|amount\s*paid|you\s*paid|net\s*payable)\s*(?:of|is)?\s*[:=\-]?\s*(?:PKR|Rs)\.?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""", IC)
    /** Shows a subtotal but no total: the real amount was probably cut off (e.g. a long email preview). */
    fun maybeIncomplete(text: String): Boolean {
        val t = canon(text)
        return Regex("""\bsub\s*-?\s*total\b""", IC).containsMatchIn(t) && !totalAmount.containsMatchIn(t)
    }
    private val cardWords = Regex("""\b(credit|debit)\s+card\b""", IC)
    /** Real purchase wording: overrides the statement filter when a limit line is just appended to a purchase alert. */
    private val purchaseWords = Regex("""\b(charged|has been used|used for|used at|spent|purchased?|transaction of)\b.{0,80}\bat\b""", IC)
    /** "Your payment … received … against your bill", direct debit, installment: money you paid, even though it says "received". */
    private val billPaid = Regex("""\bdirect debit\b|\byour (?:bill )?(?:payment|installment|instalment)\b.{0,80}\b(?:received|successful|processed)|\bagainst your\b.{0,30}\b(?:bill|installment|instalment|dues)\b""", IC)
    fun isBillPaid(text: String) = billPaid.containsMatchIn(norm(text)) && !isCardPayment(text)
    private val atm = Regex("""\b(atm|cash withdrawal|cash wdl|cash withdrawn|cash w/d)\b""", IC)

    // ---------- 2. Which amount is the transaction? Score every amount by what surrounds it ----------
    private val goodBefore = Regex("""(debited|credited|received|sent|paid|payment|used for|charged|spent|withdrawn|withdrawal|transferred|transfer|purchase|amount|transaction|deposited|refund|cashback|of|for|total|sum)\W*(of|for|with|by|is)?\W*$""", IC)
    private val badBefore = Regex("""(avl|available|bal|balance|limit|outstanding|due|minimum|min\.?|sub\s*-?\s*total|tax|gst|fee|fees|charges|commission|fed|earned|points|reward|cash ?back of)\W*(is|of|:|=)?\W*$""", IC)
    private val goodAfter = Regex("""^\W*(has been|have been|is|was)?\W*(debited|credited|received|sent|paid|transferred|deposited|withdrawn|charged|spent)""", IC)
    private val totalBefore = Regex("""(?<!sub)(?<!sub )total\W*(amount|payable|paid)?\W*(of|is)?\W*$""", IC)

    private data class Cand(val minor: Long, val at: Int, val score: Int)

    private fun candidates(t: String): List<Cand> = money.findAll(t).mapNotNull { m ->
        val minor = toMinor(m.groupValues[1]) ?: return@mapNotNull null
        if (minor <= 0) return@mapNotNull null
        val before = t.substring(maxOf(0, m.range.first - 32), m.range.first)
        val after = t.substring(m.range.last + 1, minOf(t.length, m.range.last + 30))
        var sc = 0
        if (goodBefore.containsMatchIn(before)) sc += 3
        if (goodAfter.containsMatchIn(after)) sc += 3
        if (totalBefore.containsMatchIn(before)) sc += 4
        if (badBefore.containsMatchIn(before)) sc -= 6
        Cand(minor, m.range.first, sc)
    }.toList()

    // ---------- 3. Money in or out? Weigh all the wording, not just the first keyword ----------
    private val outCues = listOf(
        Regex("""\b(debited|deducted|charged|spent|withdrawn|purchased?|paid)\b""", IC) to 2,
        Regex("""\b(cash withdrawal|withdrawal of|withdrawn from|atm withdrawal|withdraw)\b""", IC) to 3,
        Regex("""\b(transferred|transfer of|ibft of)\b""", IC) to 2,
        Regex("""\b(pos|purchase|trx|txn|transaction)\b.{0,40}\bat\b""", IC) to 3,
        Regex("""\btype\s*:\s*(debit|dr|purchase|payment)\b|\bdebit alert\b""", IC) to 5,
        Regex("""\b(sent|transferred|has been sent|successfully sent)\s+(to|from your)\b""", IC) to 4,
        Regex("""\b(used for|used at|has been used)\b""", IC) to 4,
        Regex("""\b(payment of|transaction of|purchase of|you paid|you sent|paid to|sent to|transfer to|transferred to)\b""", IC) to 3,
        Regex("""\bfrom your\b""", IC) to 2,
        Regex("""\b(debit|dr)\b(?!\s*card)""", IC) to 1,
        Regex("""\b(dr|debit)\.?\s*PKR""", IC) to 4,
    )
    private val inCues = listOf(
        Regex("""\b(credited|deposited)\b""", IC) to 3,
        Regex("""\b(received|you received|has been received)\b""", IC) to 2,
        Regex("""\breceived\s+from\b|\bfrom\s+[A-Z][A-Za-z.' ]{2,40}\s+(?:into|in|to)\s+your\b""", IC) to 3,
        Regex("""\b(to your|into your|in your)\s+(a/?c|account|wallet|iban)\b""", IC) to 3,
        Regex("""\b(refund(?:ed)?|cashback|reversed|reversal)\b""", IC) to 4,
        Regex("""\btype\s*:\s*(credit|cr|deposit)\b|\bcredit alert\b|\b(ibft|raast|funds?)\s+received\b|\bsender\s*:""", IC) to 5,
        Regex("""\b(credit|cr)\b(?!\s*card|\s*limit)""", IC) to 1,
        Regex("""\b(cr|credit)\.?\s*PKR""", IC) to 4,
    )
    private fun weigh(t: String, cues: List<Pair<Regex, Int>>) = cues.sumOf { (r, w) -> if (r.containsMatchIn(t)) w else 0 }

    // ---------- 4. Who was paid / who paid you ----------
    private const val STOPS = """(?=\s+(?:of|on|via|ref|refno|dated|for|from|to|avl|bal|available|using|with|trx|tid|stan|rrn|at|in|into|credited|debited|has|is|was|helpline|iban|a/?c|acc(?:ount)?|card|wallet|through|thru|by|made|using|is|successful)\b|\s*\(|\s*[^\u0000-\u007F]|\s*-?\s*[A-Z]{1,3}\d{5,}|\s*[*xX]{2,}\d|[.,;:|]|\s+\d{1,2}[-/]\w{2,3}[-/]\d{2,4}|\s+\d{1,2}[A-Za-z]{3}\d{2,4}\b|$)"""
    private val payee = Regex("""\b(?:at|to|pos(?!\s*(?:trx|txn|transaction|purchase|alert)))\s+(?!your\b)(?!\d{1,2}[:.]\d{2})(?!\d{1,2}[-/])([A-Za-z0-9&'.\-()/* ]{2,60}?)$STOPS""", IC)
    private val payer = Regex("""\bfrom\s+(?!your\b)(?!(?:a/?c|acc(?:ount)?|card|wallet)\b)([A-Za-z0-9&'.\-()/ ]{2,60}?)$STOPS""", IC)
    private val againstBill = Regex("""\bagainst your\s+([A-Za-z ]{2,25}?\s*(?:bill|installment|instalment|dues))\b""", IC)

    private fun cleanName(n: String?): String? = n
        ?.replace(Regex("""^\s*[xX*]+\d+\s*-?\s*"""), "")          // "XX4788-SYED FARAN" → "SYED FARAN"
        ?.replace(Regex("""\s*\([^)]*\)\s*"""), " ")?.replace(Regex("""[()*]"""), " ")?.replace('/', ' ')
        ?.replace(Regex("""(?i)\b(mr|mrs|ms|m/s)\.?\s+"""), "")
        ?.replace(Regex("""\s+"""), " ")?.trim()?.trimEnd('-', '.', ',')
        ?.takeIf { it.length >= 2 && !it.matches(Regex("""[\d\s.:/-]+""")) && !it.startsWith("your", true) }

    private val business = Regex("""\b(pk|pak|lahore|karachi|islamabad|rawalpindi|ltd|limited|pvt|store|stores|mart|shop|cafe|restaurant|bakers|pharmacy|petroleum|oil|station|company|co|services|traders|enterprises|online|daraz|foodpanda|careem|bykea|jazz|zong|telenor|ufone|lesco|sngpl|bill|bank)\b""", IC)
    private fun looksLikePerson(n: String) = n.split(' ').size in 2..5 && !business.containsMatchIn(n) && n.none { it.isDigit() }

    private val kvOut = Regex("""(?im)^\s*(?:merchant|payee|beneficiary|paid to|to|sent to|at|transaction description|description|details|narration|particulars)\s*[:=]\s*(.+?)\s*$""")
    private val kvIn = Regex("""(?im)^\s*(?:sender|from|received from|remitter|payer)\s*[:=]\s*(.+?)\s*$""")
    /** "Merchant: KFC" / "Sender: ALI" lines (also "|"-separated alerts). */
    private fun kvName(raw: String, isDebit: Boolean): String? {
        val lines = raw.replace('|', '\n')
        return (if (isDebit) kvOut else kvIn).find(lines)?.groupValues?.get(1)
            ?.takeIf { !Regex("""(?i)^(?:a/?c|acc|account|card|\*|x{2})""").containsMatchIn(it) }
            // "PURCHASE ENGLISH TEA HOUSE LAHORE PK..." → "ENGLISH TEA HOUSE LAHORE"
            ?.replace(Regex("""(?i)^(?:pos\s+)?(?:purchase|payment to|paid to|transfer to|ibft to|pos|online purchase|e-?commerce)\s*[-:]?\s+"""), "")
            ?.replace(Regex("""\.{2,}|…"""), "")?.replace(Regex("""(?i)\s+(?:pk|pak)\s*$"""), "")
            ?.let(::cleanName)
    }

    // ---------- 5. Whose account is it? ----------
    // The whole number, masked or not ("1235****270026", "XX2129", "(04579)"); the ending is its last 4 digits
    private val acct = Regex("""\b(a/?c|acc(?:oun)?t|card|wallet|iban)\b(?:\s*(?:no\.?|number|#|ending(?:\s+(?:in|with))?))?[\s:.#\-()]*(?:(?:visa|master\s*card|paypak|unionpay|debit|credit)\s*)?([\dxX*•●·∙]*\d{4})(?![\dxX*•●·∙])""", IC)
    private val ownCardFirst = Regex("""\bcard\s*\(?[\s*xX]*\d*?(\d{4})\)?""", IC)

    // ---------- 6. Which bank or wallet ----------
    private val BANKS = listOf(
        "Bank Al Habib" to Regex("""bank al[- ]?habib|\bbahl\b""", IC), "Habib Metro" to Regex("""habib ?metro|\bhmb\b""", IC),
        "HBL" to Regex("""\b(?:my)?hbl\b|habib bank""", IC), "Meezan Bank" to Regex("""meezan""", IC), "UBL" to Regex("""\bubl\b|united bank""", IC),
        "MCB Islamic" to Regex("""mcb islamic""", IC), "MCB" to Regex("""\bmcb\b""", IC), "Bank Alfalah" to Regex("""alfalah|\bbafl\b""", IC),
        "Faysal Bank" to Regex("""\bfbl\b|faysal""", IC), "JS Bank" to Regex("""\bjs ?bank\b|\bjsbl\b""", IC), "Askari Bank" to Regex("""askari""", IC),
        "Allied Bank" to Regex("""\b(?:my)?abl\b|allied bank""", IC), "Standard Chartered" to Regex("""standard chartered|\bscb\b""", IC),
        "BankIslami" to Regex("""bank ?islami""", IC), "Dubai Islamic Bank" to Regex("""dubai islamic|\bdib\b""", IC),
        "Soneri Bank" to Regex("""soneri""", IC), "Silkbank" to Regex("""silk ?bank""", IC), "NBP" to Regex("""\bnbp\b|national bank""", IC),
        "Bank of Punjab" to Regex("""bank of punjab|\bbop\b""", IC), "Sindh Bank" to Regex("""sindh bank""", IC), "Al Baraka" to Regex("""al ?baraka""", IC),
    )
    private val WALLETS = listOf(
        "Easypaisa" to Regex("""easy ?paisa""", IC), "JazzCash" to Regex("""jazz ?cash""", IC), "SadaPay" to Regex("""sada ?pay""", IC),
        "NayaPay" to Regex("""naya ?pay""", IC), "UPaisa" to Regex("""u ?paisa""", IC), "HBL Konnect" to Regex("""konnect""", IC),
        "Zindigi" to Regex("""zindigi""", IC), "Keenu" to Regex("""keenu""", IC),
    )
    /** Bank or wallet named in a message (or in an app's name). */
    fun bankOf(text: String): Pair<String, String>? =
        WALLETS.firstOrNull { it.second.containsMatchIn(text) }?.let { it.first to "Wallet" }
            ?: BANKS.firstOrNull { it.second.containsMatchIn(text) }?.let { it.first to "Bank" }

    /** [force]: the message matched one of your "Always read" phrases, so the built-in filters are bypassed. */
    fun parse(raw: String, force: Boolean = false): Parsed? {
        val text = norm(raw)
        // An offer line tacked onto a real payment alert ("Get 20% off…") doesn't make it an advert
        val isPromo = promo.containsMatchIn(text) && !moneyMoved.containsMatchIn(text) && !purchaseWords.containsMatchIn(text)
        if (!force && (otp.containsMatchIn(text) || isPromo || isInformational(text) || failed.containsMatchIn(text))) return null
        val t = cardWords.replace(canon(raw), "card")
        val notes = mutableListOf<String>()
        var confidence = 1f

        // Amount: the best-scoring money figure (a "Total" beats a subtotal; balances and limits lose)
        val cands = candidates(t)
        if (cands.isEmpty()) return null
        val best = cands.sortedWith(compareByDescending<Cand> { it.score }.thenBy { it.at }).first()
        val rival = cands.filter { it.minor != best.minor }.maxByOrNull { it.score }
        if (best.score <= 0 && cands.map { it.minor }.distinct().size > 1) { confidence -= 0.35f; notes += "Several amounts; check it's the right one" }
        else if (rival != null && rival.score >= best.score - 1 && rival.score > 0) { confidence -= 0.3f; notes += "Several amounts; check it's the right one" }

        // Direction
        val bill = billPaid.containsMatchIn(t) && !isCardPayment(text)
        val outW = weigh(t, outCues) + if (bill) 10 else 0
        val inW = weigh(t, inCues)
        val isDebit = when {
            outW > inW -> true
            inW > outW -> false
            force -> { confidence -= 0.4f; notes += "Not sure if money came in or went out"; true }
            else -> return null
        }
        if (kotlin.math.abs(outW - inW) <= 1) { confidence -= 0.3f; notes += "Not sure if money came in or went out" }

        // Counterparty: "Merchant: X" style fields first, then "at X / to X / from X"
        val kv = kvName(raw, isDebit)
        val nameMatch = (if (isDebit) payee else payer).find(t)
        var merchant = kv ?: cleanName(nameMatch?.groupValues?.get(1))
            ?: if (isDebit) cleanName(againstBill.find(t)?.groupValues?.get(1)) else null
        if (merchant != null && Regex("""^(your|you|the|a|an)$""", IC).matches(merchant)) merchant = null

        // Accounts: yours vs the other person's
        var own: String? = null
        var other: String? = null
        acct.findAll(t).forEach { m ->
            val pre = t.substring(maxOf(0, m.range.first - 14), m.range.first)
            val between = if (nameMatch != null && m.range.first > nameMatch.range.last) t.substring(nameMatch.range.last, m.range.first) else ""
            val afterName = nameMatch != null && m.range.first > nameMatch.range.first && m.range.first - nameMatch.range.last < 30 &&
                !Regex("""\b(from|via|using|by|with|on|made)\b""", IC).containsMatchIn(between)
            val isCardWord = m.groupValues[1].equals("card", true)
            when {
                Regex("""\byour\b""", IC).containsMatchIn(pre) -> if (own == null) own = m.groupValues[2].takeLast(4)
                isCardWord && own == null -> own = m.groupValues[2].takeLast(4)
                afterName || m.groupValues[1].equals("iban", true) && !Regex("""\byour\b""", IC).containsMatchIn(pre) ->
                    if (other == null) other = m.groupValues[2].takeLast(4)
                own == null -> own = m.groupValues[2].takeLast(4)
            }
        }
        if (own == null) own = ownCardFirst.find(t)?.groupValues?.get(1)?.takeIf { it != other }

        val isAtm = isDebit && atm.containsMatchIn(t)
        val isCard = !isAtm && isCardPayment(text)
        val bank = bankOf(t)
        // "Your transaction … has been cancelled": nothing new was spent; it undoes the earlier charge
        val cancelled = Regex("""\b(?:has been|have been|was|is|got)\s+(?:cancell?ed|voided|reversed)\b|\b(?:cancell?ation|void) of\b""", IC)
            .containsMatchIn(t) && Regex("""\btransaction|\bpurchase|\bcharge|\bpayment""", IC).containsMatchIn(t) &&
            !Regex("""\b(?:to|into|in) your\b""", IC).containsMatchIn(t)
        val person = !isAtm && !isCard && merchant != null && looksLikePerson(merchant) &&
            (Regex("""\b(raast|ibft|sent|transfer|transferred|received|funds)\b""", IC).containsMatchIn(t) || bank?.second == "Wallet")
        if (isDebit && merchant == null && !isAtm && !isCard && !bill) { confidence -= 0.15f; notes += "No payee found" }

        return Parsed(best.minor, isDebit,
            when { isAtm -> "Cash withdrawal"; isCard -> "Credit card payment"; else -> merchant },
            own, isAtm, isCard, confidence.coerceIn(0f, 1f), notes.distinct(), other, bank?.first, bank?.second, person, cancelled)
    }

    /** For manual entries like "500 lunch" (always treated as an expense). */
    private val loose = Regex("""^\s*(?:PKR|Rs)?\.?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*(.*)$""", IC)

    fun parseLoose(text: String): Parsed? {
        val m = loose.find(text.trim()) ?: return null
        val minor = toMinor(m.groupValues[1]) ?: return null
        if (minor <= 0) return null
        return Parsed(minor, true, m.groupValues[2].trim().ifBlank { null }, null)
    }

    private fun toMinor(s: String): Long? =
        s.replace(",", "").toBigDecimalOrNull()?.movePointRight(2)?.setScale(0, java.math.RoundingMode.HALF_UP)?.toLong()

    private fun String.toBigDecimalOrNull(): BigDecimal? = try { BigDecimal(this) } catch (e: NumberFormatException) { null }

    private val categoryRules = listOf(
        "Sent to people" to Regex("""\b(raast|ibft|sent to|transferred to|funds? transfer|fund transfer)\b""", IC),
        "Food" to Regex("""foodpanda|kfc|mcdonald|pizza|burger|restaurant|cafe|caf\u00e9|coffee|hardee|domino|yogh?urt|ice ?cream|dessert|sweets|bakery|bakers|gourmet|cheezious|savour|optp|nando|subway|starbucks|tim hortons|gloria jean|baskin|johnny rockets|salt ?n ?pepper|monal|bbq|grill|karahi|biryani|tikka|shawarma|kitchen|dhaba|bistro|eatery|diner|food|juice|shake|chai|\btea\b|donut|krispy|cinnabon|wok|chinese|sushi|steak""", IC),
        "Groceries" to Regex("""imtiaz|carrefour|al-?fatah|metro|naheed|grocer|mart\b|chase up""", IC),
        "Transport" to Regex("""careem|uber|indrive|bykea|yango""", IC),
        "Car maintenance" to Regex("""\b((?<!state )oil|lube|lubricants?|mobil ?oil|tyres?|tires?|battery|batteries|auto ?parts|autos|workshop|car wash|tuning|service station)\b""", IC),
        "Fuel" to Regex("""\bpso\b|state oil|shell|totalenergies|\btotal\b|attock|aramco|byco|hascol|parco|filling station|petroleum|\bcng\b|fuel|petrol|\bgo\b petrol""", IC),
        "Bills" to Regex("""k-?electric|lesco|fesco|iesco|sngpl|ssgc|ptcl|nayatel|stormfiber|jazz(?!cash)|zong|ufone|telenor|\bbill\b""", IC),
        "Shopping" to Regex("""daraz|amazon|aliexpress|temu|outfitters|khaadi|sapphire""", IC),
        "Health" to Regex("""pharma|hospital|clinic|dvago|chughtai|lab\b""", IC),
    )

    fun guessCategory(text: String, isDebit: Boolean): String {
        if (!isDebit) return if (Regex("salary|payroll", IC).containsMatchIn(text)) "Salary" else "Received"
        return categoryRules.firstOrNull { it.second.containsMatchIn(text) }?.first ?: "Other"
    }

}
