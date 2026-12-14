package com.ecoloop.app.feature.orders

import com.ecoloop.app.data.remote.dto.HandoverItem
import com.ecoloop.app.data.remote.dto.OrderDto
import com.ecoloop.app.data.remote.dto.OrderItemDto
import com.ecoloop.app.ui.formatKg
import com.ecoloop.app.ui.kgInput
import com.ecoloop.app.ui.validateWeight
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

/** A one-time QR token the buyer shows at the meetup. */
data class HandoverQr(val token: String, val expiresAt: String)

/** Seller's handover form: the scanned (or typed) token and the weighed kg per order item. */
data class HandoverForm(
    val items: List<OrderItemDto>,
    val token: String = "",
    /** Raw text per item id, prefilled with the paid kg. */
    val weights: Map<String, String> = items.associate { it.id to kgInput(it.kg) },
    val showErrors: Boolean = false,
    val submitting: Boolean = false,
    /** Server rejection (wrong or expired token, weight); shown inside the dialog, above its scrim. */
    val serverError: String? = null,
) {
    val tokenError: String? get() = if (token.isBlank()) "Token QR wajib diisi" else null

    fun weightError(item: OrderItemDto): String? {
        val check = validateWeight(weights[item.id].orEmpty())
        val value = check.value ?: return check.error
        return if (value > BigDecimal.valueOf(item.kg)) "Melebihi yang dibayar (${formatKg(item.kg)})" else null
    }

    val isValid: Boolean get() = tokenError == null && items.all { weightError(it) == null }

    /** Parsed weights; only meaningful when [isValid]. */
    fun parsedWeights(): Map<String, BigDecimal> =
        items.mapNotNull { item -> validateWeight(weights[item.id].orEmpty()).value?.let { item.id to it } }.toMap()

    fun request(): List<HandoverItem> = parsedWeights().map { (id, kg) -> HandoverItem(id, kg) }
}

/** What the seller receives and the buyer gets back; mirrors the server's settlement rules. */
data class HandoverPreview(val sellerAmount: Long, val refund: Long)

/**
 * Seller earns price × weighed kg per item (rounded half up, like the server); the platform keeps
 * the same share of its fee, rounded down; the buyer gets the rest back. The server's numbers win.
 */
fun handoverPreview(order: OrderDto, weighed: Map<String, BigDecimal>): HandoverPreview {
    val sellerAmount = order.items.sumOf { item ->
        val kg = weighed[item.id] ?: BigDecimal.valueOf(item.kg)
        BigDecimal.valueOf(item.pricePerKg).multiply(kg).setScale(0, RoundingMode.HALF_UP).longValueExact()
    }.coerceIn(0, order.subtotal)
    val keptFee = if (order.subtotal == 0L) {
        order.serviceFee
    } else {
        BigInteger.valueOf(order.serviceFee).multiply(BigInteger.valueOf(sellerAmount))
            .divide(BigInteger.valueOf(order.subtotal)).toLong()
    }
    return HandoverPreview(sellerAmount, (order.subtotal - sellerAmount) + (order.serviceFee - keptFee))
}

/** What the buyer sees once the seller has completed the meetup handover. */
data class HandoverDone(val paidKg: BigDecimal, val weighedKg: BigDecimal, val charged: Long, val refund: Long)

/** Summary for the buyer, or null while the order is not completed yet. */
fun handoverDone(order: OrderDto): HandoverDone? {
    if (order.status != "COMPLETED") return null
    val paid = order.items.fold(BigDecimal.ZERO) { sum, item -> sum + BigDecimal.valueOf(item.kg) }
    val weighed = order.items.fold(BigDecimal.ZERO) { sum, item -> sum + BigDecimal.valueOf(item.actualKg ?: item.kg) }
    return HandoverDone(paid, weighed, (order.total - order.refundedAmount).coerceAtLeast(0), order.refundedAmount)
}

/** Money the seller actually received: the weighed amount for meetups, the subtotal otherwise. */
fun releasedAmount(order: OrderDto): Long {
    if (order.items.none { it.actualKg != null }) return order.subtotal
    val weighed = order.items.mapNotNull { item -> item.actualKg?.let { item.id to BigDecimal.valueOf(it) } }.toMap()
    return handoverPreview(order, weighed).sellerAmount
}
