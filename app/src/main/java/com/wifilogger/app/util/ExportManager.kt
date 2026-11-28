package com.wifilogger.app.util

import android.content.Context
import android.net.Uri
import android.util.JsonWriter
import androidx.core.content.FileProvider
import com.wifilogger.app.data.db.AppDatabase
import com.wifilogger.app.data.db.NetworkEntity
import com.wifilogger.app.data.db.ObservationEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedWriter
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.OutputStreamWriter

enum class ExportFormat(val mimeType: String, val extension: String) {
    CSV("text/csv", "csv"),
    JSON("application/json", "json"),
}

/**
 * Esporta il database in CSV (solo reti) o JSON (reti + storico rilevamenti).
 * La scrittura è a blocchi, quindi funziona anche con centinaia di migliaia di righe.
 */
class ExportManager(private val context: Context, private val db: AppDatabase) {

    /** Scrive l'export nel documento scelto dall'utente con lo Storage Access Framework. */
    suspend fun exportToUri(uri: Uri, format: ExportFormat): Int = withContext(Dispatchers.IO) {
        val out = context.contentResolver.openOutputStream(uri)
            ?: throw IOException("Impossibile aprire il file di destinazione")
        out.use { write(it, format) }
    }

    /** Crea un file temporaneo in cache e ne restituisce l'Uri per lo Share Intent. */
    suspend fun createShareableFile(format: ExportFormat): Uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply {
            mkdirs()
            listFiles()?.forEach { it.delete() }
        }
        val file = File(dir, defaultFileName(format))
        file.outputStream().use { write(it, format) }
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    private suspend fun write(out: OutputStream, format: ExportFormat): Int = when (format) {
        ExportFormat.CSV -> writeCsv(out)
        ExportFormat.JSON -> writeJson(out)
    }

    private suspend fun writeCsv(out: OutputStream): Int {
        val w = BufferedWriter(OutputStreamWriter(out, Charsets.UTF_8))
        w.write("﻿") // BOM: Excel riconosce l'UTF-8
        w.write(CSV_HEADER.joinToString(","))
        w.newLine()
        var count = 0
        forEachNetwork { n ->
            val row = listOf(
                Csv.escapeText(n.ssid),
                n.bssid,
                n.rssi.toString(),
                n.maxRssi.toString(),
                n.frequency.toString(),
                Csv.escapeText(n.band),
                n.channel.toString(),
                Csv.escapeText(n.security),
                Csv.escapeText(n.capabilities),
                Csv.escapeText(n.operator),
                Csv.escapeText(n.vendor),
                Formatters.iso(n.firstSeen),
                Formatters.iso(n.lastSeen),
                n.seenCount.toString(),
                n.latitude?.toString().orEmpty(),
                n.longitude?.toString().orEmpty(),
                n.linkScore.toString(),
                Csv.escapeText(n.linkReason),
            )
            w.write(row.joinToString(","))
            w.newLine()
            count++
        }
        w.flush()
        return count
    }

    private suspend fun writeJson(out: OutputStream): Int {
        val writer = OutputStreamWriter(out, Charsets.UTF_8)
        val json = JsonWriter(writer).apply { setIndent("  ") }
        var count = 0
        json.beginObject()
        json.name("app").value("WiFi Logger")
        json.name("exportedAt").value(Formatters.iso(System.currentTimeMillis()))

        json.name("networks").beginArray()
        forEachNetwork { n ->
            json.beginObject()
            json.name("bssid").value(n.bssid)
            json.name("ssid").value(n.ssid)
            json.name("rssi").value(n.rssi.toLong())
            json.name("maxRssi").value(n.maxRssi.toLong())
            json.name("frequency").value(n.frequency.toLong())
            json.name("band").value(n.band)
            json.name("channel").value(n.channel.toLong())
            json.name("security").value(n.security)
            json.name("capabilities").value(n.capabilities)
            json.name("operator").nullableString(n.operator)
            json.name("vendor").nullableString(n.vendor)
            json.name("firstSeen").value(Formatters.iso(n.firstSeen))
            json.name("lastSeen").value(Formatters.iso(n.lastSeen))
            json.name("seenCount").value(n.seenCount.toLong())
            json.name("latitude").nullableDouble(n.latitude)
            json.name("longitude").nullableDouble(n.longitude)
            json.name("radioLinkScore").value(n.linkScore.toLong())
            json.name("radioLinkReason").nullableString(n.linkReason)
            json.endObject()
            count++
        }
        json.endArray()

        json.name("observations").beginArray()
        forEachObservation { o ->
            json.beginObject()
            json.name("bssid").value(o.bssid)
            json.name("timestamp").value(Formatters.iso(o.timestamp))
            json.name("rssi").value(o.rssi.toLong())
            json.name("frequency").value(o.frequency.toLong())
            json.name("latitude").nullableDouble(o.latitude)
            json.name("longitude").nullableDouble(o.longitude)
            json.endObject()
        }
        json.endArray()
        json.endObject()
        json.flush()
        writer.flush()
        return count
    }

    private fun JsonWriter.nullableString(v: String?): JsonWriter = if (v == null) nullValue() else value(v)
    private fun JsonWriter.nullableDouble(v: Double?): JsonWriter = if (v == null) nullValue() else value(v)

    private suspend fun forEachNetwork(block: (NetworkEntity) -> Unit) {
        var afterId = 0L
        while (true) {
            val page = db.networkDao().page(afterId, PAGE_SIZE)
            if (page.isEmpty()) break
            page.forEach(block)
            afterId = page.last().id
        }
    }

    private suspend fun forEachObservation(block: (ObservationEntity) -> Unit) {
        var afterId = 0L
        while (true) {
            val page = db.observationDao().page(afterId, PAGE_SIZE)
            if (page.isEmpty()) break
            page.forEach(block)
            afterId = page.last().id
        }
    }

    companion object {
        private const val PAGE_SIZE = 2000

        private val CSV_HEADER = listOf(
            "ssid", "bssid", "rssi_dbm", "max_rssi_dbm", "frequency_mhz", "band", "channel",
            "security", "capabilities", "operator", "vendor", "first_seen", "last_seen",
            "seen_count", "latitude", "longitude", "radio_link_score", "radio_link_reason",
        )

        fun defaultFileName(format: ExportFormat): String =
            "wifilogger_${Formatters.fileStamp(System.currentTimeMillis())}.${format.extension}"
    }
}
