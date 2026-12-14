package com.ecoloop.app.feature.balance

import com.ecoloop.app.data.remote.dto.BalanceOrderDto
import org.junit.Assert.assertEquals
import org.junit.Test

class BalanceTest {
    private fun order(id: String, held: Long = 0, released: Long = 0, refunded: Long = 0, method: String = "SHIP") = BalanceOrderDto(
        orderId = id, title = "Kain", buyerName = "Budi", method = method, status = "PAID", subtotal = 16_000,
        held = held, released = released, refunded = refunded, updatedAt = "2026-12-01T10:00:00Z",
    )

    private val orders = listOf(
        order("held", held = 16_000),
        order("released", released = 16_000),
        order("weighed", released = 12_000, refunded = 4_500, method = "MEETUP"),
        order("cancelled", refunded = 18_000),
    )

    @Test fun filtersPickOrdersByWhereTheMoneyIs() {
        assertEquals(4, orders.filterBy(BalanceFilter.ALL).size)
        assertEquals(listOf("held"), orders.filterBy(BalanceFilter.HELD).map { it.orderId })
        assertEquals(listOf("released", "weighed"), orders.filterBy(BalanceFilter.RELEASED).map { it.orderId })
        assertEquals(listOf("weighed", "cancelled"), orders.filterBy(BalanceFilter.REFUNDED).map { it.orderId })
    }

    @Test fun notesExplainEachState() {
        assertEquals("Ditahan sampai pembeli menerima paket.", balanceNote(orders[0]))
        assertEquals("Ditahan sampai serah terima QR selesai.", balanceNote(order("m", held = 1, method = "MEETUP")))
        assertEquals("Sudah cair ke saldomu.", balanceNote(orders[1]))
        assertEquals("Cair sesuai berat timbang; selisih dikembalikan ke pembeli.", balanceNote(orders[2]))
        assertEquals("Pesanan batal; dana dikembalikan ke pembeli.", balanceNote(orders[3]))
    }
}
