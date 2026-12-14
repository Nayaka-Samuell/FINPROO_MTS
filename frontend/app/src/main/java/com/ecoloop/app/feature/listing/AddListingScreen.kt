package com.ecoloop.app.feature.listing

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Scale
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ecoloop.app.data.repository.DISTRICTS
import com.ecoloop.app.ui.UiState
import com.ecoloop.app.ui.components.CollectMessages
import com.ecoloop.app.ui.components.EcoDropdownField
import com.ecoloop.app.ui.components.EcoField
import com.ecoloop.app.ui.components.EcoPrimaryButton
import com.ecoloop.app.ui.components.ErrorPanel
import com.ecoloop.app.ui.components.LocalMessenger

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AddListingScreen(
    onBack: () -> Unit,
    onCreated: () -> Unit,
    viewModel: AddListingViewModel = viewModel(factory = AddListingViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    // One requester per validated field, in screen order, so a failed submit can scroll to the first error.
    val fieldRequesters = remember { List(FORM_FIELDS) { BringIntoViewRequester() } }
    val messenger = LocalMessenger.current
    CollectMessages(viewModel.messages)

    LaunchedEffect(viewModel) {
        viewModel.created.collect {
            messenger.show("Listing berhasil diterbitkan")
            onCreated()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Jual material") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Surface(shadowElevation = 8.dp, color = MaterialTheme.colorScheme.surface) {
                Box(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                    EcoPrimaryButton(
                        text = "Terbitkan listing",
                        onClick = {
                            val firstError = listOf(
                                state.titleError, state.categoryError, state.weightError, state.priceError,
                                state.minOrderError, state.fulfilmentError, state.descriptionError, state.photoError,
                            ).indexOfFirst { it != null }
                            viewModel.submit()
                            // The description field sits below the fold; without this a failed submit looks like nothing happened.
                            if (firstError >= 0) scope.launch { fieldRequesters[firstError].bringIntoView() }
                        },
                        loading = state.submitting,
                        enabled = state.categories is UiState.Success,
                    )
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                "Pasang material sisa dengan harga per kg. Pembeli membayar di aplikasi, lalu barang dikirim atau diserahkan langsung.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp),
            )

            val showErrors = state.showErrors
            EcoField(
                value = state.title,
                onValueChange = viewModel::onTitleChange,
                label = "Judul material",
                leadingIcon = Icons.Filled.Title,
                modifier = Modifier.bringIntoViewRequester(fieldRequesters[0]),
                error = state.titleError.takeIf { showErrors },
            )

            when (val categories = state.categories) {
                is UiState.Error -> ErrorPanel(message = categories.message, onRetry = viewModel::loadCategories)
                else -> EcoDropdownField(
                    label = if (categories is UiState.Loading) "Memuat kategori…" else "Kategori",
                    selected = state.category,
                    options = (categories as? UiState.Success)?.data.orEmpty(),
                    optionLabel = { it.name },
                    onSelect = viewModel::onCategoryChange,
                    leadingIcon = Icons.Filled.Category,
                    modifier = Modifier.bringIntoViewRequester(fieldRequesters[1]),
                    error = state.categoryError.takeIf { showErrors },
                )
            }

            EcoField(
                value = state.weight,
                onValueChange = viewModel::onWeightChange,
                label = "Total berat (kg)",
                leadingIcon = Icons.Filled.Scale,
                modifier = Modifier.bringIntoViewRequester(fieldRequesters[2]),
                keyboardType = KeyboardType.Decimal,
                // Tampilkan error format segera setelah mengetik, error "wajib" setelah submit.
                error = state.weightError.takeIf { showErrors || state.weight.isNotEmpty() },
                supportingText = "Maksimal 2 desimal, boleh pakai koma (contoh 2,5)",
            )

            EcoField(
                value = state.price,
                onValueChange = viewModel::onPriceChange,
                label = "Harga per kg (Rp)",
                leadingIcon = Icons.Filled.Payments,
                modifier = Modifier.bringIntoViewRequester(fieldRequesters[3]),
                keyboardType = KeyboardType.Number,
                error = state.priceError.takeIf { showErrors || state.price.isNotEmpty() },
                supportingText = "Angka bulat Rp100 sampai Rp10.000.000, contoh 8000",
            )

            EcoField(
                value = state.minOrder,
                onValueChange = viewModel::onMinOrderChange,
                label = "Minimal order (kg)",
                leadingIcon = Icons.Filled.ShoppingBag,
                modifier = Modifier.bringIntoViewRequester(fieldRequesters[4]),
                keyboardType = KeyboardType.Decimal,
                error = state.minOrderError.takeIf { showErrors || state.minOrder.isNotEmpty() },
                supportingText = "Tidak boleh melebihi total berat",
            )

            FulfilmentOptions(
                allowShip = state.allowShip,
                allowMeetup = state.allowMeetup,
                onAllowShipChange = viewModel::onAllowShipChange,
                onAllowMeetupChange = viewModel::onAllowMeetupChange,
                error = state.fulfilmentError,
                modifier = Modifier.bringIntoViewRequester(fieldRequesters[5]),
            )

            EcoDropdownField(
                label = "Wilayah penjual",
                selected = state.district,
                options = DISTRICTS,
                optionLabel = { it },
                onSelect = viewModel::onDistrictChange,
                leadingIcon = Icons.Filled.Place,
            )

            EcoField(
                value = state.description,
                onValueChange = viewModel::onDescriptionChange,
                label = "Deskripsi (kondisi, ukuran, catatan)",
                singleLine = false,
                minLines = 3,
                modifier = Modifier.bringIntoViewRequester(fieldRequesters[6]),
                error = state.descriptionError.takeIf { showErrors },
            )

            EcoField(
                value = state.photoUrl,
                onValueChange = viewModel::onPhotoUrlChange,
                label = "URL foto (opsional)",
                leadingIcon = Icons.Filled.Image,
                modifier = Modifier.bringIntoViewRequester(fieldRequesters[7]),
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
                error = state.photoError,
                supportingText = "Kosongkan untuk memakai ilustrasi kategori",
            )
        }
    }
}

private const val FORM_FIELDS = 8
