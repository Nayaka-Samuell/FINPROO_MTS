package com.ecoloop

import com.ecoloop.dtos.CheckoutLine
import com.ecoloop.dtos.CheckoutRequest
import com.ecoloop.dtos.ListingCreate
import com.ecoloop.dtos.PayRequest
import com.ecoloop.models.LedgerEntries
import com.ecoloop.plugins.DatabaseFactory
import com.ecoloop.repositories.ExposedEcoRepository
import com.ecoloop.services.ApiException
import com.ecoloop.services.CatalogService
import com.ecoloop.services.CheckoutService
import com.ecoloop.payments.SimulatedPaymentGateway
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

class PaymentServiceTest {
    private fun kg(value: String) = BigDecimal(value)

    private inner class Fixture(
        val repository: ExposedEcoRepository,
        val catalog: CatalogService,
        val checkouts: CheckoutService,
        val clock: LongArray,
        val sellerA: UUID,
        val sellerB: UUID,
        val buyer: UUID,
        val other: UUID,
    ) {
        lateinit var kain: UUID
        lateinit var kayu: UUID

        /** Two sellers: A ships (fee + shipping), B meets up. */
        suspend fun checkout(): UUID {
            kain = UUID.fromString(catalog.create(sellerA, listing("Kain", 8000)).id)
            kayu = UUID.fromString(catalog.create(sellerB, listing("Kayu", 3000)).id)
            val request = CheckoutRequest(
                listOf(CheckoutLine(kain.toString(), kg("2.00")), CheckoutLine(kayu.toString(), kg("1.00"))),
                mapOf(sellerA.toString() to "SHIP", sellerB.toString() to "MEETUP"),
                "Jl. Contoh No. 1, Bandung",
            )
            return UUID.fromString(checkouts.create(buyer, request, "pay-key-${UUID.randomUUID().toString().take(8)}").checkout.id)
        }

        private fun listing(title: String, price: Long) =
            ListingCreate("00000000-0000-0000-0000-000000000001", title, "Non-B3", kg("10.00"), "Jakarta Selatan", price, kg("1.00"))

        suspend fun pay(id: UUID, outcome: String = "SUCCESS", user: UUID = buyer, method: String = "QRIS") =
            checkouts.pay(user, id, PayRequest(method, outcome))

        suspend fun ledger(): List<Pair<String, Long>> = repository.transaction {
            LedgerEntries.selectAll().map { it[LedgerEntries.account] to it[LedgerEntries.amount] }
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
                listOf("Jakarta Selatan", "Jakarta Selatan", "Kota Bandung", "Kota Cimahi").mapIndexed { i, district ->
                    insertUser("User $i", "user$i@example.com", "unused", if (i < 2) "DKI Jakarta" else "Bandung Raya", district)
                }
            }.map { UUID.fromString(it.id) }
            val clock = longArrayOf(1_700_000_000_000L)
            val checkouts = CheckoutService(repository, SimulatedPaymentGateway()) { clock[0] }
            Fixture(repository, CatalogService(repository), checkouts, clock, users[0], users[1], users[2], users[3]).block()
        } finally {
            db.close()
        }
    }

    @Test fun `successful payment marks every order paid, holds funds and writes the ledger`() = fixture {
        val id = checkout()
        val result = pay(id)
        assertEquals("PAID", result.checkout.status)
        assertNotNull(result.checkout.paidAt)
        assertTrue(result.checkout.orders.all { it.status == "PAID" && it.fundStatus == "HELD" })
        val payment = assertNotNull(result.payment)
        assertEquals("SUCCEEDED", payment.status)
        assertEquals(result.checkout.total, payment.amount)
        assertTrue(payment.reference.startsWith("SIM-QRIS-"))

        val ledger = ledger()
        val shipped = result.checkout.orders.single { it.method == "SHIP" }
        val meetup = result.checkout.orders.single { it.method == "MEETUP" }
        assertEquals(shipped.subtotal + meetup.subtotal, ledger.filter { it.first == "SELLER_HELD" }.sumOf { it.second })
        assertEquals(shipped.serviceFee + meetup.serviceFee, ledger.filter { it.first == "PLATFORM_FEE" }.sumOf { it.second })
        assertEquals(listOf("PLATFORM_SHIPPING" to shipped.shippingFee), ledger.filter { it.first == "PLATFORM_SHIPPING" })
        assertEquals(result.checkout.total, ledger.sumOf { it.second })
    }

    @Test fun `failed payment keeps the checkout unpaid and can be retried`() = fixture {
        val id = checkout()
        val failed = pay(id, outcome = "FAILED", method = "VA")
        assertEquals("PENDING_PAYMENT", failed.checkout.status)
        assertEquals("FAILED", failed.payment?.status)
        assertTrue(ledger().isEmpty())
        val retried = pay(id)
        assertEquals("PAID", retried.checkout.status)
    }

    @Test fun `paying twice returns the first successful payment`() = fixture {
        val id = checkout()
        val first = pay(id)
        val again = pay(id, method = "EWALLET")
        assertEquals(first.payment?.reference, again.payment?.reference)
        // Seller A: held + fee + shipping; seller B: held + fee. Nothing written twice.
        assertEquals(5, ledger().size)
    }

    @Test fun `concurrent payments succeed once`() = fixture {
        val id = checkout()
        val results = coroutineScope { (1..3).map { async(Dispatchers.IO) { pay(id) } }.awaitAll() }
        assertEquals(1, results.map { it.payment?.reference }.toSet().size)
        assertEquals(5, ledger().size)
    }

    @Test fun `an expired checkout cannot be paid and releases its stock`() = fixture {
        val id = checkout()
        assertEquals(kg("8.00"), catalog.detail(kain).availableKg)
        clock[0] += CheckoutService.PAYMENT_WINDOW_MS + 1
        expect("PAYMENT_EXPIRED") { pay(id) }
        val expired = checkouts.get(buyer, id)
        assertEquals("EXPIRED", expired.status)
        assertTrue(expired.orders.all { it.status == "EXPIRED" })
        assertEquals(kg("10.00"), catalog.detail(kain).availableKg)
        assertEquals(kg("10.00"), catalog.detail(kayu).availableKg)
        expect("INVALID_STATE") { pay(id) }
    }

    @Test fun `only the buyer can pay and input is validated`() = fixture {
        val id = checkout()
        expect("NOT_FOUND") { pay(id, user = other) }
        expect("NOT_FOUND") { pay(id, user = sellerA) }
        expect("VALIDATION_ERROR") { pay(id, method = "CASH") }
        expect("VALIDATION_ERROR") { pay(id, outcome = "MAYBE") }
        checkouts.cancel(buyer, id)
        expect("INVALID_STATE") { pay(id) }
        assertNull(checkouts.get(buyer, id).paidAt)
    }
}
