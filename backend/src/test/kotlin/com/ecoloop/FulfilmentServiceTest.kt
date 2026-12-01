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

class FulfilmentServiceTest {
    private fun kg(value: String) = BigDecimal(value)

    private inner class Fixture(
        val repository: ExposedEcoRepository,
        val catalog: CatalogService,
        val checkouts: CheckoutService,
        val fulfilment: FulfilmentService,
        val clock: LongArray,
        val seller: UUID,
        val buyer: UUID,
        val other: UUID,
    ) {
        lateinit var kain: UUID

        /** One paid, shipped order of 2 kg kain (Rp16.000 + fee + shipping). Returns the order id. */
        suspend fun paidOrder(pay: Boolean = true): UUID {
            kain = UUID.fromString(
                catalog.create(seller, ListingCreate("00000000-0000-0000-0000-000000000001", "Kain", "Non-B3", kg("10.00"), "Jakarta Selatan", 8000, kg("1.00"))).id,
            )
            val checkout = checkouts.create(
                buyer,
                CheckoutRequest(listOf(CheckoutLine(kain.toString(), kg("2.00"))), mapOf(seller.toString() to "SHIP"), "Jl. Contoh No. 1, Bandung"),
                "ful-key-${UUID.randomUUID().toString().take(8)}",
            ).checkout
            if (pay) checkouts.pay(buyer, UUID.fromString(checkout.id), PayRequest("QRIS", "SUCCESS"))
            return UUID.fromString(checkout.orders.single().id)
        }

        suspend fun stock() = catalog.detail(kain).availableKg
        suspend fun ledgerSum(account: String) = repository.transaction {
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
                listOf("Jakarta Selatan", "Kota Bandung", "Kota Cimahi").mapIndexed { i, district ->
                    insertUser("User $i", "user$i@example.com", "unused", if (i == 0) "DKI Jakarta" else "Bandung Raya", district)
                }
            }.map { UUID.fromString(it.id) }
            val clock = longArrayOf(System.currentTimeMillis())
            val gateway = SimulatedPaymentGateway()
            Fixture(
                repository, CatalogService(repository), CheckoutService(repository, gateway) { clock[0] },
                FulfilmentService(repository, gateway) { clock[0] }, clock, users[0], users[1], users[2],
            ).block()
        } finally {
            db.close()
        }
    }

    @Test fun `seller confirms a paid order`() = fixture {
        val id = paidOrder()
        expect("FORBIDDEN") { fulfilment.confirm(buyer, id) }
        expect("NOT_FOUND") { fulfilment.confirm(other, id) }
        val confirmed = fulfilment.confirm(seller, id)
        assertEquals("CONFIRMED", confirmed.status)
        assertNotNull(confirmed.confirmedAt)
        assertEquals("HELD", confirmed.fundStatus)
        expect("INVALID_STATE") { fulfilment.confirm(seller, id) }
    }

    @Test fun `an unpaid order cannot be confirmed`() = fixture {
        val id = paidOrder(pay = false)
        expect("INVALID_STATE") { fulfilment.confirm(seller, id) }
        expect("INVALID_STATE") { fulfilment.cancel(buyer, id) }
    }

    @Test fun `rejecting refunds the buyer in full and returns the stock`() = fixture {
        val id = paidOrder()
        assertEquals(kg("8.00"), stock())
        val rejected = fulfilment.reject(seller, id)
        assertEquals("CANCELLED", rejected.status)
        assertEquals("SELLER_REJECTED", rejected.cancelReason)
        assertEquals("REFUNDED", rejected.fundStatus)
        assertEquals(rejected.total, rejected.refundedAmount)
        assertEquals(kg("10.00"), stock())
        assertEquals(0L, ledgerSum("SELLER_HELD"))
        assertEquals(0L, ledgerSum("PLATFORM_FEE"))
        assertEquals(0L, ledgerSum("PLATFORM_SHIPPING"))
        assertEquals(rejected.total, ledgerSum("BUYER_REFUND"))
        expect("INVALID_STATE") { fulfilment.reject(seller, id) }
    }

    @Test fun `buyer may cancel only before confirmation while the seller may cancel after`() = fixture {
        val first = paidOrder()
        assertEquals("BUYER_CANCELLED", fulfilment.cancel(buyer, first).cancelReason)

        val second = paidOrder()
        fulfilment.confirm(seller, second)
        expect("INVALID_STATE") { fulfilment.cancel(buyer, second) }
        val byseller = fulfilment.cancel(seller, second)
        assertEquals("SELLER_CANCELLED", byseller.cancelReason)
        assertEquals(kg("10.00"), stock())
    }

    @Test fun `concurrent cancellations refund once`() = fixture {
        val id = paidOrder()
        val outcomes = coroutineScope {
            listOf(buyer, seller, buyer).map { user -> async(Dispatchers.IO) { runCatching { fulfilment.cancel(user, id) } } }.awaitAll()
        }
        assertEquals(1, outcomes.count { it.isSuccess })
        assertEquals(kg("10.00"), stock())
        assertEquals(outcomes.single { it.isSuccess }.getOrThrow().total, ledgerSum("BUYER_REFUND"))
    }

    @Test fun `scheduler expires unpaid checkouts and cancels stale orders`() = fixture {
        val unpaid = paidOrder(pay = false)
        val unconfirmed = paidOrder()
        val unfulfilled = paidOrder().also { fulfilment.confirm(seller, it) }

        clock[0] += CheckoutService.PAYMENT_WINDOW_MS + 1
        assertEquals(1, checkouts.expireOverdue())
        assertEquals("EXPIRED", checkouts.order(buyer, unpaid).status)
        assertEquals(0, fulfilment.cancelOverdue())

        clock[0] += FulfilmentService.CONFIRM_WINDOW_MS
        assertEquals(1, fulfilment.cancelOverdue())
        assertEquals("CONFIRM_TIMEOUT", checkouts.order(buyer, unconfirmed).cancelReason)
        assertEquals("CONFIRMED", checkouts.order(buyer, unfulfilled).status)

        clock[0] += FulfilmentService.FULFIL_WINDOW_MS
        assertEquals(1, fulfilment.cancelOverdue())
        assertEquals("FULFIL_TIMEOUT", checkouts.order(buyer, unfulfilled).cancelReason)
        assertEquals(0, fulfilment.cancelOverdue())
        assertEquals(0, checkouts.expireOverdue())
    }
}
