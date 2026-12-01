package com.ecoloop.repositories

import com.ecoloop.dtos.ListingDto
import com.ecoloop.models.CartItems
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.inList
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.math.BigDecimal
import java.util.UUID

/** A cart row with its current listing. */
data class CartRow(val listing: ListingDto, val kg: BigDecimal)

fun Store.cartRows(buyer: UUID): List<CartRow> =
    CartItems.selectAll().where { CartItems.buyerId eq buyer }
        .orderBy(CartItems.createdAt to SortOrder.ASC, CartItems.id to SortOrder.ASC)
        .mapNotNull { row -> listing(row[CartItems.listingId].value)?.let { CartRow(it, row[CartItems.kg]) } }

fun Store.cartCount(buyer: UUID): Long = CartItems.selectAll().where { CartItems.buyerId eq buyer }.count()

fun Store.cartContains(buyer: UUID, listing: UUID): Boolean =
    CartItems.selectAll().where { (CartItems.buyerId eq buyer) and (CartItems.listingId eq listing) }.count() > 0

/** Adds the listing or replaces its kg when it is already in the cart. */
fun Store.putCartItem(buyer: UUID, listing: UUID, kg: BigDecimal) {
    val now = System.currentTimeMillis()
    val updated = CartItems.update({ (CartItems.buyerId eq buyer) and (CartItems.listingId eq listing) }) {
        it[CartItems.kg] = kg; it[updatedAt] = now
    }
    if (updated == 0) {
        CartItems.insert {
            it[id] = UUID.randomUUID(); it[buyerId] = buyer; it[listingId] = listing
            it[CartItems.kg] = kg; it[createdAt] = now; it[updatedAt] = now
        }
    }
}

fun Store.removeCartItems(buyer: UUID, listings: Collection<UUID>) {
    if (listings.isEmpty()) return
    CartItems.deleteWhere { (buyerId eq buyer) and (listingId inList listings) }
}
