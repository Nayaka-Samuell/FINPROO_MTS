package com.ecoloop.app.feature.checkout

import com.ecoloop.app.data.repository.DraftLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

class CheckoutValidationTest {
    @Test fun kgMustBeBetweenMinimumOrderAndStock() {
        assertEquals(BigDecimal("2.00"), validateCheckoutKg("2", minOrderKg = 2.0, availableKg = 10.0).value)
        assertEquals(BigDecimal("10.00"), validateCheckoutKg("10", minOrderKg = 2.0, availableKg = 10.0).value)
        assertEquals(BigDecimal("2.50"), validateCheckoutKg("2,5", minOrderKg = 2.0, availableKg = 10.0).value)
        assertEquals("Minimal order 2 kg", validateCheckoutKg("1,99", minOrderKg = 2.0, availableKg = 10.0).error)
        assertEquals("Melebihi stok tersedia (10 kg)", validateCheckoutKg("10,01", minOrderKg = 2.0, availableKg = 10.0).error)
        assertNull(validateCheckoutKg("", minOrderKg = 2.0, availableKg = 10.0).value)
        assertNull(validateCheckoutKg("abc", minOrderKg = 2.0, availableKg = 10.0).value)
    }

    @Test fun shipAddressMustBeTenToThreeHundredCharacters() {
        assertEquals("Alamat pengiriman wajib diisi", validateShipAddress("   "))
        assertEquals("Alamat minimal 10 karakter", validateShipAddress("Jl. Mawar"))
        assertNull(validateShipAddress("  Jl. Mawar No. 5  "))
        assertNull(validateShipAddress("a".repeat(300)))
        assertEquals("Alamat maksimal 300 karakter", validateShipAddress("a".repeat(301)))
    }

    @Test fun shippingRouteLabelsAreHumanReadable() {
        assertEquals("dalam kota", shippingRouteLabel("SAME_DISTRICT"))
        assertEquals("antar kota", shippingRouteLabel("SAME_REGION"))
        assertEquals("Jakarta ↔ Bandung", shippingRouteLabel("CROSS_REGION"))
        assertEquals("simulasi", shippingRouteLabel(null))
    }

    private fun line(id: String, seller: String, ship: Boolean, meetup: Boolean) =
        DraftLine(id, "Barang $id", seller, "Penjual $seller", BigDecimal("1.00"), ship, meetup)

    @Test fun allowedMethodsIsTheIntersectionOfEveryLine() {
        assertEquals(setOf(CheckoutMethod.SHIP, CheckoutMethod.MEETUP), allowedMethods(listOf(line("1", "a", true, true), line("2", "a", true, true))))
        assertEquals(setOf(CheckoutMethod.MEETUP), allowedMethods(listOf(line("1", "a", true, true), line("2", "a", false, true))))
        assertEquals(emptySet<CheckoutMethod>(), allowedMethods(listOf(line("1", "a", true, false), line("2", "a", false, true))))
    }

    @Test fun groupBySellerKeepsFirstSeenOrderAndPerSellerMethods() {
        val groups = groupBySeller(listOf(line("1", "b", true, false), line("2", "a", true, true), line("3", "b", true, true)))
        assertEquals(listOf("b", "a"), groups.map { it.sellerId })
        assertEquals(listOf("1", "3"), groups.first().lines.map { it.listingId })
        assertEquals(setOf(CheckoutMethod.SHIP), groups.first().allowed)
    }

    @Test fun defaultMethodPrefersShipping() {
        assertEquals(CheckoutMethod.SHIP, defaultMethod(setOf(CheckoutMethod.SHIP, CheckoutMethod.MEETUP)))
        assertEquals(CheckoutMethod.MEETUP, defaultMethod(setOf(CheckoutMethod.MEETUP)))
        assertNull(defaultMethod(emptySet()))
    }
}
