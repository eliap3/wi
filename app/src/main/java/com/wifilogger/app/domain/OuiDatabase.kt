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
 * Legge prima `oui.csv` (elenco curato) e poi, se esiste, `oui_ieee.csv` (elenco completo
 * IEEE scaricato automaticamente dalla build su GitHub Actions). I nomi vengono normalizzati.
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
        val map = HashMap<String, String>(40_000)
        // Prima il file curato (vince sui duplicati), poi l'elenco completo IEEE se presente
        for (asset in ASSETS) loadAsset(asset, map)
        Log.i(TAG, "Database OUI caricato: ${map.size} prefissi")
        return map
    }

    private fun loadAsset(assetName: String, map: HashMap<String, String>) {
        try {
            context.assets.open(assetName).bufferedReader(Charsets.UTF_8).useLines { lines ->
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
                    if (valid && name.isNotBlank() && !map.containsKey(prefix)) {
                        map[prefix] = VendorNames.normalize(name)
                    }
                }
            }
        } catch (e: IOException) {
            // oui_ieee.csv è facoltativo: viene aggiunto dalla build su GitHub Actions
            Log.i(TAG, "Asset $assetName non disponibile")
        }
    }

    companion object {
        private const val TAG = "OuiDatabase"
        private val ASSETS = listOf("oui.csv", "oui_ieee.csv")
    }
}
