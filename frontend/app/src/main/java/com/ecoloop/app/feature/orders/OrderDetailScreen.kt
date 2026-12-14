package com.ecoloop.app.feature.orders

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ecoloop.app.data.remote.dto.OrderDto
import com.ecoloop.app.data.remote.dto.ShipmentDto
import com.ecoloop.app.feature.orders.scan.QrScannerDialog
import com.ecoloop.app.feature.checkout.shippingRouteLabel
import com.ecoloop.app.ui.UiState
import com.ecoloop.app.ui.components.CollectMessages
import com.ecoloop.app.ui.components.EcoPrimaryButton
import com.ecoloop.app.ui.components.EcoStatusBadge
import com.ecoloop.app.ui.components.ErrorPanel
import com.ecoloop.app.ui.components.PriceBreakdown
import com.ecoloop.app.ui.components.PriceLine
import com.ecoloop.app.ui.components.SkeletonLine
import com.ecoloop.app.ui.formatDateTime
import com.ecoloop.app.ui.formatKg
import com.ecoloop.app.ui.formatRupiah

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderDetailScreen(
    onBack: () -> Unit,
    onPay: (checkoutId: String) -> Unit,
    viewModel: OrderDetailViewModel = viewModel(factory = OrderDetailViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectMessages(viewModel.messages)
    val order = (state.order as? UiState.Success)?.data
    val actions = order?.let { availableActions(it, state.isBuyer) }.orEmpty()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Detail pesanan") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (order != null && actions.isNotEmpty()) {
                Surface(shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surface) {
                    Row(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        actions.forEach { action ->
                            val primary = action in PRIMARY_ACTIONS
                            if (primary) {
                                EcoPrimaryButton(
                                    text = actionLabel(action),
                                    onClick = { if (action == OrderAction.PAY) onPay(order.checkoutId) else viewModel.onAction(action) },
                                    loading = state.busy && action != OrderAction.PAY,
                                    enabled = !state.busy,
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                OutlinedButton(
                                    onClick = { viewModel.onAction(action) },
                                    enabled = !state.busy,
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                ) { Text(actionLabel(action)) }
                            }
                        }
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val result = state.order) {
                UiState.Loading -> Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SkeletonLine(0.6f, 24.dp); SkeletonLine(1f, 120.dp); SkeletonLine(1f, 160.dp)
                }
                is UiState.Error -> ErrorPanel(result.message, onRetry = viewModel::load, modifier = Modifier.padding(18.dp))
                is UiState.Success -> OrderContent(result.data, state.isBuyer)
            }
        }
    }

    state.pendingConfirmation?.let { action ->
        AlertDialog(
            onDismissRequest = viewModel::dismissConfirmation,
            title = { Text("${actionLabel(action)}?") },
            text = { Text(confirmationText(action)) },
            confirmButton = { TextButton(onClick = viewModel::confirmPending) { Text(actionLabel(action)) } },
            dismissButton = { TextButton(onClick = viewModel::dismissConfirmation) { Text("Kembali") } },
        )
    }
    state.qr?.let { OrderQrDialog(it, busy = state.busy, onRenew = viewModel::showQr, onDismiss = viewModel::dismissQr) }
    state.handoverDone?.let { HandoverDoneDialog(it, onDismiss = viewModel::dismissHandoverDone) }
    if (state.scanning) {
        QrScannerDialog(onTokenScanned = viewModel::onTokenScanned, onManualEntry = viewModel::openManualEntry, onDismiss = viewModel::dismissScan)
    }
    if (order != null) {
        state.handoverForm?.let { form ->
            HandoverFormDialog(
                order = order,
                form = form,
                onTokenChange = viewModel::onHandoverToken,
                onWeightChange = viewModel::onHandoverWeight,
                onSubmit = viewModel::submitHandover,
                onDismiss = viewModel::dismissHandoverForm,
            )
        }
    }
}

private fun actionLabel(action: OrderAction): String = when (action) {
    OrderAction.PAY -> "Bayar"
    OrderAction.CANCEL_CHECKOUT -> "Batalkan checkout"
    OrderAction.CANCEL_ORDER -> "Batalkan pesanan"
    OrderAction.CONFIRM -> "Konfirmasi"
    OrderAction.REJECT -> "Tolak"
    OrderAction.SHIP -> "Tandai dikirim"
    OrderAction.RECEIVE -> "Pesanan diterima"
    OrderAction.SHOW_QR -> "Tampilkan QR"
    OrderAction.HANDOVER -> "Scan QR pembeli"
}

private val PRIMARY_ACTIONS = setOf(OrderAction.PAY, OrderAction.CONFIRM, OrderAction.SHIP, OrderAction.RECEIVE, OrderAction.SHOW_QR, OrderAction.HANDOVER)

