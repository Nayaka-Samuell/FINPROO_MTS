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
import androidx.compose.material.icons.filled.Scale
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ecoloop.app.data.remote.dto.ListingDto
import com.ecoloop.app.data.remote.dto.OrderDto
import com.ecoloop.app.data.remote.dto.QuoteDto
import com.ecoloop.app.ui.UiState
import com.ecoloop.app.ui.components.CollectMessages
import com.ecoloop.app.ui.components.EcoField
import com.ecoloop.app.ui.components.EcoPrimaryButton
import com.ecoloop.app.ui.components.ErrorPanel
import com.ecoloop.app.ui.components.PriceBreakdown
import com.ecoloop.app.ui.components.SkeletonLine
import com.ecoloop.app.ui.formatDateTime
import com.ecoloop.app.ui.formatKg
import com.ecoloop.app.ui.formatRupiah

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckoutScreen(
    onBack: () -> Unit,
    onDone: () -> Unit,
    viewModel: CheckoutViewModel = viewModel(factory = CheckoutViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectMessages(viewModel.messages)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Checkout") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (state.listing is UiState.Success) {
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
            when (val listing = state.listing) {
                UiState.Loading -> CheckoutSkeleton()
                is UiState.Error -> ErrorPanel(listing.message, onRetry = viewModel::loadListing, modifier = Modifier.padding(18.dp))
                is UiState.Success -> CheckoutForm(state, listing.data, viewModel)
            }
        }
    }

    state.placedOrder?.let { OrderPlacedDialog(it, onDone) }
}

@Composable
private fun CheckoutForm(state: CheckoutUiState, listing: ListingDto, viewModel: CheckoutViewModel) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ListingSummary(listing)

        EcoField(
            value = state.kg,
            onValueChange = viewModel::onKgChange,
            label = "Jumlah (kg)",
            leadingIcon = Icons.Filled.Scale,
            keyboardType = KeyboardType.Decimal,
            error = state.kgError.takeIf { state.showErrors || state.kg.isNotEmpty() },
            supportingText = "Minimal ${formatKg(listing.minOrderKg)} · stok ${formatKg(listing.availableKg)}",
        )

        MethodSelector(listing, state.method, viewModel::onMethodChange)

        if (state.method == CheckoutMethod.SHIP) {
            EcoField(
                value = state.address,
                onValueChange = viewModel::onAddressChange,
                label = "Alamat pengiriman",
                leadingIcon = Icons.Filled.Home,
                singleLine = false,
                minLines = 2,
                imeAction = ImeAction.Default,
                error = state.addressError.takeIf { state.showErrors || state.address.isNotEmpty() },
                supportingText = "Hanya terlihat oleh penjual pesanan ini",
            )
        }

        QuoteSection(state.quote, viewModel::retryQuote)

        Text(
            "Pembayaran (simulasi) dilakukan setelah pesanan dibuat. Stok ditahan 30 menit untukmu.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 16.dp),
        )
    }
}

@Composable
private fun ListingSummary(listing: ListingDto) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(listing.title, style = MaterialTheme.typography.titleMedium)
            Text(
                "${formatRupiah(listing.pricePerKg)}/kg · ${listing.supplierName ?: "Penjual"} · ${listing.district}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun MethodSelector(listing: ListingDto, selected: CheckoutMethod, onSelect: (CheckoutMethod) -> Unit) {
    Column(Modifier.selectableGroup()) {
        Text("Cara transaksi", style = MaterialTheme.typography.titleSmall)
        CheckoutMethod.entries.forEach { method ->
            val allowed = if (method == CheckoutMethod.SHIP) listing.allowShip else listing.allowMeetup
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = method == selected,
                        enabled = allowed,
                        role = Role.RadioButton,
                        onClick = { onSelect(method) },
                    ),
            ) {
                RadioButton(selected = method == selected, onClick = null, enabled = allowed)
                Column(Modifier.padding(start = 8.dp)) {
                    Text(
                        method.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (allowed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!allowed) {
                        Text(
                            "Penjual tidak menerima cara ini",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuoteSection(quote: UiState<QuoteDto>?, onRetry: () -> Unit) {
    when (quote) {
        null -> Text(
            "Isi jumlah yang valid untuk melihat rincian biaya.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        UiState.Loading -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SkeletonLine(0.4f)
            SkeletonLine(1f)
            SkeletonLine(1f)
            SkeletonLine(0.6f)
        }
        is UiState.Error -> ErrorPanel(quote.message, onRetry = onRetry)
        is UiState.Success -> {
            val data = quote.data
            PriceBreakdown(
                kg = data.kg,
                pricePerKg = data.pricePerKg,
                subtotal = data.subtotal,
                shippingFee = data.shippingFee.takeIf { data.method == CheckoutMethod.SHIP.apiValue },
                shippingLabel = "${shippingRouteLabel(data.shippingRoute)} (${data.sellerDistrict} → ${data.buyerDistrict})",
                serviceFee = data.serviceFee,
                total = data.total,
            )
        }
    }
}

@Composable
private fun OrderPlacedDialog(order: OrderDto, onDone: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Pesanan dibuat") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${order.listingTitle} · ${formatKg(order.kg)}", style = MaterialTheme.typography.bodyMedium)
                Text("Total ${formatRupiah(order.total)}", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Bayar sebelum ${formatDateTime(order.paymentDeadline)}. Pembayaran simulasi menyusul di versi berikutnya.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Kembali ke Beranda") } },
    )
}

@Composable
private fun CheckoutSkeleton() {
    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SkeletonLine(1f, 64.dp)
        SkeletonLine(1f, 56.dp)
        SkeletonLine(0.5f)
        SkeletonLine(1f, 120.dp)
    }
}
