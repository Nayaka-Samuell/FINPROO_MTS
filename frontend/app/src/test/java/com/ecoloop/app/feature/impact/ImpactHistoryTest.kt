package com.ecoloop.app.feature.impact

import com.ecoloop.app.data.remote.dto.OrderDto
import com.ecoloop.app.data.remote.dto.OrderItemDto
import org.junit.Assert.assertEquals
import org.junit.Test

class ImpactHistoryTest {
    private fun order(id: String, status: String = "COMPLETED", completedAt: String? = "2026-12-0${id.last()}T10:00:00Z", actualKg: Double? = null) = OrderDto(
        id = id, checkoutId = "c", buyerId = "b", buyerName = "Budi", sellerId = "s", sellerName = "Sari",
        method = if (actualKg != null) "MEETUP" else "SHIP",
        items = listOf(OrderItemDto("$id-1", "l1", "Kain", 2.0, 8000, 16_000, actualKg), OrderItemDto("$id-2", "l2", "Kayu", 1.0, 5000, 5_000, null)),
        totalKg = 3.0, subtotal = 21_000, serviceFee = 2_000, shippingFee = 0, total = 23_000,
        shippingRoute = null, shipAddress = null, buyerDistrict = "Kota Bandung", sellerDistrict = "Jakarta Selatan",
        status = status, fundStatus = "RELEASED", paymentDeadline = "2026-12-01T10:00:00Z", createdAt = "2026-12-01T09:30:00Z",
        completedAt = completedAt,
    )

    @Test fun weighedKgCountsForMeetupsAndOrderedKgOtherwise() {
        assertEquals(3.0, handedOverKg(order("o1")), 0.0001)
        assertEquals(2.5, handedOverKg(order("o2", actualKg = 1.5)), 0.0001)
    }

    @Test fun historyKeepsCompletedOrdersNewestFirst() {
        val history = impactHistory(
            selling = listOf(order("o1"), order("o5", status = "CANCELLED")),
            buying = listOf(order("o3", actualKg = 1.5), order("o4", status = "SHIPPED")),
        )
        assertEquals(listOf("o3", "o1"), history.map { it.order.id })
        assertEquals(listOf(false, true), history.map { it.sold })
        assertEquals(2.5, history.first().kg, 0.0001)
    }

    @Test fun filterSeparatesSoldAndBought() {
        val history = impactHistory(selling = listOf(order("o1"), order("o2")), buying = listOf(order("o3")))
        assertEquals(3, history.filterBy(ImpactFilter.ALL).size)
        assertEquals(listOf("o2", "o1"), history.filterBy(ImpactFilter.SOLD).map { it.order.id })
        assertEquals(listOf("o3"), history.filterBy(ImpactFilter.BOUGHT).map { it.order.id })
    }
}
