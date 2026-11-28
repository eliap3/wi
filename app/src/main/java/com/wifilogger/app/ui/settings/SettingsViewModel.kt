package com.wifilogger.app.ui.settings

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wifilogger.app.WifiLoggerApp
import com.wifilogger.app.data.repository.AppSettings
import com.wifilogger.app.data.repository.NetworkRepository
import com.wifilogger.app.data.repository.SettingsRepository
import com.wifilogger.app.service.WifiScanService
import com.wifilogger.app.service.WifiScanner
import com.wifilogger.app.util.ExportFormat
import com.wifilogger.app.util.ExportManager
import com.wifilogger.app.util.PermissionUtils
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface SettingsEvent {
    data class Message(val text: String) : SettingsEvent
    data class Share(val uri: Uri, val mimeType: String) : SettingsEvent
    data object NeedPermissions : SettingsEvent
}

class SettingsViewModel(
    private val appContext: Context,
    private val settingsRepository: SettingsRepository,
    private val networkRepository: NetworkRepository,
    private val exportManager: ExportManager,
    private val scanner: WifiScanner,
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    val totalNetworks: StateFlow<Int> = networkRepository.observeTotal()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _busy = MutableStateFlow(false)
    /** true durante esportazioni e cancellazioni. */
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _events = Channel<SettingsEvent>(Channel.BUFFERED)
    val events: Flow<SettingsEvent> = _events.receiveAsFlow()

    fun setServiceEnabled(enabled: Boolean) = viewModelScope.launch {
        if (enabled) {
            if (!PermissionUtils.canScan(appContext)) {
                _events.send(SettingsEvent.NeedPermissions)
                return@launch
            }
            settingsRepository.setServiceEnabled(true)
            if (!WifiScanService.start(appContext)) {
                settingsRepository.setServiceEnabled(false)
                _events.send(SettingsEvent.Message("Android non ha consentito l'avvio del servizio"))
                return@launch
            }
            if (!PermissionUtils.hasBackgroundLocation(appContext)) {
                _events.send(
                    SettingsEvent.Message(
                        "Suggerimento: imposta la posizione su \"Consenti sempre\" per scansioni affidabili in background"
                    )
                )
            }
        } else {
            settingsRepository.setServiceEnabled(false)
            WifiScanService.stop(appContext)
        }
    }

    fun setStartOnBoot(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setStartOnBoot(enabled)
    }

    fun setForegroundInterval(seconds: Int) = viewModelScope.launch {
        settingsRepository.setForegroundInterval(seconds)
        scanner.kick()
    }

    fun setBackgroundInterval(minutes: Int) = viewModelScope.launch {
        settingsRepository.setBackgroundInterval(minutes)
        scanner.kick()
    }

    fun setGpsEnabled(enabled: Boolean) = viewModelScope.launch {
        settingsRepository.setGpsEnabled(enabled)
        scanner.kick()
    }

    fun exportTo(uri: Uri, format: ExportFormat) = runBusy {
        val count = exportManager.exportToUri(uri, format)
        _events.send(SettingsEvent.Message("Esportate $count reti in ${format.name}"))
    }

    fun share(format: ExportFormat) = runBusy {
        val uri = exportManager.createShareableFile(format)
        _events.send(SettingsEvent.Share(uri, format.mimeType))
    }

    fun clearAllData() = runBusy {
        networkRepository.clearAll()
        _events.send(SettingsEvent.Message("Tutti i dati sono stati cancellati"))
    }

    private fun runBusy(block: suspend () -> Unit) = viewModelScope.launch {
        _busy.value = true
        try {
            block()
        } catch (e: Exception) {
            _events.send(SettingsEvent.Message("Errore: ${e.localizedMessage ?: e.javaClass.simpleName}"))
        } finally {
            _busy.value = false
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as WifiLoggerApp
                val c = app.container
                SettingsViewModel(app, c.settingsRepository, c.networkRepository, c.exportManager, c.wifiScanner)
            }
        }
    }
}
