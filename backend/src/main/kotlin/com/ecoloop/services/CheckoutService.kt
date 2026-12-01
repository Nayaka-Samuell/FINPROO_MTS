package com.ecoloop.services

import com.ecoloop.dtos.CheckoutDto
import com.ecoloop.dtos.CheckoutQuoteDto
import com.ecoloop.dtos.CheckoutRequest
import com.ecoloop.dtos.OrderDto
import com.ecoloop.dtos.PayRequest
import com.ecoloop.dtos.PayResultDto
import com.ecoloop.payments.PaymentGateway
import com.ecoloop.payments.PaymentMethod
import com.ecoloop.payments.SimulatedOutcome
import com.ecoloop.repositories.EcoRepository
import com.ecoloop.repositories.holdFunds
import com.ecoloop.repositories.insertPayment
import com.ecoloop.repositories.nextPaymentAttempt
import com.ecoloop.repositories.successfulPayment
import io.ktor.http.HttpStatusCode
import com.ecoloop.repositories.Store
import com.ecoloop.repositories.checkout
import com.ecoloop.repositories.checkoutIdByKey
import com.ecoloop.repositories.checkoutItems
import com.ecoloop.repositories.checkoutRow
import com.ecoloop.repositories.insertCheckout
import com.ecoloop.repositories.order
import com.ecoloop.repositories.orders
import com.ecoloop.repositories.overdueCheckouts
import com.ecoloop.repositories.removeCartItems
import com.ecoloop.repositories.transitionCheckout
import java.math.BigDecimal
import java.util.UUID

/** Result of a checkout: [created] is false when an earlier request with the same key is replayed. */
data class CheckoutResult(val checkout: CheckoutDto, val created: Boolean)

/** Parsed request: listing ids with kg, and the method chosen per seller. */
private data class ParsedCheckout(val lines: List<Pair<UUID, BigDecimal>>, val methods: Map<String, FulfilmentMethod>)

