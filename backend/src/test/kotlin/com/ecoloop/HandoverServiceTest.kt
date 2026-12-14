package com.ecoloop

import com.ecoloop.dtos.CheckoutLine
import com.ecoloop.dtos.CheckoutRequest
import com.ecoloop.dtos.HandoverItem
import com.ecoloop.dtos.HandoverRequest
import com.ecoloop.dtos.ListingCreate
import com.ecoloop.dtos.OrderDto
import com.ecoloop.dtos.PayRequest
import com.ecoloop.models.LedgerEntries
import com.ecoloop.payments.SimulatedPaymentGateway
import com.ecoloop.plugins.DatabaseFactory
import com.ecoloop.repositories.ExposedEcoRepository
import com.ecoloop.services.ApiException
import com.ecoloop.services.CatalogService
import com.ecoloop.services.CheckoutService
import com.ecoloop.services.FulfilmentService
import com.ecoloop.services.HandoverService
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
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class HandoverServiceTest {
    private fun kg(value: String) = BigDecimal(value)

    private inner class Fixture(
        val repository: ExposedEcoRepository,
        val catalog: CatalogService,
        val checkouts: CheckoutService,
        val fulfilment: FulfilmentService,
        val handover: HandoverService,
        val clock: LongArray,
        val seller: UUID,
        val buyer: UUID,
        val stranger: UUID,
    ) {
        /** A paid order the seller confirmed: 2 kg of fabric at Rp8.000 and 3 kg of wood at Rp5.000. */
        suspend fun confirmedOrder(method: String = "MEETUP"): OrderDto {
            val listings = listOf("Kain" to 8000L, "Kayu" to 5000L).map { (title, price) ->
                catalog.create(
                    seller, ListingCreate("00000000-0000-0000-0000-000000000001", title, "Non-B3", kg("10.00"), "Jakarta Selatan", price, kg("1.00")),
                ).id
            }
            val checkout = checkouts.create(
                buyer,
                CheckoutRequest(
                    listOf(CheckoutLine(listings[0], kg("2.00")), CheckoutLine(listings[1], kg("3.00"))),
                    mapOf(seller.toString() to method),
                    "Jl. Contoh No. 1, Bandung",
                ),
                "handover-${UUID.randomUUID().toString().take(8)}",
            ).checkout
            checkouts.pay(buyer, UUID.fromString(checkout.id), PayRequest("QRIS", "SUCCESS"))
            val id = UUID.fromString(checkout.orders.single().id)
            return fulfilment.confirm(seller, id)
        }

        fun OrderDto.uuid(): UUID = UUID.fromString(id)

        /** Full weight for every item, with [override] replacing some by title. */
        fun weights(order: OrderDto, override: Map<String, String> = emptyMap()) =
            order.items.map { HandoverItem(it.id, override[it.title]?.let(::kg) ?: it.kg) }

        suspend fun available(listingTitle: String, order: OrderDto): BigDecimal =
            catalog.detail(UUID.fromString(order.items.single { it.title == listingTitle }.listingId)).availableKg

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
                listOf("Jakarta Selatan", "Kota Bandung", "Jakarta Barat").mapIndexed { i, district ->
                    insertUser("User $i", "user$i@example.com", "unused", if (i == 1) "Bandung Raya" else "DKI Jakarta", district)
                }
            }.map { UUID.fromString(it.id) }
            val clock = longArrayOf(System.currentTimeMillis())
            val gateway = SimulatedPaymentGateway()
            Fixture(
                repository, CatalogService(repository), CheckoutService(repository, gateway) { clock[0] },
                FulfilmentService(repository, gateway) { clock[0] }, HandoverService(repository, gateway, { clock[0] }),
                clock, users[0], users[1], users[2],
            ).block()
        } finally {
            db.close()
        }
    }

    @Test fun `full weight completes the order and releases the whole subtotal`() = fixture {
        val order = confirmedOrder()
        val token = handover.token(buyer, order.uuid()).token
        val done = handover.complete(seller, order.uuid(), HandoverRequest(token, weights(order)))
        assertEquals("COMPLETED", done.status)
        assertEquals("RELEASED", done.fundStatus)
        assertEquals(0L, done.refundedAmount)
        assertTrue(done.items.all { it.actualKg == it.kg })
        assertEquals(0L, ledger("SELLER_HELD"))
        assertEquals(done.subtotal, ledger("SELLER_AVAILABLE"))
        assertEquals(done.serviceFee, ledger("PLATFORM_FEE"))
        assertEquals(kg("8.00"), available("Kain", order))
    }

    @Test fun `lighter goods refund the difference and return the stock`() = fixture {
        val order = confirmedOrder()
        // Subtotal 16.000 + 15.000 = 31.000, fee 3% rounded up = 930 -> minimum 2.000.
        assertEquals(31_000L, order.subtotal)
        assertEquals(2_000L, order.serviceFee)
        val token = handover.token(buyer, order.uuid()).token
        val done = handover.complete(seller, order.uuid(), HandoverRequest(token, weights(order, mapOf("Kain" to "1.50"))))

        // Seller earns 12.000 + 15.000; fee kept 2.000 × 27.000 / 31.000 = 1.741 (rounded down).
        assertEquals(27_000L, ledger("SELLER_AVAILABLE"))
        assertEquals(1_741L, ledger("PLATFORM_FEE"))
        assertEquals(4_000L + 259L, done.refundedAmount)
        assertEquals(done.refundedAmount, ledger("BUYER_REFUND"))
        assertEquals(order.total, ledger("SELLER_AVAILABLE") + ledger("PLATFORM_FEE") + ledger("BUYER_REFUND"))
        assertEquals(kg("1.50"), done.items.single { it.title == "Kain" }.actualKg)
        assertEquals(kg("8.50"), available("Kain", order))
        assertEquals(kg("7.00"), available("Kayu", order))
    }

    @Test fun `weights must cover every item and never exceed what was paid`() = fixture {
        val order = confirmedOrder()
        val token = handover.token(buyer, order.uuid()).token
        expect("WEIGHT_EXCEEDS_PAID") { handover.complete(seller, order.uuid(), HandoverRequest(token, weights(order, mapOf("Kain" to "2.01")))) }
        expect("VALIDATION_ERROR") { handover.complete(seller, order.uuid(), HandoverRequest(token, weights(order).take(1))) }
        expect("VALIDATION_ERROR") { handover.complete(seller, order.uuid(), HandoverRequest(token, weights(order, mapOf("Kain" to "0")))) }
        expect("VALIDATION_ERROR") { handover.complete(seller, order.uuid(), HandoverRequest(token, weights(order, mapOf("Kain" to "1.005")))) }
        val foreign = weights(order).mapIndexed { i, item -> if (i == 0) item.copy(itemId = UUID.randomUUID().toString()) else item }
        expect("VALIDATION_ERROR") { handover.complete(seller, order.uuid(), HandoverRequest(token, foreign)) }
        expect("VALIDATION_ERROR") { handover.complete(seller, order.uuid(), HandoverRequest(token, weights(order) + weights(order).take(1))) }
        assertEquals("CONFIRMED", checkouts.order(buyer, order.uuid()).status)
    }

    @Test fun `token is checked, expires, is replaced by a new one and works once`() = fixture {
        val order = confirmedOrder()
        val first = handover.token(buyer, order.uuid()).token
        expect("INVALID_HANDOVER_TOKEN") { handover.complete(seller, order.uuid(), HandoverRequest("x".repeat(43), weights(order))) }
        expect("INVALID_HANDOVER_TOKEN") { handover.complete(seller, order.uuid(), HandoverRequest("short", weights(order))) }

        clock[0] += HandoverService.TOKEN_TTL_MS
        expect("TOKEN_EXPIRED") { handover.complete(seller, order.uuid(), HandoverRequest(first, weights(order))) }

        val second = handover.token(buyer, order.uuid()).token
        assertNotEquals(first, second)
        expect("INVALID_HANDOVER_TOKEN") { handover.complete(seller, order.uuid(), HandoverRequest(first, weights(order))) }
        handover.complete(seller, order.uuid(), HandoverRequest(second, weights(order)))
        expect("INVALID_STATE") { handover.complete(seller, order.uuid(), HandoverRequest(second, weights(order))) }
        expect("INVALID_STATE") { handover.token(buyer, order.uuid()) }
    }

    @Test fun `only the buyer makes the QR and only the seller completes`() = fixture {
        val order = confirmedOrder()
        expect("FORBIDDEN") { handover.token(seller, order.uuid()) }
        expect("NOT_FOUND") { handover.token(stranger, order.uuid()) }
        val token = handover.token(buyer, order.uuid()).token
        expect("FORBIDDEN") { handover.complete(buyer, order.uuid(), HandoverRequest(token, weights(order))) }
        expect("NOT_FOUND") { handover.complete(stranger, order.uuid(), HandoverRequest(token, weights(order))) }
    }

    @Test fun `shipped orders and unconfirmed orders have no handover`() = fixture {
        val shipped = confirmedOrder(method = "SHIP")
        expect("INVALID_STATE") { handover.token(buyer, shipped.uuid()) }
        val meetup = confirmedOrder()
        val token = handover.token(buyer, meetup.uuid()).token
        fulfilment.cancel(seller, meetup.uuid())
        expect("INVALID_STATE") { handover.complete(seller, meetup.uuid(), HandoverRequest(token, weights(meetup))) }
    }

    @Test fun `concurrent completions settle once`() = fixture {
        val order = confirmedOrder()
        val token = handover.token(buyer, order.uuid()).token
        val request = HandoverRequest(token, weights(order, mapOf("Kayu" to "2.00")))
        val outcomes = coroutineScope {
            (1..3).map { async(Dispatchers.IO) { runCatching { handover.complete(seller, order.uuid(), request) } } }.awaitAll()
        }
        assertEquals(1, outcomes.count { it.isSuccess })
        assertEquals(26_000L, ledger("SELLER_AVAILABLE"))
        assertEquals(kg("8.00"), available("Kayu", order))
    }
}
