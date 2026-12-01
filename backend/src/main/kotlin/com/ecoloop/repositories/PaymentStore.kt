package com.ecoloop.repositories

import com.ecoloop.dtos.PaymentDto
import com.ecoloop.models.Checkouts
import com.ecoloop.models.LedgerEntries
import com.ecoloop.models.Orders
import com.ecoloop.models.Payments
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.time.Instant
import java.util.UUID

private fun paymentDto(row: ResultRow) = PaymentDto(
    reference = row[Payments.reference], method = row[Payments.method], status = row[Payments.status],
    amount = row[Payments.amount], createdAt = Instant.ofEpochMilli(row[Payments.createdAt]).toString(),
)

fun Store.nextPaymentAttempt(checkout: UUID): Int =
    Payments.selectAll().where { Payments.checkoutId eq checkout }.count().toInt() + 1

fun Store.insertPayment(checkout: UUID, attempt: Int, method: String, amount: Long, succeeded: Boolean, reference: String): PaymentDto {
    val now = System.currentTimeMillis()
    Payments.insert {
        it[id] = UUID.randomUUID(); it[checkoutId] = checkout; it[attemptNo] = attempt; it[Payments.method] = method
        it[Payments.amount] = amount; it[status] = if (succeeded) "SUCCEEDED" else "FAILED"; it[Payments.reference] = reference
        it[createdAt] = now
    }
    return Payments.selectAll().where { Payments.reference eq reference }.single().let(::paymentDto)
}

fun Store.successfulPayment(checkout: UUID): PaymentDto? =
    Payments.selectAll().where { (Payments.checkoutId eq checkout) and (Payments.status eq "SUCCEEDED") }
        .orderBy(Payments.attemptNo, SortOrder.DESC).firstOrNull()?.let(::paymentDto)

/**
 * Records that the checkout was paid: stamps paid_at, holds every order's money and writes the
 * ledger (seller's subtotal held, platform fee and simulated shipping). Call after the status moved to PAID.
 */
fun Store.holdFunds(checkout: UUID) {
    val now = System.currentTimeMillis()
    Checkouts.update({ Checkouts.id eq checkout }) { it[paidAt] = now; it[updatedAt] = now }
    Orders.update({ Orders.checkoutId eq checkout }) { it[fundStatus] = "HELD"; it[updatedAt] = now }
    Orders.selectAll().where { Orders.checkoutId eq checkout }.forEach { order ->
        val orderId = order[Orders.id].value
        ledger(orderId, "SELLER_HELD", order[Orders.sellerId].value, order[Orders.subtotal], now)
        ledger(orderId, "PLATFORM_FEE", null, order[Orders.serviceFee], now)
        if (order[Orders.shippingFee] > 0) ledger(orderId, "PLATFORM_SHIPPING", null, order[Orders.shippingFee], now)
    }
}

private fun ledger(order: UUID, account: String, user: UUID?, amount: Long, now: Long) {
    LedgerEntries.insert {
        it[id] = UUID.randomUUID(); it[orderId] = order; it[LedgerEntries.account] = account
        it[userId] = user; it[LedgerEntries.amount] = amount; it[createdAt] = now
    }
}
