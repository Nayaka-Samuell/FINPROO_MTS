@file:UseSerializers(DecimalSerializer::class)
package com.ecoloop.dtos

import java.math.BigDecimal
import kotlinx.serialization.*
import kotlinx.serialization.descriptors.*
import kotlinx.serialization.encoding.*
import kotlinx.serialization.json.*

object DecimalSerializer : KSerializer<BigDecimal> {
    override val descriptor = PrimitiveSerialDescriptor("Decimal", PrimitiveKind.DOUBLE)
    @OptIn(ExperimentalSerializationApi::class)
    override fun serialize(encoder: Encoder, value: BigDecimal) {
        (encoder as JsonEncoder).encodeJsonElement(JsonUnquotedLiteral(value.toPlainString()))
    }
    override fun deserialize(decoder: Decoder): BigDecimal {
        val value = (decoder as JsonDecoder).decodeJsonElement() as? JsonPrimitive
            ?: throw SerializationException("Berat harus berupa angka")
        return value.content.toBigDecimalOrNull() ?: throw SerializationException("Berat tidak valid")
    }
}
@Serializable data class DataResponse<T>(val data: T)
@Serializable data class ErrorResponse(val error: ErrorBody)
@Serializable data class ErrorBody(val code: String, val message: String)
/** [city] is accepted for older clients but ignored; the server derives it from [district]. */
@Serializable data class RegisterRequest(val name: String, val email: String, val password: String, val district: String, val city: String = "")
@Serializable data class LoginRequest(val email: String, val password: String)
@Serializable data class ProfilePatch(val name: String? = null, val city: String? = null, val district: String? = null)
@Serializable data class UserDto(val id: String, val name: String, val email: String, val city: String, val district: String, val createdAt: String)
@Serializable data class AuthDto(val token: String, val user: UserDto, val expiresIn: Long = 86400)
@Serializable data class CategoryDto(val id: String, val name: String, val unit: String)
@Serializable data class ListingCreate(
    val categoryId: String,
    val title: String,
    val description: String,
    val totalKg: BigDecimal,
    val district: String,
    val pricePerKg: Long,
    val minOrderKg: BigDecimal,
    val allowShip: Boolean = true,
    val allowMeetup: Boolean = true,
    val photos: List<String> = emptyList()
)
@Serializable data class ListingPatch(
    val categoryId: String? = null,
    val title: String? = null,
    val description: String? = null,
    val totalKg: BigDecimal? = null,
    val district: String? = null,
    val status: String? = null,
    val photos: List<String>? = null,
    val pricePerKg: Long? = null,
    val minOrderKg: BigDecimal? = null,
    val allowShip: Boolean? = null,
    val allowMeetup: Boolean? = null
)
@Serializable data class ListingDto(
    val id: String,
    val supplierId: String,
    val categoryId: String,
    val title: String,
    val description: String,
    val totalKg: BigDecimal,
    val availableKg: BigDecimal,
    val district: String,
    val status: String,
    val photos: List<String>,
    val pricePerKg: Long,
    val minOrderKg: BigDecimal,
    val allowShip: Boolean,
    val allowMeetup: Boolean,
    val createdAt: String,
    val categoryName: String = "Kategori",
    val supplierName: String = "Penyedia"
)
@Serializable data class ListingPage(val items: List<ListingDto>, val page: Int, val limit: Int, val total: Long)
@Serializable data class CartItemPut(val kg: BigDecimal)
@Serializable data class CartItemDto(
    val listingId: String,
    val title: String,
    val categoryId: String,
    val categoryName: String,
    val kg: BigDecimal,
    val pricePerKg: Long,
    val subtotal: Long,
    val availableKg: BigDecimal,
    val minOrderKg: BigDecimal,
    val allowShip: Boolean,
    val allowMeetup: Boolean,
    /** INSUFFICIENT_STOCK, BELOW_MIN_ORDER or LISTING_INACTIVE; null when the item can be checked out. */
    val problem: String?
)
@Serializable data class CartSellerDto(val sellerId: String, val sellerName: String, val sellerDistrict: String, val items: List<CartItemDto>)
@Serializable data class CartDto(val sellers: List<CartSellerDto>, val itemCount: Int)

