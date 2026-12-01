package com.ecoloop.services

import com.ecoloop.dtos.CartDto
import com.ecoloop.dtos.CartItemDto
import com.ecoloop.dtos.CartSellerDto
import com.ecoloop.repositories.CartRow
import com.ecoloop.repositories.EcoRepository
import com.ecoloop.repositories.Store
import com.ecoloop.repositories.cartContains
import com.ecoloop.repositories.cartCount
import com.ecoloop.repositories.cartRows
import com.ecoloop.repositories.putCartItem
import com.ecoloop.repositories.removeCartItems
import io.ktor.http.HttpStatusCode
import java.math.BigDecimal
import java.util.UUID

class CartService(private val repository: EcoRepository) {
    suspend fun get(user: UUID): CartDto = repository.transaction { cart(user) }

    /** Adds a listing or replaces its kg. Stock is checked but not reserved. */
    suspend fun put(user: UUID, listingId: UUID, kg: BigDecimal): CartDto {
        val amount = weight(kg)
        return repository.transaction {
            val listing = listing(listingId) ?: missing("Listing")
            if (listing.supplierId == user.toString()) conflict("SELF_PURCHASE", "Anda tidak dapat membeli listing sendiri")
            if (listing.status != "ACTIVE") conflict("LISTING_INACTIVE", "Listing tidak aktif")
            if (amount < listing.minOrderKg) {
                throw ApiException(HttpStatusCode.BadRequest, "BELOW_MIN_ORDER", "Minimal order ${listing.minOrderKg.toPlainString()} kg")
            }
            if (amount > listing.availableKg) conflict("INSUFFICIENT_STOCK", "Stok tidak cukup")
            if (!cartContains(user, listingId) && cartCount(user) >= MAX_CART_ITEMS) {
                conflict("CART_FULL", "Keranjang maksimal $MAX_CART_ITEMS barang")
            }
            putCartItem(user, listingId, amount)
            cart(user)
        }
    }

    suspend fun remove(user: UUID, listingId: UUID): CartDto = repository.transaction {
        removeCartItems(user, listOf(listingId))
        cart(user)
    }

    private fun Store.cart(user: UUID): CartDto {
        val rows = cartRows(user)
        val sellers = rows.groupBy { it.listing.supplierId }.map { (sellerId, sellerRows) ->
            val first = sellerRows.first().listing
            CartSellerDto(sellerId, first.supplierName, first.district, sellerRows.map(::item))
        }
        return CartDto(sellers, rows.size)
    }

    private fun item(row: CartRow): CartItemDto {
        val listing = row.listing
        val problem = when {
            listing.status != "ACTIVE" -> "LISTING_INACTIVE"
            row.kg > listing.availableKg -> "INSUFFICIENT_STOCK"
            row.kg < listing.minOrderKg -> "BELOW_MIN_ORDER"
            else -> null
        }
        return CartItemDto(
            listingId = listing.id, title = listing.title, categoryId = listing.categoryId, categoryName = listing.categoryName,
            kg = row.kg, pricePerKg = listing.pricePerKg, subtotal = Pricing.subtotal(listing.pricePerKg, row.kg),
            availableKg = listing.availableKg, minOrderKg = listing.minOrderKg,
            allowShip = listing.allowShip, allowMeetup = listing.allowMeetup, problem = problem,
        )
    }
}
