package com.wifilogger.app.domain

import com.wifilogger.app.domain.model.WifiBand

/**
 * Stima euristica dei possibili ponti radio (collegamenti punto-punto / WISP) a 5 GHz.
 *
 * Un telefono vede un ponte radio solo se trasmette beacon WiFi standard e se il
 * telefono si trova nel fascio dell'antenna: il risultato è un indizio, non una certezza.
 *
 * Punteggio: >= [POSSIBLE] possibile ponte radio, >= [PROBABLE] probabile.
 */
object RadioLinkDetector {

    const val POSSIBLE = 2
    const val PROBABLE = 3

    data class Result(val score: Int, val reason: String?)

    /** Parole chiave nei nomi dei produttori di apparati radio da esterno. */
    private val INFRA_VENDOR_KEYS = listOf(
        "ubiquiti", "mikrotik", "cambium", "mimosa", "ligowave", "deliberant",
        "alvarion", "siklu", "radwin", "airspan", "tarana", "intracom",
    )

    /** OUI usati negli Information Element "vendor specific" dei beacon. */
    private val IE_OUIS = mapOf(
        "00156D" to "Ubiquiti",
        "002722" to "Ubiquiti",
        "000C42" to "MikroTik",
        "000456" to "Cambium",
    )

    private val SSID_KEYWORDS = Regex(
        "(^|[^a-z0-9])(ptp|ptmp|p2p|bridge|backhaul|ponte|wisp|airmax|nano ?station|nano ?beam|" +
            "lite ?beam|power ?beam|rocket|air ?fiber|air ?grid|sxt|lhg|qrt|eolo|linkem|opnet|wds)([^a-z]|$)",
        RegexOption.IGNORE_CASE,
    )
    private val LINK_WORD = Regex("[-_ ]link([-_ 0-9]|$)", RegexOption.IGNORE_CASE)
    private val ROUTER_BRANDS_WITH_LINK = Regex("(tp|d)-?link", RegexOption.IGNORE_CASE)

    fun ieVendorForOui(oui: String): String? = IE_OUIS[oui]

    fun classify(ssid: String, frequency: Int, vendor: String?, ieVendors: Collection<String>): Result {
        if (WifiParsing.bandOf(frequency) != WifiBand.BAND_5) return Result(0, null)

        var score = 0
        val reasons = mutableListOf<String>()

        if (ieVendors.isNotEmpty()) {
            score += 3
            reasons += "il beacon contiene estensioni ${ieVendors.joinToString(", ")}"
        }
        val v = vendor?.lowercase()
        if (v != null && INFRA_VENDOR_KEYS.any { it in v }) {
            score += 2
            reasons += "produttore di apparati radio da esterno ($vendor)"
        }
        if (hasLinkName(ssid)) {
            score += 2
            reasons += "nome tipico di un collegamento radio"
        }
        if (!isStandard5GhzChannel(frequency)) {
            score += 2
            reasons += "frequenza fuori dai canali standard ($frequency MHz)"
        } else if (frequency >= 5745) {
            score += 1
            reasons += "banda alta 5,8 GHz (canale ${WifiParsing.channelOf(frequency)})"
        }
        if (ssid.isEmpty()) {
            score += 1
            reasons += "SSID nascosto"
        }
        return Result(score, if (score >= POSSIBLE) reasons.joinToString("; ") else null)
    }

    fun isPossible(score: Int) = score >= POSSIBLE

    fun label(score: Int): String? = when {
        score >= PROBABLE -> "Probabile ponte radio"
        score >= POSSIBLE -> "Possibile ponte radio"
        else -> null
    }

    private fun hasLinkName(ssid: String): Boolean {
        if (ssid.isEmpty()) return false
        if (SSID_KEYWORDS.containsMatchIn(ssid)) return true
        return LINK_WORD.containsMatchIn(ssid) && !ROUTER_BRANDS_WITH_LINK.containsMatchIn(ssid)
    }

    /** Canali da 20 MHz standard: 32-144 (5160-5720 MHz) e 149-177 (5745-5885 MHz). */
    private fun isStandard5GhzChannel(f: Int): Boolean =
        (f in 5160..5720 && (f - 5160) % 20 == 0) || (f in 5745..5885 && (f - 5745) % 20 == 0)
}
