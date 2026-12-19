import com.hisaab.app.parse.Parser

/** Expected: amount (rupees), dir: "OUT" / "IN" / "SKIP", payee contains (or null = don't care, "" = must be empty), own last4, flags. */
data class Case(val msg: String, val amt: Double?, val dir: String, val payee: String? = null, val own: String? = null,
                val atm: Boolean = false, val card: Boolean = false, val person: Boolean? = null, val notOwn: String? = null,
                val cancelled: Boolean = false)

val cases = listOf(
    // ---- Real messages from Aizaz's phones ----
    Case("Dear SYED, your  FBL Card has been charged for PKR 28723 on 03-11-2026 22:07:00 at IMTIAZ STORES          LAHORE         PK. Available Limit: 607,665.53", 28723.0, "OUT", "IMTIAZ STORES"),
    Case("Your Bank Alfalah card (04579) used for PKR 11,203.00 on 08/11/2026 at 19:47 at ARAMCO LAHORE PK. Avl Limit: 630,497.53\n021111225111", 11203.0, "OUT", "ARAMCO", "4579"),
    Case("Your Bank Alfalah card (04579) used for PKR 1,404.00 on 08/11/2026 at 22:07 at O YO FROZEN YOGURT. Avl Limit: 629,093.53\n021111225111", 1404.0, "OUT", "O YO FROZEN YOGURT", "4579"),
    Case("Your Bank Alfalah card (04579) used for PKR 7,500.00 on 19/07/2025 at 15:08 at BHAI BHAI OIL (PAYSA) LAHORE PK.\nAvl Limit: 599,186.36\nBal: Reply with CC\n021111225111\nEarned Orbits: 18", 7500.0, "OUT", "BHAI BHAI OIL", "4579"),
    Case("Your A/c XX2129 is debited by PKR 1,090.00 at 23:51 on 02-06-2025 at URBAN/LAHORE PAK FT25154908R7 Helpline:111-654-321", 1090.0, "OUT", "URBAN", "2129"),
    Case("Dear Jazz Gold Customer, your payment via direct debit transaction has been received successfully through your bank for sum of Rs.22818  against your Postpaid bill. Thank you for using Jazz direct debit services.", 22818.0, "OUT", "Postpaid bill"),
    Case("Dear SYED MUHAMMAD MEHDI, PKR.3,100.00 received from SYED WAHAB RAZA, IBAN:***6065 on 15-Nov-2026 01:42 PM, Ref:095741", 3100.0, "IN", "SYED WAHAB RAZA", null, person = true, notOwn = "6065"),
    Case("Dear SYED AON RAZA, an amount of Rs. 150 has been successfully sent to MULAZIM HUSSAIN of IBAN No: ****9263 on 2026-11-11 at 10:51:33. TID:730103699836 via RAAST", 150.0, "OUT", "MULAZIM HUSSAIN", null, person = true, notOwn = "9263"),
    Case("Dear Customer, your FBL Noor Flexi Card statement summary: Amount Due: Rs.152402 Min Amount: Rs.8500 Due Date: 20-Nov-26", null, "SKIP"),
    // ---- HBL ----
    Case("HBL: PKR 2,500.00 has been debited from your A/c ****1234 for Bill Payment to LESCO on 12-Nov-26. Avl Bal PKR 45,000.00", 2500.0, "OUT", "LESCO", "1234"),
    Case("Dear Customer, PKR 50,000.00 has been credited to your HBL A/c ****1234 from SALARY on 01-Nov-26.", 50000.0, "IN", "SALARY", "1234"),
    Case("HBL: Your Debit Card ending 4321 was used for PKR 3,450.00 at CARREFOUR LAHORE on 10-Nov-26 18:22.", 3450.0, "OUT", "CARREFOUR", "4321"),
    Case("Funds Transfer of PKR 10,000 from your HBL A/c ****1234 to ALI AHMED A/c ****5678 successful. Ref 998877", 10000.0, "OUT", "ALI AHMED", "1234", person = true, notOwn = "5678"),
    Case("HBL: Cash withdrawal of PKR 20,000.00 from ATM using card ****4321 on 11-Nov-26. Avl Bal PKR 12,345.67", 20000.0, "OUT", null, "4321", atm = true),
    // ---- Meezan ----
    Case("Meezan Bank: Rs.1,250.00 debited from A/C ***5566 at KFC MM ALAM ROAD on 09-NOV-2026 20:15. Bal Rs.33,210.00", 1250.0, "OUT", "KFC", "5566"),
    Case("Meezan Bank: Rs 15,000 credited in A/C ***5566 via RAAST from USMAN TARIQ on 09-NOV-2026. Ref 123456", 15000.0, "IN", "USMAN TARIQ", "5566", person = true),
    Case("Your Meezan Bank A/c ***5566 has been debited with Rs. 4,000.00 for Mobile Top-up 03001234567.", 4000.0, "OUT", null, "5566"),
    // ---- UBL / MCB / Allied / Askari ----
    Case("UBL: PKR 799.00 spent on Debit Card x8899 at NETFLIX.COM on 05-Nov-2026. Avl Bal PKR 9,201.00", 799.0, "OUT", "NETFLIX", "8899"),
    Case("Dear Customer, PKR 2,000 has been transferred from your MCB A/C *1111 to JAZZCASH 03001234567 on 07-11-2026.", 2000.0, "OUT", "JAZZCASH", "1111"),
    Case("MCB: Your A/C *1111 has been credited with PKR 35,000.00 IBFT from FARHAN ALI on 07-Nov-26.", 35000.0, "IN", "FARHAN ALI", "1111", person = true),
    Case("ABL: Rs.6,000.00 withdrawn from your A/C ****2222 via ATM on 06-11-2026 14:10. Balance Rs.18,500.00", 6000.0, "OUT", null, "2222", atm = true),
    Case("Askari Bank: PKR 1,999 debited from A/C ***3333 for purchase at DARAZ PK on 04/11/2026.", 1999.0, "OUT", "DARAZ", "3333"),
    // ---- Wallets ----
    Case("You have received Rs. 5,000.00 from Hamza Khan (03xx-xxx1234) in your Easypaisa account. TID: 1234567890. Your balance is Rs. 7,250.00", 5000.0, "IN", "Hamza Khan", null, person = true),
    Case("Rs. 1,200.00 sent to Bilal Ahmed (0300***4567) from your Easypaisa account. Trx ID 9876543210. Fee Rs. 0.00", 1200.0, "OUT", "Bilal Ahmed", null, person = true),
    Case("Dear Customer, Rs.500 has been paid to KE BILL PAYMENT from your JazzCash account. TID 55667788. New Balance Rs.2,300", 500.0, "OUT", "KE BILL PAYMENT"),
    Case("You received Rs 2,750 from Ayesha Malik. Your new SadaPay balance is Rs 10,040.", 2750.0, "IN", "Ayesha Malik", null, person = true),
    Case("You sent Rs 1,000 to Usman via Raast. SadaPay balance: Rs 9,040", 1000.0, "OUT", "Usman"),
    Case("NayaPay: Rs. 3,499 spent at FOODPANDA PAKISTAN using your NayaPay card ending 7788.", 3499.0, "OUT", "FOODPANDA", "7788"),
    // ---- Cards ----
    Case("Your Standard Chartered Credit Card xx9988 was charged Rs.12,500 at SAPPHIRE DOLMEN MALL on 03-Nov-26. Avl limit Rs.287,500", 12500.0, "OUT", "SAPPHIRE", "9988"),
    Case("Payment of PKR 50,000 received against your Credit Card ending 4579. Thank you.", 50000.0, "OUT", null, "4579", card = true),
    Case("Refund of PKR 900 from DARAZ credited to your A/c xx5678", 900.0, "IN", "DARAZ", "5678"),
    Case("PKR 3,000.00 reversed to your card ****4321 for transaction at CAREEM on 02-Nov-26", 3000.0, "IN", null, "4321"),
    // ---- Emails ----
    Case("Daraz order 123 paid. Subtotal Rs. 118 Tax Rs. 27 Shipping Rs. 180 Total Rs. 325", 325.0, "OUT"),
    // ---- Amount written different ways ----
    Case("Rs3,100 debited from your a/c 1234 for UTILITY BILL", 3100.0, "OUT", null, "1234"),
    Case("Your account 1234 has been debited by 2,450.50 PKR at GOURMET BAKERS", 2450.5, "OUT", "GOURMET BAKERS", "1234"),
    Case("PKR1,000 credited to A/C *9090 from ZAIN on 01-11-26", 1000.0, "IN", "ZAIN", "9090"),
    // ---- Must be skipped ----
    Case("Your OTP is 123456 for transaction of PKR 5,000 at DARAZ. Do not share it with anyone.", null, "SKIP"),
    Case("Get up to 50% off on dining with your HBL card. T&Cs apply.", null, "SKIP"),
    Case("Your Credit Card bill of PKR 45,000 is due on 25-Nov. Please pay to avoid late charges. Available limit PKR 300,000", null, "SKIP"),
    Case("Dear Customer, your available balance is PKR 12,500.00 as of 10-Nov-26.", null, "SKIP"),
    // ---- Key: value style alerts ----
    Case("Transaction Alert\nAmount: PKR 1,500.00\nMerchant: KFC GULBERG\nCard: ****1234\nType: Debit\nDate: 10-11-2026", 1500.0, "OUT", "KFC GULBERG", "1234"),
    Case("Credit Alert\nAmount: Rs. 25,000\nFrom: AHMED RAZA\nA/C: ****7788\nRef: 445566", 25000.0, "IN", "AHMED RAZA", "7788"),
    Case("Debit Alert: PKR 899.00 | Merchant: SPOTIFY | Card xx2211 | 05-Nov-26", 899.0, "OUT", "SPOTIFY", "2211"),
    Case("IBFT Received\nAmount: PKR 7,000\nSender: KASHIF MEHMOOD\nTo A/C: ***4545\nTID: 1234", 7000.0, "IN", "KASHIF MEHMOOD", "4545"),
    // ---- IBFT / 1LINK / Raast variations ----
    Case("Inter Bank Fund Transfer of Rs. 12,000.00 to SANA IQBAL (Meezan Bank) from your A/C ***1212 is successful. Ref#778899", 12000.0, "OUT", "SANA IQBAL", "1212", person = true),
    Case("You have successfully transferred PKR 4,500 to MUHAMMAD ALI A/C ****3434 via 1LINK IBFT. TID 99887766", 4500.0, "OUT", "MUHAMMAD ALI", null, person = true, notOwn = "3434"),
    Case("RAAST: PKR 2,000 received in your A/C ***5656 from ZAIN UL ABIDIN, IBAN ***7878. 12-Nov-26 09:14", 2000.0, "IN", "ZAIN UL ABIDIN", "5656", person = true, notOwn = "7878"),
    Case("Rs.300 sent to 03001234567 via Raast ID from your UBL A/C ***9191. TID 123", 300.0, "OUT", null, "9191"),
    // ---- Bills and top-ups ----
    Case("Your bill of Rs. 3,456 for SNGPL consumer 1234567 has been paid successfully from A/C ***4141 on 08-11-2026.", 3456.0, "OUT", null, "4141"),
    Case("Mobile Top-up of Rs. 500 to 03211234567 (Zong) has been processed from your HBL A/C ****1234.", 500.0, "OUT", null, "1234"),
    Case("Dear Customer, PKR 1,200.00 paid to K-ELECTRIC via HBL Mobile from A/C ****1234. Ref 556677", 1200.0, "OUT", "K-ELECTRIC", "1234"),
    Case("Your PTCL bill of Rs 2,999 is due on 20-11-2026. Please pay before due date to avoid surcharge.", null, "SKIP"),
    // ---- Misc real-world shapes ----
    Case("Purchase of PKR 4,320.00 at CHASE UP FAISALABAD made with card ending 6767 on 10/11/26 13:05", 4320.0, "OUT", "CHASE UP", "6767"),
    Case("POS Trx: PKR 650 at CHEEZIOUS JOHAR TOWN on Card *3030. Avl Bal: PKR 8,000", 650.0, "OUT", "CHEEZIOUS", "3030"),
    Case("Online purchase of USD equivalent PKR 2,870.45 at GOOGLE *YouTube using card **1515", 2870.45, "OUT", "GOOGLE", "1515"),
    Case("Your salary of PKR 185,000.00 has been credited to your account ****8080 on 30-Oct-2026.", 185000.0, "IN", null, "8080"),
    Case("PKR 75,000.00 deposited in your A/C ****8080 by cash deposit at Branch 0123 on 05-Nov-26.", 75000.0, "IN", null, "8080"),
    Case("Cheque No 123456 of PKR 30,000 has been debited from your A/C ****8080 paid to ALI TRADERS.", 30000.0, "OUT", "ALI TRADERS", "8080"),
    Case("JazzCash: Rs. 2,000 received from 03451234567 MUHAMMAD UMAR. TID 1122334455. Balance Rs. 3,120", 2000.0, "IN", "MUHAMMAD UMAR"),
    Case("Easypaisa: Rs. 850.00 paid to FOODPANDA PK from your account. TID 99001122. Balance Rs. 1,150.00", 850.0, "OUT", "FOODPANDA"),
    Case("You have withdrawn Rs. 5,000 from Easypaisa Shop 1234 (cash out). Fee Rs. 100. Balance Rs. 700", 5000.0, "OUT", null),
    // ---- Must be skipped ----
    Case("Your loan of up to PKR 500,000 is pre-approved! Apply now in the HBL app.", null, "SKIP"),
    Case("Dear customer, your statement for Oct-2026 is ready. Total due PKR 20,000. Minimum due PKR 2,000.", null, "SKIP"),
    Case("Your verification code is 4421. Never share it. It is valid for PKR 10,000 limit change.", null, "SKIP"),
    Case("Win Rs. 10,000 cashback on your next 3 transactions! Limited time offer.", null, "SKIP"),
    // ---- Round 3: tougher shapes ----
    Case("A/C ****1234 Dr PKR 2,300.00 POS KHAADI PACKAGES MALL 12NOV26", 2300.0, "OUT", "KHAADI", "1234"),
    Case("A/C ****1234 Cr PKR 9,000.00 IBFT FROM ASAD MAHMOOD 12NOV26", 9000.0, "IN", "ASAD MAHMOOD", "1234"),
    Case("Amount: 1,750.00\nMerchant: OUTFITTERS EMPORIUM\nCard No: ****4545\nTransaction Type: Purchase", 1750.0, "OUT", "OUTFITTERS", "4545"),
    Case("Your account ending 3030 has been credited with Rs.11,000/- on 09-11-26 Ref IB-778", 11000.0, "IN", null, "3030"),
    Case("Rs. 2,500/- has been debited from A/C xxxx3030 towards GAS BILL SSGC on 09-11-26", 2500.0, "OUT", null, "3030"),
    Case("Dear Valued Customer, an online transfer of PKR 15,000.00 has been made from your account ***3030 to account ***9999 (HAMID SHAH) on 08/11/2026.", 15000.0, "OUT", null, "3030", notOwn = "9999"),
    Case("Your HBL Credit Card ****6655 has been charged PKR 4,999.00 at AMAZON MARKETPLACE on 07-Nov-26. Available limit PKR 95,001.00", 4999.0, "OUT", "AMAZON", "6655"),
    Case("Alert: Rs 1,000 spent on your Meezan Visa Debit Card ending 7171 at WWW.DARAZ.PK on 06-Nov-26", 1000.0, "OUT", "DARAZ", "7171"),
    Case("PKR 600.00 Mobile Load to 03001234567 successful from your JS Bank A/C ***2129. Thank you.", 600.0, "OUT", null, "2129"),
    Case("Easypaisa: You have received Rs 1,500.00 from Raast ID 03xxxxxx123 (TARIQ JAMEEL). Your balance is Rs 2,450.00.", 1500.0, "IN", null),
    Case("SadaPay: Your card ending 4040 was used for Rs 3,200 at CAREEM RIDE. Balance: Rs 6,800", 3200.0, "OUT", "CAREEM", "4040"),
    Case("Rs.8,000 cash deposited in your Easypaisa account at Retailer 778899. Balance Rs.8,450", 8000.0, "IN", null),
    Case("Dear customer, your installment of Rs. 12,000 for Car Financing has been debited from A/C ****8080.", 12000.0, "OUT", null, "8080"),
    Case("Dear Customer, PKR 2,000 is debited from your account for Zakat deduction. A/C ****8080", 2000.0, "OUT", null, "8080"),
    Case("Dear Customer, your fund transfer request of PKR 5,000 to NADEEM AKHTAR could not be processed. No amount has been debited.", null, "SKIP"),
    Case("Your transaction of PKR 3,000 at ALFATAH was declined due to insufficient balance.", null, "SKIP"),
    // ---- Security / offer lines appended to real alerts (found in self-audit) ----
    Case("PKR 2,500.00 debited from your A/c ****1234 at KFC MM ALAM on 15-Nov-26. Never share your OTP or PIN with anyone.", 2500.0, "OUT", "KFC", "1234"),
    Case("Rs.1,000 spent at DARAZ on card x1234 on 15-11-26. Get 20% off on your next order with HBL! T&Cs apply.", 1000.0, "OUT", "DARAZ", "1234"),
    Case("Dear Customer, PKR 5,000 received from ALI KHAN in your A/c ***9090. Win exciting prizes with Meezan Debit Card!", 5000.0, "IN", "ALI KHAN", "9090"),
    Case("PKR 750 paid to K-ELECTRIC from A/C ****1234. Avail 10% discount on bill payments via app.", 750.0, "OUT", "K-ELECTRIC", "1234"),
    Case("482913 is your one-time code for a PKR 12,000 payment to ZARA PK. Do not share it.", null, "SKIP"),
    // ---- Reported misreads ----
    Case("myABL. Allied Bank Transaction Alert\nTransaction Alert\nDear SYED MUHAMMAD MEHDI\nA Debit transaction of PKR 3,359.00 was made in your Account No: 1235****270026 (SYED MUHAMMAD MEHDI) in PUNJAB SOCIETY LAHORE (1235) Lahore branch on Sunday, 15 Nov 2026 at 4:57PM.\nTransaction description : PURCHASE ENGLISH TEA HOUSE LAHORE PK...", 3359.0, "OUT", "ENGLISH TEA HOUSE", "0026"),
    Case("Your Allied Bank Debit Card has been charged at ENGLISH TEA HOUSE LA for PKR 3,359.00 on 15/11/26 at 4:57 PM. Call: 042-111225225.", 3359.0, "OUT", "ENGLISH TEA HOUSE"),
    Case("Dear SYED, Your transaction on Basic Card (04579) for PKR 70.00 at GOOGLE *PAYMENTS TEMP    g.co/helppay#GB has been cancelled. Limit Available: 612,675.72", 70.0, "ANY", "GOOGLE PAYMENTS", "4579", cancelled = true),
    Case("Your Bank Alfalah card (04579) used for PKR 70.00 on 14/11/2026 at 10:02 at GOOGLE *PAYMENTS TEMP g.co/helppay#GB. Avl Limit: 612,605.72", 70.0, "OUT", "GOOGLE PAYMENTS", "4579"),
)

