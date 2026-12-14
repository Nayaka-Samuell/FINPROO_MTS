package com.ecoloop.app.feature.impact

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.ecoloop.app.appContainer
import com.ecoloop.app.data.remote.dto.ImpactDto
import com.ecoloop.app.data.remote.dto.OrderDto
import com.ecoloop.app.data.repository.AccountRepository
import com.ecoloop.app.data.repository.CheckoutRepository
import com.ecoloop.app.data.repository.DataChanges
import com.ecoloop.app.data.repository.toUserMessage
import com.ecoloop.app.ui.UiState
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ImpactFilter(val label: String) { ALL("Semua"), SOLD("Terjual"), BOUGHT("Dibeli") }

/** One completed order in the impact history, from this account's side. */
data class ImpactHistoryItem(val order: OrderDto, val sold: Boolean, val kg: Double)

data class ImpactContent(val impact: ImpactDto, val history: List<ImpactHistoryItem>)

data class ImpactUiState(
    val content: UiState<ImpactContent> = UiState.Loading,
    val filter: ImpactFilter = ImpactFilter.ALL,
    val isRefreshing: Boolean = false,
) {
    val visibleHistory: List<ImpactHistoryItem>
        get() = (content as? UiState.Success)?.data?.history.orEmpty().filterBy(filter)
}

/** Kg that changed hands: the weighed kg for meetups, the ordered kg otherwise (same rule as the server). */
fun handedOverKg(order: OrderDto): Double = order.items.sumOf { it.actualKg ?: it.kg }

/** Completed orders only, newest first. */
fun impactHistory(selling: List<OrderDto>, buying: List<OrderDto>): List<ImpactHistoryItem> =
    (selling.map { ImpactHistoryItem(it, sold = true, kg = handedOverKg(it)) } + buying.map { ImpactHistoryItem(it, sold = false, kg = handedOverKg(it)) })
        .filter { it.order.status == "COMPLETED" }
        .sortedByDescending { it.order.completedAt ?: it.order.createdAt }

fun List<ImpactHistoryItem>.filterBy(filter: ImpactFilter): List<ImpactHistoryItem> = when (filter) {
    ImpactFilter.ALL -> this
    ImpactFilter.SOLD -> filter { it.sold }
    ImpactFilter.BOUGHT -> filter { !it.sold }
}

class ImpactViewModel(
    private val account: AccountRepository,
    private val checkout: CheckoutRepository,
    changes: DataChanges,
) : ViewModel() {

    private val _state = MutableStateFlow(ImpactUiState())
    val state: StateFlow<ImpactUiState> = _state.asStateFlow()

    init {
        load()
        viewModelScope.launch { changes.events.collect { load() } }
    }

    fun refresh() {
        _state.update { it.copy(isRefreshing = true) }
        load()
    }

    fun select(filter: ImpactFilter) = _state.update { it.copy(filter = filter) }

    fun load() {
        viewModelScope.launch {
            if (_state.value.content !is UiState.Success) _state.update { it.copy(content = UiState.Loading) }
            val result = try {
                UiState.Success(fetch())
            } catch (e: Exception) {
                UiState.Error(e.toUserMessage())
            }
            _state.update { it.copy(content = result, isRefreshing = false) }
        }
    }

    private suspend fun fetch(): ImpactContent = coroutineScope {
        val impact = async { account.impact() }
        val selling = async { checkout.orders(selling = true) }
        val buying = async { checkout.orders(selling = false) }
        ImpactContent(impact.await(), impactHistory(selling.await(), buying.await()))
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = appContainer
                ImpactViewModel(container.accountRepository, container.checkoutRepository, container.dataChanges)
            }
        }
    }
}
