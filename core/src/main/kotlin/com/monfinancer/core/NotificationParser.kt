package com.monfinancer.core

data class ParsedAlert(
    val amount: Long,
    val direction: Direction,
    /** Null when the alert names no merchant or person. */
    val merchant: String?,
    val cardLast4: String?
)

/**
 * Turns an Indonesian or English payment alert into a transaction using fixed text rules.
 * Returns null for anything that is not a completed payment: codes, promos, failures, bill reminders.
 */
object NotificationParser {
    private val IGNORE = Regex(
        """\b(otp|kode verifikasi|verification code|kode rahasia|promo|diskon|voucher|undian|s/d|hingga|""" +
            """gagal|failed|ditolak|declined|dibatalkan|cancelled|canceled|jatuh tempo|due date|segera bayar|""" +
            """menunggu pembayaran|awaiting payment|selesaikan pembayaran|limit kamu)\b""",
        RegexOption.IGNORE_CASE
    )
    private val AMOUNT = Regex("""\b(?:rp|idr)\.?\s*(\d[\d.,]*)""", RegexOption.IGNORE_CASE)
    private val NOT_PAID = Regex(
        """(saldo|balance|limit|biaya admin|admin fee|biaya|fee|cashback|poin)[^\d]{0,25}$""", RegexOption.IGNORE_CASE
    )
    private val CREDIT_CARD = Regex("""kartu kredit|credit card""", RegexOption.IGNORE_CASE)
    private val MONEY_IN = Regex(
        """\b(transfer(?:an)? dari|transfer from|uang masuk|dana masuk|transfer masuk|transaksi masuk|kamu menerima|anda menerima|""" +
            """you(?:'ve| have)? received|menerima|received|dikreditkan|credited|kredit|gaji|salary|payroll|refund|pengembalian dana|top ?up berhasil|berhasil top ?up)\b""",
        RegexOption.IGNORE_CASE
    )
    private val MONEY_OUT = Regex(
        """\b(debit|didebit|debet|pembayaran|bayar|membayar|payment|paid|purchase|pembelian|belanja|transaksi|transaction|""" +
            """transfer|mengirim|sent|keluar|tarik tunai|penarikan|withdrawal|spent|charged)\b""",
        RegexOption.IGNORE_CASE
    )
    private const val STOP =
        """(?=\s+(?:pada|tanggal|tgl|sebesar|senilai|sejumlah|dengan|menggunakan|on|using|with|berhasil|telah|sukses|successful|was|has|rp|idr|saldo|via|dari|from|kartu|card|ref|no|melalui|for|of)\b|\s*[,;.!(\n]|\s+-\s|\s*$)"""
    private val OUT_PARTY = Regex("""\b(?:di|ke|kepada|at|to|merchant)\s*:?\s+(.{2,50}?)$STOP""", RegexOption.IGNORE_CASE)
    private val IN_PARTY = Regex("""\b(?:dari|from|oleh)\s*:?\s+(.{2,50}?)$STOP""", RegexOption.IGNORE_CASE)
    private val NOT_A_PARTY = Regex(
        """^(?:rek(?:ening)?|kartu|card|your|account|akun|saldo|debit|nomor|no|bank|tabungan|merchant|rp|idr|anda|kamu)\b.*|^[\d\s*xX•-]+$""",
        RegexOption.IGNORE_CASE
    )
    private val LAST4 = Regex("""(?:[*xX•]{2,}[\s-]*|\bending(?: in)?\s+|\bberakhir(?:an)?\s+)(\d{4})\b""")

    fun parse(title: String, body: String): ParsedAlert? {
        val text = "$title\n$body".replace(Regex("""[ \t\u00A0]+"""), " ").trim()
        if (IGNORE.containsMatchIn(text)) return null
        val amount = AMOUNT.findAll(text)
            .filterNot { NOT_PAID.containsMatchIn(text.substring(0, it.range.first).takeLast(45)) }
            .firstNotNullOfOrNull { Rupiah.parse(it.groupValues[1])?.takeIf { n -> n > 0 } } ?: return null

        val plain = text.replace(CREDIT_CARD, "kartu")
        val outParty = party(OUT_PARTY, text)
        val incoming = MONEY_IN.containsMatchIn(plain)
        val outgoing = MONEY_OUT.containsMatchIn(plain)
        val direction = when {
            // "Pembayaran ke X telah diterima" is still money leaving.
            incoming && Regex("""^\W*(pembayaran|payment|qris)\b""", RegexOption.IGNORE_CASE).containsMatchIn(body) && outParty != null -> Direction.OUT
            incoming -> Direction.IN
            outgoing || outParty != null -> Direction.OUT
            else -> return null
        }
        val merchant = if (direction == Direction.IN) party(IN_PARTY, text) else outParty
        return ParsedAlert(amount, direction, merchant, LAST4.findAll(text).lastOrNull()?.groupValues?.get(1))
    }

    private fun party(pattern: Regex, text: String): String? = pattern.findAll(text)
        .map { it.groupValues[1].trim().trim('"', '\'', ':', '-', '*') }
        .firstOrNull { it.count(Char::isLetter) >= 2 && !NOT_A_PARTY.matches(it) }
}
