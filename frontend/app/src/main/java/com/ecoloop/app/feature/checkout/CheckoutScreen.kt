package com.ecoloop.app.feature.checkout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ecoloop.app.data.remote.dto.CheckoutDto
import com.ecoloop.app.data.remote.dto.OrderQuoteDto
import com.ecoloop.app.ui.UiState
import com.ecoloop.app.ui.components.CollectMessages
import com.ecoloop.app.ui.components.EcoEmptyState
import com.ecoloop.app.ui.components.EcoField
import com.ecoloop.app.ui.components.EcoPrimaryButton
import com.ecoloop.app.ui.components.ErrorPanel
import com.ecoloop.app.ui.components.PriceBreakdown
import com.ecoloop.app.ui.components.PriceLine
import com.ecoloop.app.ui.components.PriceRow
import com.ecoloop.app.ui.components.SkeletonLine
import com.ecoloop.app.ui.formatDateTime
import com.ecoloop.app.ui.formatKg
import com.ecoloop.app.ui.formatRupiah

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckoutScreen(
    onBack: () -> Unit,
    onPayNow: (checkoutId: String) -> Unit,
    onLater: () -> Unit,
    viewModel: CheckoutViewModel = viewModel(factory = CheckoutViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectMessages(viewModel.messages)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Checkout") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (!state.isEmpty) {
                Surface(shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                        val total = (state.quote as? UiState.Success)?.data?.total
                        EcoPrimaryButton(
                            text = if (total != null) "Buat pesanan · ${formatRupiah(total)}" else "Buat pesanan",
                            onClick = viewModel::submit,
                            loading = state.submitting,
                            enabled = state.canSubmit,
                        )
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (state.isEmpty) {
                EcoEmptyState(
                    title = "Belum ada barang",
                    message = "Pilih barang dari keranjang atau tekan \"Beli sekarang\" di halaman material.",
                    actionText = "Kembali",
                    onAction = onBack,
                )
            } else {
                CheckoutForm(state, viewModel)
            }
        }
    }

    state.placed?.let { PlacedDialog(it, onPayNow = { onPayNow(it.id) }, onLater = onLater) }
}

@Composable
private fun CheckoutForm(state: CheckoutUiState, viewModel: CheckoutViewModel) {
    val quote = (state.quote as? UiState.Success)?.data
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        state.sellers.forEach { seller ->
            SellerCard(
                seller = seller,
                method = state.methods[seller.sellerId],
                order = quote?.orders?.firstOrNull { it.sellerId == seller.sellerId },
                onMethodChange = { viewModel.onMethodChange(seller.sellerId, it) },
            )
        }
        if (state.needsAddress) {
            EcoField(
                value = state.address,
                onValueChange = viewModel::onAddressChange,
                label = "Alamat pengiriman",
                leadingIcon = Icons.Filled.Home,
                singleLine = false,
                minLines = 2,
                imeAction = ImeAction.Default,
                error = state.addressError.takeIf { state.showErrors || state.address.isNotEmpty() },
                supportingText = "Dipakai untuk semua pesanan yang dikirim; hanya terlihat oleh penjualnya",
            )
        }
        when (val result = state.quote) {
            UiState.Loading -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { SkeletonLine(0.5f); SkeletonLine(1f) }
            is UiState.Error -> ErrorPanel(result.message, onRetry = viewModel::retryQuote)
            is UiState.Success -> PriceRow("Total semua pesanan", result.data.total, MaterialTheme.typography.titleMedium)
            null -> Unit
        }
        Text(
            "Satu pembayaran (simulasi) untuk semua pesanan. Stok ditahan 30 menit setelah pesanan dibuat.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 16.dp),
        )
    }
}

@Composable
private fun SellerCard(seller: SellerDraft, method: CheckoutMethod?, order: OrderQuoteDto?, onMethodChange: (CheckoutMethod) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(seller.sellerName, style = MaterialTheme.typography.titleMedium)
            seller.lines.forEach { line ->
                Text("${line.title} · ${formatKg(line.kg.toDouble())}", style = MaterialTheme.typography.bodyMedium)
            }
            if (seller.allowed.isEmpty()) {
                Text(
                    "Barang dari penjual ini tidak punya cara transaksi yang sama. Keluarkan salah satu barang dari keranjang.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else {
                MethodOptions(seller.allowed, method, onMethodChange)
            }
            if (order != null) {
                PriceBreakdown(
                    items = order.items.map { PriceLine("${it.title} (${formatKg(it.kg)} × ${formatRupiah(it.pricePerKg)})", it.subtotal) },
                    shipping = PriceLine("Ongkir ${shippingRouteLabel(order.shippingRoute)} (${formatKg(order.totalKg)})", order.shippingFee)
                        .takeIf { order.method == CheckoutMethod.SHIP.apiValue },
                    serviceFee = order.serviceFee,
                    total = order.total,
                    totalLabel = "Total penjual ini",
                )
            }
        }
    }
}

@Composable
private fun MethodOptions(allowed: Set<CheckoutMethod>, selected: CheckoutMethod?, onSelect: (CheckoutMethod) -> Unit) {
    Column(Modifier.selectableGroup()) {
        CheckoutMethod.entries.forEach { method ->
            val enabled = method in allowed
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(selected = method == selected, enabled = enabled, role = Role.RadioButton, onClick = { onSelect(method) }),
            ) {
                RadioButton(selected = method == selected, onClick = null, enabled = enabled)
                Text(
                    if (enabled) method.label else "${method.label} · tidak tersedia",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun PlacedDialog(checkout: CheckoutDto, onPayNow: () -> Unit, onLater: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Pesanan dibuat") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${checkout.orders.size} pesanan · total ${formatRupiah(checkout.total)}", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Bayar sebelum ${formatDateTime(checkout.paymentDeadline)}, kalau tidak stok dilepas lagi.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onPayNow) { Text("Bayar sekarang") } },
        dismissButton = { TextButton(onClick = onLater) { Text("Nanti") } },
    )
}
