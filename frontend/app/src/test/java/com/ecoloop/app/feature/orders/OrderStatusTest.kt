package com.ecoloop.app.feature.orders

import com.ecoloop.app.data.remote.dto.OrderDto
import com.ecoloop.app.data.remote.dto.OrderItemDto
import org.junit.Assert.assertEquals
import org.junit.Test

class OrderStatusTest {
    private fun order(status: String, method: String = "SHIP", items: Int = 1) = OrderDto(
        id = "o1", checkoutId = "c1", buyerId = "b", buyerName = "Budi", sellerId = "s", sellerName = "Sari",
        method = method,
        items = (1..items).map { OrderItemDto("i$it", "l$it", "Barang $it", 1.0, 1000, 1000, null) },
        totalKg = items.toDouble(), subtotal = 1000, serviceFee = 2000, shippingFee = 0, total = 3000,
        shippingRoute = null, shipAddress = null, buyerDistrict = "Kota Bandung", sellerDistrict = "Jakarta Selatan",
        status = status, fundStatus = "NONE", paymentDeadline = "2026-12-01T10:00:00Z", createdAt = "2026-12-01T09:30:00Z",
    )

    @Test fun labelsAreIndonesian() {
        assertEquals("Menunggu pembayaran", orderStatusLabel("PENDING_PAYMENT"))
        assertEquals("Dibayar", orderStatusLabel("PAID"))
        assertEquals("Kedaluwarsa", orderStatusLabel("EXPIRED"))
        assertEquals("UNKNOWN", orderStatusLabel("UNKNOWN"))
    }

    @Test fun timelineDependsOnMethod() {
        assertEquals(6, timelineSteps("SHIP").size)
        assertEquals(listOf("PENDING_PAYMENT", "PAID", "CONFIRMED", "COMPLETED"), timelineSteps("MEETUP"))
        assertEquals(1, currentStep(order("PAID")))
        assertEquals(-1, currentStep(order("SHIPPED", method = "MEETUP")))
        assertEquals(-1, currentStep(order("CANCELLED")))
    }

    @Test fun hintsDifferForBuyerAndSeller() {
        assertEquals("Menunggu pembeli membayar.", orderHint(order("PENDING_PAYMENT"), isBuyer = false))
        assertEquals("Menunggu penjual mengonfirmasi (maks. 24 jam).", orderHint(order("PAID"), isBuyer = true))
        assertEquals(
            "Atur waktu bertemu. Saat serah terima, tekan \"Tampilkan QR\" untuk dipindai penjual.",
            orderHint(order("CONFIRMED", method = "MEETUP"), isBuyer = true),
        )
    }

    @Test fun itemsSummaryCountsTheRest() {
        assertEquals("Barang 1", itemsSummary(order("PAID")))
        assertEquals("Barang 1 +2 lainnya", itemsSummary(order("PAID", items = 3)))
    }

    @Test fun actionsDependOnRoleAndStatus() {
        assertEquals(listOf(OrderAction.CANCEL_CHECKOUT, OrderAction.PAY), availableActions(order("PENDING_PAYMENT"), isBuyer = true))
        assertEquals(emptyList<OrderAction>(), availableActions(order("PENDING_PAYMENT"), isBuyer = false))
        assertEquals(listOf(OrderAction.CANCEL_ORDER), availableActions(order("PAID"), isBuyer = true))
        assertEquals(listOf(OrderAction.REJECT, OrderAction.CONFIRM), availableActions(order("PAID"), isBuyer = false))
        assertEquals(emptyList<OrderAction>(), availableActions(order("CONFIRMED"), isBuyer = true))
        assertEquals(listOf(OrderAction.CANCEL_ORDER, OrderAction.SHIP), availableActions(order("CONFIRMED"), isBuyer = false))
        assertEquals(listOf(OrderAction.CANCEL_ORDER, OrderAction.HANDOVER), availableActions(order("CONFIRMED", method = "MEETUP"), isBuyer = false))
        assertEquals(listOf(OrderAction.SHOW_QR), availableActions(order("CONFIRMED", method = "MEETUP"), isBuyer = true))
        assertEquals(emptyList<OrderAction>(), availableActions(order("SHIPPED"), isBuyer = true))
        assertEquals(listOf(OrderAction.RECEIVE), availableActions(order("DELIVERED"), isBuyer = true))
        assertEquals(emptyList<OrderAction>(), availableActions(order("DELIVERED"), isBuyer = false))
        assertEquals(emptyList<OrderAction>(), availableActions(order("COMPLETED"), isBuyer = true))
        assertEquals(emptyList<OrderAction>(), availableActions(order("CANCELLED"), isBuyer = false))
    }

    @Test fun cancelReasonsAreExplained() {
        assertEquals("Ditolak oleh penjual.", cancelReasonLabel("SELLER_REJECTED"))
        assertEquals("Dibatalkan otomatis: penjual tidak mengonfirmasi dalam 24 jam.", cancelReasonLabel("CONFIRM_TIMEOUT"))
        assertEquals("Pesanan dibatalkan.", cancelReasonLabel(null))
    }

    @Test fun courierStagesHaveLabelsInOrder() {
        assertEquals(listOf("Menunggu dijemput kurir", "Dijemput kurir", "Dalam perjalanan", "Sampai di pembeli"), COURIER_STAGES.map(::courierStageLabel))
    }
}
