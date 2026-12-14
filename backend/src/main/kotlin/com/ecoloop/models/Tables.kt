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
object CartItems : UUIDTable("cart_items") {
    val buyerId = reference("buyer_id", Users)
    val listingId = reference("listing_id", Listings)
    val kg = decimal("kg", 10, 2)
    val createdAt = long("created_at")
    val updatedAt = long("updated_at")
}
object Checkouts : UUIDTable("checkouts") {
    val buyerId = reference("buyer_id", Users)
    val status = varchar("status", 20)
    val total = long("total")
    val shipAddress = varchar("ship_address", 300).nullable()
    val idempotencyKey = varchar("idempotency_key", 64)
    val paymentDeadline = long("payment_deadline")
    val paidAt = long("paid_at").nullable()
    val createdAt = long("created_at")
    val updatedAt = long("updated_at")
}
object Orders : UUIDTable("orders") {
    val checkoutId = reference("checkout_id", Checkouts)
    val buyerId = reference("buyer_id", Users)
    val sellerId = reference("seller_id", Users)
    val method = varchar("method", 10)
    val totalKg = decimal("total_kg", 10, 2)
    val subtotal = long("subtotal")
    val serviceFee = long("service_fee")
    val shippingFee = long("shipping_fee")
    val total = long("total")
    val shippingRoute = varchar("shipping_route", 20).nullable()
    val shipAddress = varchar("ship_address", 300).nullable()
    val buyerDistrict = varchar("buyer_district", 80)
    val sellerDistrict = varchar("seller_district", 80)
    val status = varchar("status", 20)
    val fundStatus = varchar("fund_status", 20)
    val confirmedAt = long("confirmed_at").nullable()
    val cancelReason = varchar("cancel_reason", 30).nullable()
    val deliveredAt = long("delivered_at").nullable()
    val completedAt = long("completed_at").nullable()
    val createdAt = long("created_at")
    val updatedAt = long("updated_at")
}
object Shipments : UUIDTable("shipments") {
    val orderId = reference("order_id", Orders).uniqueIndex()
    val trackingNo = varchar("tracking_no", 30)
    val stage = varchar("stage", 20)
    val shippedAt = long("shipped_at")
    val pickedUpAt = long("picked_up_at").nullable()
    val inTransitAt = long("in_transit_at").nullable()
    val arrivedAt = long("arrived_at").nullable()
    val nextStageAt = long("next_stage_at").nullable()
}
object Refunds : UUIDTable("refunds") {
    val orderId = reference("order_id", Orders)
    val amount = long("amount")
    val reason = varchar("reason", 30)
    val reference = varchar("reference", 40)
    val createdAt = long("created_at")
}
object OrderItems : UUIDTable("order_items") {
    val orderId = reference("order_id", Orders)
    val listingId = reference("listing_id", Listings)
    val title = varchar("title", 160)
    val kg = decimal("kg", 10, 2)
    val pricePerKg = long("price_per_kg")
    val subtotal = long("subtotal")
    val actualKg = decimal("actual_kg", 10, 2).nullable()
}
object Payments : UUIDTable("payments") {
    val checkoutId = reference("checkout_id", Checkouts)
    val attemptNo = integer("attempt_no")
    val method = varchar("method", 10)
    val amount = long("amount")
    val status = varchar("status", 10)
    val reference = varchar("reference", 40)
    val createdAt = long("created_at")
}
object LedgerEntries : UUIDTable("ledger_entries") {
    val orderId = reference("order_id", Orders)
    val account = varchar("account", 24)
    val userId = reference("user_id", Users).nullable()
    val amount = long("amount")
    val createdAt = long("created_at")
}
object OrderHandoverTokens : UUIDTable("order_handover_tokens") {
    val orderId = reference("order_id", Orders).uniqueIndex()
    val tokenHash = varchar("token_hash", 64)
    val expiresAt = long("expires_at")
    val usedAt = long("used_at").nullable()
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
