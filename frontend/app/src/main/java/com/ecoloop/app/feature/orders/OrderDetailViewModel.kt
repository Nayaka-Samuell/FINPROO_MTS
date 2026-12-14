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
import kotlinx.coroutines.CancellationException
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

data class OrderDetailUiState(
    val order: UiState<OrderDto> = UiState.Loading,
    val currentUserId: String? = null,
    /** Destructive action waiting for the user's confirmation in a dialog. */
    val pendingConfirmation: OrderAction? = null,
    val busy: Boolean = false,
    /** Buyer's meetup QR while it is shown. */
    val qr: HandoverQr? = null,
    /** Seller is scanning the buyer's QR. */
    val scanning: Boolean = false,
    /** Seller's weigh-and-complete form while it is open. */
    val handoverForm: HandoverForm? = null,
    /** Buyer's notice after the seller completed the handover while the QR was shown. */
    val handoverDone: HandoverDone? = null,
) {
    val isBuyer: Boolean get() = (order as? UiState.Success)?.data?.buyerId == currentUserId
}

class OrderDetailViewModel(
    savedStateHandle: SavedStateHandle,
    private val checkout: CheckoutRepository,
    auth: AuthRepository,
    private val changes: DataChanges,
) : ViewModel() {
    private val orderId: String = checkNotNull(savedStateHandle[Routes.ORDER_ARG_ID])

    private val _state = MutableStateFlow(OrderDetailUiState(currentUserId = auth.user.value?.id))
    val state: StateFlow<OrderDetailUiState> = _state.asStateFlow()

    private var handoverWatch: Job? = null

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    init {
        viewModelScope.launch { auth.user.collect { user -> _state.update { it.copy(currentUserId = user?.id) } } }
        load()
        viewModelScope.launch { changes.events.collect { load() } }
        // While a parcel is on its way the simulated courier advances on the server; refresh to show it.
        viewModelScope.launch {
            while (true) {
                delay(TRACKING_REFRESH_MS)
                if ((_state.value.order as? UiState.Success)?.data?.status == "SHIPPED") load()
            }
        }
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
        when (action) {
            OrderAction.CONFIRM -> run(action)
            OrderAction.SHOW_QR -> showQr()
            OrderAction.HANDOVER -> _state.update { it.copy(scanning = true) }
            else -> _state.update { it.copy(pendingConfirmation = action) }
        }
    }

    /** Fetches a fresh token; also used to replace an expired QR. */
    fun showQr() {
        val order = (_state.value.order as? UiState.Success)?.data ?: return
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                val token = checkout.handoverToken(order.id)
                _state.update { it.copy(qr = HandoverQr(token.token, token.expiresAt)) }
                watchHandover()
            } catch (e: Exception) {
                _messages.send(e.toUserMessage())
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    /** While the QR is shown, checks the order so the buyer sees the seller's scan without refreshing. */
    private fun watchHandover() {
        if (handoverWatch?.isActive == true) return
        handoverWatch = viewModelScope.launch {
            while (_state.value.qr != null) {
                delay(HANDOVER_POLL_MS)
                // A failed check (flaky connection) is retried on the next tick.
                val latest = try { checkout.order(orderId) } catch (e: CancellationException) { throw e } catch (_: Exception) { continue }
                if (_state.value.qr == null) break
                if (latest.status == "CONFIRMED") continue
                _state.update { it.copy(qr = null, order = UiState.Success(latest), handoverDone = handoverDone(latest)) }
                changes.notifyChanged()
            }
        }
    }

    fun dismissQr() {
        handoverWatch?.cancel()
        _state.update { it.copy(qr = null) }
        load()
    }

    fun dismissHandoverDone() = _state.update { it.copy(handoverDone = null) }

    fun onTokenScanned(token: String) = openHandoverForm(token)

    fun openManualEntry() = openHandoverForm("")

    fun dismissScan() = _state.update { it.copy(scanning = false) }

    private fun openHandoverForm(token: String) {
        val order = (_state.value.order as? UiState.Success)?.data ?: return
        _state.update { it.copy(scanning = false, handoverForm = HandoverForm(order.items, token = token.trim())) }
    }

    fun onHandoverToken(token: String) = _state.update { s -> s.copy(handoverForm = s.handoverForm?.copy(token = token, serverError = null)) }

    fun onHandoverWeight(itemId: String, raw: String) =
        _state.update { s -> s.copy(handoverForm = s.handoverForm?.let { it.copy(weights = it.weights + (itemId to raw), serverError = null) }) }

    fun dismissHandoverForm() = _state.update { s -> if (s.handoverForm?.submitting == true) s else s.copy(handoverForm = null) }

    fun submitHandover() {
        val order = (_state.value.order as? UiState.Success)?.data ?: return
        val form = _state.value.handoverForm ?: return
        if (form.submitting) return
        if (!form.isValid) {
            _state.update { it.copy(handoverForm = form.copy(showErrors = true)) }
            return
        }
        _state.update { it.copy(handoverForm = form.copy(submitting = true)) }
        viewModelScope.launch {
            try {
                val done = checkout.completeHandover(order.id, form.token.trim(), form.request())
                _state.update { it.copy(handoverForm = null, order = UiState.Success(done)) }
                _messages.send(
                    if (done.refundedAmount > 0) "Serah terima selesai, selisih dikembalikan ke pembeli" else "Serah terima selesai, dana cair",
                )
            } catch (e: Exception) {
                _state.update { s -> s.copy(handoverForm = s.handoverForm?.copy(submitting = false, serverError = e.toUserMessage())) }
            }
        }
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
                    OrderAction.SHIP -> checkout.shipOrder(order.id).let { "Pesanan diserahkan ke kurir simulasi" }
                    OrderAction.RECEIVE -> checkout.receiveOrder(order.id).let { "Pesanan selesai, dana cair ke penjual" }
                    OrderAction.PAY, OrderAction.SHOW_QR, OrderAction.HANDOVER -> return@launch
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
        private const val TRACKING_REFRESH_MS = 15_000L
        private const val HANDOVER_POLL_MS = 3_000L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = appContainer
                OrderDetailViewModel(createSavedStateHandle(), container.checkoutRepository, container.authRepository, container.dataChanges)
            }
        }
    }
}
