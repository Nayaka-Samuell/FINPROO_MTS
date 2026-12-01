package com.ecoloop.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.ecoloop.app.ui.formatKg
import com.ecoloop.app.ui.formatRupiah

/** Itemised price: subtotal, optional simulated shipping, service fee and total. */
@Composable
fun PriceBreakdown(
    kg: Double,
    pricePerKg: Long,
    subtotal: Long,
    shippingFee: Long?,
    shippingLabel: String?,
    serviceFee: Long,
    total: Long,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Rincian biaya", style = MaterialTheme.typography.titleSmall)
            PriceRow("Subtotal (${formatKg(kg)} × ${formatRupiah(pricePerKg)})", subtotal)
            if (shippingFee != null) PriceRow("Ongkir ${shippingLabel ?: "simulasi"}", shippingFee)
            PriceRow("Biaya layanan (3%, min. Rp2.000)", serviceFee)
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            PriceRow("Total", total, MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun PriceRow(label: String, amount: Long, style: TextStyle = MaterialTheme.typography.bodyMedium) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(formatRupiah(amount), style = style)
    }
}
