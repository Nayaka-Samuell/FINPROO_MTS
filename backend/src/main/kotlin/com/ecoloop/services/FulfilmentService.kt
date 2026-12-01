package com.ecoloop.services

import com.ecoloop.dtos.OrderDto
import com.ecoloop.payments.PaymentGateway
import com.ecoloop.repositories.EcoRepository
import com.ecoloop.repositories.OrderRow
import com.ecoloop.repositories.Store
import com.ecoloop.repositories.order
import com.ecoloop.repositories.orderItemsOf
import com.ecoloop.repositories.orderRow
import com.ecoloop.repositories.refundOrder
import com.ecoloop.repositories.transitionOrder
import com.ecoloop.repositories.unconfirmedOrders
import com.ecoloop.repositories.unfulfilledOrders
import java.util.UUID

/** Seller and buyer actions on paid orders, plus the timeouts the scheduler enforces. */
class FulfilmentService(
    private val repository: EcoRepository,
    private val gateway: PaymentGateway,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun confirm(user: UUID, id: UUID): OrderDto = repository.transaction {
        val order = visibleOrder(user, id)
        if (order.sellerId != user) forbidden()
        orderRow(id, lock = true)
        if (!transitionOrder(id, "PAID", "CONFIRMED")) conflict("INVALID_STATE", "Pesanan hanya bisa dikonfirmasi setelah dibayar")
        order(id)!!
    }

    suspend fun reject(user: UUID, id: UUID): OrderDto = repository.transaction {
        val order = visibleOrder(user, id)
        if (order.sellerId != user) forbidden()
        if (!cancelPaid(order, setOf("PAID"), "SELLER_REJECTED")) {
            conflict("INVALID_STATE", "Pesanan hanya bisa ditolak sebelum dikonfirmasi")
        }
        order(id)!!
    }

    /** Buyer: paid but not yet confirmed. Seller: paid or confirmed. Always a full simulated refund. */
    suspend fun cancel(user: UUID, id: UUID): OrderDto = repository.transaction {
        val order = visibleOrder(user, id)
        val (allowed, reason) = if (order.buyerId == user) {
            setOf("PAID") to "BUYER_CANCELLED"
        } else {
            setOf("PAID", "CONFIRMED") to "SELLER_CANCELLED"
        }
        if (!cancelPaid(order, allowed, reason)) conflict("INVALID_STATE", "Pesanan tidak bisa dibatalkan pada status ini")
        order(id)!!
    }

    /** Cancels and refunds orders the seller left unconfirmed or unfulfilled for too long. Returns how many. */
    suspend fun cancelOverdue(): Int {
        val now = clock()
        val (unconfirmed, unfulfilled) = repository.transaction {
            unconfirmedOrders(now - CONFIRM_WINDOW_MS) to unfulfilledOrders(now - FULFIL_WINDOW_MS)
        }
        var cancelled = 0
        unconfirmed.forEach { id -> if (timeout(id, "PAID", "CONFIRM_TIMEOUT")) cancelled++ }
        unfulfilled.forEach { id -> if (timeout(id, "CONFIRMED", "FULFIL_TIMEOUT")) cancelled++ }
        return cancelled
    }

    /** Each overdue order gets its own transaction, so one failure does not undo the others. */
    private suspend fun timeout(id: UUID, from: String, reason: String): Boolean = repository.transaction {
        val order = orderRow(id) ?: return@transaction false
        cancelPaid(order, setOf(from), reason)
    }

    private fun Store.visibleOrder(user: UUID, id: UUID): OrderRow =
        // Same 404 for missing and foreign orders so ids cannot be probed.
        orderRow(id)?.takeIf { it.buyerId == user || it.sellerId == user } ?: missing("Pesanan")

    /**
     * Cancels a paid order if it is still in one of [allowed], refunds it in full and returns its stock.
     * Locks listings (by id) before the order row, the same order checkout and payment use.
     */
    private fun Store.cancelPaid(order: OrderRow, allowed: Set<String>, reason: String): Boolean {
        val items = orderItemsOf(order.id)
        items.map { it.first }.distinct().sorted().forEach { listing(it, lock = true) }
        val locked = orderRow(order.id, lock = true) ?: return false
        if (locked.status !in allowed || !transitionOrder(order.id, locked.status, "CANCELLED", reason)) return false
        items.forEach { (listingId, kg) -> stock(listingId, listing(listingId)!!.availableKg + kg) }
        refundOrder(locked, reason, gateway.refund(order.id.toString(), locked.total))
        return true
    }

    companion object {
        const val CONFIRM_WINDOW_MS = 24 * 60 * 60 * 1000L
        const val FULFIL_WINDOW_MS = 3 * 24 * 60 * 60 * 1000L
    }
}
