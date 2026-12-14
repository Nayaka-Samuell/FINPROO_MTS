package com.ecoloop.app.data.remote.dto

import java.math.BigDecimal

/** Envelope sukses dari backend: `{"data": ...}`. */
data class DataResponse<T>(val data: T)

data class User(
    val id: String,
    val name: String,
    val email: String,
    val city: String,
    val district: String,
)

data class CategoryDto(
    val id: String,
    val name: String,
    val unit: String,
)

data class ListingDto(
    val id: String,
    val supplierId: String,
    val categoryId: String,
    val categoryName: String?,
    val supplierName: String?,
    val title: String,
    val description: String,
    val totalKg: Double,
    val availableKg: Double,
    val district: String,
    val status: String,
    val photos: List<String>?,
    /** Price in whole Rupiah per kg. */
    val pricePerKg: Long,
    val minOrderKg: Double,
    val allowShip: Boolean,
    val allowMeetup: Boolean,
) {
    /** URL foto pertama bila penyedia mengunggahnya; null berarti tampilkan ilustrasi kategori. */
    val coverPhoto: String? get() = photos?.firstOrNull { it.isNotBlank() }
}

data class ListingPage(
    val items: List<ListingDto>,
    val page: Int,
    val limit: Int,
    val total: Long,
)

data class ReservationDto(
    val id: String,
    val listingId: String,
    val receiverId: String,
    val supplierId: String,
    val requestedKg: Double,
    val reservedKg: Double,
    val status: String,
    val createdAt: String,
    val updatedAt: String,
    val transferId: String?,
    val listingTitle: String?,
    val categoryName: String?,
    val listingDistrict: String?,
    val supplierName: String?,
    val receiverName: String?,
    val actualKg: Double?,
    val completedAt: String?,
)

data class TokenDto(val token: String, val expiresAt: String)

/** Seller closes a meetup order with the buyer's QR token and the weighed kg of every item. */
data class HandoverRequest(val token: String, val items: List<HandoverItem>)

data class HandoverItem(val itemId: String, val actualKg: BigDecimal)

data class TransferDto(
    val id: String,
    val reservationId: String,
    val actualKg: Double,
    val completedAt: String,
)

data class ImpactDto(
    val totalKg: Double,
    val transferCount: Long,
    val suppliedKg: Double,
    val receivedKg: Double,
)

data class AuthResponse(val token: String, val user: User)

// ---- Request bodies (berat dikirim sebagai BigDecimal agar presisi 2 desimal terjaga) ----

data class LoginRequest(val email: String, val password: String)

/** The server derives the city from [district]. */
data class RegisterRequest(
    val name: String,
    val email: String,
    val password: String,
    val district: String,
)

data class ListingCreateRequest(
    val categoryId: String,
    val title: String,
    val description: String,
    val totalKg: BigDecimal,
    val district: String,
    val pricePerKg: Long,
    val minOrderKg: BigDecimal,
    val allowShip: Boolean,
    val allowMeetup: Boolean,
    val photos: List<String>,
)

// ---- Cart & checkout (amounts are whole Rupiah) ----

data class CartItemPut(val kg: BigDecimal)

data class CartItemDto(
    val listingId: String,
    val title: String,
    val categoryId: String,
    val categoryName: String,
    val kg: Double,
    val pricePerKg: Long,
    val subtotal: Long,
    val availableKg: Double,
    val minOrderKg: Double,
    val allowShip: Boolean,
    val allowMeetup: Boolean,
    /** INSUFFICIENT_STOCK, BELOW_MIN_ORDER or LISTING_INACTIVE; null when it can be checked out. */
    val problem: String?,
)

data class CartSellerDto(val sellerId: String, val sellerName: String, val sellerDistrict: String, val items: List<CartItemDto>)

data class CartDto(val sellers: List<CartSellerDto>, val itemCount: Int)

data class CheckoutLine(val listingId: String, val kg: BigDecimal)

/** [methods] maps sellerId to SHIP or MEETUP. */
data class CheckoutRequest(val items: List<CheckoutLine>, val methods: Map<String, String>, val shipAddress: String? = null)

data class QuoteItemDto(val listingId: String, val title: String, val kg: Double, val pricePerKg: Long, val subtotal: Long)

data class OrderQuoteDto(
    val sellerId: String,
    val sellerName: String,
    val sellerDistrict: String,
    val method: String,
    val items: List<QuoteItemDto>,
    val totalKg: Double,
    val subtotal: Long,
    val serviceFee: Long,
    val shippingFee: Long,
    val total: Long,
    val shippingRoute: String?,
)

data class CheckoutQuoteDto(val orders: List<OrderQuoteDto>, val buyerDistrict: String, val total: Long)

data class OrderItemDto(
    val id: String,
    val listingId: String,
    val title: String,
    val kg: Double,
    val pricePerKg: Long,
    val subtotal: Long,
    val actualKg: Double?,
)

data class OrderDto(
    val id: String,
    val checkoutId: String,
    val buyerId: String,
    val buyerName: String,
    val sellerId: String,
    val sellerName: String,
    val method: String,
    val items: List<OrderItemDto>,
    val totalKg: Double,
    val subtotal: Long,
    val serviceFee: Long,
    val shippingFee: Long,
    val total: Long,
    val shippingRoute: String?,
    val shipAddress: String?,
    val buyerDistrict: String,
    val sellerDistrict: String,
    val status: String,
    val fundStatus: String,
    val paymentDeadline: String,
    val createdAt: String,
    val confirmedAt: String? = null,
    /** BUYER_CANCELLED, SELLER_REJECTED, SELLER_CANCELLED, CONFIRM_TIMEOUT or FULFIL_TIMEOUT. */
    val cancelReason: String? = null,
    /** Simulated refund for this order; 0 when nothing was refunded. */
    val refundedAmount: Long = 0,
    val deliveredAt: String? = null,
    val completedAt: String? = null,
    /** Simulated courier tracking; null until the seller ships. */
    val shipment: ShipmentDto? = null,
)

data class ShipmentDto(
    val trackingNo: String,
    /** WAITING_PICKUP, PICKED_UP, IN_TRANSIT or ARRIVED. */
    val stage: String,
    val shippedAt: String,
    val pickedUpAt: String?,
    val inTransitAt: String?,
    val arrivedAt: String?,
)

data class CheckoutDto(
    val id: String,
    val status: String,
    val total: Long,
    val shipAddress: String?,
    val paymentDeadline: String,
    val paidAt: String?,
    val createdAt: String,
    val orders: List<OrderDto>,
)

/** [simulateOutcome] is SUCCESS or FAILED; the amount always comes from the server. */
data class PayRequest(val method: String, val simulateOutcome: String)

data class PaymentDto(val reference: String, val method: String, val status: String, val amount: Long, val createdAt: String)

data class PayResultDto(val checkout: CheckoutDto, val payment: PaymentDto?)

data class ReservationRequest(val listingId: String, val requestedKg: BigDecimal)

data class CompleteRequest(val handoverToken: String, val actualKg: BigDecimal)
