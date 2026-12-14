package com.ecoloop.app.feature.orders

import com.ecoloop.app.data.remote.dto.OrderDto

/** Indonesian label for an order status, shared by badges and the timeline. */
fun orderStatusLabel(status: String): String = when (status) {
    "PENDING_PAYMENT" -> "Menunggu pembayaran"
    "PAID" -> "Dibayar"
    "CONFIRMED" -> "Dikonfirmasi"
    "SHIPPED" -> "Dikirim"
    "DELIVERED" -> "Sampai"
    "COMPLETED" -> "Selesai"
    "CANCELLED" -> "Dibatalkan"
    "EXPIRED" -> "Kedaluwarsa"
    else -> status
}

/** What the viewer should do (or wait for) next. */
fun orderHint(order: OrderDto, isBuyer: Boolean): String = when (order.status) {
    "PENDING_PAYMENT" -> if (isBuyer) "Bayar sebelum batas waktu supaya stok tidak dilepas." else "Menunggu pembeli membayar."
    "PAID" -> if (isBuyer) "Menunggu penjual mengonfirmasi (maks. 24 jam)." else "Sudah dibayar. Konfirmasi atau tolak dalam 24 jam."
    "CONFIRMED" -> when {
        order.method == "SHIP" && isBuyer -> "Menunggu penjual mengirim barang (maks. 3 hari)."
        order.method == "SHIP" -> "Kirim barang dalam 3 hari dengan menekan \"Tandai dikirim\"."
        isBuyer -> "Atur waktu bertemu. Saat serah terima, tekan \"Tampilkan QR\" untuk dipindai penjual."
        else -> "Atur waktu bertemu (maks. 3 hari). Timbang barang, lalu pindai QR pembeli."
    }
    "SHIPPED" -> "Barang sedang diantar kurir simulasi."
    "DELIVERED" -> if (isBuyer) "Barang sampai. Tekan \"Pesanan diterima\" (otomatis selesai dalam 2 hari)." else "Barang sampai di pembeli. Dana cair setelah pembeli mengonfirmasi."
    "COMPLETED" -> if (isBuyer) "Transaksi selesai." else "Transaksi selesai. Dana sudah cair ke saldomu."
    "CANCELLED" -> cancelReasonLabel(order.cancelReason)
    "EXPIRED" -> "Batas bayar lewat; stok sudah dikembalikan."
    else -> ""
}

/** Happy-path steps for the order's method. */
fun timelineSteps(method: String): List<String> =
    if (method == "SHIP") {
        listOf("PENDING_PAYMENT", "PAID", "CONFIRMED", "SHIPPED", "DELIVERED", "COMPLETED")
    } else {
        listOf("PENDING_PAYMENT", "PAID", "CONFIRMED", "COMPLETED")
    }

/** Index of the current step in [timelineSteps], or -1 when the order left the happy path. */
fun currentStep(order: OrderDto): Int = timelineSteps(order.method).indexOf(order.status)

/** Short summary of an order's items: "Kain perca" or "Kain perca +2 lainnya". */
fun itemsSummary(order: OrderDto): String {
    val first = order.items.firstOrNull()?.title ?: "Pesanan"
    return if (order.items.size > 1) "$first +${order.items.size - 1} lainnya" else first
}

/** Why an order was cancelled, in buyer-friendly words. */
fun cancelReasonLabel(reason: String?): String = when (reason) {
    "BUYER_CANCELLED" -> "Dibatalkan oleh pembeli."
    "SELLER_REJECTED" -> "Ditolak oleh penjual."
    "SELLER_CANCELLED" -> "Dibatalkan oleh penjual."
    "CONFIRM_TIMEOUT" -> "Dibatalkan otomatis: penjual tidak mengonfirmasi dalam 24 jam."
    "FULFIL_TIMEOUT" -> "Dibatalkan otomatis: tidak dikirim atau diserahkan dalam 3 hari."
    else -> "Pesanan dibatalkan."
}

/** The actions the viewer can take on an order in its current state. */
enum class OrderAction { PAY, CANCEL_CHECKOUT, CANCEL_ORDER, CONFIRM, REJECT, SHIP, RECEIVE, SHOW_QR, HANDOVER }

fun availableActions(order: OrderDto, isBuyer: Boolean): List<OrderAction> = when (order.status) {
    "PENDING_PAYMENT" -> if (isBuyer) listOf(OrderAction.CANCEL_CHECKOUT, OrderAction.PAY) else emptyList()
    "PAID" -> if (isBuyer) listOf(OrderAction.CANCEL_ORDER) else listOf(OrderAction.REJECT, OrderAction.CONFIRM)
    "CONFIRMED" -> when {
        order.method == "SHIP" -> if (isBuyer) emptyList() else listOf(OrderAction.CANCEL_ORDER, OrderAction.SHIP)
        isBuyer -> listOf(OrderAction.SHOW_QR)
        else -> listOf(OrderAction.CANCEL_ORDER, OrderAction.HANDOVER)
    }
    "DELIVERED" -> if (isBuyer) listOf(OrderAction.RECEIVE) else emptyList()
    else -> emptyList()
}

/** Courier stages shown in the tracking card, in order. */
val COURIER_STAGES = listOf("WAITING_PICKUP", "PICKED_UP", "IN_TRANSIT", "ARRIVED")

fun courierStageLabel(stage: String): String = when (stage) {
    "WAITING_PICKUP" -> "Menunggu dijemput kurir"
    "PICKED_UP" -> "Dijemput kurir"
    "IN_TRANSIT" -> "Dalam perjalanan"
    "ARRIVED" -> "Sampai di pembeli"
    else -> stage
}
