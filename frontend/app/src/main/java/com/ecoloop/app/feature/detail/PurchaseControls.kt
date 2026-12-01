package com.ecoloop.app.feature.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ecoloop.app.data.remote.dto.ListingDto
import com.ecoloop.app.ui.components.EcoField
import com.ecoloop.app.ui.components.EcoPrimaryButton
import com.ecoloop.app.ui.formatKg
import com.ecoloop.app.ui.formatRupiah
import java.math.BigDecimal
import java.math.RoundingMode

/** Sticky bottom bar on the detail screen: add to cart or buy now. */
@Composable
fun PurchaseBar(listing: ListingDto, isOwnListing: Boolean, onAddToCart: () -> Unit, onBuyNow: () -> Unit) {
    Surface(shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
            when {
                isOwnListing -> EcoPrimaryButton(text = "Ini listing milikmu", onClick = {}, enabled = false)
                listing.availableKg <= 0.0 || listing.status != "ACTIVE" ->
                    EcoPrimaryButton(text = "Stok habis", onClick = {}, enabled = false)
                else -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(
                        onClick = onAddToCart,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                    ) {
                        Icon(Icons.Filled.AddShoppingCart, contentDescription = null)
                        Text("Keranjang", modifier = Modifier.padding(start = 8.dp))
                    }
                    EcoPrimaryButton(text = "Beli sekarang", onClick = onBuyNow, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** Asks how many kg to add to the cart or buy right away. */
@Composable
fun QuantityDialog(
    listing: ListingDto,
    prompt: QuantityPrompt,
    error: String?,
    onInput: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val buyNow = prompt.mode == QuantityMode.BUY_NOW
    val subtotal = prompt.input.trim().replace(',', '.').toBigDecimalOrNull()
        ?.takeIf { error == null }
        ?.let { BigDecimal.valueOf(listing.pricePerKg).multiply(it).setScale(0, RoundingMode.HALF_UP).toLong() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (buyNow) "Beli sekarang" else "Tambah ke keranjang") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Berapa kg ${listing.title}?", style = MaterialTheme.typography.bodyMedium)
                EcoField(
                    value = prompt.input,
                    onValueChange = onInput,
                    label = "Jumlah (kg)",
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Done,
                    error = error,
                    supportingText = "Minimal ${formatKg(listing.minOrderKg)} · stok ${formatKg(listing.availableKg)}",
                )
                subtotal?.let {
                    Text("Subtotal ${formatRupiah(it)} (belum termasuk ongkir & biaya layanan)", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = error == null && !prompt.submitting) {
                Text(
                    when {
                        prompt.submitting -> "Menyimpan…"
                        buyNow -> "Lanjut ke checkout"
                        else -> "Tambahkan"
                    },
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !prompt.submitting) { Text("Batal") } },
    )
}
