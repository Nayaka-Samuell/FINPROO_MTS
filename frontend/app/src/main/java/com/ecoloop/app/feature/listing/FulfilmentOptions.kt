package com.ecoloop.app.feature.listing

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Lets the seller choose how buyers may receive the material (at least one option). */
@Composable
fun FulfilmentOptions(
    allowShip: Boolean,
    allowMeetup: Boolean,
    onAllowShipChange: (Boolean) -> Unit,
    onAllowMeetupChange: (Boolean) -> Unit,
    error: String?,
    modifier: Modifier = Modifier,
) {
    Column(modifier.padding(top = 8.dp)) {
        Text("Cara transaksi yang kamu terima", style = MaterialTheme.typography.titleSmall)
        OptionRow("Kirim (kurir simulasi)", allowShip, onAllowShipChange)
        OptionRow("Ketemu langsung (scan QR + timbang)", allowMeetup, onAllowMeetupChange)
        if (error != null) {
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 16.dp),
            )
        }
    }
}

@Composable
private fun OptionRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange),
    ) {
        // The whole row is the touch target; the checkbox itself is decorative for semantics.
        Checkbox(checked = checked, onCheckedChange = null)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 8.dp))
    }
}
