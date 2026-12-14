package com.ecoloop.repositories

import com.ecoloop.dtos.ShipmentDto
import com.ecoloop.models.LedgerEntries
import com.ecoloop.models.Orders
import com.ecoloop.models.Shipments
import org.jetbrains.exposed.sql.ResultRow
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import java.time.Instant
import java.util.UUID

/** Courier stages in order; the last one means the parcel reached the buyer. */
val SHIPMENT_STAGES = listOf("WAITING_PICKUP", "PICKED_UP", "IN_TRANSIT", "ARRIVED")

private fun Long.iso() = Instant.ofEpochMilli(this).toString()

private fun shipmentDto(row: ResultRow) = ShipmentDto(
    trackingNo = row[Shipments.trackingNo], stage = row[Shipments.stage], shippedAt = row[Shipments.shippedAt].iso(),
    pickedUpAt = row[Shipments.pickedUpAt]?.iso(), inTransitAt = row[Shipments.inTransitAt]?.iso(), arrivedAt = row[Shipments.arrivedAt]?.iso(),
)

/** Must run inside a repository transaction. */
fun shipmentOf(order: UUID): ShipmentDto? =
    Shipments.selectAll().where { Shipments.orderId eq order }.singleOrNull()?.let(::shipmentDto)

fun Store.insertShipment(order: UUID, trackingNo: String, shippedAt: Long, stageMs: Long) {
    Shipments.insert {
        it[id] = UUID.randomUUID(); it[orderId] = order; it[Shipments.trackingNo] = trackingNo
        it[stage] = SHIPMENT_STAGES.first(); it[Shipments.shippedAt] = shippedAt; it[nextStageAt] = shippedAt + stageMs
    }
}

/** Shipments whose next courier stage is due at [now]. */
fun Store.dueShipments(now: Long): List<UUID> =
    Shipments.select(Shipments.id).where { (Shipments.stage neq SHIPMENT_STAGES.last()) and (Shipments.nextStageAt lessEq now) }
        .map { it[Shipments.id].value }

/**
 * Moves a locked shipment through every stage that is due at [now], stamping each stage at the
 * time it became due. Returns the order id and arrival time when the parcel arrived in this call.
 */
fun Store.advanceShipment(id: UUID, now: Long, stageMs: Long): Pair<UUID, Long>? {
    val row = Shipments.selectAll().where { Shipments.id eq id }.forUpdate().singleOrNull() ?: return null
    var stage = row[Shipments.stage]
    var next = row[Shipments.nextStageAt] ?: return null
    val stamps = mutableMapOf<String, Long>()
    while (stage != SHIPMENT_STAGES.last() && next <= now) {
        stage = SHIPMENT_STAGES[SHIPMENT_STAGES.indexOf(stage) + 1]
        stamps[stage] = next
        next += stageMs
    }
    if (stamps.isEmpty()) return null
    val arrived = stage == SHIPMENT_STAGES.last()
    Shipments.update({ Shipments.id eq id }) {
        it[Shipments.stage] = stage
        it[nextStageAt] = if (arrived) null else next
        stamps["PICKED_UP"]?.let { t -> it[pickedUpAt] = t }
        stamps["IN_TRANSIT"]?.let { t -> it[inTransitAt] = t }
        stamps["ARRIVED"]?.let { t -> it[arrivedAt] = t }
    }
    return if (arrived) row[Shipments.orderId].value to stamps.getValue("ARRIVED") else null
}

/** SHIPPED -> DELIVERED once the courier arrived. */
fun Store.markDelivered(order: UUID, at: Long): Boolean =
    Orders.update({ (Orders.id eq order) and (Orders.status eq "SHIPPED") }) {
        it[status] = "DELIVERED"; it[deliveredAt] = at; it[updatedAt] = System.currentTimeMillis()
    } == 1

/** Delivered orders the buyer has not confirmed since before [deliveredBefore]. */
fun Store.staleDeliveries(deliveredBefore: Long): List<UUID> =
    Orders.select(Orders.id).where { (Orders.status eq "DELIVERED") and (Orders.deliveredAt less deliveredBefore) }
        .map { it[Orders.id].value }

/**
 * Releases a completed order's money to the seller: moves the subtotal from held to available
 * in the ledger and stamps completion. Call after the order moved to COMPLETED.
 */
fun Store.releaseFunds(order: OrderRow) {
    val now = System.currentTimeMillis()
    Orders.update({ Orders.id eq order.id }) { it[fundStatus] = "RELEASED"; it[completedAt] = now; it[updatedAt] = now }
    listOf("SELLER_HELD" to -order.subtotal, "SELLER_AVAILABLE" to order.subtotal).forEach { (account, amount) ->
        LedgerEntries.insert {
            it[id] = UUID.randomUUID(); it[orderId] = order.id; it[LedgerEntries.account] = account
            it[userId] = order.sellerId; it[LedgerEntries.amount] = amount; it[createdAt] = now
        }
    }
}
