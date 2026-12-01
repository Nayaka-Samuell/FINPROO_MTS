package com.ecoloop.services

import com.ecoloop.dtos.ListingDto
import com.ecoloop.dtos.QuoteDto
import com.ecoloop.dtos.QuoteRequest
import com.ecoloop.dtos.UserDto
import com.ecoloop.repositories.EcoRepository
import io.ktor.http.HttpStatusCode
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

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

    /** Weight is rounded up to whole kilograms, like real couriers do. */
    fun shippingFee(route: ShippingRoute, kg: BigDecimal): Long {
        val billableKg = kg.setScale(0, RoundingMode.CEILING).longValueExact()
        return Math.addExact(route.baseFee, Math.multiplyExact(route.perKgFee, billableKg))
    }
}

fun method(value: String): FulfilmentMethod =
    FulfilmentMethod.entries.firstOrNull { it.name == value.trim().uppercase() }
        ?: invalid("Cara transaksi harus SHIP atau MEETUP")

/**
 * Validates a prospective order against the listing and prices it. Shared by quotes and
 * checkout so the buyer is charged exactly what the quote showed.
 */
fun priceOrder(buyer: UserDto, listing: ListingDto, kg: BigDecimal, method: FulfilmentMethod): QuoteDto {
    if (listing.supplierId == buyer.id) conflict("SELF_PURCHASE", "Anda tidak dapat membeli listing sendiri")
    if (listing.status != "ACTIVE") conflict("LISTING_INACTIVE", "Listing tidak aktif")
    val allowed = when (method) {
        FulfilmentMethod.SHIP -> listing.allowShip
        FulfilmentMethod.MEETUP -> listing.allowMeetup
    }
    if (!allowed) throw ApiException(HttpStatusCode.BadRequest, "METHOD_NOT_ALLOWED_FOR_LISTING", "Penjual tidak menerima cara transaksi ini")
    if (kg < listing.minOrderKg) {
        throw ApiException(HttpStatusCode.BadRequest, "BELOW_MIN_ORDER", "Minimal order ${listing.minOrderKg.toPlainString()} kg")
    }
    if (kg > listing.availableKg) conflict("INSUFFICIENT_STOCK", "Stok tidak cukup")

    val subtotal = Pricing.subtotal(listing.pricePerKg, kg)
    val serviceFee = Pricing.serviceFee(subtotal)
    val route = if (method == FulfilmentMethod.SHIP) Pricing.route(listing.district, buyer.district) else null
    val shippingFee = route?.let { Pricing.shippingFee(it, kg) } ?: 0L
    return QuoteDto(
        listingId = listing.id, method = method.name, kg = kg, pricePerKg = listing.pricePerKg,
        subtotal = subtotal, serviceFee = serviceFee, shippingFee = shippingFee,
        total = Math.addExact(Math.addExact(subtotal, serviceFee), shippingFee),
        shippingRoute = route?.name, sellerDistrict = listing.district, buyerDistrict = buyer.district,
    )
}

class PricingService(private val repository: EcoRepository) {
    /** Read-only price breakdown for a prospective order; does not touch stock. */
    suspend fun quote(user: UUID, request: QuoteRequest): QuoteDto {
        val listingId = uuid(request.listingId)
        val kg = weight(request.kg)
        val method = method(request.method)
        return repository.transaction {
            val buyer = user(user)?.profile ?: missing("Pengguna")
            priceOrder(buyer, listing(listingId) ?: missing("Listing"), kg, method)
        }
    }
}
