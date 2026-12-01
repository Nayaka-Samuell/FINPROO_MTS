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
import com.ecoloop.app.data.repository.CatalogRepository
import com.ecoloop.app.data.repository.toUserMessage
import com.ecoloop.app.ui.UiState
import com.ecoloop.app.ui.dataOrNull
import com.ecoloop.app.ui.navigation.Routes
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DetailUiState(
    val listing: UiState<ListingDto> = UiState.Loading,
    val currentUserId: String? = null,
) {
    val isOwnListing: Boolean
        get() = listing.dataOrNull?.supplierId != null && listing.dataOrNull?.supplierId == currentUserId
}

class DetailViewModel(
    savedStateHandle: SavedStateHandle,
    private val catalog: CatalogRepository,
    auth: AuthRepository,
) : ViewModel() {

    private val listingId: String = checkNotNull(savedStateHandle[Routes.DETAIL_ARG_ID])

    private val _state = MutableStateFlow(DetailUiState())
    val state: StateFlow<DetailUiState> = _state.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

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

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = appContainer
                DetailViewModel(
                    createSavedStateHandle(),
                    container.catalogRepository,
                    container.authRepository,
                )
            }
        }
    }
}
