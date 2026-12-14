package com.ecoloop.repositories

import com.ecoloop.dtos.CheckoutDto
import com.ecoloop.dtos.OrderDto
import com.ecoloop.dtos.OrderItemDto
import com.ecoloop.dtos.OrderQuoteDto
import com.ecoloop.models.Checkouts
import com.ecoloop.models.OrderItems
import com.ecoloop.models.Orders
import com.ecoloop.models.Users
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.alias
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

private val orderBuyer = Users.alias("order_buyer")
private val orderSeller = Users.alias("order_seller")
private fun Long.iso() = Instant.ofEpochMilli(this).toString()

private fun orderProjection() = (Orders innerJoin Checkouts)
    .join(orderBuyer, JoinType.INNER, Orders.buyerId, orderBuyer[Users.id])
    .join(orderSeller, JoinType.INNER, Orders.sellerId, orderSeller[Users.id])
    .select(Orders.columns + listOf(Checkouts.paymentDeadline, orderBuyer[Users.name], orderSeller[Users.name]))

private fun orderItems(order: UUID): List<OrderItemDto> =
    OrderItems.selectAll().where { OrderItems.orderId eq order }.orderBy(OrderItems.title).map {
        OrderItemDto(
            id = it[OrderItems.id].value.toString(), listingId = it[OrderItems.listingId].value.toString(),
            title = it[OrderItems.title], kg = it[OrderItems.kg], pricePerKg = it[OrderItems.pricePerKg],
            subtotal = it[OrderItems.subtotal], actualKg = it[OrderItems.actualKg],
        )
    }

private fun orderDto(row: ResultRow): OrderDto {
    val id = row[Orders.id].value
    return OrderDto(
        id = id.toString(), checkoutId = row[Orders.checkoutId].value.toString(),
        buyerId = row[Orders.buyerId].value.toString(), buyerName = row[orderBuyer[Users.name]],
        sellerId = row[Orders.sellerId].value.toString(), sellerName = row[orderSeller[Users.name]],
        method = row[Orders.method], items = orderItems(id), totalKg = row[Orders.totalKg],
        subtotal = row[Orders.subtotal], serviceFee = row[Orders.serviceFee], shippingFee = row[Orders.shippingFee],
        total = row[Orders.total], shippingRoute = row[Orders.shippingRoute], shipAddress = row[Orders.shipAddress],
        buyerDistrict = row[Orders.buyerDistrict], sellerDistrict = row[Orders.sellerDistrict],
        status = row[Orders.status], fundStatus = row[Orders.fundStatus],
        paymentDeadline = row[Checkouts.paymentDeadline].iso(), createdAt = row[Orders.createdAt].iso(),
        confirmedAt = row[Orders.confirmedAt]?.iso(), cancelReason = row[Orders.cancelReason],
        refundedAmount = refundedAmount(id),
        deliveredAt = row[Orders.deliveredAt]?.iso(), completedAt = row[Orders.completedAt]?.iso(),
        shipment = shipmentOf(id),
    )
}

fun Store.order(id: UUID): OrderDto? = orderProjection().where { Orders.id eq id }.singleOrNull()?.let(::orderDto)

fun Store.orders(user: UUID, selling: Boolean): List<OrderDto> {
    val query = orderProjection()
    if (selling) query.where { Orders.sellerId eq user } else query.where { Orders.buyerId eq user }
    return query.orderBy(Orders.createdAt to SortOrder.DESC, Orders.id to SortOrder.ASC).map(::orderDto)
}

/** Minimal checkout row used for ownership, state and deadline checks. */
data class CheckoutRow(val id: UUID, val buyerId: UUID, val status: String, val total: Long, val paymentDeadline: Long)

fun Store.checkoutRow(id: UUID, lock: Boolean = false): CheckoutRow? {
    val base = Checkouts.selectAll().where { Checkouts.id eq id }
    val query = if (lock) base.forUpdate() else base
    return query.singleOrNull()?.let {
        CheckoutRow(it[Checkouts.id].value, it[Checkouts.buyerId].value, it[Checkouts.status], it[Checkouts.total], it[Checkouts.paymentDeadline])
    }
}

