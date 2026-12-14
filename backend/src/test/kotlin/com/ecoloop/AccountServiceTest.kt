package com.ecoloop

import com.ecoloop.dtos.CheckoutLine
import com.ecoloop.dtos.CheckoutRequest
import com.ecoloop.dtos.HandoverItem
import com.ecoloop.dtos.HandoverRequest
import com.ecoloop.dtos.ListingCreate
import com.ecoloop.dtos.PayRequest
import com.ecoloop.payments.SimulatedPaymentGateway
import com.ecoloop.plugins.DatabaseFactory
import com.ecoloop.repositories.ExposedEcoRepository
import com.ecoloop.services.AccountService
import com.ecoloop.services.CatalogService
import com.ecoloop.services.CheckoutService
import com.ecoloop.services.FulfilmentService
import com.ecoloop.services.HandoverService
import com.ecoloop.services.ShippingService
import kotlinx.coroutines.runBlocking
import java.math.BigDecimal
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals

class AccountServiceTest {
    private fun kg(value: String) = BigDecimal(value)
    private val stage = 60_000L

    private inner class Fixture(
        val catalog: CatalogService,
        val checkouts: CheckoutService,
        val fulfilment: FulfilmentService,
        val shipping: ShippingService,
        val handover: HandoverService,
        val account: AccountService,
        val clock: LongArray,
        val seller: UUID,
        val buyer: UUID,
    ) {
        /** A paid and confirmed order of 2 kg at Rp8.000 (subtotal Rp16.000). */
        suspend fun confirmedOrder(method: String): UUID {
            val listing = catalog.create(
                seller, ListingCreate("00000000-0000-0000-0000-000000000001", "Kain", "Non-B3", kg("10.00"), "Jakarta Selatan", 8000, kg("1.00")),
            ).id
            val checkout = checkouts.create(
                buyer,
                CheckoutRequest(listOf(CheckoutLine(listing, kg("2.00"))), mapOf(seller.toString() to method), "Jl. Contoh No. 1, Bandung"),
                "account-${UUID.randomUUID().toString().take(8)}",
            ).checkout
            checkouts.pay(buyer, UUID.fromString(checkout.id), PayRequest("QRIS", "SUCCESS"))
            val id = UUID.fromString(checkout.orders.single().id)
            fulfilment.confirm(seller, id)
            return id
        }

        suspend fun shippedAndReceived(): UUID {
            val id = confirmedOrder("SHIP")
            shipping.ship(seller, id)
            clock[0] += 3 * stage
            shipping.advanceCouriers()
            shipping.receive(buyer, id)
            return id
        }

        suspend fun weighedMeetup(actualKg: String): UUID {
            val id = confirmedOrder("MEETUP")
            val token = handover.token(buyer, id).token
            val item = checkouts.order(seller, id).items.single().id
            handover.complete(seller, id, HandoverRequest(token, listOf(HandoverItem(item, kg(actualKg)))))
            return id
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
                CatalogService(repository), CheckoutService(repository, gateway) { clock[0] },
                FulfilmentService(repository, gateway) { clock[0] }, ShippingService(repository, stage, { clock[0] }),
                HandoverService(repository, gateway, { clock[0] }), AccountService(repository),
                clock, users[0], users[1],
            ).block()
        } finally {
            db.close()
        }
    }

    @Test fun `impact counts completed orders only, with weighed kg for meetups`() = fixture {
        assertEquals(kg("0.00"), account.impact(seller).totalKg)
        shippedAndReceived()
        weighedMeetup("1.50")
        fulfilment.cancel(seller, confirmedOrder("MEETUP"))
        confirmedOrder("SHIP")

        val sold = account.impact(seller)
        assertEquals(kg("3.50"), sold.soldKg)
        assertEquals(kg("0.00"), sold.boughtKg)
        assertEquals(kg("3.50"), sold.totalKg)
        assertEquals(2L, sold.completedOrders)
        val bought = account.impact(buyer)
        assertEquals(kg("3.50"), bought.boughtKg)
        assertEquals(kg("0.00"), bought.soldKg)
    }

    @Test fun `balance splits held and released money per order`() = fixture {
        val held = confirmedOrder("SHIP")
        val released = shippedAndReceived()
        val weighed = weighedMeetup("1.50")
        val cancelled = confirmedOrder("MEETUP").also { fulfilment.cancel(seller, it) }

        val balance = account.balance(seller)
        assertEquals(16_000L, balance.held)
        assertEquals(16_000L + 12_000L, balance.available)
        val byId = balance.orders.associateBy { UUID.fromString(it.orderId) }
        assertEquals(4, byId.size)
        assertEquals(16_000L, byId.getValue(held).held)
        assertEquals(16_000L, byId.getValue(released).released)
        byId.getValue(weighed).let {
            assertEquals(0L, it.held)
            assertEquals(12_000L, it.released)
            // Rp4.000 of goods plus a quarter of the Rp2.000 fee.
            assertEquals(4_500L, it.refunded)
            assertEquals("Kain", it.title)
            assertEquals("User 1", it.buyerName)
        }
        byId.getValue(cancelled).let {
            assertEquals(0L, it.held)
            assertEquals(0L, it.released)
            assertEquals("CANCELLED", it.status)
        }
        assertEquals(0L, account.balance(buyer).held)
        assertEquals(0, account.balance(buyer).orders.size)
    }
}
