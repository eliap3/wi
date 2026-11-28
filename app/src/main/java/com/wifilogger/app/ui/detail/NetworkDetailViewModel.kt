package com.wifilogger.app.ui.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wifilogger.app.WifiLoggerApp
import com.wifilogger.app.data.db.NetworkEntity
import com.wifilogger.app.data.db.ObservationEntity
import com.wifilogger.app.data.repository.NetworkRepository
import com.wifilogger.app.service.WifiScanner
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

enum class HistoryRange(val label: String, val millis: Long?) {
    DAY("24 ore", 24L * 3_600_000),
    WEEK("7 giorni", 7L * 24 * 3_600_000),
    MONTH("30 giorni", 30L * 24 * 3_600_000),
    ALL("Tutto", null),
}

@OptIn(ExperimentalCoroutinesApi::class)
class NetworkDetailViewModel(
    savedStateHandle: SavedStateHandle,
    repository: NetworkRepository,
    scanner: WifiScanner,
) : ViewModel() {

    val bssid: String = checkNotNull(savedStateHandle.get<String>("bssid")) { "BSSID mancante" }

    private val range = MutableStateFlow(HistoryRange.WEEK)
    val selectedRange: StateFlow<HistoryRange> = range.asStateFlow()

    /** null = ancora in caricamento; Result con valore null = rete non trovata. */
    val network: StateFlow<Result<NetworkEntity?>?> = repository.observeNetwork(bssid)
        .map { Result.success(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val history: StateFlow<List<ObservationEntity>> = range
        .flatMapLatest { r ->
            val since = r.millis?.let { System.currentTimeMillis() - it } ?: 0L
            repository.observeHistory(bssid, since)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val inRange: StateFlow<Boolean> = scanner.state
        .map { bssid in it.inRangeBssids }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun setRange(value: HistoryRange) {
        range.value = value
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as WifiLoggerApp).container
                NetworkDetailViewModel(createSavedStateHandle(), container.networkRepository, container.wifiScanner)
            }
        }
    }
}
