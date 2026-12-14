package com.ecoloop

import com.ecoloop.dtos.CheckoutLine
import com.ecoloop.dtos.CheckoutRequest
import com.ecoloop.dtos.ListingCreate
import com.ecoloop.dtos.PayRequest
import com.ecoloop.models.LedgerEntries
import com.ecoloop.payments.SimulatedPaymentGateway
import com.ecoloop.plugins.DatabaseFactory
import com.ecoloop.repositories.ExposedEcoRepository
import com.ecoloop.services.ApiException
import com.ecoloop.services.CatalogService
import com.ecoloop.services.CheckoutService
import com.ecoloop.services.FulfilmentService
import com.ecoloop.services.ShippingService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.sql.selectAll
import java.math.BigDecimal
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShippingServiceTest {
    private fun kg(value: String) = BigDecimal(value)
    private val stage = 60_000L

    private inner class Fixture(
        val repository: ExposedEcoRepository,
        val catalog: CatalogService,
        val checkouts: CheckoutService,
        val fulfilment: FulfilmentService,
        val shipping: ShippingService,
        val clock: LongArray,
        val seller: UUID,
        val buyer: UUID,
    ) {
        /** A paid order the seller already confirmed; [method] is SHIP or MEETUP. */
        suspend fun confirmedOrder(method: String = "SHIP"): UUID {
            val listing = catalog.create(
                seller, ListingCreate("00000000-0000-0000-0000-000000000001", "Kain", "Non-B3", kg("10.00"), "Jakarta Selatan", 8000, kg("1.00")),
            ).id
            val checkout = checkouts.create(
                buyer,
                CheckoutRequest(listOf(CheckoutLine(listing, kg("2.00"))), mapOf(seller.toString() to method), "Jl. Contoh No. 1, Bandung"),
                "ship-key-${UUID.randomUUID().toString().take(8)}",
            ).checkout
            checkouts.pay(buyer, UUID.fromString(checkout.id), PayRequest("QRIS", "SUCCESS"))
            val id = UUID.fromString(checkout.orders.single().id)
            fulfilment.confirm(seller, id)
            return id
        }

        suspend fun status(id: UUID) = checkouts.order(buyer, id).status
        suspend fun ledger(account: String) = repository.transaction {
            LedgerEntries.selectAll().filter { it[LedgerEntries.account] == account }.sumOf { it[LedgerEntries.amount] }
        }

        suspend fun expect(code: String, block: suspend () -> Unit) {
            assertEquals(code, assertFailsWith<ApiException> { block() }.code)
        }
    }

    private fun fixture(block: suspend Fixture.() -> Unit) = runBlocking {
        val db = DatabaseFactory.connect(mapOf("DB_URL" to "jdbc:h2:mem:${UUID.randomUUID()};MODE=PostgreSQL;DATABASE_TO_UPPER=false"))
        try {
            val repository = ExposedEcoRepository(db.database)
            val users = repository.transaction {
                listOf("Jakarta Selatan", "Kota Bandung").mapIndexed { i, district ->
                    insertUser("User $i", "user$i@example.com", "unused", if (i == 0) "DKI Jakarta" else "Bandung Raya", district)
                }
            }.map { UUID.fromString(it.id) }
            val clock = longArrayOf(System.currentTimeMillis())
            val gateway = SimulatedPaymentGateway()
            Fixture(
                repository, CatalogService(repository), CheckoutService(repository, gateway) { clock[0] },
                FulfilmentService(repository, gateway) { clock[0] }, ShippingService(repository, stage, { clock[0] }),
                clock, users[0], users[1],
            ).block()
        } finally {
            db.close()
        }
    }

    @Test fun `seller ships, the courier advances and the buyer's receipt releases the money`() = fixture {
        val id = confirmedOrder()
        expect("FORBIDDEN") { shipping.ship(buyer, id) }
        val shipped = shipping.ship(seller, id)
        assertEquals("SHIPPED", shipped.status)
        val shipment = assertNotNull(shipped.shipment)
        assertTrue(shipment.trackingNo.startsWith("ECO-SIM-"))
        assertEquals("WAITING_PICKUP", shipment.stage)
        expect("INVALID_STATE") { shipping.receive(buyer, id) }
        expect("INVALID_STATE") { fulfilment.cancel(seller, id) }

        clock[0] += stage
        assertEquals(0, shipping.advanceCouriers())
        assertEquals("PICKED_UP", checkouts.order(buyer, id).shipment?.stage)

        clock[0] += 2 * stage
        assertEquals(1, shipping.advanceCouriers())
        val delivered = checkouts.order(buyer, id)
        assertEquals("DELIVERED", delivered.status)
        assertEquals("ARRIVED", delivered.shipment?.stage)
        assertNotNull(delivered.shipment?.inTransitAt)
        assertNotNull(delivered.deliveredAt)
        assertEquals(0, shipping.advanceCouriers())

        expect("FORBIDDEN") { shipping.receive(seller, id) }
        val completed = shipping.receive(buyer, id)
        assertEquals("COMPLETED", completed.status)
        assertEquals("RELEASED", completed.fundStatus)
        assertNotNull(completed.completedAt)
        assertEquals(0L, ledger("SELLER_HELD"))
        assertEquals(completed.subtotal, ledger("SELLER_AVAILABLE"))
        expect("INVALID_STATE") { shipping.receive(buyer, id) }
    }

    @Test fun `a courier that is far overdue catches up in one run`() = fixture {
        val id = confirmedOrder()
        shipping.ship(seller, id)
        clock[0] += 10 * stage
        assertEquals(1, shipping.advanceCouriers())
        val shipment = checkouts.order(buyer, id).shipment!!
        assertEquals("ARRIVED", shipment.stage)
        assertTrue(shipment.pickedUpAt!! < shipment.inTransitAt!! && shipment.inTransitAt!! < shipment.arrivedAt!!)
    }

    @Test fun `meetup orders and unconfirmed orders cannot be shipped`() = fixture {
        val meetup = confirmedOrder(method = "MEETUP")
        expect("INVALID_STATE") { shipping.ship(seller, meetup) }
        val shipped = confirmedOrder()
        shipping.ship(seller, shipped)
        expect("INVALID_STATE") { shipping.ship(seller, shipped) }
        assertNull(checkouts.order(buyer, meetup).shipment)
    }

    @Test fun `deliveries complete automatically after the receive window`() = fixture {
        val id = confirmedOrder()
        shipping.ship(seller, id)
        clock[0] += 3 * stage
        shipping.advanceCouriers()
        assertEquals(0, shipping.completeStaleDeliveries())
        clock[0] += ShippingService.RECEIVE_WINDOW_MS + 1
        assertEquals(1, shipping.completeStaleDeliveries())
        assertEquals("COMPLETED", status(id))
        assertEquals(0, shipping.completeStaleDeliveries())
    }

    @Test fun `concurrent receipts release the money once`() = fixture {
        val id = confirmedOrder()
        shipping.ship(seller, id)
        clock[0] += 3 * stage
        shipping.advanceCouriers()
        val outcomes = coroutineScope { (1..3).map { async(Dispatchers.IO) { runCatching { shipping.receive(buyer, id) } } }.awaitAll() }
        assertEquals(1, outcomes.count { it.isSuccess })
        assertEquals(outcomes.single { it.isSuccess }.getOrThrow().subtotal, ledger("SELLER_AVAILABLE"))
    }
}
