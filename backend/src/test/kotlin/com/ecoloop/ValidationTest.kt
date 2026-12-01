package com.ecoloop

import com.ecoloop.services.ApiException
import com.ecoloop.services.CITY_BANDUNG
import com.ecoloop.services.CITY_JAKARTA
import com.ecoloop.services.cityOf
import com.ecoloop.services.district
import com.ecoloop.services.fulfilment
import com.ecoloop.services.minOrder
import com.ecoloop.services.price
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ValidationTest {
    private fun assertInvalid(block: () -> Unit) {
        assertEquals("VALIDATION_ERROR", assertFailsWith<ApiException> { block() }.code)
    }

    @Test fun `district accepts the nine pilot districts and trims whitespace`() {
        listOf(
            "Jakarta Selatan", "Jakarta Pusat", "Jakarta Barat", "Jakarta Timur", "Jakarta Utara",
            "Kota Bandung", "Kota Cimahi", "Kabupaten Bandung", "Kabupaten Bandung Barat",
        ).forEach { assertEquals(it, district("  $it ")) }
    }

    @Test fun `district rejects places outside the pilot and empty input`() {
        listOf("Bekasi", "Malang", "Bandung", "jakarta selatan", "", "   ").forEach { assertInvalid { district(it) } }
    }

    @Test fun `city is derived from the district`() {
        assertEquals(CITY_JAKARTA, cityOf("Jakarta Timur"))
        assertEquals(CITY_BANDUNG, cityOf("Kota Cimahi"))
        assertEquals(CITY_BANDUNG, cityOf("Kabupaten Bandung Barat"))
        assertInvalid { cityOf("Bekasi") }
    }

    @Test fun `price must be within Rp100 and Rp10 million`() {
        listOf(100L, 28_500L, 10_000_000L).forEach { assertEquals(it, price(it)) }
        listOf(99L, 0L, -1L, 10_000_001L, Long.MAX_VALUE).forEach { assertInvalid { price(it) } }
    }

    @Test fun `at least one fulfilment option is required`() {
        fulfilment(allowShip = true, allowMeetup = false)
        fulfilment(allowShip = false, allowMeetup = true)
        fulfilment(allowShip = true, allowMeetup = true)
        assertInvalid { fulfilment(allowShip = false, allowMeetup = false) }
    }

    @Test fun `minimum order must be a positive weight not above the total`() {
        val total = BigDecimal("10.00")
        assertEquals(BigDecimal("0.50"), minOrder(BigDecimal("0.5"), total))
        assertEquals(BigDecimal("10.00"), minOrder(BigDecimal("10"), total))
        listOf("0", "-1", "10.01", "1.005").forEach { assertInvalid { minOrder(BigDecimal(it), total) } }
    }
}
