package com.wifilogger.app.domain.model

/** Bande WiFi riconosciute. */
enum class WifiBand(val label: String) {
    BAND_2_4("2.4 GHz"),
    BAND_5("5 GHz"),
    BAND_6("6 GHz"),
    OTHER("Altro");

    companion object {
        /** Etichette nell'ordine in cui mostrarle nei filtri e nei grafici. */
        val orderedLabels: List<String> = listOf(BAND_2_4.label, BAND_5.label, BAND_6.label)
    }
}

/** Un singolo avvistamento di una rete in un risultato di scansione. */
data class WifiSighting(
    val bssid: String,
    val ssid: String,
    val rssi: Int,
    val frequency: Int,
    val capabilities: String,
    /** Momento reale del rilevamento (epoch ms), calcolato dal timestamp del ScanResult. */
    val seenAt: Long,
    /** Produttori riconosciuti negli Information Element del beacon (Android 11+). */
    val ieVendors: Set<String> = emptySet(),
)

/** Regola SSID -> operatore, come vista dal dominio. */
data class SsidRule(
    val id: Long = 0,
    val pattern: String,
    val operatorName: String,
    val priority: Int,
    val enabled: Boolean = true,
)

/** Esito della registrazione di un blocco di avvistamenti. */
data class RecordResult(
    val inserted: Int,
    val updated: Int,
)

/** Stima operatore/produttore di una rete. */
data class OperatorGuess(
    val operator: String?,
    val vendor: String?,
)
