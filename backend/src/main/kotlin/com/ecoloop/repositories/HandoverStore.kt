package com.ecoloop.repositories

import com.ecoloop.models.LedgerEntries
import com.ecoloop.models.OrderHandoverTokens
import com.ecoloop.models.OrderItems
import com.ecoloop.models.Orders
import com.ecoloop.models.Refunds
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.math.BigDecimal
import java.util.UUID

/** One order line as the handover needs it: what was paid for, per listing. */
data class HandoverLine(val itemId: UUID, val listingId: UUID, val kg: BigDecimal, val pricePerKg: Long)

/** How a meetup order settles once the seller weighed the goods. */
data class Settlement(val sellerAmount: Long, val keptFee: Long, val refund: Long)

fun Store.handoverLines(order: UUID): List<HandoverLine> =
    OrderItems.selectAll().where { OrderItems.orderId eq order }.map {
        HandoverLine(it[OrderItems.id].value, it[OrderItems.listingId].value, it[OrderItems.kg], it[OrderItems.pricePerKg])
    }

fun Store.handoverToken(order: UUID): TokenRecord? =
    OrderHandoverTokens.selectAll().where { OrderHandoverTokens.orderId eq order }.singleOrNull()?.let {
        TokenRecord(it[OrderHandoverTokens.tokenHash], it[OrderHandoverTokens.expiresAt], it[OrderHandoverTokens.usedAt])
    }

/** Issues a fresh token for the order; any earlier token stops working. */
fun Store.saveHandoverToken(order: UUID, hash: String, expiresAt: Long) {
    val updated = OrderHandoverTokens.update({ OrderHandoverTokens.orderId eq order }) {
        it[tokenHash] = hash; it[OrderHandoverTokens.expiresAt] = expiresAt; it[usedAt] = null
    }
    if (updated == 0) {
        OrderHandoverTokens.insert {
            it[id] = UUID.randomUUID(); it[orderId] = order; it[tokenHash] = hash
            it[OrderHandoverTokens.expiresAt] = expiresAt; it[usedAt] = null
        }
    }
}

fun Store.useHandoverToken(order: UUID, at: Long) {
    OrderHandoverTokens.update({ OrderHandoverTokens.orderId eq order }) { it[usedAt] = at }
}

fun Store.recordActualKg(item: UUID, actual: BigDecimal) {
    OrderItems.update({ OrderItems.id eq item }) { it[actualKg] = actual }
}

/**
 * Settles a completed meetup order in the ledger: the held subtotal is replaced by what the
 * seller earned on the weighed kg, and the difference (goods plus unearned fee) goes back to the
 * buyer as one simulated refund. Call after the order moved to COMPLETED.
 */
fun Store.settleHandover(order: OrderRow, settlement: Settlement, refundReference: String?) {
    val now = System.currentTimeMillis()
    Orders.update({ Orders.id eq order.id }) { it[fundStatus] = "RELEASED"; it[completedAt] = now; it[updatedAt] = now }
    val entries = listOf(
        Triple("SELLER_HELD", order.sellerId, -order.subtotal),
        Triple("SELLER_AVAILABLE", order.sellerId, settlement.sellerAmount),
        Triple("PLATFORM_FEE", null, settlement.keptFee - order.serviceFee),
        Triple("BUYER_REFUND", order.buyerId, settlement.refund),
    )
    entries.filter { it.third != 0L }.forEach { (account, user, amount) ->
        LedgerEntries.insert {
            it[id] = UUID.randomUUID(); it[orderId] = order.id; it[LedgerEntries.account] = account
            it[userId] = user; it[LedgerEntries.amount] = amount; it[createdAt] = now
        }
    }
    if (settlement.refund > 0 && refundReference != null) {
        Refunds.insert {
            it[id] = UUID.randomUUID(); it[orderId] = order.id; it[amount] = settlement.refund
            it[reason] = "WEIGHT_DIFFERENCE"; it[reference] = refundReference; it[createdAt] = now
        }
    }
}
