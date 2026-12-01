package com.ecoloop.repositories

import com.ecoloop.models.Checkouts
import com.ecoloop.models.LedgerEntries
import com.ecoloop.models.OrderItems
import com.ecoloop.models.Orders
import com.ecoloop.models.Refunds
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.sum
import org.jetbrains.exposed.sql.update
import java.math.BigDecimal
import java.util.UUID

/** Order fields needed for state changes and refunds. */
data class OrderRow(
    val id: UUID,
    val checkoutId: UUID,
    val buyerId: UUID,
    val sellerId: UUID,
    val status: String,
    val subtotal: Long,
    val serviceFee: Long,
    val shippingFee: Long,
    val total: Long,
)

fun Store.orderRow(id: UUID, lock: Boolean = false): OrderRow? {
    val base = Orders.selectAll().where { Orders.id eq id }
    return (if (lock) base.forUpdate() else base).singleOrNull()?.let {
        OrderRow(
            id = it[Orders.id].value, checkoutId = it[Orders.checkoutId].value, buyerId = it[Orders.buyerId].value,
            sellerId = it[Orders.sellerId].value, status = it[Orders.status], subtotal = it[Orders.subtotal],
            serviceFee = it[Orders.serviceFee], shippingFee = it[Orders.shippingFee], total = it[Orders.total],
        )
    }
}

fun Store.orderItemsOf(order: UUID): List<Pair<UUID, BigDecimal>> =
    OrderItems.select(OrderItems.listingId, OrderItems.kg).where { OrderItems.orderId eq order }
        .map { it[OrderItems.listingId].value to it[OrderItems.kg] }

/** Must run inside a repository transaction. */
fun refundedAmount(order: UUID): Long {
    val total = Refunds.amount.sum()
    return Refunds.select(total).where { Refunds.orderId eq order }.single()[total] ?: 0L
}

/** Conditional transition of one order; false when it is no longer in [from]. */
fun Store.transitionOrder(id: UUID, from: String, to: String, cancelReason: String? = null): Boolean {
    val now = System.currentTimeMillis()
    return Orders.update({ (Orders.id eq id) and (Orders.status eq from) }) {
        it[status] = to; it[updatedAt] = now
        if (to == "CONFIRMED") it[confirmedAt] = now
        if (cancelReason != null) it[Orders.cancelReason] = cancelReason
    } == 1
}

/**
 * Simulated full refund of a cancelled order: reverses the held money in the ledger,
 * credits the buyer and records the refund. Call after the order moved to CANCELLED.
 */
fun Store.refundOrder(order: OrderRow, reason: String, reference: String) {
    val now = System.currentTimeMillis()
    Orders.update({ Orders.id eq order.id }) { it[fundStatus] = "REFUNDED"; it[updatedAt] = now }
    ledgerEntry(order.id, "SELLER_HELD", order.sellerId, -order.subtotal, now)
    ledgerEntry(order.id, "PLATFORM_FEE", null, -order.serviceFee, now)
    if (order.shippingFee > 0) ledgerEntry(order.id, "PLATFORM_SHIPPING", null, -order.shippingFee, now)
    ledgerEntry(order.id, "BUYER_REFUND", order.buyerId, order.total, now)
    Refunds.insert {
        it[id] = UUID.randomUUID(); it[orderId] = order.id; it[amount] = order.total
        it[Refunds.reason] = reason; it[Refunds.reference] = reference; it[createdAt] = now
    }
}

private fun ledgerEntry(order: UUID, account: String, user: UUID?, amount: Long, now: Long) {
    LedgerEntries.insert {
        it[id] = UUID.randomUUID(); it[orderId] = order; it[LedgerEntries.account] = account
        it[userId] = user; it[LedgerEntries.amount] = amount; it[createdAt] = now
    }
}

/** Unpaid checkouts whose payment deadline passed before [now]. */
fun Store.overdueCheckouts(now: Long): List<UUID> =
    Checkouts.select(Checkouts.id).where { (Checkouts.status eq "PENDING_PAYMENT") and (Checkouts.paymentDeadline less now) }
        .map { it[Checkouts.id].value }

/** Paid orders the seller has not confirmed since before [paidBefore]. */
fun Store.unconfirmedOrders(paidBefore: Long): List<UUID> =
    (Orders innerJoin Checkouts).select(Orders.id)
        .where { (Orders.status eq "PAID") and (Checkouts.paidAt less paidBefore) }
        .map { it[Orders.id].value }

/** Confirmed orders not shipped or handed over since before [confirmedBefore]. */
fun Store.unfulfilledOrders(confirmedBefore: Long): List<UUID> =
    Orders.select(Orders.id).where { (Orders.status eq "CONFIRMED") and (Orders.confirmedAt less confirmedBefore) }
        .map { it[Orders.id].value }
