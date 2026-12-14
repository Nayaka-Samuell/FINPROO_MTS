package com.ecoloop.app.feature.balance

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ecoloop.app.data.remote.dto.BalanceDto
import com.ecoloop.app.data.remote.dto.BalanceOrderDto
import com.ecoloop.app.ui.UiState
import com.ecoloop.app.ui.components.EcoEmptyState
import com.ecoloop.app.ui.components.EcoStatusBadge
import com.ecoloop.app.ui.components.ErrorPanel
import com.ecoloop.app.ui.components.ListCardSkeleton
import com.ecoloop.app.ui.components.SkeletonLine
import com.ecoloop.app.ui.formatDateTime
import com.ecoloop.app.ui.formatRupiah

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BalanceScreen(
    onBack: () -> Unit,
    onOpenOrder: (String) -> Unit,
    viewModel: BalanceViewModel = viewModel(factory = BalanceViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Saldo penjual") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                when (val balance = state.balance) {
                    UiState.Loading -> {
                        item { SkeletonLine(1f, 140.dp) }
                        items(3) { ListCardSkeleton() }
                    }
                    is UiState.Error -> item { ErrorPanel(balance.message, onRetry = viewModel::load) }
                    is UiState.Success -> {
                        item { SummaryCard(balance.data) }
                        item {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BalanceFilter.entries.forEach { filter ->
                                    FilterChip(
                                        selected = state.filter == filter,
                                        onClick = { viewModel.select(filter) },
                                        label = { Text(filter.label) },
                                    )
                                }
                            }
                        }
                        val orders = state.visibleOrders
                        if (orders.isEmpty()) {
                            item {
                                EcoEmptyState(
                                    title = if (state.filter == BalanceFilter.ALL) "Belum ada penjualan berbayar" else "Tidak ada pesanan ${state.filter.label.lowercase()}",
                                    message = "Dana masuk ke sini setelah pembeli membayar, lalu cair setelah barang diserahkan.",
                                    icon = Icons.Filled.AccountBalanceWallet,
                                )
                            }
                        } else {
                            items(orders, key = { it.orderId }) { order -> OrderMoneyCard(order, onClick = { onOpenOrder(order.orderId) }) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(balance: BalanceDto) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row {
                Amount("Cair", balance.available, Modifier.weight(1f))
                Amount("Ditahan", balance.held, Modifier.weight(1f))
            }
            Text(
                "Simulasi, tidak ada uang sungguhan. Dana ditahan sampai barang terbukti diserahkan, lalu cair.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun Amount(label: String, value: Long, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Text(formatRupiah(value), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun OrderMoneyCard(order: BalanceOrderDto, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(order.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                EcoStatusBadge(order.status)
            }
            Text(
                "Untuk ${order.buyerName} · ${if (order.method == "SHIP") "Kirim" else "Ketemu langsung"} · Subtotal ${formatRupiah(order.subtotal)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (order.held > 0) MoneyRow("Ditahan", order.held)
            if (order.released > 0) MoneyRow("Cair", order.released)
            if (order.refunded > 0) MoneyRow("Dikembalikan ke pembeli", order.refunded)
            Text(balanceNote(order), style = MaterialTheme.typography.bodySmall)
            Text(
                "Terakhir berubah ${formatDateTime(order.updatedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MoneyRow(label: String, value: Long) {
    Row {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(formatRupiah(value), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    }
}
