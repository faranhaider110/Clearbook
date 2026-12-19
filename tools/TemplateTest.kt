import com.hisaab.app.parse.Parser
import com.hisaab.app.parse.Templates
fun main() {
    // A bank format the general reader gets "wrong" in the user's eyes; the user corrects it once
    val first = "ACME BANK INFO 12-NOV-26 ACCT 9911 MOVEMENT PKR 4,200.00 BENEF ZAHID STORES BAL PKR 10,000.00"
    val learned = Templates.learn(first, 420000, true, "ZAHID STORES")!!
    println("pattern ok: ${learned.regex.take(60)}…")
    val next = "ACME BANK INFO 15-NOV-26 ACCT 9911 MOVEMENT PKR 799.50 BENEF KFC MALL ROAD BAL PKR 9,200.50"
    val r = Templates.read(next, learned)
    println("next message → ${r?.amountMinor?.div(100.0)} ${if (r?.isDebit == true) "OUT" else "IN"} [${r?.merchant}]")
    val other = "Your OTP is 1234"
    println("unrelated message → ${Templates.read(other, learned)}")
    // Real one: Raast credit
    val raast = "Dear SYED MUHAMMAD MEHDI, PKR.3,100.00 received from SYED WAHAB RAZA, IBAN:***6065 on 15-Nov-2026 01:42 PM, Ref:095741"
    val l2 = Templates.learn(raast, 310000, false, "SYED WAHAB RAZA")!!
    val r2 = Templates.read("Dear SYED MUHAMMAD MEHDI, PKR.12,500.00 received from AHMED ALI KHAN, IBAN:***1111 on 16-Nov-2026 09:05 AM, Ref:777", l2)
    println("raast next → ${r2?.amountMinor?.div(100.0)} ${if (r2?.isDebit == true) "OUT" else "IN"} [${r2?.merchant}]")
}
