package com.ecoloop.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.ecoloop.app.ui.formatRupiah

/** One labelled amount in a price breakdown. */
data class PriceLine(val label: String, val amount: Long)

/** Itemised price: item lines, optional simulated shipping, service fee and total. */
@Composable
fun PriceBreakdown(
    items: List<PriceLine>,
    shipping: PriceLine?,
    serviceFee: Long,
    total: Long,
    modifier: Modifier = Modifier,
    totalLabel: String = "Total",
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { PriceRow(it.label, it.amount) }
        shipping?.let { PriceRow(it.label, it.amount) }
        PriceRow("Biaya layanan (3%, min. Rp2.000)", serviceFee)
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        PriceRow(totalLabel, total, MaterialTheme.typography.titleSmall)
    }
}

@Composable
fun PriceRow(label: String, amount: Long, style: TextStyle = MaterialTheme.typography.bodyMedium) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(formatRupiah(amount), style = style)
    }
}
