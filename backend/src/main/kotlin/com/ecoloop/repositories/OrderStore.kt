package com.ecoloop.repositories

import com.ecoloop.dtos.OrderDto
import com.ecoloop.dtos.QuoteDto
import com.ecoloop.models.Categories
import com.ecoloop.models.Listings
import com.ecoloop.models.Orders
import com.ecoloop.models.Users
import org.jetbrains.exposed.sql.JoinType
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.alias
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insertAndGetId
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.time.Instant
import java.util.UUID

private val orderBuyer = Users.alias("order_buyer")
private val orderSeller = Users.alias("order_seller")

private fun orderProjection() = (Orders innerJoin Listings innerJoin Categories)
    .join(orderBuyer, JoinType.INNER, Orders.buyerId, orderBuyer[Users.id])
    .join(orderSeller, JoinType.INNER, Orders.sellerId, orderSeller[Users.id])
    .select(Orders.columns + listOf(Listings.title, Listings.categoryId, Categories.name, orderBuyer[Users.name], orderSeller[Users.name]))

private fun Long.iso() = Instant.ofEpochMilli(this).toString()

private fun orderDto(row: ResultRow) = OrderDto(
    id = row[Orders.id].value.toString(),
    listingId = row[Orders.listingId].value.toString(),
    listingTitle = row[Listings.title],
    categoryId = row[Listings.categoryId].value.toString(),
    categoryName = row[Categories.name],
    buyerId = row[Orders.buyerId].value.toString(),
    buyerName = row[orderBuyer[Users.name]],
    sellerId = row[Orders.sellerId].value.toString(),
    sellerName = row[orderSeller[Users.name]],
    method = row[Orders.method],
    kg = row[Orders.kg],
    pricePerKg = row[Orders.pricePerKg],
    subtotal = row[Orders.subtotal],
    serviceFee = row[Orders.serviceFee],
    shippingFee = row[Orders.shippingFee],
    total = row[Orders.total],
    shippingRoute = row[Orders.shippingRoute],
    shipAddress = row[Orders.shipAddress],
    buyerDistrict = row[Orders.buyerDistrict],
    sellerDistrict = row[Orders.sellerDistrict],
    status = row[Orders.status],
    paymentDeadline = row[Orders.paymentDeadline].iso(),
    createdAt = row[Orders.createdAt].iso(),
    updatedAt = row[Orders.updatedAt].iso(),
)

fun Store.order(id: UUID, lock: Boolean = false): OrderDto? {
    // Lock only the order row, not the joined users/categories.
    if (lock && Orders.select(Orders.id).where { Orders.id eq id }.forUpdate().singleOrNull() == null) return null
    return orderProjection().where { Orders.id eq id }.singleOrNull()?.let(::orderDto)
}

fun Store.orderByIdempotencyKey(buyer: UUID, key: String): OrderDto? =
    Orders.select(Orders.id).where { (Orders.buyerId eq buyer) and (Orders.idempotencyKey eq key) }
        .singleOrNull()?.let { order(it[Orders.id].value) }

fun Store.orders(user: UUID, selling: Boolean): List<OrderDto> {
    val query = orderProjection()
    if (selling) query.where { Orders.sellerId eq user } else query.where { Orders.buyerId eq user }
    return query.orderBy(Orders.createdAt to SortOrder.DESC, Orders.id to SortOrder.ASC).map(::orderDto)
}

fun Store.insertOrder(
    buyer: UUID,
    seller: UUID,
    price: QuoteDto,
    shipAddress: String?,
    idempotencyKey: String,
    paymentDeadline: Long,
): OrderDto {
    val now = System.currentTimeMillis()
    val id = Orders.insertAndGetId {
        it[listingId] = UUID.fromString(price.listingId); it[buyerId] = buyer; it[sellerId] = seller
        it[method] = price.method; it[kg] = price.kg; it[pricePerKg] = price.pricePerKg
        it[subtotal] = price.subtotal; it[serviceFee] = price.serviceFee; it[shippingFee] = price.shippingFee; it[total] = price.total
        it[shippingRoute] = price.shippingRoute; it[Orders.shipAddress] = shipAddress
        it[buyerDistrict] = price.buyerDistrict; it[sellerDistrict] = price.sellerDistrict
        it[status] = "PENDING_PAYMENT"; it[Orders.idempotencyKey] = idempotencyKey
        it[Orders.paymentDeadline] = paymentDeadline; it[createdAt] = now; it[updatedAt] = now
    }.value
    return order(id)!!
}

/** Conditional transition: returns false when the order is no longer in [from]. */
fun Store.transitionOrder(id: UUID, from: String, to: String): Boolean =
    Orders.update({ (Orders.id eq id) and (Orders.status eq from) }) {
        it[status] = to; it[updatedAt] = System.currentTimeMillis()
    } == 1
