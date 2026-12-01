package com.ecoloop.app.feature.payment

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ecoloop.app.data.remote.dto.CheckoutDto
import com.ecoloop.app.data.remote.dto.PaymentDto
import com.ecoloop.app.feature.activity.createQrBitmap
import com.ecoloop.app.feature.orders.orderStatusLabel
import com.ecoloop.app.ui.UiState
import com.ecoloop.app.ui.components.CollectMessages
import com.ecoloop.app.ui.components.EcoPrimaryButton
import com.ecoloop.app.ui.components.ErrorPanel
import com.ecoloop.app.ui.components.SkeletonLine
import com.ecoloop.app.ui.formatRupiah
import kotlinx.coroutines.delay
import java.time.Instant

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentScreen(
    onBack: () -> Unit,
    onDone: () -> Unit,
    viewModel: PaymentViewModel = viewModel(factory = PaymentViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectMessages(viewModel.messages)
    val checkout = (state.checkout as? UiState.Success)?.data
    val payable = checkout?.status == "PENDING_PAYMENT"

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Bayar (simulasi)") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            if (payable) {
                Surface(shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        EcoPrimaryButton(text = "Bayar (simulasi berhasil)", onClick = { viewModel.pay(success = true) }, loading = state.paying)
                        OutlinedButton(
                            onClick = { viewModel.pay(success = false) },
                            enabled = !state.paying,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) { Text("Simulasikan gagal") }
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val result = state.checkout) {
                UiState.Loading -> Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SkeletonLine(1f, 56.dp); SkeletonLine(1f, 220.dp)
                }
                is UiState.Error -> ErrorPanel(result.message, onRetry = viewModel::load, modifier = Modifier.padding(18.dp))
                is UiState.Success -> PaymentContent(result.data, state.method, viewModel::selectMethod)
            }
        }
    }

    state.succeeded?.let { SuccessDialog(it, onDone) }
}

@Composable
private fun PaymentContent(checkout: CheckoutDto, method: PayMethod, onSelect: (PayMethod) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.medium) {
            Text(
                "Simulasi, tidak ada uang sungguhan. Pilih hasil pembayaran dengan tombol di bawah.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(12.dp),
            )
        }
        Text("Total ${checkout.orders.size} pesanan", style = MaterialTheme.typography.bodyMedium)
        Text(formatRupiah(checkout.total), style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        if (checkout.status == "PENDING_PAYMENT") {
            Countdown(checkout.paymentDeadline)
        } else {
            Text("Status: ${orderStatusLabel(checkout.status)}", style = MaterialTheme.typography.titleSmall)
        }
        Column(Modifier.selectableGroup()) {
            PayMethod.entries.forEach { option ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .selectable(selected = option == method, role = Role.RadioButton, onClick = { onSelect(option) }),
                ) {
                    RadioButton(selected = option == method, onClick = null)
                    Text(option.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        MethodInstructions(checkout.id, method)
    }
}

@Composable
private fun Countdown(deadlineIso: String) {
    val deadline = remember(deadlineIso) { runCatching { Instant.parse(deadlineIso).toEpochMilli() }.getOrDefault(0L) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(deadline) {
        while (now < deadline) {
            delay(1_000)
            now = System.currentTimeMillis()
        }
    }
    val remaining = deadline - now
    Text(
        if (remaining > 0) "Bayar dalam ${formatCountdown(remaining)}" else "Batas bayar sudah lewat",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.error,
    )
}

@Composable
private fun MethodInstructions(checkoutId: String, method: PayMethod) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(16.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (method) {
                PayMethod.QRIS -> {
                    val qr = remember(checkoutId) { createQrBitmap("SIMULASI-ECOLOOP-$checkoutId", 480).asImageBitmap() }
                    Image(qr, contentDescription = "QRIS simulasi", modifier = Modifier.size(200.dp))
                    Text("QR simulasi, tidak bisa dipindai aplikasi bank.", style = MaterialTheme.typography.bodySmall)
                }
                PayMethod.VA -> {
                    Text("Nomor Virtual Account (simulasi)", style = MaterialTheme.typography.bodyMedium)
                    Text(virtualAccountNumber(checkoutId), style = MaterialTheme.typography.titleLarge)
                }
                PayMethod.EWALLET -> Text(
                    "Di aplikasi asli kamu akan diarahkan ke e-wallet. Di simulasi ini, cukup pilih hasil pembayaran di bawah.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun SuccessDialog(payment: PaymentDto, onDone: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Pembayaran berhasil") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(formatRupiah(payment.amount), style = MaterialTheme.typography.titleLarge)
                Text("Ref. ${payment.reference}", style = MaterialTheme.typography.bodyMedium)
                Text("Dana ditahan sampai pesanan selesai. Penjual akan mengonfirmasi pesananmu.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = onDone) { Text("Lihat pesanan") } },
    )
}
