package com.ecoloop

import com.ecoloop.dtos.ListingCreate
import com.ecoloop.dtos.OrderCreate
import com.ecoloop.dtos.QuoteRequest
import com.ecoloop.plugins.DatabaseFactory
import com.ecoloop.repositories.ExposedEcoRepository
import com.ecoloop.services.ApiException
import com.ecoloop.services.CatalogService
import com.ecoloop.services.OrderService
import com.ecoloop.services.PricingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import java.math.BigDecimal
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OrderServiceTest {
    private fun kg(value: String) = BigDecimal(value)
    private val now = 1_700_000_000_000L

    private inner class Fixture(
        val catalog: CatalogService,
        val pricing: PricingService,
        val orders: OrderService,
        val seller: UUID,
        val buyer: UUID,
        val other: UUID,
        val listing: UUID,
    ) {
        suspend fun stock() = catalog.detail(listing).availableKg
        suspend fun checkout(amount: String, method: String = "SHIP", user: UUID = buyer, key: String = UUID.randomUUID().toString()) =
            orders.create(user, OrderCreate(listing.toString(), kg(amount), method, "Jl. Contoh No. 1, Bandung"), key)
        suspend fun expect(code: String, block: suspend () -> Unit) {
            assertEquals(code, assertFailsWith<ApiException> { block() }.code)
        }
    }

    private fun fixture(block: suspend Fixture.() -> Unit) = runBlocking {
        val db = DatabaseFactory.connect(mapOf("DB_URL" to "jdbc:h2:mem:${UUID.randomUUID()};MODE=PostgreSQL;DATABASE_TO_UPPER=false"))
        try {
            val repository = ExposedEcoRepository(db.database)
            val users = repository.transaction {
                listOf("Jakarta Selatan", "Kota Bandung", "Kota Cimahi").mapIndexed { i, district ->
                    insertUser("User $i", "user$i@example.com", "unused", if (i == 0) "DKI Jakarta" else "Bandung Raya", district)
                }
            }.map { UUID.fromString(it.id) }
            val catalog = CatalogService(repository)
            val listing = catalog.create(
                users[0],
                ListingCreate("00000000-0000-0000-0000-000000000001", "Kain perca", "Non-B3", kg("10.00"), "Jakarta Selatan", 8000, kg("2.00")),
            )
            Fixture(catalog, PricingService(repository), OrderService(repository) { now }, users[0], users[1], users[2], UUID.fromString(listing.id)).block()
        } finally {
            db.close()
        }
    }

    @Test fun `checkout snapshots the quoted price and reserves stock`() = fixture {
        val quote = pricing.quote(buyer, QuoteRequest(listing.toString(), kg("5.00"), "SHIP"))
        val result = checkout("5.00")
        assertTrue(result.created)
        val order = result.order
        assertEquals("PENDING_PAYMENT", order.status)
        assertEquals(quote.total, order.total)
        assertEquals(97_000L, order.total)
        assertEquals("CROSS_REGION", order.shippingRoute)
        assertEquals(seller.toString(), order.sellerId)
        assertEquals(java.time.Instant.ofEpochMilli(now + OrderService.PAYMENT_WINDOW_MS).toString(), order.paymentDeadline)
        assertEquals(kg("5.00"), stock())
    }

    @Test fun `meetup orders need no address and ship orders do`() = fixture {
        val meetup = orders.create(buyer, OrderCreate(listing.toString(), kg("2.00"), "MEETUP"), "meetup-key-1")
        assertNull(meetup.order.shipAddress)
        assertEquals(0L, meetup.order.shippingFee)
        expect("VALIDATION_ERROR") { orders.create(buyer, OrderCreate(listing.toString(), kg("2.00"), "SHIP"), "ship-key-001") }
        expect("VALIDATION_ERROR") { orders.create(buyer, OrderCreate(listing.toString(), kg("2.00"), "SHIP", "short"), "ship-key-002") }
        expect("VALIDATION_ERROR") { orders.create(buyer, OrderCreate(listing.toString(), kg("2.00"), "MEETUP"), null) }
        expect("VALIDATION_ERROR") { orders.create(buyer, OrderCreate(listing.toString(), kg("2.00"), "MEETUP"), "bad key!") }
        assertEquals(kg("8.00"), stock())
    }

    @Test fun `replaying the same idempotency key returns the first order and reserves once`() = fixture {
        val first = checkout("3.00", key = "same-key-123")
        val replay = checkout("3.00", key = "same-key-123")
        assertTrue(first.created)
        assertFalse(replay.created)
        assertEquals(first.order.id, replay.order.id)
        assertEquals(kg("7.00"), stock())
        assertEquals(1, orders.list(buyer, "buying").size)
    }

    @Test fun `concurrent checkouts cannot oversell`() = fixture {
        val outcomes = coroutineScope {
            listOf(buyer, other).map { user -> async(Dispatchers.IO) { runCatching { checkout("7.00", user = user) } } }.awaitAll()
        }
        assertEquals(1, outcomes.count { it.isSuccess })
        assertEquals("INSUFFICIENT_STOCK", (outcomes.single { it.isFailure }.exceptionOrNull() as ApiException).code)
        assertEquals(kg("3.00"), stock())
    }

    @Test fun `only the parties can see an order and only the buyer can cancel it`() = fixture {
        val id = UUID.fromString(checkout("4.00").order.id)
        assertEquals(id.toString(), orders.get(seller, id).id)
        expect("NOT_FOUND") { orders.get(other, id) }
        expect("NOT_FOUND") { orders.cancel(other, id) }
        expect("FORBIDDEN") { orders.cancel(seller, id) }
        assertEquals(1, orders.list(seller, "selling").size)
        assertEquals(0, orders.list(seller, "buying").size)
        expect("VALIDATION_ERROR") { orders.list(buyer, "all") }
    }

    @Test fun `cancelling releases stock exactly once`() = fixture {
        val id = UUID.fromString(checkout("4.00").order.id)
        assertEquals(kg("6.00"), stock())
        assertEquals("CANCELLED", orders.cancel(buyer, id).status)
        assertEquals(kg("10.00"), stock())
        expect("INVALID_STATE") { orders.cancel(buyer, id) }
        assertEquals(kg("10.00"), stock())
    }

    @Test fun `checkout rules match the quote rules`() = fixture {
        expect("SELF_PURCHASE") { checkout("3.00", user = seller) }
        expect("BELOW_MIN_ORDER") { checkout("1.50") }
        expect("INSUFFICIENT_STOCK") { checkout("10.01") }
        assertEquals(kg("10.00"), stock())
    }
}
