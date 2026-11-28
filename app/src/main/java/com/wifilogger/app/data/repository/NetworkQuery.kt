package com.wifilogger.app.data.repository

import androidx.sqlite.db.SimpleSQLiteQuery

/** Colonne ordinabili della tabella delle reti. */
enum class SortColumn(val sqlExpr: String, val defaultAscending: Boolean) {
    SSID("ssid COLLATE NOCASE", true),
    BSSID("bssid", true),
    RSSI("rssi", false),
    BAND("frequency", true),
    SECURITY("security", true),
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
) {
    val activeCount: Int
        get() = bands.size + securities.size + operators.size +
            (if (onlyOpen) 1 else 0) + (if (last24h) 1 else 0)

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
        val sql = if (clauses.isEmpty()) "" else " WHERE " + clauses.joinToString(" AND ")
        return sql to args.toTypedArray()
    }

    private fun placeholders(n: Int): String = List(n) { "?" }.joinToString(",")

    private fun escapeLike(s: String): String =
        s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
}
