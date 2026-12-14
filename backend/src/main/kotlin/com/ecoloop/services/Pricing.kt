package com.ecoloop.services

import com.ecoloop.repositories.Settlement
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

enum class FulfilmentMethod { SHIP, MEETUP }

/** Simulated courier zones between the seller's and the buyer's district. */
enum class ShippingRoute(val baseFee: Long, val perKgFee: Long) {
    SAME_DISTRICT(10_000, 2_000),
    SAME_REGION(15_000, 3_000),
    CROSS_REGION(30_000, 5_000),
}

/** Pure money rules; all amounts are whole Rupiah and computed only on the server. */
object Pricing {
    const val SERVICE_FEE_PERCENT = 3L
    const val MIN_SERVICE_FEE = 2_000L

    fun subtotal(pricePerKg: Long, kg: BigDecimal): Long =
        BigDecimal.valueOf(pricePerKg).multiply(kg).setScale(0, RoundingMode.HALF_UP).longValueExact()

    fun serviceFee(subtotal: Long): Long {
        val percent = Math.addExact(Math.multiplyExact(subtotal, SERVICE_FEE_PERCENT), 99) / 100
        return maxOf(percent, MIN_SERVICE_FEE)
    }

    fun route(sellerDistrict: String, buyerDistrict: String): ShippingRoute = when {
        sellerDistrict == buyerDistrict -> ShippingRoute.SAME_DISTRICT
        cityOf(sellerDistrict) == cityOf(buyerDistrict) -> ShippingRoute.SAME_REGION
        else -> ShippingRoute.CROSS_REGION
    }

    /**
     * Splits a meetup order after weighing: the seller earns [weighedSubtotal], the platform keeps
     * the same share of its fee (rounded down, minimum not re-applied) and the buyer gets the rest back.
     */
    fun settle(subtotal: Long, serviceFee: Long, weighedSubtotal: Long): Settlement {
        require(weighedSubtotal in 0..subtotal) { "weighed subtotal must be within the paid subtotal" }
        // BigInteger: fee × subtotal overflows Long on the largest allowed orders; the result itself fits.
        val keptFee = if (subtotal == 0L) serviceFee else BigInteger.valueOf(serviceFee).multiply(BigInteger.valueOf(weighedSubtotal))
            .divide(BigInteger.valueOf(subtotal)).longValueExact()
        val refund = Math.addExact(subtotal - weighedSubtotal, serviceFee - keptFee)
        return Settlement(weighedSubtotal, keptFee, refund)
    }

    /** Weight is rounded up to whole kilograms, like real couriers do. */
    fun shippingFee(route: ShippingRoute, kg: BigDecimal): Long {
        val billableKg = kg.setScale(0, RoundingMode.CEILING).longValueExact()
        return Math.addExact(route.baseFee, Math.multiplyExact(route.perKgFee, billableKg))
    }
}

fun method(value: String): FulfilmentMethod =
    FulfilmentMethod.entries.firstOrNull { it.name == value.trim().uppercase() }
        ?: invalid("Cara transaksi harus SHIP atau MEETUP")
