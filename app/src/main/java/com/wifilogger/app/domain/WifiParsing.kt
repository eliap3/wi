package com.wifilogger.app.domain

import com.wifilogger.app.domain.model.WifiBand
import java.util.Locale

/**
 * Funzioni pure per interpretare i dati grezzi di ScanResult:
 * banda, canale, sicurezza, normalizzazione di SSID/BSSID e MAC randomizzati.
 */
object WifiParsing {

    private val MAC_REGEX = Regex("^[0-9A-F]{2}(:[0-9A-F]{2}){5}$")

    fun bandOf(frequencyMhz: Int): WifiBand = when (frequencyMhz) {
        in 2400..2500 -> WifiBand.BAND_2_4
        in 4900..5899 -> WifiBand.BAND_5
        in 5925..7125 -> WifiBand.BAND_6
        else -> WifiBand.OTHER
    }

    fun channelOf(frequencyMhz: Int): Int = when {
        frequencyMhz == 2484 -> 14
        frequencyMhz in 2412..2472 -> (frequencyMhz - 2407) / 5
        frequencyMhz in 4900..5899 -> (frequencyMhz - 5000) / 5
        frequencyMhz == 5935 -> 2
        frequencyMhz in 5955..7115 -> (frequencyMhz - 5950) / 5
        else -> 0
    }

    /**
     * Converte la stringa "capabilities" (es. "[WPA2-PSK-CCMP][RSN-SAE-CCMP][ESS]")
     * in una categoria leggibile.
     */
    fun securityOf(capabilities: String): String {
        val c = capabilities.uppercase(Locale.ROOT)
        val hasSae = "SAE" in c || "WPA3" in c
        return when {
            "EAP" in c && (hasSae || "SUITE_B" in c || "SUITE-B" in c) -> "WPA3-Enterprise"
            "EAP" in c -> "WPA2-Enterprise"
            hasSae && "PSK" in c -> "WPA2/WPA3"
            hasSae -> "WPA3"
            "OWE" in c -> "OWE"
            "RSN" in c || "WPA2" in c -> "WPA2"
            "WPA" in c -> "WPA"
            "WEP" in c -> "WEP"
            else -> "Open"
        }
    }

    /** Reti considerate insicure: nessuna cifratura o WEP. */
    fun isInsecure(security: String): Boolean = security == "Open" || security == "WEP"

    /** Rimuove virgolette e marcatori usati da Android per le reti nascoste. */
    fun cleanSsid(raw: String?): String {
        if (raw == null) return ""
        var s = raw
        if (s.length >= 2 && s.startsWith('"') && s.endsWith('"')) s = s.substring(1, s.length - 1)
        if (s == "<unknown ssid>") return ""
        s = s.trim('\u0000')
        return s
    }

    /** BSSID normalizzato in maiuscolo; null se non è un MAC valido. */
    fun normalizeBssid(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val s = raw.trim().uppercase(Locale.ROOT)
        return if (MAC_REGEX.matches(s)) s else null
    }

    /** Primi 3 byte del MAC in esadecimale (es. "3CA62F"). */
    fun ouiOf(bssid: String): String =
        bssid.replace(":", "").replace("-", "").take(6).uppercase(Locale.ROOT)

    /**
     * Un MAC è "localmente amministrato" (tipicamente randomizzato o virtuale)
     * quando il secondo bit meno significativo del primo byte vale 1.
     */
    fun isRandomizedMac(bssid: String): Boolean {
        val first = bssid.take(2).toIntOrNull(16) ?: return false
        return first and 0x02 != 0
    }

    /** Numero di tacche (0-4) per un dato RSSI. */
    fun signalLevel(rssi: Int): Int = when {
        rssi >= -55 -> 4
        rssi >= -67 -> 3
        rssi >= -78 -> 2
        rssi >= -88 -> 1
        else -> 0
    }
}