fun main() {
    var pass = 0
    cases.forEach { c ->
        val p = Parser.parse(c.msg)
        val problems = mutableListOf<String>()
        if (c.dir == "SKIP") { if (p != null) problems += "should skip, got ${p.amountMinor / 100.0}" }
        else if (p == null) problems += "SKIPPED"
        else {
            if (c.amt != null && p.amountMinor != Math.round(c.amt * 100)) problems += "amount ${p.amountMinor / 100.0} != ${c.amt}"
            if (c.dir != "ANY" && (c.dir == "OUT") != p.isDebit) problems += "direction ${if (p.isDebit) "OUT" else "IN"}"
            if (c.cancelled != p.cancelled) problems += "cancelled ${p.cancelled}"
            if (p.merchant?.contains(".co") == true || p.merchant?.endsWith(" g") == true) problems += "junk in payee '${p.merchant}'"
            if (c.payee != null && (p.merchant == null || !p.merchant!!.contains(c.payee, true))) problems += "payee '${p.merchant}' should contain '${c.payee}'"
            if (c.own != null && p.last4 != c.own) problems += "own ${p.last4} != ${c.own}"
            if (c.notOwn != null && p.last4 == c.notOwn) problems += "took other person's ${c.notOwn} as yours"
            if (c.atm != p.cashWithdrawal) problems += "atm ${p.cashWithdrawal}"
            if (c.card != p.cardPayment) problems += "cardPayment ${p.cardPayment}"
            if (c.person != null && c.person != p.person) problems += "person ${p.person}"
        }
        if (problems.isEmpty()) pass++
        else println("FAIL: ${c.msg.take(70)}\n      ${problems.joinToString("; ")}  [conf ${p?.confidence}]")
    }
    println("\n$pass / ${cases.size} passed")
    val low = cases.filter { it.dir != "SKIP" }.mapNotNull { c -> Parser.parse(c.msg)?.let { c to it } }.filter { it.second.confidence < 0.6f }
    println("low confidence (would wait in Review): ${low.size}")
    low.forEach { println("  ${it.first.msg.take(60)} -> ${it.second.confidence} ${it.second.notes}") }
}
