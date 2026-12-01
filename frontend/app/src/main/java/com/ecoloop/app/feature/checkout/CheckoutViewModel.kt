package com.ecoloop.app.feature.checkout

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ecoloop.app.appContainer
import com.ecoloop.app.data.remote.dto.ListingDto
import com.ecoloop.app.data.remote.dto.OrderCreateRequest
import com.ecoloop.app.data.remote.dto.OrderDto
import com.ecoloop.app.data.remote.dto.QuoteDto
import com.ecoloop.app.data.repository.CatalogRepository
import com.ecoloop.app.data.repository.OrderRepository
import com.ecoloop.app.data.repository.toUserMessage
import com.ecoloop.app.ui.UiState
import com.ecoloop.app.ui.dataOrNull
import com.ecoloop.app.ui.kgInput
import com.ecoloop.app.ui.navigation.Routes
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class CheckoutUiState(
    val listing: UiState<ListingDto> = UiState.Loading,
    val kg: String = "",
    val method: CheckoutMethod = CheckoutMethod.SHIP,
    val address: String = "",
    /** Null while the input is invalid, so no stale price is shown. */
    val quote: UiState<QuoteDto>? = null,
    val showErrors: Boolean = false,
    val submitting: Boolean = false,
    val placedOrder: OrderDto? = null,
) {
    val kgError: String?
        get() = listing.dataOrNull?.let { validateCheckoutKg(kg, it.minOrderKg, it.availableKg).error }

    val addressError: String?
        get() = if (method == CheckoutMethod.SHIP) validateShipAddress(address) else null

    val canSubmit: Boolean
        get() = quote is UiState.Success && !submitting && kgError == null && addressError == null
}

class CheckoutViewModel(
    savedStateHandle: SavedStateHandle,
    private val catalog: CatalogRepository,
    private val orders: OrderRepository,
) : ViewModel() {

    private val listingId: String = checkNotNull(savedStateHandle[Routes.CHECKOUT_ARG_ID])

    /** One key per checkout screen, so a retried or double-tapped submit creates one order. */
    private val idempotencyKey = UUID.randomUUID().toString()

    private val _state = MutableStateFlow(CheckoutUiState())
    val state: StateFlow<CheckoutUiState> = _state.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private var quoteJob: Job? = null

    init {
        loadListing()
    }

    fun loadListing() {
        viewModelScope.launch {
            if (_state.value.listing !is UiState.Success) _state.update { it.copy(listing = UiState.Loading) }
            try {
                val listing = catalog.listing(listingId)
                _state.update { current ->
                    val firstLoad = current.listing !is UiState.Success
                    current.copy(
                        listing = UiState.Success(listing),
                        kg = if (firstLoad) kgInput(listing.minOrderKg) else current.kg,
                        method = when {
                            !firstLoad && isAllowed(listing, current.method) -> current.method
                            listing.allowShip -> CheckoutMethod.SHIP
                            else -> CheckoutMethod.MEETUP
                        },
                    )
                }
                requestQuote()
            } catch (e: Exception) {
                // Keep a listing that is already shown so the form input is not lost on refresh.
                if (_state.value.listing !is UiState.Success) {
                    _state.update { it.copy(listing = UiState.Error(e.toUserMessage())) }
                }
            }
        }
    }

    fun onKgChange(value: String) {
        _state.update { it.copy(kg = value) }
        requestQuote()
    }

    fun onMethodChange(value: CheckoutMethod) {
        val listing = _state.value.listing.dataOrNull ?: return
        if (!isAllowed(listing, value)) return
        _state.update { it.copy(method = value) }
        requestQuote()
    }

    fun onAddressChange(value: String) = _state.update { it.copy(address = value) }

    fun retryQuote() = requestQuote()

    /** Re-prices after a short pause so typing does not send a request per keystroke. */
    private fun requestQuote() {
        quoteJob?.cancel()
        val current = _state.value
        val listing = current.listing.dataOrNull
        val kg = listing?.let { validateCheckoutKg(current.kg, it.minOrderKg, it.availableKg).value }
        if (listing == null || kg == null) {
            _state.update { it.copy(quote = null) }
            return
        }
        _state.update { it.copy(quote = UiState.Loading) }
        quoteJob = viewModelScope.launch {
            delay(QUOTE_DEBOUNCE_MS)
            val result = try {
                UiState.Success(orders.quote(listing.id, kg, current.method.apiValue))
            } catch (e: Exception) {
                UiState.Error(e.toUserMessage())
            }
            _state.update { it.copy(quote = result) }
        }
    }

    fun submit() {
        val current = _state.value
        if (current.submitting) return
        val listing = current.listing.dataOrNull ?: return
        val kg = validateCheckoutKg(current.kg, listing.minOrderKg, listing.availableKg).value
        if (kg == null || current.addressError != null || current.quote !is UiState.Success) {
            _state.update { it.copy(showErrors = true) }
            return
        }
        _state.update { it.copy(submitting = true) }
        viewModelScope.launch {
            try {
                val order = orders.create(
                    idempotencyKey,
                    OrderCreateRequest(
                        listingId = listing.id,
                        kg = kg,
                        method = current.method.apiValue,
                        shipAddress = current.address.trim().takeIf { current.method == CheckoutMethod.SHIP },
                    ),
                )
                _state.update { it.copy(submitting = false, placedOrder = order) }
            } catch (e: Exception) {
                _state.update { it.copy(submitting = false) }
                _messages.send(e.toUserMessage())
                // Stock or price may have changed; refresh before the next attempt.
                loadListing()
            }
        }
    }

    private fun isAllowed(listing: ListingDto, method: CheckoutMethod) = when (method) {
        CheckoutMethod.SHIP -> listing.allowShip
        CheckoutMethod.MEETUP -> listing.allowMeetup
    }

    companion object {
        private const val QUOTE_DEBOUNCE_MS = 400L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = appContainer
                CheckoutViewModel(createSavedStateHandle(), container.catalogRepository, container.orderRepository)
            }
        }
    }
}
