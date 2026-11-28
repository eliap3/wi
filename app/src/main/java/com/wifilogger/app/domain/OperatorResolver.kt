package com.wifilogger.app.domain

import com.wifilogger.app.domain.model.OperatorGuess
import com.wifilogger.app.domain.model.SsidRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Stima operatore e produttore di una rete:
 *  1. operatore: prima regola SSID (regex, case-insensitive) che corrisponde;
 *  2. produttore: prefisso OUI del BSSID, oppure "MAC randomizzato".
 */
class OperatorResolver(private val ouiDatabase: OuiDatabase) {

    private data class CompiledRule(val regex: Regex, val operatorName: String)

    @Volatile
    private var compiled: List<CompiledRule> = emptyList()

    private val ready = CompletableDeferred<Unit>()

    /** Aggiorna le regole attive. Le regex non valide vengono ignorate. */
    fun updateRules(rules: List<SsidRule>) {
        compiled = rules
            .filter { it.enabled }
            .sortedWith(compareBy<SsidRule> { it.priority }.thenBy { it.id })
            .mapNotNull { rule ->
                runCatching {
                    CompiledRule(Regex(rule.pattern, RegexOption.IGNORE_CASE), rule.operatorName)
                }.getOrNull()
            }
        ready.complete(Unit)
    }

    /** Attende (al massimo qualche secondo) che regole e database OUI siano pronti. */
    suspend fun awaitReady() {
        withTimeoutOrNull(READY_TIMEOUT_MS) { ready.await() }
        ouiDatabase.preload()
    }

    fun operatorFromSsid(ssid: String): String? {
        if (ssid.isBlank()) return null
        return compiled.firstOrNull { it.regex.containsMatchIn(ssid) }?.operatorName
    }

    suspend fun vendorFromBssid(bssid: String): String? =
        if (WifiParsing.isRandomizedMac(bssid)) RANDOMIZED_MAC else ouiDatabase.lookup(bssid)

    suspend fun resolve(ssid: String, bssid: String): OperatorGuess =
        OperatorGuess(operator = operatorFromSsid(ssid), vendor = vendorFromBssid(bssid))

    companion object {
        const val UNKNOWN = "Sconosciuto"
        const val RANDOMIZED_MAC = "MAC randomizzato"
        private const val READY_TIMEOUT_MS = 5_000L

        /** Etichetta sintetica "operatore/brand" mostrata nella tabella. */
        fun displayBrand(operator: String?, vendor: String?): String =
            operator ?: vendor ?: UNKNOWN
    }
}
