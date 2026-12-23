package com.monfinancer.core

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class ParsingTest {
    private val today = LocalDate.of(2026, 12, 20)
    private fun receipt(text: String) = ReceiptParser.parse(
        text.trimIndent().lines().mapIndexed { i, s -> TextLine(s, 0, i * 20, i * 20 + 16) }, today
    )

    @Test fun rupiah() {
        mapOf("54.000" to 54_000L, "54,000" to 54_000L, "Rp 1.234.500,00" to 1_234_500L, "Rp54.000,-" to 54_000L,
            "1,250,000.00" to 1_250_000L, "54000" to 54_000L, "500" to 500L).forEach { (s, v) -> assertEquals(s, v, Rupiah.parse(s)) }
        assertNull(Rupiah.parse("abc"))
        assertEquals("Rp 1.240.000", Rupiah.format(1_240_000))
        assertEquals("−Rp 500", Rupiah.format(-500))
        assertEquals("1,24 jt", Rupiah.short(1_240_000)); assertEquals("54 rb", Rupiah.short(54_000))
        assertEquals("5 jt", Rupiah.short(5_000_000)); assertEquals("1 jt", Rupiah.short(999_600))
    }

    @Test fun `cafe receipt with price in a separate column`() {
        fun row(y: Int, a: String, b: String) = listOf(TextLine(a, 20, y, y + 18), TextLine(b, 300, y + 2, y + 20))
        val r = ReceiptParser.parse(
            listOf(TextLine("KOPI KANAN", 90, 0, 24), TextLine("Jl. Contoh No. 12", 80, 30, 46), TextLine("18/12/2026 19:42", 20, 55, 72)) +
                row(90, "Es Kopi Susu", "25.000") + row(115, "Croissant", "21.000") + row(140, "Air Mineral", "3.091") +
                row(165, "PB1 10%", "4.909") + row(190, "TOTAL", "54.000") + listOf(TextLine("DEBIT **** 4821", 20, 220, 236)), today
        )
        assertEquals(54_000L, r.total!!.value); assertTrue(r.totalChecksOut)
        assertEquals("Kopi Kanan", r.merchant!!.value)
        assertEquals(LocalDate.of(2026, 12, 18), r.date!!.value); assertEquals(LocalTime.of(19, 42), r.time)
        assertEquals("4821", r.cardLast4)
    }

    @Test fun `supermarket receipt with cash and change`() {
        val r = receipt("""
            SINAR MART
            NPWP 01.234.567.8-901.000
            Tgl 05 Des 2026  Jam 10:15
            BERAS 5KG   1  72.500  72.500
            MINYAK 2L   2  35.000  70.000
            TOTAL ITEM 3
            TOTAL BELANJA   142.500
            TUNAI   150.000
            KEMBALI   7.500
            TERIMA KASIH
        """)
        assertEquals(142_500L, r.total!!.value); assertTrue(r.totalChecksOut)
        assertEquals("Sinar Mart", r.merchant!!.value); assertEquals(LocalDate.of(2026, 12, 5), r.date!!.value)
    }

    @Test fun `tilted photo keeps labels and prices together`() {
        val tilt = 0.12
        fun quad(t: String, x: Double, y: Double, w: Double): TextQuad {
            fun p(a: Double, b: Double) = (a * Math.cos(tilt) - b * Math.sin(tilt)).toFloat() to (a * Math.sin(tilt) + b * Math.cos(tilt)).toFloat()
            val (a, b, c, d) = listOf(p(x, y), p(x + w, y), p(x + w, y + 18), p(x, y + 18))
            return TextQuad(t, a.first, a.second, b.first, b.second, c.first, c.second, d.first, d.second)
        }
        val lines = deskew(listOf(quad("Teh", 20.0, 100.0, 60.0), quad("9.000", 400.0, 100.0, 60.0),
            quad("TOTAL", 20.0, 130.0, 60.0), quad("12.000", 400.0, 130.0, 60.0), quad("Roti", 20.0, 70.0, 60.0), quad("3.000", 400.0, 70.0, 60.0)))
        assertEquals(listOf("Roti  3.000", "Teh  9.000", "TOTAL  12.000"), ReceiptParser.rows(lines))
        assertTrue(deskew(emptyList()).isEmpty())
    }

    @Test fun `subtotal is not the total`() {
        val r = receipt("""
            Resto Bahari
            Subtotal 200.000
            Service 5% 10.000
            PB1 10% 21.000
            Grand Total Rp 231.000
        """)
        assertEquals(231_000L, r.total!!.value); assertTrue(r.totalChecksOut)
    }

    @Test fun `missing label is a low confidence guess, future dates are rejected`() {
        val r = receipt("Toko Jaya\n12/12/2031\nSabun 12.000\n45.000")
        assertEquals(45_000L, r.total!!.value); assertTrue(r.total!!.confidence < 0.5); assertNull(r.date)
        assertEquals(ReceiptFields(), ReceiptParser.parse(emptyList(), today))
    }

    private fun alert(body: String, title: String = "Bank") = NotificationParser.parse(title, body)

    @Test fun `payments out`() {
        val a = alert("Transaksi debit Rp 54.000 di KOPI KANAN JKT dengan kartu **** 4821 berhasil. Saldo Rp 6.800.000")!!
        assertEquals(ParsedAlert(54_000, Direction.OUT, "KOPI KANAN JKT", "4821"), a)
        assertEquals(ParsedAlert(35_000, Direction.OUT, "WARUNG BU SRI", null), alert("Pembayaran QRIS Rp35.000,00 ke WARUNG BU SRI berhasil"))
        assertEquals("BUDI SANTOSO", alert("Transfer ke BUDI SANTOSO sebesar Rp 250.000 berhasil")!!.merchant)
        assertEquals(ParsedAlert(120_000, Direction.OUT, "SINAR MART", "1234"), alert("You paid IDR 120,000.00 at SINAR MART using card ending 1234"))
        assertEquals(Direction.OUT, alert("Transaksi kartu kredit Rp 99.000 di TOKO BUKU")!!.direction)
        assertEquals(Direction.OUT, alert("Pembayaran Rp 20.000 ke PARKIR MALL telah diterima")!!.direction)
        assertEquals(15_000L, alert("Saldo Rp 900.000. Pembayaran Rp 15.000 di Kantin")!!.amount)
    }

    @Test fun `money in`() {
        val a = alert("Transfer dari PT MAJU JAYA sebesar Rp 9.500.000 telah masuk")!!
        assertEquals(Direction.IN, a.direction); assertEquals(9_500_000L, a.amount); assertEquals("PT MAJU JAYA", a.merchant)
        assertEquals(Direction.IN, alert("Kamu menerima Rp 50.000 dari ANI")!!.direction)
    }

    @Test fun `not a payment`() {
        listOf("Kode OTP Anda 123456 untuk transaksi Rp 50.000", "Promo! Belanja Rp 100.000 di Sinar Mart",
            "Pembayaran Rp 54.000 di KOPI KANAN gagal", "Tagihan Rp 500.000 jatuh tempo besok", "Saldo Anda Rp 5.000.000",
            "Halo, selamat pagi").forEach { assertNull(it, alert(it)) }
    }
}
