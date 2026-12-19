package com.hisaab.app.parse

/**
 * Learns a bank's message format from one corrected example.
 *
 * Banks send the same few message shapes over and over. When you correct a message (amount, money in/out, payee),
 * Money Trail turns that message into a pattern: the fixed words stay, the amount and payee become slots, and any other
 * numbers (dates, references, balances) become "any number". Future messages with the same shape are read exactly
 * the way you taught, before the general reader is even tried.
 */
object Templates {
    private const val AMOUNT_SLOT = """PKR\s*(\d[\d,]*(?:\.\d{1,2})?)"""
    private const val NAME_SLOT = """(.+?)"""
    private val money = Regex("""PKR\s*(\d[\d,]*(?:\.\d{1,2})?)""")

    data class Learned(val regex: String, val isDebit: Boolean, val hasName: Boolean)

    /** Builds a pattern from a message and what it really meant; null if the amount can't be found in it. */
    fun learn(raw: String, amountMinor: Long, isDebit: Boolean, merchant: String?): Learned? {
        val t = Parser.canon(raw)
        val amt = money.findAll(t).firstOrNull { toMinor(it.groupValues[1]) == amountMinor } ?: return null
        val name = merchant?.trim()?.takeIf { it.length >= 2 }?.let { m ->
            Regex(Regex.escape(m), RegexOption.IGNORE_CASE).findAll(t).firstOrNull { it.range.first > amt.range.last || it.range.last < amt.range.first }
        }
        val slots = listOfNotNull(amt.range to AMOUNT_SLOT, name?.let { it.range to NAME_SLOT }).sortedBy { it.first.first }
        val sb = StringBuilder("^")
        var pos = 0
        for ((r, slot) in slots) {
            sb.append(generalise(t.substring(pos, r.first))).append(slot)
            pos = r.last + 1
        }
        sb.append(generalise(t.substring(pos))).append("$")
        // The amount must come before the name in the group order we read back
        val nameFirst = name != null && name.range.first < amt.range.first
        return Learned((if (nameFirst) "N" else "A") + sb.toString(), isDebit, name != null)
    }

    /** Fixed text stays; other amounts, numbers and spacing are allowed to vary. */
    private fun generalise(s: String): String {
        val out = StringBuilder()
        var i = 0
        val other = Regex("""PKR\s*\d[\d,]*(?:\.\d{1,2})?|\d+|\s+|(?i)\b(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\b|(?i)\b[ap]\.?m\.?\b""")
        for (m in other.findAll(s)) {
            out.append(Regex.escape(s.substring(i, m.range.first)).takeIf { it != "\\Q\\E" } ?: "")
            out.append(when {
                m.value.startsWith("PKR") -> """PKR\s*[\d,]+(?:\.\d{1,2})?"""
                m.value.isBlank() -> """\s+"""
                m.value.first().isLetter() && m.value.lowercase().replace(".", "") in setOf("am", "pm") -> """[AaPp]\.?[Mm]\.?"""
                m.value.first().isLetter() -> """[A-Za-z]+"""
                else -> """\d+"""
            })
            i = m.range.last + 1
        }
        if (i < s.length) out.append(Regex.escape(s.substring(i)))
        return out.toString()
    }

    /** Reads a message with a learned pattern; null if it doesn't fit. */
    fun read(raw: String, learned: Learned): Parser.Parsed? {
        val nameFirst = learned.regex.startsWith("N")
        val m = try { Regex(learned.regex.substring(1), RegexOption.IGNORE_CASE).find(Parser.canon(raw)) } catch (e: Exception) { null } ?: return null
        val amountGroup = if (learned.hasName && nameFirst) 2 else 1
        val nameGroup = if (!learned.hasName) 0 else if (nameFirst) 1 else 2
        val minor = toMinor(m.groupValues[amountGroup]) ?: return null
        val name = if (nameGroup > 0) m.groupValues[nameGroup].trim().takeIf { it.isNotEmpty() } else null
        val general = Parser.parse(raw, force = true)
        return Parser.Parsed(minor, learned.isDebit, name ?: general?.merchant, general?.last4,
            general?.cashWithdrawal ?: false, general?.cardPayment ?: false, 1f, emptyList(), general?.otherLast4,
            general?.bank, general?.bankKind, general?.person ?: false)
    }

    /** Stored as a rule: pattern = the regex, label = "senderKey|D|N" (direction, has-name). */
    fun encode(key: String, l: Learned) = "$key|${if (l.isDebit) "D" else "C"}|${if (l.hasName) "N" else "-"}"
    fun decode(pattern: String, label: String): Pair<String, Learned>? {
        val parts = label.split('|'); if (parts.size < 3) return null
        return parts.dropLast(2).joinToString("|") to Learned(pattern, parts[parts.size - 2] == "D", parts.last() == "N")
    }

    private fun toMinor(s: String): Long? = try {
        java.math.BigDecimal(s.replace(",", "")).movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
    } catch (e: Exception) { null }
}
