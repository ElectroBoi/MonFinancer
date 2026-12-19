package com.myfinancemate.domain.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ReceiptParserTest {

    private fun ymdhm(millis: Long): List<Int> = Calendar.getInstance().apply { timeInMillis = millis }.let {
        listOf(it.get(Calendar.YEAR), it.get(Calendar.MONTH) + 1, it.get(Calendar.DAY_OF_MONTH), it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.MINUTE))
    }

    @Test
    fun `parses amounts in common receipt formats`() {
        assertEquals(1234.56, ReceiptParser.parseAmount("1,234.56")!!, 0.001)
        assertEquals(1234.56, ReceiptParser.parseAmount("1.234,56")!!, 0.001)
        assertEquals(54000.0, ReceiptParser.parseAmount("54.000")!!, 0.001)
        assertEquals(123456.0, ReceiptParser.parseAmount("1,23,456.00")!!, 0.001)
        assertEquals(450.5, ReceiptParser.parseAmount("450,50")!!, 0.001)
        assertEquals(450.0, ReceiptParser.parseAmount("450")!!, 0.001)
        assertEquals(1500000.0, ReceiptParser.parseAmount("1.500.000")!!, 0.001)
        assertNull(ReceiptParser.parseAmount("abc"))
    }

    @Test
    fun `indian restaurant bill picks grand total over subtotal and taxes`() {
        val r = ReceiptParser.parseText(
            """
            SPICE GARDEN
            12 MG Road, Bengaluru
            GSTIN 29ABCDE1234F1Z5
            Date: 14/11/2026 20:15
            Paneer Tikka        1   280.00
            Butter Naan         2   120.00
            Sub Total               400.00
            CGST 2.5%                10.00
            SGST 2.5%                10.00
            Grand Total          ₹ 420.00
            Cash                    500.00
            Change                   80.00
            """.trimIndent()
        )
        assertEquals(420.0, r.total!!, 0.001)
        assertTrue(r.totalFromLabel)
        assertEquals("Spice Garden", r.merchant)
        assertEquals(listOf(2026, 11, 14, 20, 15), ymdhm(r.date!!))
    }

    @Test
    fun `indonesian receipt with dot thousands and label on its own line`() {
        // ML Kit returns the label and the right-aligned value as separate lines on the same row.
        val lines = listOf(
            OcrLine("KOPI KANAN", 100, 10, 30),
            OcrLine("Jl. Contoh No. 12", 80, 40, 58),
            OcrLine("18/12/2026 19:42", 20, 70, 88),
            OcrLine("Es Kopi Susu", 20, 100, 118), OcrLine("25.000", 300, 101, 119),
            OcrLine("Croissant", 20, 130, 148), OcrLine("21.000", 300, 131, 149),
            OcrLine("PB1 10%", 20, 160, 178), OcrLine("4.909", 300, 160, 178),
            OcrLine("TOTAL", 20, 190, 208), OcrLine("54.000", 300, 191, 209),
            OcrLine("TUNAI", 20, 220, 238), OcrLine("100.000", 300, 220, 238)
        )
        val r = ReceiptParser.parse(lines)
        assertEquals(54000.0, r.total!!, 0.001)
        assertEquals("Kopi Kanan", r.merchant)
        assertEquals(listOf(2026, 12, 18, 19, 42), ymdhm(r.date!!))
    }

    @Test
    fun `amount on the line under the total label`() {
        val r = ReceiptParser.parseText("Corner Store\nTOTAL AMOUNT\n1,299.00\nThank you")
        assertEquals(1299.0, r.total!!, 0.001)
    }

    @Test
    fun `falls back to largest amount when there is no total label`() {
        val r = ReceiptParser.parseText("Fresh Mart\nApples 120.00\nMilk 56.50\n176.50\nCash 200.00")
        assertEquals(176.5, r.total!!, 0.001)
        assertFalse(r.totalFromLabel)
    }

    @Test
    fun `reads written month dates`() {
        assertEquals(listOf(2026, 12, 5, 12, 0), ymdhm(ReceiptParser.parseText("Shop\n05 Dec 2026\nTotal 10.00").date!!))
        assertEquals(listOf(2026, 3, 9, 12, 0), ymdhm(ReceiptParser.parseText("Shop\nMar 9, 2026\nTotal 10.00").date!!))
        assertEquals(listOf(2026, 8, 17, 9, 5), ymdhm(ReceiptParser.parseText("Toko\n17 Agu 2026 09:05\nTotal 10.000").date!!))
    }

    @Test
    fun `month-first numeric date is detected when the day is over 12`() {
        assertEquals(listOf(2026, 12, 25, 12, 0), ymdhm(ReceiptParser.parseText("Shop\n12/25/2026\nTotal 9.99").date!!))
    }

    @Test
    fun `empty input gives empty result`() {
        val r = ReceiptParser.parse(emptyList())
        assertNull(r.total); assertNull(r.merchant); assertNull(r.date)
    }
}
