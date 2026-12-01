package com.ecoloop.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class FormattersTest {
    @Test fun formatRupiahUsesIndonesianGrouping() {
        assertEquals("Rp100", formatRupiah(100))
        assertEquals("Rp28.500", formatRupiah(28_500))
        assertEquals("Rp10.000.000", formatRupiah(10_000_000))
    }

    @Test fun validatePriceAcceptsWholeRupiahWithOptionalThousandDots() {
        assertEquals(8_000L, validatePrice("8000").value)
        assertEquals(28_500L, validatePrice(" 28.500 ").value)
        assertEquals(100L, validatePrice("100").value)
        assertEquals(10_000_000L, validatePrice("10.000.000").value)
    }

    @Test fun validatePriceRejectsEmptyDecimalsAndOutOfRange() {
        listOf("", "  ", "99", "0", "-500", "8000,5", "abc", "10000001", "99999999999999999999").forEach {
            val check = validatePrice(it)
            assertNull("expected invalid: '$it'", check.value)
            assertNotNull(check.error)
        }
    }

    @Test fun validateMinOrderMustNotExceedTotal() {
        val total = BigDecimal("10.00")
        assertEquals(BigDecimal("2.50"), validateMinOrder("2,5", total).value)
        assertEquals(BigDecimal("10.00"), validateMinOrder("10", total).value)
        assertEquals("Tidak boleh melebihi total berat", validateMinOrder("10,01", total).error)
        assertEquals("Minimal order wajib diisi", validateMinOrder("", total).error)
        assertNull(validateMinOrder("0", total).value)
        assertNull(validateMinOrder("1,005", total).value)
    }

    @Test fun validateMinOrderWithoutKnownTotalOnlyChecksWeightRules() {
        assertEquals(BigDecimal("3.00"), validateMinOrder("3", null).value)
    }

    @Test fun validateWeightAcceptsCommaAndRejectsTooManyDecimals() {
        assertEquals(BigDecimal("2.50"), validateWeight("2,5").value)
        assertNull(validateWeight("2,555").value)
        assertEquals("Melebihi stok tersedia (5 kg)", validateWeight("6", maxKg = 5.0).error)
    }
}