fun Store.checkoutIdByKey(buyer: UUID, key: String): UUID? =
    Checkouts.select(Checkouts.id).where { (Checkouts.buyerId eq buyer) and (Checkouts.idempotencyKey eq key) }
        .singleOrNull()?.get(Checkouts.id)?.value

fun Store.checkout(id: UUID): CheckoutDto? {
    val row = Checkouts.selectAll().where { Checkouts.id eq id }.singleOrNull() ?: return null
    val orders = orderProjection().where { Orders.checkoutId eq id }.orderBy(Orders.id).map(::orderDto)
    return CheckoutDto(
        id = id.toString(), status = row[Checkouts.status], total = row[Checkouts.total],
        shipAddress = row[Checkouts.shipAddress], paymentDeadline = row[Checkouts.paymentDeadline].iso(),
        paidAt = row[Checkouts.paidAt]?.iso(), createdAt = row[Checkouts.createdAt].iso(), orders = orders,
    )
}

/** Listing ids and kg of every item in a checkout, for stock release. */
fun Store.checkoutItems(checkout: UUID): List<Pair<UUID, BigDecimal>> =
    (OrderItems innerJoin Orders).select(OrderItems.listingId, OrderItems.kg)
        .where { Orders.checkoutId eq checkout }
        .map { it[OrderItems.listingId].value to it[OrderItems.kg] }

/** Inserts the checkout with one PENDING_PAYMENT order per seller quote and its items. */
fun Store.insertCheckout(
    buyer: UUID,
    quotes: List<OrderQuoteDto>,
    total: Long,
    buyerDistrict: String,
    shipAddress: String?,
    idempotencyKey: String,
    paymentDeadline: Long,
): UUID {
    val now = System.currentTimeMillis()
    val checkoutId = UUID.randomUUID()
    Checkouts.insert {
        it[id] = checkoutId; it[buyerId] = buyer; it[status] = "PENDING_PAYMENT"; it[Checkouts.total] = total
        it[Checkouts.shipAddress] = shipAddress; it[Checkouts.idempotencyKey] = idempotencyKey
        it[Checkouts.paymentDeadline] = paymentDeadline; it[paidAt] = null; it[createdAt] = now; it[updatedAt] = now
    }
    quotes.forEach { quote ->
        val orderId = UUID.randomUUID()
        Orders.insert {
            it[id] = orderId; it[Orders.checkoutId] = checkoutId; it[buyerId] = buyer; it[sellerId] = UUID.fromString(quote.sellerId)
            it[method] = quote.method; it[totalKg] = quote.totalKg; it[subtotal] = quote.subtotal; it[serviceFee] = quote.serviceFee
            it[shippingFee] = quote.shippingFee; it[Orders.total] = quote.total; it[shippingRoute] = quote.shippingRoute
            it[Orders.shipAddress] = shipAddress.takeIf { quote.method == "SHIP" }
            it[Orders.buyerDistrict] = buyerDistrict; it[sellerDistrict] = quote.sellerDistrict
            it[status] = "PENDING_PAYMENT"; it[fundStatus] = "NONE"; it[createdAt] = now; it[updatedAt] = now
        }
        quote.items.forEach { item ->
            OrderItems.insert {
                it[id] = UUID.randomUUID(); it[OrderItems.orderId] = orderId; it[listingId] = UUID.fromString(item.listingId)
                it[title] = item.title; it[kg] = item.kg; it[pricePerKg] = item.pricePerKg; it[subtotal] = item.subtotal; it[actualKg] = null
            }
        }
    }
    return checkoutId
}

/** Conditional transition of a checkout and all of its orders; false when it is no longer in [from]. */
fun Store.transitionCheckout(id: UUID, from: String, to: String): Boolean {
    val now = System.currentTimeMillis()
    val changed = Checkouts.update({ (Checkouts.id eq id) and (Checkouts.status eq from) }) {
        it[status] = to; it[updatedAt] = now
    } == 1
    if (changed) {
        Orders.update({ (Orders.checkoutId eq id) and (Orders.status eq from) }) { it[status] = to; it[updatedAt] = now }
    }
    return changed
}
