package com.ecoloop.app.feature.checkout

import com.ecoloop.app.data.repository.DraftLine
import com.ecoloop.app.ui.WeightCheck
import com.ecoloop.app.ui.formatKg
import com.ecoloop.app.ui.validateWeight
import java.math.BigDecimal

const val MIN_ADDRESS_LENGTH = 10
const val MAX_ADDRESS_LENGTH = 300

/** How the buyer receives the material; [apiValue] matches the backend enum. */
enum class CheckoutMethod(val apiValue: String, val label: String) {
    SHIP("SHIP", "Kirim (kurir simulasi)"),
    MEETUP("MEETUP", "Ketemu langsung (scan QR + timbang)"),
}

/** Order weight: weight rules, at least the minimum order and at most the stock. */
fun validateCheckoutKg(raw: String, minOrderKg: Double, availableKg: Double): WeightCheck {
    val check = validateWeight(raw, maxKg = availableKg)
    val value = check.value ?: return check
    return if (value < BigDecimal.valueOf(minOrderKg)) WeightCheck(null, "Minimal order ${formatKg(minOrderKg)}") else check
}

/** Mirrors the backend rule for shipping addresses (10–300 characters). */
fun validateShipAddress(raw: String): String? {
    val trimmed = raw.trim()
    return when {
        trimmed.isEmpty() -> "Alamat pengiriman wajib diisi"
        trimmed.length < MIN_ADDRESS_LENGTH -> "Alamat minimal $MIN_ADDRESS_LENGTH karakter"
        trimmed.length > MAX_ADDRESS_LENGTH -> "Alamat maksimal $MAX_ADDRESS_LENGTH karakter"
        else -> null
    }
}

/** Human label for the simulated courier zone returned by the server. */
fun shippingRouteLabel(route: String?): String = when (route) {
    "SAME_DISTRICT" -> "dalam kota"
    "SAME_REGION" -> "antar kota"
    "CROSS_REGION" -> "Jakarta ↔ Bandung"
    else -> "simulasi"
}

/** Lines of one seller in a checkout and the methods every one of them accepts. */
data class SellerDraft(
    val sellerId: String,
    val sellerName: String,
    val lines: List<DraftLine>,
    val allowed: Set<CheckoutMethod>,
)

/** Methods accepted by every line (the intersection); empty means the seller group cannot be checked out. */
fun allowedMethods(lines: List<DraftLine>): Set<CheckoutMethod> =
    CheckoutMethod.entries.filter { method ->
        lines.all { if (method == CheckoutMethod.SHIP) it.allowShip else it.allowMeetup }
    }.toSet()

/** Groups lines per seller in first-seen order. */
fun groupBySeller(lines: List<DraftLine>): List<SellerDraft> =
    lines.groupBy { it.sellerId }.map { (sellerId, sellerLines) ->
        SellerDraft(sellerId, sellerLines.first().sellerName, sellerLines, allowedMethods(sellerLines))
    }

/** Shipping is preferred when allowed; null when no method fits every line. */
fun defaultMethod(allowed: Set<CheckoutMethod>): CheckoutMethod? = when {
    CheckoutMethod.SHIP in allowed -> CheckoutMethod.SHIP
    CheckoutMethod.MEETUP in allowed -> CheckoutMethod.MEETUP
    else -> null
}
