package com.ecoloop.services

import com.ecoloop.dtos.OrderCreate
import com.ecoloop.dtos.OrderDto
import com.ecoloop.repositories.EcoRepository
import com.ecoloop.repositories.insertOrder
import com.ecoloop.repositories.order
import com.ecoloop.repositories.orderByIdempotencyKey
import com.ecoloop.repositories.orders
import com.ecoloop.repositories.transitionOrder
import java.util.UUID

/** Result of a checkout: [created] is false when an earlier request with the same key is replayed. */
data class CheckoutResult(val order: OrderDto, val created: Boolean)

class OrderService(private val repository: EcoRepository, private val clock: () -> Long = System::currentTimeMillis) {
    suspend fun create(user: UUID, request: OrderCreate, idempotencyKey: String?): CheckoutResult {
        val key = idempotencyKey(idempotencyKey)
        val listingId = uuid(request.listingId)
        val kg = weight(request.kg)
        val method = method(request.method)
        val address = when (method) {
            FulfilmentMethod.SHIP -> text(request.shipAddress ?: "", "Alamat pengiriman", MAX_ADDRESS).also {
                if (it.length < MIN_ADDRESS) invalid("Alamat pengiriman minimal $MIN_ADDRESS karakter")
            }
            FulfilmentMethod.MEETUP -> null
        }
        return repository.transaction {
            // Lock the listing first so concurrent checkouts (and replays) are serialised.
            val listing = listing(listingId, lock = true) ?: missing("Listing")
            orderByIdempotencyKey(user, key)?.let { return@transaction CheckoutResult(it, created = false) }
            val buyer = user(user)?.profile ?: missing("Pengguna")
            val price = priceOrder(buyer, listing, kg, method)
            stock(listingId, listing.availableKg - kg)
            val order = insertOrder(
                buyer = user, seller = UUID.fromString(listing.supplierId), price = price,
                shipAddress = address, idempotencyKey = key, paymentDeadline = clock() + PAYMENT_WINDOW_MS,
            )
            CheckoutResult(order, created = true)
        }
    }

    suspend fun list(user: UUID, view: String?): List<OrderDto> {
        val selling = when (view) {
            "buying", null -> false
            "selling" -> true
            else -> invalid("View harus buying atau selling")
        }
        return repository.transaction { orders(user, selling) }
    }

    suspend fun get(user: UUID, id: UUID): OrderDto = repository.transaction {
        // Same 404 for missing and foreign orders so IDs cannot be probed.
        order(id)?.takeIf { it.buyerId == user.toString() || it.sellerId == user.toString() } ?: missing("Pesanan")
    }

    /** Buyer cancels an unpaid order; reserved stock goes back to the listing. */
    suspend fun cancel(user: UUID, id: UUID): OrderDto = repository.transaction {
        val visible = order(id)?.takeIf { it.buyerId == user.toString() || it.sellerId == user.toString() }
            ?: missing("Pesanan")
        if (visible.buyerId != user.toString()) forbidden()
        // Lock order: listing first, then order — the same order checkout uses, so no deadlock.
        val listingId = UUID.fromString(visible.listingId)
        val listing = listing(listingId, lock = true) ?: missing("Listing")
        val order = order(id, lock = true) ?: missing("Pesanan")
        if (!transitionOrder(id, "PENDING_PAYMENT", "CANCELLED")) {
            conflict("INVALID_STATE", "Pesanan tidak bisa dibatalkan pada status ini")
        }
        stock(listingId, listing.availableKg + order.kg)
        order(id)!!
    }

    companion object {
        const val PAYMENT_WINDOW_MS = 30 * 60 * 1000L
        const val MIN_ADDRESS = 10
        const val MAX_ADDRESS = 300
        private val keyPattern = Regex("^[A-Za-z0-9-]{8,64}$")

        fun idempotencyKey(value: String?): String {
            val key = value?.trim() ?: invalid("Header Idempotency-Key wajib diisi")
            if (!keyPattern.matches(key)) invalid("Idempotency-Key harus 8–64 karakter huruf, angka, atau tanda hubung")
            return key
        }
    }
}
