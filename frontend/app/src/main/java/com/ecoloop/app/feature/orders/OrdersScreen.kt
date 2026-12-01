package com.ecoloop.app.feature.orders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ecoloop.app.data.remote.dto.OrderDto
import com.ecoloop.app.ui.UiState
import com.ecoloop.app.ui.components.EcoEmptyState
import com.ecoloop.app.ui.components.EcoStatusBadge
import com.ecoloop.app.ui.components.ErrorPanel
import com.ecoloop.app.ui.components.SkeletonLine
import com.ecoloop.app.ui.formatDateTime
import com.ecoloop.app.ui.formatKg
import com.ecoloop.app.ui.formatRupiah

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrdersScreen(
    onOpenOrder: (String) -> Unit,
    viewModel: OrdersViewModel = viewModel(factory = OrdersViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Text("Pesanan", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 18.dp, top = 18.dp, bottom = 8.dp))
        PrimaryTabRow(selectedTabIndex = if (state.selling) 1 else 0) {
            Tab(selected = !state.selling, onClick = { viewModel.selectTab(false) }, text = { Text("Pembelian") })
            Tab(selected = state.selling, onClick = { viewModel.selectTab(true) }, text = { Text("Penjualan") })
        }
        PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = viewModel::refresh, modifier = Modifier.fillMaxSize()) {
            when (val orders = state.current) {
                UiState.Loading -> Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(3) { SkeletonLine(1f, 96.dp) }
                }
                is UiState.Error -> ErrorPanel(orders.message, onRetry = viewModel::retry, modifier = Modifier.padding(18.dp))
                is UiState.Success ->
                    if (orders.data.isEmpty()) {
                        EcoEmptyState(
                            title = if (state.selling) "Belum ada penjualan" else "Belum ada pembelian",
                            message = if (state.selling) "Pesanan dari pembeli akan muncul di sini." else "Pesanan yang kamu buat akan muncul di sini.",
                            icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(orders.data, key = { it.id }) { order ->
                                OrderCard(order, counterpart = if (state.selling) order.buyerName else order.sellerName) { onOpenOrder(order.id) }
                            }
                        }
                    }
            }
        }
    }
}

@Composable
private fun OrderCard(order: OrderDto, counterpart: String, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(counterpart, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                EcoStatusBadge(order.status)
            }
            Text(itemsSummary(order), style = MaterialTheme.typography.titleMedium)
            Text(
                "${formatKg(order.totalKg)} · ${if (order.method == "SHIP") "Kirim" else "Ketemu langsung"} · ${formatRupiah(order.total)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (order.status == "PENDING_PAYMENT") {
                Text(
                    "Bayar sebelum ${formatDateTime(order.paymentDeadline)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}
