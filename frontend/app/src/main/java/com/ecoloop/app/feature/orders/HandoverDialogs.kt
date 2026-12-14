package com.ecoloop.app.feature.orders

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ecoloop.app.data.remote.dto.OrderDto
import com.ecoloop.app.ui.createQrBitmap
import com.ecoloop.app.ui.components.EcoField
import com.ecoloop.app.ui.formatKg
import com.ecoloop.app.ui.formatRupiah
import kotlinx.coroutines.delay
import java.time.Instant

private const val TOKEN_TTL_MS = 15 * 60_000L

/** Buyer's QR with the token as text (fallback when the camera fails) and a countdown. */
@Composable
fun OrderQrDialog(qr: HandoverQr, busy: Boolean, onRenew: () -> Unit, onDismiss: () -> Unit) {
    val bitmap = remember(qr.token) { createQrBitmap(qr.token).asImageBitmap() }
    val expiresAt = remember(qr.expiresAt) {
        runCatching { Instant.parse(qr.expiresAt).toEpochMilli() }.getOrDefault(System.currentTimeMillis() + TOKEN_TTL_MS)
    }
    val now = remember(qr.token) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(expiresAt) {
        while (now.longValue < expiresAt) {
            delay(1_000)
            now.longValue = System.currentTimeMillis()
        }
    }
    // Clamp to the TTL: a phone clock behind the server's would otherwise show more than 15:00.
    val remaining = ((expiresAt - now.longValue) / 1000).coerceIn(0, TOKEN_TTL_MS / 1000)
    val clipboard = LocalClipboardManager.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("QR serah terima") },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            ) {
                Image(bitmap, contentDescription = "QR serah terima", modifier = Modifier.size(220.dp))
                Text(
                    text = if (remaining > 0) {
                        "Berlaku ${remaining / 60}:${(remaining % 60).toString().padStart(2, '0')}"
                    } else {
                        "QR kedaluwarsa. Buat QR baru."
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (remaining > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
                Text("Kalau kamera penjual tidak bisa membaca QR, bacakan token ini:", style = MaterialTheme.typography.bodySmall)
                SelectionContainer {
                    Text(qr.token, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                }
                TextButton(onClick = { clipboard.setText(AnnotatedString(qr.token)) }) { Text("Salin token") }
                Text(
                    "Tunjukkan saat penjual sudah menimbang barang. Sekali pakai.",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tutup") } },
        dismissButton = {
            if (remaining == 0L) TextButton(onClick = onRenew, enabled = !busy) { Text(if (busy) "Membuat…" else "Buat QR baru") }
        },
    )
}

/** Buyer's confirmation that the seller scanned the QR and the order is settled. */
@Composable
fun HandoverDoneDialog(done: HandoverDone, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Serah terima selesai") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Penjual sudah memindai QR kamu. Pesanan selesai.")
                if (done.weighedKg.compareTo(done.paidKg) != 0) {
                    Text("Ditimbang ${formatKg(done.weighedKg.toDouble())} dari ${formatKg(done.paidKg.toDouble())} yang dibayar.")
                } else {
                    Text("Berat sesuai: ${formatKg(done.weighedKg.toDouble())}.")
                }
                Text("Total dibayar: ${formatRupiah(done.charged)}", style = MaterialTheme.typography.titleSmall)
                if (done.refund > 0) {
                    Text("Selisih ${formatRupiah(done.refund)} dikembalikan ke kamu.", color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
    )
}

/** Seller's form: token plus the weighed kg of every item, with a live money preview. */
@Composable
fun HandoverFormDialog(
    order: OrderDto,
    form: HandoverForm,
    onTokenChange: (String) -> Unit,
    onWeightChange: (itemId: String, raw: String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit,
) {
    val preview = handoverPreview(order, form.parsedWeights())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Selesaikan serah terima") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                EcoField(
                    value = form.token,
                    onValueChange = onTokenChange,
                    label = "Token QR",
                    error = form.tokenError.takeIf { form.showErrors },
                    supportingText = "Terisi otomatis dari hasil pindai",
                )
                Text("Timbang tiap barang. Boleh kurang, tidak boleh lebih dari yang dibayar.", style = MaterialTheme.typography.bodySmall)
                form.items.forEach { item ->
                    val raw = form.weights[item.id].orEmpty()
                    EcoField(
                        value = raw,
                        onValueChange = { onWeightChange(item.id, it) },
                        label = "${item.title} (kg)",
                        keyboardType = KeyboardType.Decimal,
                        imeAction = if (item == form.items.last()) ImeAction.Done else ImeAction.Next,
                        error = form.weightError(item).takeIf { form.showErrors || raw.isNotEmpty() },
                        supportingText = "Dibayar ${formatKg(item.kg)}",
                    )
                }
                Text("Dana cair ke kamu: ${formatRupiah(preview.sellerAmount)}", style = MaterialTheme.typography.titleSmall)
                if (preview.refund > 0) {
                    Text(
                        "Dikembalikan ke pembeli: ${formatRupiah(preview.refund)} (perkiraan, angka final dari server)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                form.serverError?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onSubmit, enabled = !form.submitting) { Text(if (form.submitting) "Menyimpan…" else "Selesaikan") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !form.submitting) { Text("Batal") } },
    )
}
