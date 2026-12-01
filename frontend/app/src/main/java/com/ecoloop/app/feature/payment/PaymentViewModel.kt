package com.ecoloop.app.feature.payment

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ecoloop.app.appContainer
import com.ecoloop.app.data.remote.dto.CheckoutDto
import com.ecoloop.app.data.remote.dto.PaymentDto
import com.ecoloop.app.data.repository.CheckoutRepository
import com.ecoloop.app.data.repository.toUserMessage
import com.ecoloop.app.ui.UiState
import com.ecoloop.app.ui.navigation.Routes
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Simulated payment methods; [apiValue] matches the backend enum. */
enum class PayMethod(val apiValue: String, val label: String) {
    QRIS("QRIS", "QRIS"),
    VA("VA", "Virtual Account"),
    EWALLET("EWALLET", "E-wallet"),
}

/** Dummy 16-digit virtual account number derived from the checkout id (no real bank). */
fun virtualAccountNumber(checkoutId: String): String {
    val digits = checkoutId.filter(Char::isDigit).padEnd(12, '0').take(12)
    return ("8808$digits").chunked(4).joinToString(" ")
}

/** Remaining time as "mm:ss"; zero when the deadline has passed. */
fun formatCountdown(remainingMs: Long): String {
    val seconds = (remainingMs.coerceAtLeast(0) / 1000)
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}

data class PaymentUiState(
    val checkout: UiState<CheckoutDto> = UiState.Loading,
    val method: PayMethod = PayMethod.QRIS,
    val paying: Boolean = false,
    /** Set when a simulated payment succeeded. */
    val succeeded: PaymentDto? = null,
)

class PaymentViewModel(savedStateHandle: SavedStateHandle, private val checkout: CheckoutRepository) : ViewModel() {
    private val checkoutId: String = checkNotNull(savedStateHandle[Routes.PAYMENT_ARG_ID])

    private val _state = MutableStateFlow(PaymentUiState())
    val state: StateFlow<PaymentUiState> = _state.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            val result = try {
                UiState.Success(checkout.checkout(checkoutId))
            } catch (e: Exception) {
                UiState.Error(e.toUserMessage())
            }
            _state.update { if (result is UiState.Error && it.checkout is UiState.Success) it else it.copy(checkout = result) }
        }
    }

    fun selectMethod(method: PayMethod) = _state.update { it.copy(method = method) }

    /** [success] chooses the simulated outcome; the server decides the amount. */
    fun pay(success: Boolean) {
        val current = _state.value
        if (current.paying) return
        _state.update { it.copy(paying = true) }
        viewModelScope.launch {
            try {
                val result = checkout.pay(checkoutId, current.method.apiValue, if (success) "SUCCESS" else "FAILED")
                val payment = result.payment
                _state.update {
                    it.copy(
                        paying = false,
                        checkout = UiState.Success(result.checkout),
                        succeeded = payment?.takeIf { p -> p.status == "SUCCEEDED" },
                    )
                }
                if (payment?.status == "FAILED") _messages.send("Pembayaran simulasi gagal. Coba lagi sebelum batas waktu.")
            } catch (e: Exception) {
                _state.update { it.copy(paying = false) }
                _messages.send(e.toUserMessage())
                load()
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { PaymentViewModel(createSavedStateHandle(), appContainer.checkoutRepository) }
        }
    }
}
