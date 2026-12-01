package com.ecoloop.app.feature.checkout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ecoloop.app.appContainer
import com.ecoloop.app.data.remote.dto.CheckoutDto
import com.ecoloop.app.data.remote.dto.CheckoutLine
import com.ecoloop.app.data.remote.dto.CheckoutQuoteDto
import com.ecoloop.app.data.remote.dto.CheckoutRequest
import com.ecoloop.app.data.repository.CheckoutRepository
import com.ecoloop.app.data.repository.toUserMessage
import com.ecoloop.app.ui.UiState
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
    val sellers: List<SellerDraft> = emptyList(),
    /** Chosen method per sellerId; a seller is missing when no method fits all of its items. */
    val methods: Map<String, CheckoutMethod> = emptyMap(),
    val address: String = "",
    /** Null while a seller has no valid method, so no stale price is shown. */
    val quote: UiState<CheckoutQuoteDto>? = null,
    val showErrors: Boolean = false,
    val submitting: Boolean = false,
    val placed: CheckoutDto? = null,
) {
    val isEmpty: Boolean get() = sellers.isEmpty()
    val needsAddress: Boolean get() = CheckoutMethod.SHIP in methods.values
    val blockedSellers: List<SellerDraft> get() = sellers.filter { it.sellerId !in methods }
    val addressError: String? get() = if (needsAddress) validateShipAddress(address) else null
    val canSubmit: Boolean
        get() = !isEmpty && blockedSellers.isEmpty() && quote is UiState.Success && !submitting && addressError == null
}

class CheckoutViewModel(private val checkout: CheckoutRepository) : ViewModel() {

    /** One key per checkout screen, so a retried or double-tapped submit creates one checkout. */
    private val idempotencyKey = UUID.randomUUID().toString()
    private val lines = checkout.draft

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<CheckoutUiState> = _state.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    private var quoteJob: Job? = null

    init {
        requestQuote()
    }

    private fun initialState(): CheckoutUiState {
        val sellers = groupBySeller(lines)
        val methods = sellers.mapNotNull { seller -> defaultMethod(seller.allowed)?.let { seller.sellerId to it } }.toMap()
        return CheckoutUiState(sellers = sellers, methods = methods)
    }

    fun onMethodChange(sellerId: String, method: CheckoutMethod) {
        val seller = _state.value.sellers.firstOrNull { it.sellerId == sellerId } ?: return
        if (method !in seller.allowed) return
        _state.update { it.copy(methods = it.methods + (sellerId to method)) }
        requestQuote()
    }

    fun onAddressChange(value: String) = _state.update { it.copy(address = value) }

    fun retryQuote() = requestQuote()

    private fun request(state: CheckoutUiState) = CheckoutRequest(
        items = lines.map { CheckoutLine(it.listingId, it.kg) },
        methods = state.methods.mapValues { it.value.apiValue },
        shipAddress = state.address.trim().takeIf { state.needsAddress },
    )

    private fun requestQuote() {
        quoteJob?.cancel()
        val current = _state.value
        if (current.isEmpty || current.blockedSellers.isNotEmpty()) {
            _state.update { it.copy(quote = null) }
            return
        }
        _state.update { it.copy(quote = UiState.Loading) }
        quoteJob = viewModelScope.launch {
            delay(QUOTE_DEBOUNCE_MS)
            val result = try {
                UiState.Success(checkout.quote(request(current)))
            } catch (e: Exception) {
                UiState.Error(e.toUserMessage())
            }
            _state.update { it.copy(quote = result) }
        }
    }

    fun submit() {
        val current = _state.value
        if (current.submitting) return
        if (!current.canSubmit) {
            _state.update { it.copy(showErrors = true) }
            return
        }
        _state.update { it.copy(submitting = true) }
        viewModelScope.launch {
            try {
                val placed = checkout.create(idempotencyKey, request(current))
                _state.update { it.copy(submitting = false, placed = placed) }
            } catch (e: Exception) {
                _state.update { it.copy(submitting = false) }
                _messages.send(e.toUserMessage())
                // Stock or prices may have changed; re-price before the next attempt.
                requestQuote()
            }
        }
    }

    companion object {
        private const val QUOTE_DEBOUNCE_MS = 250L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { CheckoutViewModel(appContainer.checkoutRepository) }
        }
    }
}
