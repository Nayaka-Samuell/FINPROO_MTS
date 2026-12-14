package com.ecoloop.services

import com.ecoloop.dtos.OrderDto
import com.ecoloop.repositories.EcoRepository
import com.ecoloop.repositories.OrderRow
import com.ecoloop.repositories.Store
import com.ecoloop.repositories.advanceShipment
import com.ecoloop.repositories.dueShipments
import com.ecoloop.repositories.insertShipment
import com.ecoloop.repositories.markDelivered
import com.ecoloop.repositories.order
import com.ecoloop.repositories.orderRow
import com.ecoloop.repositories.releaseFunds
import com.ecoloop.repositories.staleDeliveries
import com.ecoloop.repositories.transitionOrder
import java.security.SecureRandom
import java.util.UUID

/**
 * The "Kirim" flow: the seller ships, a simulated courier moves through its stages on the
 * scheduler, and the buyer's receipt (or a timeout) completes the order and releases the money.
 */
class ShippingService(
    private val repository: EcoRepository,
    private val stageMs: Long = DEFAULT_STAGE_MS,
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: SecureRandom = SecureRandom(),
) {
    suspend fun ship(user: UUID, id: UUID): OrderDto = repository.transaction {
        val order = visibleOrder(user, id)
        if (order.sellerId != user) forbidden()
        if (order(id)!!.method != FulfilmentMethod.SHIP.name) conflict("INVALID_STATE", "Pesanan ini diserahkan dengan ketemu langsung, bukan dikirim")
        orderRow(id, lock = true)
        if (!transitionOrder(id, "CONFIRMED", "SHIPPED")) conflict("INVALID_STATE", "Pesanan hanya bisa dikirim setelah dikonfirmasi")
        insertShipment(id, trackingNumber(), clock(), stageMs)
        order(id)!!
    }

    /** Buyer confirms the parcel arrived; the seller's money is released. */
    suspend fun receive(user: UUID, id: UUID): OrderDto = repository.transaction {
        val order = visibleOrder(user, id)
        if (order.buyerId != user) forbidden()
        if (!complete(id)) conflict("INVALID_STATE", "Pesanan hanya bisa diterima setelah sampai")
        order(id)!!
    }

    /** Scheduler: advances due couriers and marks arrived parcels delivered. Returns how many arrived. */
    suspend fun advanceCouriers(): Int {
        val now = clock()
        val due = repository.transaction { dueShipments(now) }
        return due.count { shipment ->
            repository.transaction {
                val arrived = advanceShipment(shipment, now, stageMs) ?: return@transaction false
                markDelivered(arrived.first, arrived.second)
            }
        }
    }

    /** Scheduler: completes deliveries the buyer did not confirm within the window. Returns how many. */
    suspend fun completeStaleDeliveries(): Int {
        val stale = repository.transaction { staleDeliveries(clock() - RECEIVE_WINDOW_MS) }
        return stale.count { id -> repository.transaction { complete(id) } }
    }

    /** DELIVERED -> COMPLETED and release the money, at most once. */
    private fun Store.complete(id: UUID): Boolean {
        val locked = orderRow(id, lock = true) ?: return false
        if (!transitionOrder(id, "DELIVERED", "COMPLETED")) return false
        releaseFunds(locked)
        return true
    }

    private fun Store.visibleOrder(user: UUID, id: UUID): OrderRow =
        // Same 404 for missing and foreign orders so ids cannot be probed.
        orderRow(id)?.takeIf { it.buyerId == user || it.sellerId == user } ?: missing("Pesanan")

    private fun trackingNumber(): String = buildString {
        append("ECO-SIM-")
        repeat(TRACKING_LENGTH) { append(ALPHABET[random.nextInt(ALPHABET.length)]) }
    }

    companion object {
        /** One minute per courier stage keeps a full delivery demo-able in about three minutes. */
        const val DEFAULT_STAGE_MS = 60_000L
        const val RECEIVE_WINDOW_MS = 2 * 24 * 60 * 60 * 1000L
        private const val TRACKING_LENGTH = 8
        private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    }
}
