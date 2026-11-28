package com.wifilogger.app.ui.networks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.wifilogger.app.WifiLoggerApp
import com.wifilogger.app.data.db.NetworkEntity
import com.wifilogger.app.data.repository.NetworkFilters
import com.wifilogger.app.data.repository.NetworkQuery
import com.wifilogger.app.data.repository.NetworkRepository
import com.wifilogger.app.data.repository.SortColumn
import com.wifilogger.app.service.ScannerState
import com.wifilogger.app.service.WifiScanner
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class NetworksUiState(
    val sort: SortColumn = SortColumn.LAST_SEEN,
    val ascending: Boolean = false,
    val filters: NetworkFilters = NetworkFilters(),
    val totalCount: Int = 0,
    val matchingCount: Int = 0,
    val availableOperators: List<String> = emptyList(),
    val availableSecurities: List<String> = emptyList(),
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class NetworksViewModel(
    private val repository: NetworkRepository,
    private val scanner: WifiScanner,
) : ViewModel() {

    private val search = MutableStateFlow("")
    private val sort = MutableStateFlow(SortColumn.LAST_SEEN to false)
    private val filters = MutableStateFlow(NetworkFilters())

    private val query: Flow<NetworkQuery> = combine(
        search.debounce { if (it.isEmpty()) 0L else SEARCH_DEBOUNCE_MS },
        sort,
        filters,
    ) { s, (column, ascending), f -> NetworkQuery(s.trim(), column, ascending, f) }
        .distinctUntilChanged()

    /** Lista paginata: Room carica solo le righe visibili (+ prefetch). */
    val networks: Flow<PagingData<NetworkEntity>> =
        query.flatMapLatest { repository.pagedNetworks(it) }.cachedIn(viewModelScope)

    val uiState: StateFlow<NetworksUiState> = combine(
        sort,
        filters,
        repository.observeTotal(),
        query.flatMapLatest { repository.countMatching(it) },
        combine(repository.observeOperators(), repository.observeSecurities()) { o, s -> o to s },
    ) { (column, ascending), f, total, matching, (operators, securities) ->
        NetworksUiState(
            sort = column,
            ascending = ascending,
            filters = f,
            totalCount = total,
            matchingCount = matching,
            availableOperators = operators,
            availableSecurities = securities,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NetworksUiState())

    val scannerState: StateFlow<ScannerState> = scanner.state
    val messages: SharedFlow<String> = scanner.messages

    fun onSearchChange(value: String) {
        search.value = value
    }

    /** Tocco sull'intestazione: stessa colonna inverte il verso, nuova colonna usa il verso naturale. */
    fun onSortClick(column: SortColumn) {
        val (current, ascending) = sort.value
        sort.value = if (current == column) column to !ascending else column to column.defaultAscending
    }

    fun setFilters(newFilters: NetworkFilters) {
        filters.value = newFilters
    }

    fun refresh() {
        viewModelScope.launch { scanner.scanNow() }
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 250L

        val Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as WifiLoggerApp).container
                NetworksViewModel(container.networkRepository, container.wifiScanner)
            }
        }
    }
}
