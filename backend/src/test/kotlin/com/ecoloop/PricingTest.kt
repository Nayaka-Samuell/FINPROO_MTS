package com.ecoloop

import com.ecoloop.services.ApiException
import com.ecoloop.services.FulfilmentMethod
import com.ecoloop.services.Pricing
import com.ecoloop.services.ShippingRoute
import com.ecoloop.services.method
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class PricingTest {
    private fun kg(value: String) = BigDecimal(value)

    @Test fun `subtotal rounds half up to whole rupiah`() {
        assertEquals(28_500L, Pricing.subtotal(5_700, kg("5.00")))
        assertEquals(5_000L, Pricing.subtotal(3_333, kg("1.50")))  // 4999.5 -> 5000
        assertEquals(4_999L, Pricing.subtotal(3_333, kg("1.4999")))
        assertEquals(1L, Pricing.subtotal(100, kg("0.01")))
    }

    @Test fun `service fee is three percent rounded up with a Rp2000 minimum`() {
        assertEquals(2_000L, Pricing.serviceFee(10_000))      // 300 -> minimum
        assertEquals(2_000L, Pricing.serviceFee(66_666))      // 1999.98 -> 2000
        assertEquals(2_001L, Pricing.serviceFee(66_667))      // 2000.01 -> 2001
        assertEquals(3_001L, Pricing.serviceFee(100_001))     // 3000.03 -> 3001
        assertEquals(3_000L, Pricing.serviceFee(100_000))
    }

    @Test fun `route depends on district then region`() {
        assertEquals(ShippingRoute.SAME_DISTRICT, Pricing.route("Kota Bandung", "Kota Bandung"))
        assertEquals(ShippingRoute.SAME_REGION, Pricing.route("Jakarta Selatan", "Jakarta Utara"))
        assertEquals(ShippingRoute.SAME_REGION, Pricing.route("Kota Cimahi", "Kabupaten Bandung Barat"))
        assertEquals(ShippingRoute.CROSS_REGION, Pricing.route("Jakarta Timur", "Kota Bandung"))
    }

    @Test fun `shipping fee bills whole kilograms rounded up`() {
        assertEquals(10_000L + 3 * 2_000L, Pricing.shippingFee(ShippingRoute.SAME_DISTRICT, kg("2.10")))
        assertEquals(15_000L + 2 * 3_000L, Pricing.shippingFee(ShippingRoute.SAME_REGION, kg("2.00")))
        assertEquals(55_000L, Pricing.shippingFee(ShippingRoute.CROSS_REGION, kg("5.00")))
        assertEquals(35_000L, Pricing.shippingFee(ShippingRoute.CROSS_REGION, kg("0.01")))
    }

    @Test fun `largest allowed order does not overflow`() {
        val maxKg = kg("99999999.99")
        val subtotal = Pricing.subtotal(10_000_000, maxKg)
        assertEquals(999_999_999_900_000L, subtotal)
        assertEquals(29_999_999_997_000L, Pricing.serviceFee(subtotal))
        assertEquals(30_000L + 5_000L * 100_000_000L, Pricing.shippingFee(ShippingRoute.CROSS_REGION, maxKg))
    }

    @Test fun `method parsing is case insensitive and strict`() {
        assertEquals(FulfilmentMethod.SHIP, method("ship"))
        assertEquals(FulfilmentMethod.MEETUP, method(" MEETUP "))
        listOf("", "COD", "kirim").forEach { assertEquals("VALIDATION_ERROR", assertFailsWith<ApiException> { method(it) }.code) }
    }

    @Test fun `meetup settlement refunds the unweighed goods and fee share`() {
        // Paid 2 kg at Rp8.000: subtotal 16.000, fee 2.000 (minimum). Weighed 1.5 kg -> 12.000.
        val partial = Pricing.settle(16_000, 2_000, 12_000)
        assertEquals(12_000, partial.sellerAmount)
        assertEquals(1_500, partial.keptFee)
        assertEquals(4_500, partial.refund)
        assertEquals(16_000L + 2_000L, partial.sellerAmount + partial.keptFee + partial.refund)

        val full = Pricing.settle(16_000, 2_000, 16_000)
        assertEquals(0, full.refund)
        assertEquals(2_000, full.keptFee)

        // Fee share rounds down, so the buyer never loses a rupiah to rounding.
        val rounded = Pricing.settle(3, 2_000, 1)
        assertEquals(666, rounded.keptFee)
        assertEquals(2 + 1_334, rounded.refund)
    }

    @Test fun `meetup settlement does not overflow on the largest order`() {
        val subtotal = 999_999_999_900_000L
        val fee = Pricing.serviceFee(subtotal)
        val settled = Pricing.settle(subtotal, fee, subtotal / 2)
        assertEquals(subtotal + fee, settled.sellerAmount + settled.keptFee + settled.refund)
        assertFailsWith<IllegalArgumentException> { Pricing.settle(16_000, 2_000, 16_001) }
    }
}
