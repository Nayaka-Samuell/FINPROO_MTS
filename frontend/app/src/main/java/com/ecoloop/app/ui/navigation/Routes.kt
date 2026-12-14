package com.ecoloop.app.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Eco
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.ui.graphics.vector.ImageVector

object Routes {
    const val HOME = "home"
    const val ORDERS = "orders"
    const val IMPACT = "impact"
    const val PROFILE = "profile"
    const val ADD_LISTING = "listing/new"

    const val DETAIL_ARG_ID = "id"
    const val DETAIL = "detail/{$DETAIL_ARG_ID}"
    fun detail(id: String) = "detail/$id"

    const val CART = "cart"
    const val BALANCE = "balance"

    const val ORDER_ARG_ID = "orderId"
    const val ORDER_DETAIL = "orders/{$ORDER_ARG_ID}"
    fun orderDetail(id: String) = "orders/$id"

    const val PAYMENT_ARG_ID = "checkoutId"
    const val PAYMENT = "payment/{$PAYMENT_ARG_ID}"
    fun payment(checkoutId: String) = "payment/$checkoutId"
    /** Checkout reads its lines from CheckoutRepository.draft, set by the cart or "Beli sekarang". */
    const val CHECKOUT = "checkout"
}

enum class TopLevelDestination(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    HOME(Routes.HOME, "Beranda", Icons.Filled.Home),
    ORDERS(Routes.ORDERS, "Pesanan", Icons.AutoMirrored.Filled.ReceiptLong),
    IMPACT(Routes.IMPACT, "Dampak", Icons.Filled.Eco),
    PROFILE(Routes.PROFILE, "Profil", Icons.Filled.Person),
}
