package com.ecoloop.app.feature.balance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ecoloop.app.appContainer
import com.ecoloop.app.data.remote.dto.BalanceDto
import com.ecoloop.app.data.remote.dto.BalanceOrderDto
import com.ecoloop.app.data.repository.AccountRepository
import com.ecoloop.app.data.repository.DataChanges
import com.ecoloop.app.data.repository.toUserMessage
import com.ecoloop.app.ui.UiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class BalanceFilter(val label: String) { ALL("Semua"), HELD("Ditahan"), RELEASED("Cair"), REFUNDED("Dikembalikan") }

fun List<BalanceOrderDto>.filterBy(filter: BalanceFilter): List<BalanceOrderDto> = when (filter) {
    BalanceFilter.ALL -> this
    BalanceFilter.HELD -> filter { it.held > 0 }
    BalanceFilter.RELEASED -> filter { it.released > 0 }
    BalanceFilter.REFUNDED -> filter { it.refunded > 0 }
}

/** One line explaining where an order's money is now. */
fun balanceNote(order: BalanceOrderDto): String = when {
    order.held > 0 && order.method == "SHIP" -> "Ditahan sampai pembeli menerima paket."
    order.held > 0 -> "Ditahan sampai serah terima QR selesai."
    order.released > 0 && order.refunded > 0 -> "Cair sesuai berat timbang; selisih dikembalikan ke pembeli."
    order.released > 0 -> "Sudah cair ke saldomu."
    order.refunded > 0 -> "Pesanan batal; dana dikembalikan ke pembeli."
    else -> "Belum ada dana."
}

data class BalanceUiState(
    val balance: UiState<BalanceDto> = UiState.Loading,
    val filter: BalanceFilter = BalanceFilter.ALL,
    val isRefreshing: Boolean = false,
) {
    val visibleOrders: List<BalanceOrderDto>
        get() = (balance as? UiState.Success)?.data?.orders.orEmpty().filterBy(filter)
}

class BalanceViewModel(private val account: AccountRepository, changes: DataChanges) : ViewModel() {
    private val _state = MutableStateFlow(BalanceUiState())
    val state: StateFlow<BalanceUiState> = _state.asStateFlow()

    init {
        load()
        viewModelScope.launch { changes.events.collect { load() } }
    }

    fun refresh() {
        _state.update { it.copy(isRefreshing = true) }
        load()
    }

    fun select(filter: BalanceFilter) = _state.update { it.copy(filter = filter) }

    fun load() {
        viewModelScope.launch {
            val result = try {
                UiState.Success(account.balance())
            } catch (e: Exception) {
                UiState.Error(e.toUserMessage())
            }
            _state.update { s ->
                // Keep showing the last good numbers if a refresh fails.
                val next = if (result is UiState.Error && s.balance is UiState.Success) s.balance else result
                s.copy(balance = next, isRefreshing = false)
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { BalanceViewModel(appContainer.accountRepository, appContainer.dataChanges) }
        }
    }
}