private fun confirmationText(action: OrderAction): String = when (action) {
    OrderAction.CANCEL_CHECKOUT -> "Semua pesanan dalam pembayaran yang sama ikut dibatalkan dan stoknya dikembalikan."
    OrderAction.CANCEL_ORDER -> "Pesanan dibatalkan, dana dikembalikan penuh ke pembeli (simulasi), dan stok dikembalikan."
    OrderAction.REJECT -> "Pesanan ditolak, dana dikembalikan penuh ke pembeli (simulasi), dan stok dikembalikan."
    OrderAction.SHIP -> "Barang diserahkan ke kurir simulasi. Setelah dikirim, pesanan tidak bisa dibatalkan."
    OrderAction.RECEIVE -> "Pastikan barang sudah kamu terima. Dana akan dicairkan ke penjual dan tidak bisa dibatalkan."
    else -> ""
}

@Composable
private fun OrderContent(order: OrderDto, isBuyer: Boolean) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (isBuyer) "Dari ${order.sellerName}" else "Untuk ${order.buyerName}",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            EcoStatusBadge(order.status)
        }
        Text(orderHint(order, isBuyer), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (order.status == "PENDING_PAYMENT") {
            Text("Batas bayar ${formatDateTime(order.paymentDeadline)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        if (order.refundedAmount > 0) {
            Text(
                "Dana ${formatRupiah(order.refundedAmount)} dikembalikan ke pembeli (simulasi).",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (order.fundStatus == "RELEASED") {
            Text(
                "Dana ${formatRupiah(releasedAmount(order))} sudah cair ke penjual.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Timeline(order)
        order.shipment?.let { TrackingCard(it) }
        InfoCard {
            Text(if (order.method == "SHIP") "Dikirim (kurir simulasi)" else "Ketemu langsung", style = MaterialTheme.typography.titleSmall)
            Text("Penjual di ${order.sellerDistrict} · pembeli di ${order.buyerDistrict}", style = MaterialTheme.typography.bodySmall)
            order.shipAddress?.let { Text("Alamat: $it", style = MaterialTheme.typography.bodyMedium) }
            order.items.filter { it.actualKg != null }.forEach { item ->
                Text("${item.title}: ditimbang ${formatKg(item.actualKg ?: item.kg)} dari ${formatKg(item.kg)}", style = MaterialTheme.typography.bodyMedium)
            }
        }
        InfoCard {
            PriceBreakdown(
                items = order.items.map { PriceLine("${it.title} (${formatKg(it.kg)} × ${formatRupiah(it.pricePerKg)})", it.subtotal) },
                shipping = PriceLine("Ongkir ${shippingRouteLabel(order.shippingRoute)} (${formatKg(order.totalKg)})", order.shippingFee)
                    .takeIf { order.method == "SHIP" },
                serviceFee = order.serviceFee,
                total = order.total,
            )
        }
        Text("Dibuat ${formatDateTime(order.createdAt)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 16.dp))
    }
}

@Composable
private fun Timeline(order: OrderDto) {
    val steps = timelineSteps(order.method)
    val current = currentStep(order)
    InfoCard {
        if (current < 0) {
            Text("Status: ${orderStatusLabel(order.status)}", style = MaterialTheme.typography.titleSmall)
        }
        steps.forEachIndexed { index, step ->
            val done = current >= 0 && index <= current
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                Box(
                    Modifier
                        .size(10.dp)
                        .background(if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape),
                )
                Text(
                    orderStatusLabel(step),
                    style = if (index == current) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                    color = if (done) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun TrackingCard(shipment: ShipmentDto) {
    val times = mapOf(
        "WAITING_PICKUP" to shipment.shippedAt,
        "PICKED_UP" to shipment.pickedUpAt,
        "IN_TRANSIT" to shipment.inTransitAt,
        "ARRIVED" to shipment.arrivedAt,
    )
    val current = COURIER_STAGES.indexOf(shipment.stage)
    InfoCard {
        Text("Pengiriman (kurir simulasi)", style = MaterialTheme.typography.titleSmall)
        Text("Resi ${shipment.trackingNo}", style = MaterialTheme.typography.bodyMedium)
        COURIER_STAGES.forEachIndexed { index, stage ->
            val done = index <= current
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                Box(
                    Modifier
                        .size(10.dp)
                        .background(if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape),
                )
                Text(
                    courierStageLabel(stage),
                    style = if (index == current) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                    color = if (done) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 12.dp).weight(1f),
                )
                times[stage]?.takeIf { done }?.let {
                    Text(formatDateTime(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun InfoCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}
