package com.wifilogger.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wifilogger.app.WifiLoggerApp
import com.wifilogger.app.data.repository.SsidRuleRepository
import com.wifilogger.app.domain.model.SsidRule
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Gestione delle regole SSID. Dopo ogni modifica l'AppContainer ricalcola
 * automaticamente l'operatore di tutte le reti già salvate.
 */
class SsidRulesViewModel(private val repository: SsidRuleRepository) : ViewModel() {

    val rules: StateFlow<List<SsidRule>> = repository.observeRules()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _testSsid = MutableStateFlow("")
    val testSsid: StateFlow<String> = _testSsid.asStateFlow()

    /** Risultato della prova: nome operatore, "Nessuna regola" o null se il campo è vuoto. */
    val testResult: StateFlow<String?> = combine(rules, _testSsid) { list, ssid ->
        if (ssid.isBlank()) return@combine null
        list.asSequence()
            .filter { it.enabled }
            .sortedWith(compareBy<SsidRule> { it.priority }.thenBy { it.id })
            .firstOrNull { rule ->
                runCatching { Regex(rule.pattern, RegexOption.IGNORE_CASE).containsMatchIn(ssid) }.getOrDefault(false)
            }
            ?.let { "${it.operatorName}  (regola: ${it.pattern})" }
            ?: "Nessuna regola corrisponde"
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setTestSsid(value: String) {
        _testSsid.value = value
    }

    fun save(rule: SsidRule) = viewModelScope.launch { repository.save(rule) }

    fun delete(rule: SsidRule) = viewModelScope.launch { repository.delete(rule) }

    fun toggle(rule: SsidRule, enabled: Boolean) = viewModelScope.launch {
        repository.save(rule.copy(enabled = enabled))
    }

    fun resetToDefaults() = viewModelScope.launch { repository.resetToDefaults() }

    /** Priorità suggerita per una nuova regola: dopo l'ultima esistente. */
    fun nextPriority(): Int = (rules.value.maxOfOrNull { it.priority } ?: 0) + 10

    companion object {
        /** Messaggio d'errore se la regex non è valida, altrimenti null. */
        fun validatePattern(pattern: String): String? {
            if (pattern.isBlank()) return "Il pattern non può essere vuoto"
            return try {
                Regex(pattern)
                null
            } catch (e: Exception) {
                "Espressione regolare non valida"
            }
        }

        val Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as WifiLoggerApp).container
                SsidRulesViewModel(container.ssidRuleRepository)
            }
        }
    }
}
