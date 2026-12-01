package com.ecoloop.app.feature.cart

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ecoloop.app.appContainer
import com.ecoloop.app.data.remote.dto.CartDto
import com.ecoloop.app.data.remote.dto.CartItemDto
import com.ecoloop.app.data.repository.CartRepository
import com.ecoloop.app.data.repository.CheckoutRepository
import com.ecoloop.app.data.repository.DraftLine
import com.ecoloop.app.data.repository.toUserMessage
import com.ecoloop.app.feature.checkout.validateCheckoutKg
import com.ecoloop.app.ui.UiState
import com.ecoloop.app.ui.dataOrNull
import com.ecoloop.app.ui.kgInput
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.math.BigDecimal

/** Kg editor for one cart item. */
data class KgEdit(val item: CartItemDto, val input: String, val submitting: Boolean = false) {
    val error: String? get() = validateCheckoutKg(input, item.minOrderKg, item.availableKg).error
}

data class CartUiState(
    val cart: UiState<CartDto> = UiState.Loading,
    /** Listing ids ticked for checkout; items with a problem can never be ticked. */
    val selected: Set<String> = emptySet(),
    val editing: KgEdit? = null,
    val confirmRemove: CartItemDto? = null,
    val busy: Boolean = false,
) {
    val selectedItems: List<Pair<String, CartItemDto>>
        get() = cart.dataOrNull?.sellers.orEmpty().flatMap { seller ->
            seller.items.filter { it.listingId in selected }.map { seller.sellerName to it }
        }
}

class CartViewModel(
    private val cart: CartRepository,
    private val checkout: CheckoutRepository,
) : ViewModel() {
    private val _state = MutableStateFlow(CartUiState())
    val state: StateFlow<CartUiState> = _state.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            if (_state.value.cart !is UiState.Success) _state.update { it.copy(cart = UiState.Loading) }
            try {
                apply(cart.cart(), selectNew = true)
            } catch (e: Exception) {
                if (_state.value.cart is UiState.Success) _messages.send(e.toUserMessage())
                else _state.update { it.copy(cart = UiState.Error(e.toUserMessage())) }
            }
        }
    }

    /** Keeps the user's ticks; new loads tick every item that can be checked out. */
    private fun apply(data: CartDto, selectNew: Boolean) {
        val valid = data.sellers.flatMap { it.items }.filter { it.problem == null }.map { it.listingId }.toSet()
        _state.update {
            val selected = if (selectNew && it.cart !is UiState.Success) valid else it.selected intersect valid
            it.copy(cart = UiState.Success(data), selected = selected)
        }
    }

    fun toggle(item: CartItemDto) {
        if (item.problem != null) return
        _state.update { state ->
            val selected = if (item.listingId in state.selected) state.selected - item.listingId else state.selected + item.listingId
            state.copy(selected = selected)
        }
    }

    fun startEdit(item: CartItemDto) = _state.update { it.copy(editing = KgEdit(item, kgInput(item.kg))) }
    fun onEditInput(value: String) = _state.update { it.copy(editing = it.editing?.copy(input = value)) }
    fun dismissEdit() = _state.update { if (it.editing?.submitting == true) it else it.copy(editing = null) }

    fun saveEdit() {
        val edit = _state.value.editing ?: return
        val kg = validateCheckoutKg(edit.input, edit.item.minOrderKg, edit.item.availableKg).value ?: return
        _state.update { it.copy(editing = edit.copy(submitting = true)) }
        viewModelScope.launch {
            try {
                apply(cart.put(edit.item.listingId, kg), selectNew = false)
                _state.update { it.copy(editing = null) }
            } catch (e: Exception) {
                _state.update { it.copy(editing = it.editing?.copy(submitting = false)) }
                _messages.send(e.toUserMessage())
            }
        }
    }

    fun askRemove(item: CartItemDto) = _state.update { it.copy(confirmRemove = item) }
    fun dismissRemove() = _state.update { it.copy(confirmRemove = null) }

    fun remove() {
        val item = _state.value.confirmRemove ?: return
        _state.update { it.copy(confirmRemove = null, busy = true) }
        viewModelScope.launch {
            try {
                apply(cart.remove(item.listingId), selectNew = false)
                _messages.send("${item.title} dihapus dari keranjang")
            } catch (e: Exception) {
                _messages.send(e.toUserMessage())
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    /** Hands the ticked items to the checkout screen; returns false when nothing is ticked. */
    fun prepareCheckout(): Boolean {
        val data = _state.value.cart.dataOrNull ?: return false
        val lines = data.sellers.flatMap { seller ->
            seller.items.filter { it.listingId in _state.value.selected }.map { item ->
                DraftLine(
                    listingId = item.listingId, title = item.title, sellerId = seller.sellerId, sellerName = seller.sellerName,
                    kg = BigDecimal.valueOf(item.kg).setScale(2), allowShip = item.allowShip, allowMeetup = item.allowMeetup,
                )
            }
        }
        checkout.draft = lines
        return lines.isNotEmpty()
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = appContainer
                CartViewModel(container.cartRepository, container.checkoutRepository)
            }
        }
    }
}