@Serializable data class CheckoutLine(val listingId: String, val kg: BigDecimal)
/** [methods] maps sellerId to SHIP or MEETUP. */
@Serializable data class CheckoutRequest(val items: List<CheckoutLine>, val methods: Map<String, String>, val shipAddress: String? = null)
@Serializable data class QuoteItemDto(val listingId: String, val title: String, val kg: BigDecimal, val pricePerKg: Long, val subtotal: Long)
@Serializable data class OrderQuoteDto(
    val sellerId: String,
    val sellerName: String,
    val sellerDistrict: String,
    val method: String,
    val items: List<QuoteItemDto>,
    val totalKg: BigDecimal,
    val subtotal: Long,
    val serviceFee: Long,
    val shippingFee: Long,
    val total: Long,
    /** SAME_DISTRICT, SAME_REGION or CROSS_REGION; null for meetups. */
    val shippingRoute: String?
)
@Serializable data class CheckoutQuoteDto(val orders: List<OrderQuoteDto>, val buyerDistrict: String, val total: Long)

@Serializable data class OrderItemDto(
    val id: String,
    val listingId: String,
    val title: String,
    val kg: BigDecimal,
    val pricePerKg: Long,
    val subtotal: Long,
    val actualKg: BigDecimal?
)
@Serializable data class OrderDto(
    val id: String,
    val checkoutId: String,
    val buyerId: String,
    val buyerName: String,
    val sellerId: String,
    val sellerName: String,
    val method: String,
    val items: List<OrderItemDto>,
    val totalKg: BigDecimal,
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
    /** Total simulated refund for this order, 0 when nothing was refunded. */
    val refundedAmount: Long = 0,
    val deliveredAt: String? = null,
    val completedAt: String? = null,
    /** Simulated courier tracking; null until the seller ships. */
    val shipment: ShipmentDto? = null
)
@Serializable data class ShipmentDto(
    val trackingNo: String,
    /** WAITING_PICKUP, PICKED_UP, IN_TRANSIT or ARRIVED. */
    val stage: String,
    val shippedAt: String,
    val pickedUpAt: String?,
    val inTransitAt: String?,
    val arrivedAt: String?
)
@Serializable data class CheckoutDto(
    val id: String,
    val status: String,
    val total: Long,
    val shipAddress: String?,
    val paymentDeadline: String,
    val paidAt: String?,
    val createdAt: String,
    val orders: List<OrderDto>
)
/** [simulateOutcome] is SUCCESS or FAILED; the amount always comes from the server. */
@Serializable data class PayRequest(val method: String, val simulateOutcome: String)
@Serializable data class PaymentDto(val reference: String, val method: String, val status: String, val amount: Long, val createdAt: String)
@Serializable data class PayResultDto(val checkout: CheckoutDto, val payment: PaymentDto?)
@Serializable data class ReservationCreate(val listingId: String, val requestedKg: BigDecimal)
@Serializable data class ReservationDto(
    val id: String,
    val listingId: String,
    val receiverId: String,
    val supplierId: String,
    val requestedKg: BigDecimal,
    val reservedKg: BigDecimal,
    val status: String,
    val createdAt: String,
    val updatedAt: String,
    val transferId: String? = null,
    val listingTitle: String = "Material",
    val categoryName: String = "Kategori",
    val listingDistrict: String = "Jakarta",
    val supplierName: String = "Penyedia",
    val receiverName: String = "Penerima",
    val actualKg: BigDecimal? = null,
    val completedAt: String? = null
)
@Serializable data class TokenDto(val token: String, val expiresAt: String)
/** Seller closes a MEETUP order: the buyer's QR token plus the weighed kg of every order item. */
@Serializable data class HandoverRequest(val token: String, val items: List<HandoverItem>)
@Serializable data class HandoverItem(val itemId: String, val actualKg: BigDecimal)
@Serializable data class CompleteRequest(val handoverToken: String, val actualKg: BigDecimal)
@Serializable data class TransferDto(val id: String, val reservationId: String, val actualKg: BigDecimal, val completedAt: String, val status: String = "COMPLETED")
@Serializable data class ImpactDto(val totalKg: BigDecimal, val transferCount: Long, val suppliedKg: BigDecimal, val receivedKg: BigDecimal)
@Serializable data class FeedbackRequest(val status: String)
@Serializable data class FeedbackDto(val id: String, val transferId: String, val status: String, val reportedAt: String)
