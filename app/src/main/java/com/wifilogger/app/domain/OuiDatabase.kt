package com.wifilogger.app.domain

import android.content.Context
import android.util.Log
import com.wifilogger.app.util.Csv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale

/**
 * Database OUI locale (assets/oui.csv): prefisso MAC di 3 byte -> produttore.
 *
 * Accetta due formati:
 *  - semplice: `3C:A6:2F,AVM GmbH`
 *  - ufficiale IEEE: `MA-L,3CA62F,AVM GmbH,indirizzo...`
 * Così il file può essere sostituito con l'elenco completo scaricato da IEEE.
 */
class OuiDatabase(private val context: Context) {

    private val mutex = Mutex()

    @Volatile
    private var table: Map<String, String>? = null

    suspend fun preload() {
        ensureLoaded()
    }

    /** Produttore del BSSID indicato, oppure null se il prefisso non è nel database. */
    suspend fun lookup(bssid: String): String? = ensureLoaded()[WifiParsing.ouiOf(bssid)]

    suspend fun size(): Int = ensureLoaded().size

    private suspend fun ensureLoaded(): Map<String, String> {
        table?.let { return it }
        return mutex.withLock {
            table ?: withContext(Dispatchers.IO) { load() }.also { table = it }
        }
    }

    private fun load(): Map<String, String> {
        val map = HashMap<String, String>(4096)
        try {
            context.assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.forEach { raw ->
                    val line = raw.trim()
                    if (line.isEmpty() || line.startsWith("#")) return@forEach
                    val cols = Csv.parseLine(line)
                    if (cols.size < 2) return@forEach
                    val isIeee = cols[0].trim().startsWith("MA-", ignoreCase = true)
                    val prefixRaw: String
                    val name: String
                    if (isIeee) {
                        if (cols.size < 3) return@forEach
                        prefixRaw = cols[1]
                        name = cols[2]
                    } else {
                        prefixRaw = cols[0]
                        name = cols[1]
                    }
                    val prefix = prefixRaw.replace(":", "").replace("-", "").trim()
                        .uppercase(Locale.ROOT)
                    val valid = prefix.length == 6 &&
                        prefix.all { it.isDigit() || it in 'A'..'F' }
                    if (valid && name.isNotBlank()) map.putIfAbsent(prefix, name.trim())
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Impossibile leggere $ASSET_NAME", e)
        }
        Log.i(TAG, "Database OUI caricato: ${map.size} prefissi")
        return map
    }

    companion object {
        private const val TAG = "OuiDatabase"
        private const val ASSET_NAME = "oui.csv"
    }
}
