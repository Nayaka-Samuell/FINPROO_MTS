package com.ecoloop.app.feature.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ecoloop.app.appContainer
import com.ecoloop.app.data.remote.dto.ListingDto
import com.ecoloop.app.data.repository.AuthRepository
import com.ecoloop.app.data.repository.CartRepository
import com.ecoloop.app.data.repository.CatalogRepository
import com.ecoloop.app.data.repository.CheckoutRepository
import com.ecoloop.app.data.repository.DraftLine
import com.ecoloop.app.data.repository.toUserMessage
import com.ecoloop.app.feature.checkout.validateCheckoutKg
import com.ecoloop.app.ui.UiState
import com.ecoloop.app.ui.dataOrNull
import com.ecoloop.app.ui.kgInput
import com.ecoloop.app.ui.navigation.Routes
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class QuantityMode { ADD_TO_CART, BUY_NOW }

/** Kg prompt shared by "+ Keranjang" and "Beli sekarang". */
data class QuantityPrompt(val mode: QuantityMode, val input: String, val submitting: Boolean = false)

data class DetailUiState(
    val listing: UiState<ListingDto> = UiState.Loading,
    val currentUserId: String? = null,
    val quantity: QuantityPrompt? = null,
) {
    val quantityError: String?
        get() = quantity?.let { prompt ->
            listing.dataOrNull?.let { validateCheckoutKg(prompt.input, it.minOrderKg, it.availableKg).error }
        }

    val isOwnListing: Boolean
        get() = listing.dataOrNull?.supplierId != null && listing.dataOrNull?.supplierId == currentUserId
}

class DetailViewModel(
    savedStateHandle: SavedStateHandle,
    private val catalog: CatalogRepository,
    private val cart: CartRepository,
    private val checkout: CheckoutRepository,
    auth: AuthRepository,
) : ViewModel() {

    private val listingId: String = checkNotNull(savedStateHandle[Routes.DETAIL_ARG_ID])

    private val _state = MutableStateFlow(DetailUiState())
    val state: StateFlow<DetailUiState> = _state.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    /** Emits once the buy-now draft is ready and the checkout screen should open. */
    private val _goToCheckout = Channel<Unit>(Channel.CONFLATED)
    val goToCheckout: Flow<Unit> = _goToCheckout.receiveAsFlow()

    init {
        viewModelScope.launch {
            auth.user.collect { user -> _state.update { it.copy(currentUserId = user?.id) } }
        }
        load()
    }

    fun load() {
        viewModelScope.launch {
            if (_state.value.listing !is UiState.Success) _state.update { it.copy(listing = UiState.Loading) }
            val result = try {
                UiState.Success(catalog.listing(listingId))
            } catch (e: Exception) {
                UiState.Error(e.toUserMessage())
            }
            _state.update { it.copy(listing = result) }
        }
    }

    fun openQuantity(mode: QuantityMode) {
        val listing = _state.value.listing.dataOrNull ?: return
        _state.update { it.copy(quantity = QuantityPrompt(mode, kgInput(listing.minOrderKg))) }
    }

    fun onQuantityInput(value: String) = _state.update { it.copy(quantity = it.quantity?.copy(input = value)) }

    fun dismissQuantity() = _state.update { if (it.quantity?.submitting == true) it else it.copy(quantity = null) }

    fun confirmQuantity() {
        val current = _state.value
        val prompt = current.quantity ?: return
        val listing = current.listing.dataOrNull ?: return
        val kg = validateCheckoutKg(prompt.input, listing.minOrderKg, listing.availableKg).value ?: return
        when (prompt.mode) {
            QuantityMode.BUY_NOW -> {
                checkout.draft = listOf(
                    DraftLine(
                        listingId = listing.id, title = listing.title, sellerId = listing.supplierId,
                        sellerName = listing.supplierName ?: "Penjual", kg = kg,
                        allowShip = listing.allowShip, allowMeetup = listing.allowMeetup,
                    ),
                )
                _state.update { it.copy(quantity = null) }
                _goToCheckout.trySend(Unit)
            }
            QuantityMode.ADD_TO_CART -> {
                _state.update { it.copy(quantity = prompt.copy(submitting = true)) }
                viewModelScope.launch {
                    try {
                        cart.put(listing.id, kg)
                        _state.update { it.copy(quantity = null) }
                        _messages.send("Ditambahkan ke keranjang")
                    } catch (e: Exception) {
                        _state.update { it.copy(quantity = it.quantity?.copy(submitting = false)) }
                        _messages.send(e.toUserMessage())
                    }
                }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = appContainer
                DetailViewModel(
                    createSavedStateHandle(),
                    container.catalogRepository,
                    container.cartRepository,
                    container.checkoutRepository,
                    container.authRepository,
                )
            }
        }
    }
}
