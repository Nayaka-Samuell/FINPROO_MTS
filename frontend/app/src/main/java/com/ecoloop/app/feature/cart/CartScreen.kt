package com.ecoloop.app.feature.cart

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import com.ecoloop.app.data.remote.dto.CartDto
import com.ecoloop.app.data.remote.dto.CartItemDto
import com.ecoloop.app.ui.UiState
import com.ecoloop.app.ui.components.CollectMessages
import com.ecoloop.app.ui.components.EcoEmptyState
import com.ecoloop.app.ui.components.EcoField
import com.ecoloop.app.ui.components.EcoPrimaryButton
import com.ecoloop.app.ui.components.ErrorPanel
import com.ecoloop.app.ui.components.SkeletonLine
import com.ecoloop.app.ui.formatKg
import com.ecoloop.app.ui.formatRupiah

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CartScreen(
    onBack: () -> Unit,
    onBrowse: () -> Unit,
    onCheckout: () -> Unit,
    viewModel: CartViewModel = viewModel(factory = CartViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectMessages(viewModel.messages)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Keranjang") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            val count = state.selectedItems.size
            if ((state.cart as? UiState.Success)?.data?.itemCount?.let { it > 0 } == true) {
                Surface(shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                        EcoPrimaryButton(
                            text = if (count > 0) "Checkout ($count barang)" else "Pilih barang untuk checkout",
                            onClick = { if (viewModel.prepareCheckout()) onCheckout() },
                            enabled = count > 0 && !state.busy,
                        )
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val cart = state.cart) {
                UiState.Loading -> Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(3) { SkeletonLine(1f, 88.dp) }
                }
                is UiState.Error -> ErrorPanel(cart.message, onRetry = viewModel::load, modifier = Modifier.padding(18.dp))
                is UiState.Success ->
                    if (cart.data.itemCount == 0) {
                        EcoEmptyState(
                            title = "Keranjang kosong",
                            message = "Tambahkan material dari katalog dengan tombol \"+ Keranjang\".",
                            actionText = "Lihat katalog",
                            onAction = onBrowse,
                        )
                    } else {
                        CartList(cart.data, state, viewModel)
                    }
            }
        }
    }

    state.editing?.let { edit ->
        AlertDialog(
            onDismissRequest = viewModel::dismissEdit,
            title = { Text("Ubah jumlah") },
            text = {
                EcoField(
                    value = edit.input,
                    onValueChange = viewModel::onEditInput,
                    label = "Jumlah (kg)",
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done,
                    error = edit.error,
                    supportingText = "Minimal ${formatKg(edit.item.minOrderKg)} · stok ${formatKg(edit.item.availableKg)}",
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::saveEdit, enabled = edit.error == null && !edit.submitting) {
                    Text(if (edit.submitting) "Menyimpan…" else "Simpan")
                }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissEdit, enabled = !edit.submitting) { Text("Batal") } },
        )
    }
    state.confirmRemove?.let { item ->
        AlertDialog(
            onDismissRequest = viewModel::dismissRemove,
            title = { Text("Hapus dari keranjang?") },
            text = { Text("${item.title} akan dihapus dari keranjangmu.") },
            confirmButton = { TextButton(onClick = viewModel::remove) { Text("Hapus") } },
            dismissButton = { TextButton(onClick = viewModel::dismissRemove) { Text("Batal") } },
        )
    }
}

@Composable
private fun CartList(cart: CartDto, state: CartUiState, viewModel: CartViewModel) {
    LazyColumn(
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        cart.sellers.forEach { seller ->
            item(key = "seller-${seller.sellerId}") {
                Text("${seller.sellerName} · ${seller.sellerDistrict}", style = MaterialTheme.typography.titleSmall)
            }
            items(seller.items, key = { it.listingId }) { item ->
                CartItemCard(
                    item = item,
                    checked = item.listingId in state.selected,
                    onToggle = { viewModel.toggle(item) },
                    onEdit = { viewModel.startEdit(item) },
                    onRemove = { viewModel.askRemove(item) },
                )
            }
        }
    }
}

@Composable
private fun CartItemCard(item: CartItemDto, checked: Boolean, onToggle: () -> Unit, onEdit: () -> Unit, onRemove: () -> Unit) {
    val problem = problemText(item.problem)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .toggleable(value = checked, enabled = problem == null, role = Role.Checkbox, onValueChange = { onToggle() }),
                contentAlignment = Alignment.Center,
            ) {
                Checkbox(checked = checked, onCheckedChange = null, enabled = problem == null)
            }
            Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall)
                Text(
                    "${formatKg(item.kg)} × ${formatRupiah(item.pricePerKg)} = ${formatRupiah(item.subtotal)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (problem != null) {
                    Text(problem, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = "Ubah jumlah ${item.title}") }
            IconButton(onClick = onRemove) { Icon(Icons.Filled.Delete, contentDescription = "Hapus ${item.title}") }
        }
    }
}

/** Human text for the server's cart problem codes. */
fun problemText(code: String?): String? = when (code) {
    null -> null
    "INSUFFICIENT_STOCK" -> "Stok tidak cukup, ubah jumlahnya"
    "BELOW_MIN_ORDER" -> "Di bawah minimal order, ubah jumlahnya"
    "LISTING_INACTIVE" -> "Listing sudah tidak aktif"
    else -> "Tidak bisa di-checkout"
}
