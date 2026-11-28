package com.wifilogger.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Una rete WiFi (identificata dal BSSID) con i dati dell'ultimo rilevamento
 * e i contatori aggregati.
 */
@Entity(
    tableName = "networks",
    indices = [
        Index(value = ["bssid"], unique = true),
        Index(value = ["lastSeen"]),
        Index(value = ["firstSeen"]),
        Index(value = ["ssid"]),
        Index(value = ["operator"]),
        Index(value = ["vendor"]),
        Index(value = ["linkScore"]),
    ]
)
data class NetworkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** MAC dell'access point, maiuscolo con i due punti (AA:BB:CC:DD:EE:FF). */
    val bssid: String,
    /** SSID; stringa vuota per le reti nascoste. */
    val ssid: String,
    /** Ultimo RSSI misurato (dBm). */
    val rssi: Int,
    /** Miglior RSSI mai misurato (dBm). */
    val maxRssi: Int,
    /** Frequenza centrale in MHz. */
    val frequency: Int,
    /** Etichetta della banda: "2.4 GHz", "5 GHz", "6 GHz" o "Altro". */
    val band: String,
    val channel: Int,
    /** Sicurezza normalizzata: Open, WEP, WPA, WPA2, WPA3, WPA2/WPA3, OWE, ... */
    val security: String,
    /** Stringa "capabilities" originale restituita da Android. */
    val capabilities: String,
    /** Operatore stimato dall'SSID (null se nessuna regola corrisponde). */
    val operator: String?,
    /** Produttore stimato dall'OUI, oppure "MAC randomizzato" (null se sconosciuto). */
    val vendor: String?,
    val firstSeen: Long,
    val lastSeen: Long,
    val seenCount: Int,
    val latitude: Double?,
    val longitude: Double?,
    /** Indizi di ponte radio (vedi RadioLinkDetector): >= 2 possibile, >= 3 probabile. */
    @ColumnInfo(defaultValue = "0") val linkScore: Int = 0,
    /** Motivi della stima, separati da "; ". */
    val linkReason: String? = null,
)

/** Singolo rilevamento di una rete: alimenta il grafico storico del segnale. */
@Entity(
    tableName = "observations",
    indices = [
        Index(value = ["bssid", "timestamp"]),
        Index(value = ["timestamp"]),
    ]
)
data class ObservationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bssid: String,
    val timestamp: Long,
    val rssi: Int,
    val frequency: Int,
    val latitude: Double?,
    val longitude: Double?,
)

/** Regola modificabile dall'utente: regex sull'SSID -> nome operatore. */
@Entity(tableName = "ssid_rules")
data class SsidRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pattern: String,
    val operatorName: String,
    /** Le regole vengono provate in ordine di priorità crescente. */
    val priority: Int,
    val enabled: Boolean = true,
)

/** Risultato generico delle query di aggregazione (GROUP BY). */
data class LabelCount(
    val label: String,
    val count: Int,
)
