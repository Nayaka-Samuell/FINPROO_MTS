package com.ecoloop.models

import org.jetbrains.exposed.dao.id.UUIDTable

object Users : UUIDTable("users") {
    val name = varchar("name", 120)
    val email = varchar("email", 254).uniqueIndex()
    val passwordHash = varchar("password_hash", 100)
    val city = varchar("city", 80)
    val district = varchar("district", 80)
    val createdAt = long("created_at")
}
object Categories : UUIDTable("categories") {
    val name = varchar("name", 100)
    val unit = varchar("unit", 10)
}
object Listings : UUIDTable("listings") {
    val supplierId = reference("supplier_id", Users)
    val categoryId = reference("category_id", Categories)
    val title = varchar("title", 160)
    val description = varchar("description", 5000)
    val totalKg = decimal("total_kg", 10, 2)
    val availableKg = decimal("available_kg", 10, 2)
    val district = varchar("district", 80)
    val status = varchar("status", 20)
    val pricePerKg = long("price_per_kg")
    val minOrderKg = decimal("min_order_kg", 10, 2)
    val allowShip = bool("allow_ship")
    val allowMeetup = bool("allow_meetup")
    val createdAt = long("created_at")
}
object ListingPhotos : UUIDTable("listing_photos") {
    val listingId = reference("listing_id", Listings)
    val imageUrl = varchar("image_url", 2048)
    val sortOrder = integer("sort_order")
}
object Reservations : UUIDTable("reservations") {
    val listingId = reference("listing_id", Listings)
    val receiverId = reference("receiver_id", Users)
    val requestedKg = decimal("requested_kg", 10, 2)
    val reservedKg = decimal("reserved_kg", 10, 2)
    val status = varchar("status", 20)
    val createdAt = long("created_at")
    val updatedAt = long("updated_at")
}
object Orders : UUIDTable("orders") {
    val listingId = reference("listing_id", Listings)
    val buyerId = reference("buyer_id", Users)
    val sellerId = reference("seller_id", Users)
    val method = varchar("method", 10)
    val kg = decimal("kg", 10, 2)
    val pricePerKg = long("price_per_kg")
    val subtotal = long("subtotal")
    val serviceFee = long("service_fee")
    val shippingFee = long("shipping_fee")
    val total = long("total")
    val shippingRoute = varchar("shipping_route", 20).nullable()
    val shipAddress = varchar("ship_address", 300).nullable()
    val buyerDistrict = varchar("buyer_district", 80)
    val sellerDistrict = varchar("seller_district", 80)
    val status = varchar("status", 20)
    val idempotencyKey = varchar("idempotency_key", 64)
    val paymentDeadline = long("payment_deadline")
    val createdAt = long("created_at")
    val updatedAt = long("updated_at")
}
object HandoverTokens : UUIDTable("handover_tokens") {
    val reservationId = reference("reservation_id", Reservations).uniqueIndex()
    val tokenHash = varchar("token_hash", 64)
    val expiresAt = long("expires_at")
    val usedAt = long("used_at").nullable()
}
object Transfers : UUIDTable("transfers") {
    val reservationId = reference("reservation_id", Reservations).uniqueIndex()
    val actualKg = decimal("actual_kg", 10, 2)
    val completedAt = long("completed_at")
}
object ReuseFeedback : UUIDTable("reuse_feedback") {
    val transferId = reference("transfer_id", Transfers).uniqueIndex()
    val status = varchar("status", 20)
    val reportedAt = long("reported_at")
}
