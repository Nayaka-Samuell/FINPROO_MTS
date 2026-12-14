package com.ecoloop.services

import com.ecoloop.dtos.HandoverRequest
import com.ecoloop.dtos.OrderDto
import com.ecoloop.dtos.TokenDto
import com.ecoloop.payments.PaymentGateway
import com.ecoloop.repositories.EcoRepository
import com.ecoloop.repositories.HandoverLine
import com.ecoloop.repositories.OrderRow
import com.ecoloop.repositories.Store
import com.ecoloop.repositories.handoverLines
import com.ecoloop.repositories.handoverToken
import com.ecoloop.repositories.order
import com.ecoloop.repositories.orderRow
import com.ecoloop.repositories.recordActualKg
import com.ecoloop.repositories.saveHandoverToken
import com.ecoloop.repositories.settleHandover
import com.ecoloop.repositories.transitionOrder
import com.ecoloop.repositories.useHandoverToken
import io.ktor.http.HttpStatusCode
import java.math.BigDecimal
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.UUID

/**
 * The "Ketemu langsung" flow (ADR-006): the buyer shows a one-time QR token, the seller scans it,
 * weighs every item and the order completes on the weighed kg, refunding any difference.
 */
class HandoverService(
    private val repository: EcoRepository,
    private val gateway: PaymentGateway,
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: SecureRandom = SecureRandom(),
) {
    suspend fun token(user: UUID, id: UUID): TokenDto = repository.transaction {
        val order = visibleOrder(user, id)
        if (order.buyerId != user) forbidden()
        requireMeetup(id)
        val locked = orderRow(id, lock = true) ?: missing("Pesanan")
        if (locked.status != "CONFIRMED") conflict("INVALID_STATE", "QR hanya bisa dibuat setelah pesanan dikonfirmasi penjual")
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(TOKEN_BYTES).also(random::nextBytes))
        val expires = clock() + TOKEN_TTL_MS
        saveHandoverToken(id, hash(token), expires)
        TokenDto(token, Instant.ofEpochMilli(expires).toString())
    }

    suspend fun complete(user: UUID, id: UUID, request: HandoverRequest): OrderDto {
        if (request.token.length !in TOKEN_LENGTHS) invalidToken()
        val weighed = parseWeights(request)
        return repository.transaction {
            val order = visibleOrder(user, id)
            if (order.sellerId != user) forbidden()
            requireMeetup(id)
            val lines = handoverLines(id)
            // Listings before the order row: the lock order checkout, payment and cancel use.
            lines.map { it.listingId }.distinct().sorted().forEach { listing(it, lock = true) }
            val locked = orderRow(id, lock = true) ?: missing("Pesanan")
            if (locked.status != "CONFIRMED") conflict("INVALID_STATE", "Pesanan ini tidak menunggu serah terima")
            checkToken(id, request.token)
            val actual = matchWeights(lines, weighed)
            if (!transitionOrder(id, "CONFIRMED", "COMPLETED")) conflict("INVALID_STATE", "Pesanan ini tidak menunggu serah terima")
            useHandoverToken(id, clock())
            settle(locked, lines, actual)
            order(id)!!
        }
    }

    private fun Store.settle(order: OrderRow, lines: List<HandoverLine>, actual: Map<UUID, BigDecimal>) {
        var weighedSubtotal = 0L
        lines.forEach { line ->
            val kg = actual.getValue(line.itemId)
            recordActualKg(line.itemId, kg)
            weighedSubtotal = Math.addExact(weighedSubtotal, Pricing.subtotal(line.pricePerKg, kg))
            val unsold = line.kg - kg
            if (unsold.signum() > 0) stock(line.listingId, listing(line.listingId)!!.availableKg + unsold)
        }
        val settlement = Pricing.settle(order.subtotal, order.serviceFee, weighedSubtotal)
        val reference = if (settlement.refund > 0) gateway.refund(order.id.toString(), settlement.refund) else null
        settleHandover(order, settlement, reference)
    }

    private fun parseWeights(request: HandoverRequest): Map<UUID, BigDecimal> {
        if (request.items.isEmpty() || request.items.size > MAX_ITEMS) invalid("Isi berat aktual untuk setiap barang")
        val weights = request.items.associate { uuid(it.itemId) to weight(it.actualKg) }
        if (weights.size != request.items.size) invalid("Setiap barang hanya boleh diisi sekali")
        return weights
    }

    /** Every order item needs exactly one weight, never more than what was paid for. */
    private fun matchWeights(lines: List<HandoverLine>, weighed: Map<UUID, BigDecimal>): Map<UUID, BigDecimal> {
        if (weighed.keys != lines.map { it.itemId }.toSet()) invalid("Isi berat aktual untuk setiap barang di pesanan ini")
        lines.forEach { line ->
            if (weighed.getValue(line.itemId) > line.kg) {
                throw ApiException(HttpStatusCode.BadRequest, "WEIGHT_EXCEEDS_PAID", "Berat aktual melebihi yang dibayar")
            }
        }
        return weighed
    }

    private fun Store.checkToken(id: UUID, token: String) {
        val record = handoverToken(id) ?: invalidToken()
        if (!MessageDigest.isEqual(record.hash.toByteArray(), hash(token).toByteArray())) invalidToken()
        if (record.usedAt != null) conflict("TOKEN_USED", "QR sudah digunakan")
        if (record.expiresAt <= clock()) conflict("TOKEN_EXPIRED", "QR sudah kedaluwarsa, minta pembeli membuat ulang")
    }

    private fun Store.requireMeetup(id: UUID) {
        if (order(id)!!.method != FulfilmentMethod.MEETUP.name) {
            conflict("INVALID_STATE", "Pesanan ini dikirim kurir, bukan ketemu langsung")
        }
    }

    private fun Store.visibleOrder(user: UUID, id: UUID): OrderRow =
        // Same 404 for missing and foreign orders so ids cannot be probed.
        orderRow(id)?.takeIf { it.buyerId == user || it.sellerId == user } ?: missing("Pesanan")

    private fun invalidToken(): Nothing = conflict("INVALID_HANDOVER_TOKEN", "QR serah terima tidak valid")

    private fun hash(value: String) =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        const val TOKEN_TTL_MS = 15 * 60 * 1000L
        private const val TOKEN_BYTES = 32
        private val TOKEN_LENGTHS = 32..128
        private const val MAX_ITEMS = 20
    }
}