class CheckoutService(
    private val repository: EcoRepository,
    private val gateway: PaymentGateway,
    private val clock: () -> Long = System::currentTimeMillis,
) {

    /** Read-only price breakdown; does not touch stock or the cart. */
    suspend fun quote(user: UUID, request: CheckoutRequest): CheckoutQuoteDto {
        val parsed = parse(request)
        return repository.transaction { price(user, parsed, lock = false) }
    }

    suspend fun create(user: UUID, request: CheckoutRequest, idempotencyKey: String?): CheckoutResult {
        val key = idempotencyKey(idempotencyKey)
        val parsed = parse(request)
        val address = if (FulfilmentMethod.SHIP in parsed.methods.values) shipAddress(request.shipAddress) else null
        return repository.transaction {
            // Lock listings in id order so concurrent checkouts sharing items cannot deadlock,
            // then detect a replay before validating stock (the first request already took it).
            parsed.lines.map { it.first }.distinct().sorted().forEach { listing(it, lock = true) ?: missing("Listing") }
            checkoutIdByKey(user, key)?.let { return@transaction CheckoutResult(checkout(it)!!, created = false) }
            val quote = price(user, parsed, lock = false)
            parsed.lines.forEach { (listingId, kg) ->
                val listing = listing(listingId)!!
                stock(listingId, listing.availableKg - kg)
            }
            val id = insertCheckout(user, quote.orders, quote.total, quote.buyerDistrict, address, key, clock() + PAYMENT_WINDOW_MS)
            removeCartItems(user, parsed.lines.map { it.first })
            CheckoutResult(checkout(id)!!, created = true)
        }
    }

    suspend fun get(user: UUID, id: UUID): CheckoutDto = repository.transaction {
        // Same 404 for missing and foreign checkouts so ids cannot be probed.
        checkoutRow(id)?.takeIf { it.buyerId == user } ?: missing("Checkout")
        checkout(id)!!
    }

    /** Buyer cancels an unpaid checkout: every order is cancelled and all stock goes back. */
    suspend fun cancel(user: UUID, id: UUID): CheckoutDto = repository.transaction {
        checkoutRow(id)?.takeIf { it.buyerId == user } ?: missing("Checkout")
        if (!release(id, "CANCELLED")) conflict("INVALID_STATE", "Checkout tidak bisa dibatalkan pada status ini")
        checkout(id)!!
    }

    /**
     * Simulated payment of a whole checkout. Paying again after success returns the same result.
     * A checkout past its deadline is expired (stock released, committed) and the call fails with 409.
     */
    suspend fun pay(user: UUID, id: UUID, request: PayRequest): PayResultDto {
        val method = enumValue<PaymentMethod>(request.method, "Metode pembayaran harus QRIS, VA, atau EWALLET")
        val outcome = enumValue<SimulatedOutcome>(request.simulateOutcome, "simulateOutcome harus SUCCESS atau FAILED")
        val result = repository.transaction {
            val row = checkoutRow(id)?.takeIf { it.buyerId == user } ?: missing("Checkout")
            // If another request changed the status first, fall through to the normal checks.
            if (row.status == "PENDING_PAYMENT" && clock() > row.paymentDeadline && release(id, "EXPIRED")) {
                return@transaction null
            }
            // Lock the checkout so concurrent payments are serialised, then re-read its state.
            val locked = checkoutRow(id, lock = true)!!
            when (locked.status) {
                "PAID" -> return@transaction PayResultDto(checkout(id)!!, successfulPayment(id))
                "PENDING_PAYMENT" -> Unit
                else -> conflict("INVALID_STATE", "Checkout tidak bisa dibayar pada status ini")
            }
            val charge = gateway.charge(id.toString(), locked.total, method, outcome)
            if (charge.succeeded) {
                transitionCheckout(id, "PENDING_PAYMENT", "PAID")
                holdFunds(id)
            }
            val payment = insertPayment(id, nextPaymentAttempt(id), method.name, locked.total, charge.succeeded, charge.reference)
            PayResultDto(checkout(id)!!, payment)
        }
        return result ?: throw ApiException(HttpStatusCode.Conflict, "PAYMENT_EXPIRED", "Batas waktu pembayaran sudah lewat. Stok sudah dikembalikan.")
    }

    /** Expires unpaid checkouts past their deadline, one transaction each. Returns how many. */
    suspend fun expireOverdue(): Int {
        val ids = repository.transaction { overdueCheckouts(clock()) }
        return ids.count { id -> repository.transaction { release(id, "EXPIRED") } }
    }

    /** Moves an unpaid checkout to [to] and puts every item's stock back; false if it was no longer unpaid. */
    private fun Store.release(id: UUID, to: String): Boolean {
        val items = checkoutItems(id)
        // Same lock order as checkout: listings by id, then the checkout row.
        items.map { it.first }.distinct().sorted().forEach { listing(it, lock = true) }
        checkoutRow(id, lock = true)
        if (!transitionCheckout(id, "PENDING_PAYMENT", to)) return false
        items.forEach { (listingId, kg) -> stock(listingId, listing(listingId)!!.availableKg + kg) }
        return true
    }

    suspend fun orders(user: UUID, view: String?): List<OrderDto> {
        val selling = when (view) {
            "buying", null -> false
            "selling" -> true
            else -> invalid("View harus buying atau selling")
        }
        return repository.transaction { orders(user, selling) }
    }

    suspend fun order(user: UUID, id: UUID): OrderDto = repository.transaction {
        order(id)?.takeIf { it.buyerId == user.toString() || it.sellerId == user.toString() } ?: missing("Pesanan")
    }

    private fun Store.price(user: UUID, parsed: ParsedCheckout, lock: Boolean): CheckoutQuoteDto {
        val buyer = user(user)?.profile ?: missing("Pengguna")
        val listings = parsed.lines.map { it.first }.distinct().sorted()
            .associateWith { listing(it, lock = lock) ?: missing("Listing") }
        val lines = parsed.lines.map { (id, kg) -> CheckoutLineInput(listings.getValue(id), kg) }
        return priceCheckout(buyer, lines, parsed.methods)
    }

    private fun parse(request: CheckoutRequest): ParsedCheckout {
        if (request.items.size > MAX_CART_ITEMS) invalid("Maksimal $MAX_CART_ITEMS barang per checkout")
        val lines = request.items.map { uuid(it.listingId) to weight(it.kg) }
        val methods = request.methods.entries.associate { (seller, value) -> uuid(seller).toString() to method(value) }
        return ParsedCheckout(lines, methods)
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

        fun shipAddress(value: String?): String {
            val address = text(value ?: "", "Alamat pengiriman", MAX_ADDRESS)
            if (address.length < MIN_ADDRESS) invalid("Alamat pengiriman minimal $MIN_ADDRESS karakter")
            return address
        }
    }
}

private inline fun <reified T : Enum<T>> enumValue(value: String, message: String): T =
    enumValues<T>().firstOrNull { it.name == value.trim().uppercase() } ?: invalid(message)
