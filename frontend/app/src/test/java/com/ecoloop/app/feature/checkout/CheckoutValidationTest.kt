package com.ecoloop.app.feature.checkout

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
}
