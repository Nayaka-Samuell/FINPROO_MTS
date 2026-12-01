package com.ecoloop.app.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ecoloop.app.ui.formatKg
import com.ecoloop.app.ui.theme.EcoAccent
import com.ecoloop.app.ui.theme.EcoPrimary

/** Greeting with the user's district. */
@Composable
internal fun Greeting(name: String?, district: String?) {
    Column {
        Text(
            text = "Halo, ${name?.substringBefore(' ') ?: "Teman"} 👋",
            style = MaterialTheme.typography.headlineMedium,
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
            Icon(Icons.Filled.Place, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                text = district?.takeIf { it.isNotBlank() } ?: "Wilayah belum diatur",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** Cart (with item badge) and "Jual" stay on screen while the catalog scrolls. */
@Composable
internal fun HomeFloatingButtons(cartCount: Int, onOpenCart: () -> Unit, onSell: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FloatingActionButton(
            onClick = onOpenCart,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary,
        ) {
            BadgedBox(badge = { if (cartCount > 0) Badge { Text(cartCount.toString()) } }) {
                Icon(Icons.Filled.ShoppingCart, contentDescription = "Keranjang, $cartCount barang")
            }
        }
        ExtendedFloatingActionButton(
            onClick = onSell,
            icon = { Icon(Icons.Filled.Add, contentDescription = null) },
            text = { Text("Jual") },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

@Composable
internal fun ImpactBanner(totalKg: Double?, onShareMaterial: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.linearGradient(listOf(EcoPrimary, EcoAccent)), MaterialTheme.shapes.large)
            .padding(20.dp),
    ) {
        Column {
            Text("Material tersalurkan", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
            Text(text = totalKg?.let(::formatKg) ?: "– kg", style = MaterialTheme.typography.headlineMedium, color = Color.White)
            Text(
                "Bahan sisa, peluang baru. Jual material sisamu agar dipakai lagi.",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
            )
            Button(
                onClick = onShareMaterial,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = EcoPrimary),
                shape = MaterialTheme.shapes.medium,
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Jual material")
            }
        }
    }
}

@Composable
internal fun SearchBar(query: String, onQueryChange: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("Cari kain, kardus, botol…") },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }) { Icon(Icons.Filled.Clear, contentDescription = "Hapus pencarian") }
            }
        },
        singleLine = true,
        shape = MaterialTheme.shapes.large,
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
        ),
    )
}
