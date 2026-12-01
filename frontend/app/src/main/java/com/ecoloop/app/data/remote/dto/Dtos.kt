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

data class QuoteRequest(val listingId: String, val kg: BigDecimal, val method: String)

/** Server-computed price breakdown; amounts are whole Rupiah. */
data class QuoteDto(
    val listingId: String,
    val method: String,
    val kg: Double,
    val pricePerKg: Long,
    val subtotal: Long,
    val serviceFee: Long,
    val shippingFee: Long,
    val total: Long,
    val shippingRoute: String?,
    val sellerDistrict: String,
    val buyerDistrict: String,
)

data class OrderCreateRequest(
    val listingId: String,
    val kg: BigDecimal,
    val method: String,
    val shipAddress: String?,
)

data class OrderDto(
    val id: String,
    val listingId: String,
    val listingTitle: String,
    val categoryId: String,
    val categoryName: String,
    val buyerId: String,
    val buyerName: String,
    val sellerId: String,
    val sellerName: String,
    val method: String,
    val kg: Double,
    val pricePerKg: Long,
    val subtotal: Long,
    val serviceFee: Long,
    val shippingFee: Long,
    val total: Long,
    val shippingRoute: String?,
    val shipAddress: String?,
    val buyerDistrict: String,
    val sellerDistrict: String,
    val status: String,
    val paymentDeadline: String,
    val createdAt: String,
)

data class ReservationRequest(val listingId: String, val requestedKg: BigDecimal)

data class CompleteRequest(val handoverToken: String, val actualKg: BigDecimal)
