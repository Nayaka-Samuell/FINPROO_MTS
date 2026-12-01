package com.ecoloop.app.feature.orders

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ecoloop.app.appContainer
import com.ecoloop.app.data.remote.dto.OrderDto
import com.ecoloop.app.data.repository.AuthRepository
import com.ecoloop.app.data.repository.CheckoutRepository
import com.ecoloop.app.data.repository.DataChanges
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

data class OrderDetailUiState(
    val order: UiState<OrderDto> = UiState.Loading,
    val currentUserId: String? = null,
    /** Destructive action waiting for the user's confirmation in a dialog. */
    val pendingConfirmation: OrderAction? = null,
    val busy: Boolean = false,
) {
    val isBuyer: Boolean get() = (order as? UiState.Success)?.data?.buyerId == currentUserId
}

class OrderDetailViewModel(
    savedStateHandle: SavedStateHandle,
    private val checkout: CheckoutRepository,
    auth: AuthRepository,
    changes: DataChanges,
) : ViewModel() {
    private val orderId: String = checkNotNull(savedStateHandle[Routes.ORDER_ARG_ID])

    private val _state = MutableStateFlow(OrderDetailUiState(currentUserId = auth.user.value?.id))
    val state: StateFlow<OrderDetailUiState> = _state.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    init {
        viewModelScope.launch { auth.user.collect { user -> _state.update { it.copy(currentUserId = user?.id) } } }
        load()
        viewModelScope.launch { changes.events.collect { load() } }
    }

    fun load() {
        viewModelScope.launch {
            val result = try {
                UiState.Success(checkout.order(orderId))
            } catch (e: Exception) {
                UiState.Error(e.toUserMessage())
            }
            _state.update { if (result is UiState.Error && it.order is UiState.Success) it else it.copy(order = result) }
        }
    }

    /** Confirm runs at once; cancelling and rejecting ask first because they refund money. */
    fun onAction(action: OrderAction) {
        if (action == OrderAction.CONFIRM) run(action) else _state.update { it.copy(pendingConfirmation = action) }
    }

    fun dismissConfirmation() = _state.update { it.copy(pendingConfirmation = null) }

    fun confirmPending() {
        val action = _state.value.pendingConfirmation ?: return
        _state.update { it.copy(pendingConfirmation = null) }
        run(action)
    }

    private fun run(action: OrderAction) {
        val order = (_state.value.order as? UiState.Success)?.data ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                val message = when (action) {
                    OrderAction.CONFIRM -> checkout.confirmOrder(order.id).let { "Pesanan dikonfirmasi" }
                    OrderAction.REJECT -> checkout.rejectOrder(order.id).let { "Pesanan ditolak, dana pembeli dikembalikan" }
                    OrderAction.CANCEL_ORDER -> checkout.cancelOrder(order.id).let { "Pesanan dibatalkan, dana dikembalikan" }
                    OrderAction.CANCEL_CHECKOUT -> checkout.cancel(order.checkoutId).let { "Checkout dibatalkan, stok dikembalikan" }
                    OrderAction.PAY -> return@launch
                }
                _messages.send(message)
            } catch (e: Exception) {
                _messages.send(e.toUserMessage())
            } finally {
                _state.update { it.copy(busy = false) }
                load()
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = appContainer
                OrderDetailViewModel(createSavedStateHandle(), container.checkoutRepository, container.authRepository, container.dataChanges)
            }
        }
    }
}
