package com.ecoloop.services

import com.ecoloop.dtos.CheckoutQuoteDto
import com.ecoloop.dtos.ListingDto
import com.ecoloop.dtos.OrderQuoteDto
import com.ecoloop.dtos.QuoteItemDto
import com.ecoloop.dtos.UserDto
import io.ktor.http.HttpStatusCode
import java.math.BigDecimal

const val MAX_CART_ITEMS = 20

/** One listing and the kg the buyer wants from it. */
data class CheckoutLineInput(val listing: ListingDto, val kg: BigDecimal)

fun FulfilmentMethod.allowedBy(listing: ListingDto): Boolean = when (this) {
    FulfilmentMethod.SHIP -> listing.allowShip
    FulfilmentMethod.MEETUP -> listing.allowMeetup
}

/**
 * Validates a set of lines and prices them as one order per seller. Shared by the quote and the
 * checkout so the buyer pays exactly what the quote showed. All amounts are whole Rupiah.
 */
fun priceCheckout(buyer: UserDto, lines: List<CheckoutLineInput>, methods: Map<String, FulfilmentMethod>): CheckoutQuoteDto {
    if (lines.isEmpty()) invalid("Pilih minimal satu barang")
    if (lines.size > MAX_CART_ITEMS) invalid("Maksimal $MAX_CART_ITEMS barang per checkout")
    if (lines.map { it.listing.id }.toSet().size != lines.size) invalid("Barang yang sama tidak boleh muncul dua kali")
    lines.forEach { (listing, kg) ->
        if (listing.supplierId == buyer.id) conflict("SELF_PURCHASE", "Anda tidak dapat membeli listing sendiri")
        if (listing.status != "ACTIVE") conflict("LISTING_INACTIVE", "Listing tidak aktif: ${listing.title}")
        if (kg < listing.minOrderKg) {
            throw ApiException(HttpStatusCode.BadRequest, "BELOW_MIN_ORDER", "Minimal order ${listing.minOrderKg.toPlainString()} kg untuk ${listing.title}")
        }
    }
    val shortages = lines.filter { it.kg > it.listing.availableKg }
    if (shortages.isNotEmpty()) conflict("INSUFFICIENT_STOCK", "Stok tidak cukup: ${shortages.joinToString { it.listing.title }}")

    val bySeller = lines.groupBy { it.listing.supplierId }
    if (!bySeller.keys.containsAll(methods.keys)) invalid("Cara transaksi dikirim untuk penjual yang tidak ada di checkout")
    val orders = bySeller.entries
        .sortedWith(compareBy({ it.value.first().listing.supplierName }, { it.key }))
        .map { (sellerId, sellerLines) -> priceSellerOrder(buyer, sellerId, sellerLines, methods[sellerId]) }
    return CheckoutQuoteDto(orders, buyer.district, orders.fold(0L) { sum, order -> Math.addExact(sum, order.total) })
}

private fun priceSellerOrder(buyer: UserDto, sellerId: String, lines: List<CheckoutLineInput>, method: FulfilmentMethod?): OrderQuoteDto {
    val sellerName = lines.first().listing.supplierName
    method ?: invalid("Pilih cara transaksi untuk penjual $sellerName")
    if (!lines.all { method.allowedBy(it.listing) }) {
        throw ApiException(
            HttpStatusCode.BadRequest, "METHOD_NOT_ALLOWED_FOR_LISTING",
            "$sellerName: tidak semua barang menerima cara ini. Keluarkan salah satu barang.",
        )
    }
    val items = lines.map { (listing, kg) ->
        QuoteItemDto(listing.id, listing.title, kg, listing.pricePerKg, Pricing.subtotal(listing.pricePerKg, kg))
    }
    val subtotal = items.fold(0L) { sum, item -> Math.addExact(sum, item.subtotal) }
    val totalKg = lines.fold(BigDecimal.ZERO) { sum, line -> sum + line.kg }
    val serviceFee = Pricing.serviceFee(subtotal)
    // Listings of one seller may sit in different districts; bill the farthest route.
    val route = if (method == FulfilmentMethod.SHIP) lines.maxOf { Pricing.route(it.listing.district, buyer.district) } else null
    val shippingFee = route?.let { Pricing.shippingFee(it, totalKg) } ?: 0L
    return OrderQuoteDto(
        sellerId = sellerId, sellerName = sellerName, sellerDistrict = lines.first().listing.district,
        method = method.name, items = items, totalKg = totalKg, subtotal = subtotal, serviceFee = serviceFee,
        shippingFee = shippingFee, total = Math.addExact(Math.addExact(subtotal, serviceFee), shippingFee),
        shippingRoute = route?.name,
    )
}
