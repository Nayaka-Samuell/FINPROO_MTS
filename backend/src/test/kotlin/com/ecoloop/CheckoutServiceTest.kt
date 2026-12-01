package com.ecoloop

import com.ecoloop.dtos.CheckoutLine
import com.ecoloop.dtos.CheckoutRequest
import com.ecoloop.dtos.ListingCreate
import com.ecoloop.dtos.ListingPatch
import com.ecoloop.payments.SimulatedPaymentGateway
import com.ecoloop.plugins.DatabaseFactory
import com.ecoloop.repositories.ExposedEcoRepository
import com.ecoloop.services.ApiException
import com.ecoloop.services.CartService
import com.ecoloop.services.CatalogService
import com.ecoloop.services.CheckoutService
import com.ecoloop.services.MAX_CART_ITEMS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CheckoutServiceTest {
    private fun kg(value: String) = BigDecimal(value)
    private val now = 1_700_000_000_000L

    private inner class Fixture(
        val catalog: CatalogService,
        val cart: CartService,
        val checkouts: CheckoutService,
        val sellerA: UUID,
        val sellerB: UUID,
        val buyer: UUID,
        val other: UUID,
    ) {
        suspend fun listing(seller: UUID, title: String, price: Long, ship: Boolean = true, meetup: Boolean = true, total: String = "10.00") =
            UUID.fromString(
                catalog.create(
                    seller,
                    ListingCreate("00000000-0000-0000-0000-000000000001", title, "Non-B3", kg(total), "Jakarta Selatan", price, kg("1.00"), ship, meetup),
                ).id,
            )
        suspend fun stock(listing: UUID) = catalog.detail(listing).availableKg
        fun request(vararg lines: Pair<UUID, String>, methods: Map<UUID, String>, address: String? = "Jl. Contoh No. 1, Bandung") =
            CheckoutRequest(lines.map { CheckoutLine(it.first.toString(), kg(it.second)) }, methods.mapKeys { it.key.toString() }, address)
        suspend fun expect(code: String, block: suspend () -> Unit) {
            assertEquals(code, assertFailsWith<ApiException> { block() }.code)
        }
    }

    private fun fixture(block: suspend Fixture.() -> Unit) = runBlocking {
        val db = DatabaseFactory.connect(mapOf("DB_URL" to "jdbc:h2:mem:${UUID.randomUUID()};MODE=PostgreSQL;DATABASE_TO_UPPER=false"))
        try {
            val repository = ExposedEcoRepository(db.database)
            val users = repository.transaction {
                listOf("Jakarta Selatan", "Jakarta Selatan", "Kota Bandung", "Kota Cimahi").mapIndexed { i, district ->
                    insertUser("User $i", "user$i@example.com", "unused", if (i < 2) "DKI Jakarta" else "Bandung Raya", district)
                }
            }.map { UUID.fromString(it.id) }
            Fixture(CatalogService(repository), CartService(repository), CheckoutService(repository, SimulatedPaymentGateway()) { now }, users[0], users[1], users[2], users[3]).block()
        } finally {
            db.close()
        }
    }

    @Test fun `checkout splits orders per seller with their own fees and shipping`() = fixture {
        val kain = listing(sellerA, "Kain", 8000)
        val kardus = listing(sellerA, "Kardus", 2000)
        val kayu = listing(sellerB, "Kayu", 3000, ship = false)
        cart.put(buyer, kain, kg("2.00")); cart.put(buyer, kardus, kg("1.50")); cart.put(buyer, kayu, kg("1.00"))
        val request = request(kain to "2", kardus to "1.5", kayu to "1", methods = mapOf(sellerA to "SHIP", sellerB to "MEETUP"))

        val quote = checkouts.quote(buyer, request)
        val orderA = quote.orders.single { it.sellerId == sellerA.toString() }
        assertEquals(19_000L, orderA.subtotal)                 // 16000 + 3000
        assertEquals(2_000L, orderA.serviceFee)
        assertEquals("3.50".toBigDecimal(), orderA.totalKg)
        assertEquals(30_000L + 4 * 5_000L, orderA.shippingFee) // Jakarta -> Bandung, 3.5 kg billed as 4
        val orderB = quote.orders.single { it.sellerId == sellerB.toString() }
        assertEquals(0L, orderB.shippingFee)
        assertEquals(orderA.total + orderB.total, quote.total)

        val result = checkouts.create(buyer, request, "key-split-01")
        assertTrue(result.created)
        assertEquals(quote.total, result.checkout.total)
        assertEquals(2, result.checkout.orders.size)
        assertTrue(result.checkout.orders.all { it.status == "PENDING_PAYMENT" && it.fundStatus == "NONE" })
        assertNull(result.checkout.orders.single { it.method == "MEETUP" }.shipAddress)
        assertEquals(Instant.ofEpochMilli(now + CheckoutService.PAYMENT_WINDOW_MS).toString(), result.checkout.paymentDeadline)
        assertEquals(kg("8.00"), stock(kain))
        assertEquals(0, cart.get(buyer).itemCount)
    }

    @Test fun `a shortage on one item fails the whole checkout without touching stock`() = fixture {
        val kain = listing(sellerA, "Kain", 8000)
        val kayu = listing(sellerB, "Kayu", 3000, total = "2.00")
        val request = request(kain to "3", kayu to "2.5", methods = mapOf(sellerA to "MEETUP", sellerB to "MEETUP"))
        val error = assertFailsWith<ApiException> { checkouts.create(buyer, request, "key-short-1") }
        assertEquals("INSUFFICIENT_STOCK", error.code)
        assertTrue("Kayu" in error.message)
        assertEquals(kg("10.00"), stock(kain))
        assertEquals(kg("2.00"), stock(kayu))
    }

    @Test fun `methods must be chosen per seller and accepted by every item`() = fixture {
        val kain = listing(sellerA, "Kain", 8000, ship = true, meetup = false)
        val kardus = listing(sellerA, "Kardus", 2000, ship = false, meetup = true)
        expect("METHOD_NOT_ALLOWED_FOR_LISTING") { checkouts.quote(buyer, request(kain to "1", kardus to "1", methods = mapOf(sellerA to "SHIP"))) }
        expect("VALIDATION_ERROR") { checkouts.quote(buyer, request(kain to "1", methods = emptyMap())) }
        expect("VALIDATION_ERROR") { checkouts.quote(buyer, request(kain to "1", methods = mapOf(sellerA to "SHIP", sellerB to "SHIP"))) }
        expect("VALIDATION_ERROR") { checkouts.create(buyer, request(kain to "1", methods = mapOf(sellerA to "SHIP"), address = null), "key-noaddr") }
        expect("VALIDATION_ERROR") { checkouts.quote(buyer, request(kain to "1", kain to "2", methods = mapOf(sellerA to "SHIP"))) }
        expect("SELF_PURCHASE") { checkouts.quote(sellerA, request(kain to "1", methods = mapOf(sellerA to "SHIP"))) }
    }

    @Test fun `replaying a key returns the first checkout even after its stock was taken`() = fixture {
        val kain = listing(sellerA, "Kain", 8000, total = "3.00")
        val request = request(kain to "3", methods = mapOf(sellerA to "MEETUP"))
        val first = checkouts.create(buyer, request, "key-replay-1")
        val replay = checkouts.create(buyer, request, "key-replay-1")
        assertFalse(replay.created)
        assertEquals(first.checkout.id, replay.checkout.id)
        assertEquals(kg("0.00"), stock(kain))
    }

    @Test fun `concurrent checkouts cannot oversell`() = fixture {
        val kain = listing(sellerA, "Kain", 8000)
        val outcomes = coroutineScope {
            listOf(buyer, other).map { user ->
                async(Dispatchers.IO) {
                    runCatching { checkouts.create(user, request(kain to "7", methods = mapOf(sellerA to "MEETUP")), "key-${user.toString().take(8)}") }
                }
            }.awaitAll()
        }
        assertEquals(1, outcomes.count { it.isSuccess })
        assertEquals("INSUFFICIENT_STOCK", (outcomes.single { it.isFailure }.exceptionOrNull() as ApiException).code)
        assertEquals(kg("3.00"), stock(kain))
    }

    @Test fun `cancelling an unpaid checkout releases every item once`() = fixture {
        val kain = listing(sellerA, "Kain", 8000)
        val kayu = listing(sellerB, "Kayu", 3000)
        val id = UUID.fromString(
            checkouts.create(buyer, request(kain to "4", kayu to "2", methods = mapOf(sellerA to "MEETUP", sellerB to "MEETUP")), "key-cancel-1").checkout.id,
        )
        expect("NOT_FOUND") { checkouts.cancel(other, id) }
        val cancelled = checkouts.cancel(buyer, id)
        assertEquals("CANCELLED", cancelled.status)
        assertTrue(cancelled.orders.all { it.status == "CANCELLED" })
        assertEquals(kg("10.00"), stock(kain))
        assertEquals(kg("10.00"), stock(kayu))
        expect("INVALID_STATE") { checkouts.cancel(buyer, id) }
        assertEquals(kg("10.00"), stock(kain))
    }

    @Test fun `orders are visible only to their buyer and seller`() = fixture {
        val kain = listing(sellerA, "Kain", 8000)
        checkouts.create(buyer, request(kain to "2", methods = mapOf(sellerA to "MEETUP")), "key-visible")
        val order = checkouts.orders(buyer, "buying").single()
        assertEquals(order.id, checkouts.orders(sellerA, "selling").single().id)
        assertEquals(0, checkouts.orders(sellerB, "selling").size)
        assertEquals(order.id, checkouts.order(sellerA, UUID.fromString(order.id)).id)
        expect("NOT_FOUND") { checkouts.order(other, UUID.fromString(order.id)) }
        expect("VALIDATION_ERROR") { checkouts.orders(buyer, "all") }
    }

    @Test fun `cart replaces kg, flags problems and enforces its limits`() = fixture {
        val kain = listing(sellerA, "Kain", 8000)
        cart.put(buyer, kain, kg("2.00"))
        val updated = cart.put(buyer, kain, kg("5.00"))
        assertEquals(1, updated.itemCount)
        assertEquals(kg("5.00"), updated.sellers.single().items.single().kg)
        expect("SELF_PURCHASE") { cart.put(sellerA, kain, kg("1.00")) }
        expect("BELOW_MIN_ORDER") { cart.put(buyer, kain, kg("0.50")) }
        expect("INSUFFICIENT_STOCK") { cart.put(buyer, kain, kg("10.01")) }

        catalog.patch(sellerA, kain, ListingPatch(totalKg = kg("4.00")))
        assertEquals("INSUFFICIENT_STOCK", cart.get(buyer).sellers.single().items.single().problem)
        catalog.delete(sellerA, kain)
        assertEquals("LISTING_INACTIVE", cart.get(buyer).sellers.single().items.single().problem)
        assertEquals(0, cart.remove(buyer, kain).itemCount)

        val many = (1..MAX_CART_ITEMS).map { listing(sellerB, "Barang $it", 1000) }
        many.forEach { cart.put(buyer, it, kg("1.00")) }
        expect("CART_FULL") { cart.put(buyer, listing(sellerB, "Ke-21", 1000), kg("1.00")) }
        assertEquals(MAX_CART_ITEMS, cart.put(buyer, many.first(), kg("2.00")).itemCount)
    }
}
