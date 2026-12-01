package com.ecoloop.app.feature.orders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ecoloop.app.appContainer
import com.ecoloop.app.data.remote.dto.OrderDto
import com.ecoloop.app.data.repository.CheckoutRepository
import com.ecoloop.app.data.repository.DataChanges
import com.ecoloop.app.data.repository.toUserMessage
import com.ecoloop.app.ui.UiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OrdersUiState(
    val selling: Boolean = false,
    val buying: UiState<List<OrderDto>> = UiState.Loading,
    val sold: UiState<List<OrderDto>> = UiState.Loading,
    val refreshing: Boolean = false,
) {
    val current: UiState<List<OrderDto>> get() = if (selling) sold else buying
}

class OrdersViewModel(private val checkout: CheckoutRepository, changes: DataChanges) : ViewModel() {
    private val _state = MutableStateFlow(OrdersUiState())
    val state: StateFlow<OrdersUiState> = _state.asStateFlow()

    init {
        load(selling = false)
        load(selling = true)
        viewModelScope.launch { changes.events.collect { refresh() } }
    }

    fun selectTab(selling: Boolean) = _state.update { it.copy(selling = selling) }

    fun refresh() {
        _state.update { it.copy(refreshing = true) }
        load(selling = false)
        load(selling = true)
    }

    fun retry() = load(_state.value.selling)

    private fun load(selling: Boolean) {
        viewModelScope.launch {
            val result = try {
                UiState.Success(checkout.orders(selling))
            } catch (e: Exception) {
                UiState.Error(e.toUserMessage())
            }
            _state.update {
                // A failed background refresh keeps the list that is already shown.
                val keep = result is UiState.Error && (if (selling) it.sold else it.buying) is UiState.Success
                when {
                    keep -> it.copy(refreshing = false)
                    selling -> it.copy(sold = result, refreshing = false)
                    else -> it.copy(buying = result, refreshing = false)
                }
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = appContainer
                OrdersViewModel(container.checkoutRepository, container.dataChanges)
            }
        }
    }
}
