package com.ecoloop.app.feature.orders

import com.ecoloop.app.data.remote.dto.OrderDto
import com.ecoloop.app.data.remote.dto.OrderItemDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class HandoverTest {
    /** Same numbers as the backend HandoverServiceTest: 2 kg × Rp8.000 + 3 kg × Rp5.000, fee Rp2.000. */
    private val items = listOf(
        OrderItemDto("i1", "l1", "Kain", 2.0, 8000, 16_000, null),
        OrderItemDto("i2", "l2", "Kayu", 3.0, 5000, 15_000, null),
    )
    private val order = OrderDto(
        id = "o1", checkoutId = "c1", buyerId = "b", buyerName = "Budi", sellerId = "s", sellerName = "Sari",
        method = "MEETUP", items = items, totalKg = 5.0, subtotal = 31_000, serviceFee = 2_000, shippingFee = 0, total = 33_000,
        shippingRoute = null, shipAddress = null, buyerDistrict = "Jakarta Selatan", sellerDistrict = "Jakarta Selatan",
        status = "CONFIRMED", fundStatus = "HELD", paymentDeadline = "2026-12-01T10:00:00Z", createdAt = "2026-12-01T09:30:00Z",
    )

    @Test fun previewMatchesTheServerSettlement() {
        assertEquals(HandoverPreview(31_000, 0), handoverPreview(order, emptyMap()))
        assertEquals(HandoverPreview(27_000, 4_259), handoverPreview(order, mapOf("i1" to BigDecimal("1.50"))))
    }

    @Test fun releasedAmountUsesTheWeighedKg() {
        assertEquals(31_000, releasedAmount(order))
        val weighed = order.copy(items = listOf(items[0].copy(actualKg = 1.5), items[1].copy(actualKg = 3.0)))
        assertEquals(27_000, releasedAmount(weighed))
    }

    @Test fun buyerSummaryOnlyExistsOnceCompleted() {
        assertNull(handoverDone(order))
        val done = order.copy(
            status = "COMPLETED",
            items = listOf(items[0].copy(actualKg = 1.5), items[1].copy(actualKg = 3.0)),
            refundedAmount = 4_259,
        )
        val summary = handoverDone(done)
        assertEquals(0, BigDecimal("5").compareTo(summary?.paidKg))
        assertEquals(0, BigDecimal("4.5").compareTo(summary?.weighedKg))
        assertEquals(28_741L, summary?.charged)
        assertEquals(4_259L, summary?.refund)
        val exact = handoverDone(order.copy(status = "COMPLETED"))
        assertEquals(0, exact?.paidKg?.compareTo(exact.weighedKg))
        assertEquals(0L, exact?.refund)
    }

    @Test fun formStartsWithThePaidWeightAndNeedsAToken() {
        val form = HandoverForm(items)
        assertEquals("2", form.weights["i1"])
        assertEquals("Token QR wajib diisi", form.tokenError)
        assertFalse(form.isValid)
        assertTrue(form.copy(token = "abc").isValid)
    }

    @Test fun weightsCannotExceedWhatWasPaid() {
        val form = HandoverForm(items, token = "abc")
        assertEquals("Melebihi yang dibayar (2 kg)", form.copy(weights = form.weights + ("i1" to "2,01")).weightError(items[0]))
        assertEquals("Berat harus lebih dari 0", form.copy(weights = form.weights + ("i1" to "0")).weightError(items[0]))
        assertNull(form.copy(weights = form.weights + ("i1" to "1,5")).weightError(items[0]))
        val request = form.copy(weights = form.weights + ("i1" to "1,5")).request()
        assertEquals(BigDecimal("1.50"), request.single { it.itemId == "i1" }.actualKg)
        assertEquals(2, request.size)
    }
}
