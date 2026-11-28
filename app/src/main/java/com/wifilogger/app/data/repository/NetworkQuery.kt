package com.wifilogger.app.data.repository

import androidx.sqlite.db.SimpleSQLiteQuery
import java.time.LocalDate
import java.time.ZoneId

/** Colonne ordinabili della tabella delle reti. */
enum class SortColumn(val sqlExpr: String, val defaultAscending: Boolean) {
    SSID("ssid COLLATE NOCASE", true),
    BSSID("bssid", true),
    RSSI("rssi", false),
    BAND("frequency", true),
    // Ordinata per robustezza: prima le reti più insicure
    SECURITY(
        "CASE security WHEN 'Open' THEN 0 WHEN 'WEP' THEN 1 WHEN 'WPA' THEN 2 WHEN 'OWE' THEN 3 " +
            "WHEN 'WPA2' THEN 4 WHEN 'WPA2-Enterprise' THEN 5 WHEN 'WPA2/WPA3' THEN 6 WHEN 'WPA3' THEN 7 " +
            "WHEN 'WPA3-Enterprise' THEN 8 ELSE 9 END",
        true,
    ),
    // '~' ordina le reti senza operatore/produttore dopo tutte le altre
    OPERATOR("COALESCE(operator, vendor, '~') COLLATE NOCASE", true),
    FIRST_SEEN("firstSeen", false),
    LAST_SEEN("lastSeen", false),
    SEEN_COUNT("seenCount", false),
    LOCATION("latitude", false),
}

/** Filtri selezionabili dall'utente. Insiemi vuoti = nessun filtro su quel campo. */
data class NetworkFilters(
    val bands: Set<String> = emptySet(),
    val securities: Set<String> = emptySet(),
    val operators: Set<String> = emptySet(),
    val onlyOpen: Boolean = false,
    val last24h: Boolean = false,
    val hideHidden: Boolean = false,
    val onlyRadioLinks: Boolean = false,
) {
    val activeCount: Int
        get() = bands.size + securities.size + operators.size +
            listOf(onlyOpen, last24h, hideHidden, onlyRadioLinks).count { it }

    val isActive: Boolean get() = activeCount > 0
}

data class NetworkQuery(
    val search: String = "",
    val sort: SortColumn = SortColumn.LAST_SEEN,
    val ascending: Boolean = false,
    val filters: NetworkFilters = NetworkFilters(),
)

/**
 * Costruisce le query SQL parametrizzate per lista e conteggio.
 * Tutti i valori inseriti dall'utente passano come argomenti (?), mai concatenati.
 */
object NetworkQueryBuilder {

    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun select(query: NetworkQuery, now: Long = System.currentTimeMillis()): SimpleSQLiteQuery {
        val (where, args) = where(query, now)
        val dir = if (query.ascending) "ASC" else "DESC"
        val sql = "SELECT * FROM networks$where ORDER BY ${query.sort.sqlExpr} $dir, id $dir"
        return SimpleSQLiteQuery(sql, args)
    }

    fun count(query: NetworkQuery, now: Long = System.currentTimeMillis()): SimpleSQLiteQuery {
        val (where, args) = where(query, now)
        return SimpleSQLiteQuery("SELECT COUNT(*) FROM networks$where", args)
    }

    private fun where(query: NetworkQuery, now: Long): Pair<String, Array<Any?>> {
        val clauses = mutableListOf<String>()
        val args = mutableListOf<Any?>()
        val f = query.filters

        val search = query.search.trim()
        if (search.isNotEmpty()) {
            clauses += "(ssid LIKE ? ESCAPE '\\' OR bssid LIKE ? ESCAPE '\\')"
            val pattern = "%" + escapeLike(search) + "%"
            args += pattern
            args += pattern
        }
        if (f.bands.isNotEmpty()) {
            clauses += "band IN (${placeholders(f.bands.size)})"
            args.addAll(f.bands)
        }
        if (f.securities.isNotEmpty()) {
            clauses += "security IN (${placeholders(f.securities.size)})"
            args.addAll(f.securities)
        }
        if (f.operators.isNotEmpty()) {
            clauses += "COALESCE(operator, 'Sconosciuto') IN (${placeholders(f.operators.size)})"
            args.addAll(f.operators)
        }
        if (f.onlyOpen) {
            clauses += "security = 'Open'"
        }
        if (f.last24h) {
            clauses += "lastSeen >= ?"
            args += now - DAY_MS
        }
        if (f.hideHidden) {
            clauses += "ssid <> ''"
        }
        if (f.onlyRadioLinks) {
            clauses += "linkScore >= 2"
        }
        val sql = if (clauses.isEmpty()) "" else " WHERE " + clauses.joinToString(" AND ")
        return sql to args.toTypedArray()
    }

    /** Reti di una categoria toccata in un grafico delle statistiche. */
    fun drill(spec: DrillSpec): SimpleSQLiteQuery {
        val args = mutableListOf<Any?>()
        val where = when (spec.kind) {
            DrillKind.OPERATOR -> {
                args += spec.label
                "COALESCE(operator, 'Sconosciuto') = ?"
            }
            DrillKind.OPERATOR_OTHERS -> {
                if (spec.excluded.isEmpty()) {
                    "1 = 1"
                } else {
                    args.addAll(spec.excluded)
                    "COALESCE(operator, 'Sconosciuto') NOT IN (${placeholders(spec.excluded.size)})"
                }
            }
            DrillKind.VENDOR -> {
                args += spec.label
                "COALESCE(vendor, 'Sconosciuto') = ?"
            }
            DrillKind.BAND -> {
                args += spec.label
                "band = ?"
            }
            DrillKind.SECURITY -> {
                args += spec.label
                "security = ?"
            }
            DrillKind.DAY -> {
                val day = runCatching { LocalDate.parse(spec.label) }.getOrDefault(LocalDate.now())
                val zone = ZoneId.systemDefault()
                args += day.atStartOfDay(zone).toInstant().toEpochMilli()
                args += day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                "firstSeen >= ? AND firstSeen < ?"
            }
            DrillKind.RADIO_LINKS -> "linkScore >= 2"
        }
        return SimpleSQLiteQuery(
            "SELECT * FROM networks WHERE $where ORDER BY rssi DESC LIMIT $DRILL_LIMIT",
            args.toTypedArray(),
        )
    }

    const val DRILL_LIMIT = 500

    private fun placeholders(n: Int): String = List(n) { "?" }.joinToString(",")

    private fun escapeLike(s: String): String =
        s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
}

enum class DrillKind { OPERATOR, OPERATOR_OTHERS, VENDOR, BAND, SECURITY, DAY, RADIO_LINKS }

/** Selezione fatta toccando un grafico: tipo di categoria ed etichetta. */
data class DrillSpec(
    val kind: DrillKind,
    val label: String,
    /** Solo per OPERATOR_OTHERS: operatori già mostrati singolarmente nel grafico. */
    val excluded: List<String> = emptyList(),
)
