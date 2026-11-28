package com.wifilogger.app.service

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import com.wifilogger.app.data.repository.NetworkRepository
import com.wifilogger.app.data.repository.SettingsRepository
import com.wifilogger.app.domain.RadioLinkDetector
import com.wifilogger.app.domain.WifiParsing
import com.wifilogger.app.domain.model.RecordResult
import com.wifilogger.app.domain.model.WifiSighting
import com.wifilogger.app.util.PermissionUtils
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/** Stato osservabile dello scanner, condiviso tra UI e notifica del servizio. */
data class ScannerState(
    /** BSSID presenti nell'ultima scansione (reti "nel raggio"). */
    val inRangeBssids: Set<String> = emptySet(),
    val lastScanTime: Long? = null,
    val lastNewNetworks: Int = 0,
    val isRefreshing: Boolean = false,
    val isActive: Boolean = false,
)

/**
 * Cuore della raccolta dati.
 *
 * - Registra un BroadcastReceiver su SCAN_RESULTS_AVAILABLE_ACTION: riceve anche i
 *   risultati delle scansioni avviate dal sistema o da altre app (fondamentale in
 *   background, dove Android concede circa una scansione ogni 30 minuti).
 * - Esegue un ciclo di scansioni periodiche: intervallo breve con l'app aperta
 *   (max 4 scansioni ogni 2 minuti), intervallo lungo quando lavora solo il servizio.
 * - Facoltativamente tiene aggiornata la posizione per georeferenziare i rilevamenti.
 *
 * È condiviso da Activity (acquireForeground) e Foreground Service (acquireService):
 * resta attivo finché almeno uno dei due lo usa.
 */
class WifiScanner(
    context: Context,
    private val repository: NetworkRepository,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private val wifiManager: WifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val locationManager: LocationManager? =
        appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val uiClients = AtomicInteger(0)
    private val serviceClients = AtomicInteger(0)
    private val lock = Any()

    private var loopJob: Job? = null
    private var receiverRegistered = false
    private var locationMode = LocationMode.OFF

    @Volatile private var lastLocation: Location? = null
    @Volatile private var lastScanRequestAt = 0L
    @Volatile private var pendingScan: CompletableDeferred<Unit>? = null

    private val processMutex = Mutex()
    /** BSSID -> timestamp (µs dal boot) dell'ultimo ScanResult già elaborato. */
    private val processedTimestamps = HashMap<String, Long>()

    private val _state = MutableStateFlow(ScannerState())
    val state: StateFlow<ScannerState> = _state.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** Messaggi brevi per l'utente (es. throttling) mostrati come Snackbar. */
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val isForeground: Boolean get() = uiClients.get() > 0
    private val isActiveNow: Boolean get() = uiClients.get() > 0 || serviceClients.get() > 0

    private enum class LocationMode { OFF, BACKGROUND, FOREGROUND }

    private val scanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) return
            scope.launch {
                processResults()
                pendingScan?.complete(Unit)
            }
        }
    }

    // Implementiamo tutti i metodi: su Android < 11 non hanno implementazione di default
    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (isBetterLocation(location, lastLocation)) lastLocation = location
        }

        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
    }

    // ---------- Ciclo di vita ----------

    fun acquireForeground() {
        uiClients.incrementAndGet()
        reconfigure()
    }

    fun releaseForeground() {
        if (uiClients.decrementAndGet() < 0) uiClients.set(0)
        reconfigure()
    }

    fun acquireService() {
        serviceClients.incrementAndGet()
        reconfigure()
    }

    fun releaseService() {
        if (serviceClients.decrementAndGet() < 0) serviceClients.set(0)
        reconfigure()
    }

    /** Da chiamare dopo la concessione di permessi o il cambio di impostazioni. */
    fun kick() = reconfigure()

    private fun reconfigure() = synchronized(lock) {
        val active = isActiveNow
        loopJob?.cancel()
        loopJob = null
        if (active) {
            registerReceiverIfNeeded()
            loopJob = scope.launch { scanLoop() }
        } else {
            unregisterReceiverIfNeeded()
            applyLocationMode(LocationMode.OFF)
        }
        _state.update { it.copy(isActive = active) }
    }

    private suspend fun scanLoop() {
        // Mostra subito ciò che Android ha già in cache
        processResults()
        while (currentCoroutineContext().isActive) {
            val s = settings.current()
            updateLocationUpdates(s.gpsEnabled)
            val intervalMs = if (isForeground) s.foregroundIntervalSec * 1000L
            else s.backgroundIntervalMin * 60_000L
            val sinceLast = SystemClock.elapsedRealtime() - lastScanRequestAt
            if (lastScanRequestAt == 0L || sinceLast >= minOf(intervalMs, MIN_GAP_MS)) {
                requestScan(userInitiated = false)
            }
            delay(intervalMs)
        }
    }

    // ---------- Scansione ----------

    /** Scansione manuale (pull-to-refresh): attende i risultati per qualche secondo. */
    suspend fun scanNow() {
        _state.update { it.copy(isRefreshing = true) }
        try {
            val deferred = CompletableDeferred<Unit>()
            pendingScan = deferred
            val started = requestScan(userInitiated = true)
            if (started) withTimeoutOrNull(SCAN_RESULT_TIMEOUT_MS) { deferred.await() }
            processResults()
        } finally {
            pendingScan = null
            _state.update { it.copy(isRefreshing = false) }
        }
    }

    @SuppressLint("MissingPermission")
    private fun requestScan(userInitiated: Boolean): Boolean {
        if (!PermissionUtils.canScan(appContext)) {
            if (userInitiated) _messages.tryEmit("Permessi mancanti: concedi posizione precisa e dispositivi nelle vicinanze")
            return false
        }
        if (!PermissionUtils.isWifiScanAvailable(appContext)) {
            if (userInitiated) _messages.tryEmit("Il WiFi è disattivato")
            return false
        }
        if (!PermissionUtils.isLocationEnabled(appContext)) {
            if (userInitiated) _messages.tryEmit("Attiva la localizzazione: senza di essa Android non restituisce risultati")
            return false
        }
        lastScanRequestAt = SystemClock.elapsedRealtime()
        val started = try {
            @Suppress("DEPRECATION")
            wifiManager.startScan()
        } catch (e: SecurityException) {
            Log.w(TAG, "startScan negato", e)
            false
        }
        if (!started && userInitiated) {
            _messages.tryEmit("Android ha limitato le scansioni (max 4 ogni 2 minuti): mostro i risultati più recenti")
        }
        return started
    }

    /** Legge i risultati correnti, li deduplica e li salva nel database. */
    @SuppressLint("MissingPermission")
    suspend fun processResults() = processMutex.withLock {
        if (!PermissionUtils.canScan(appContext)) return@withLock
        val results: List<ScanResult> = try {
            wifiManager.scanResults ?: emptyList()
        } catch (e: SecurityException) {
            Log.w(TAG, "getScanResults negato", e)
            emptyList()
        }

        val nowMs = System.currentTimeMillis()
        val nowBootUs = SystemClock.elapsedRealtimeNanos() / 1000L
        val inRange = HashSet<String>()
        val fresh = ArrayList<WifiSighting>()

        for (r in results) {
            val bssid = WifiParsing.normalizeBssid(r.BSSID) ?: continue
            // ScanResult.timestamp è in microsecondi dal boot: lo convertiamo in ora reale
            val ageMs = ((nowBootUs - r.timestamp) / 1000L).coerceAtLeast(0L)
            if (ageMs <= IN_RANGE_WINDOW_MS) inRange += bssid
            if (processedTimestamps[bssid] == r.timestamp) continue
            processedTimestamps[bssid] = r.timestamp
            @Suppress("DEPRECATION")
            val ssid = WifiParsing.cleanSsid(r.SSID)
            fresh += WifiSighting(
                bssid = bssid,
                ssid = ssid,
                rssi = r.level,
                frequency = r.frequency,
                capabilities = r.capabilities.orEmpty(),
                seenAt = nowMs - ageMs,
                ieVendors = ieVendors(r),
            )
        }
        if (processedTimestamps.size > MAX_TRACKED_BSSIDS) processedTimestamps.clear()

        val gps = settings.current().gpsEnabled
        val location = if (gps) freshLocation() else null
        val result = try {
            repository.recordSightings(fresh, location)
        } catch (e: Exception) {
            Log.e(TAG, "Errore nel salvataggio dei risultati", e)
            RecordResult(0, 0)
        }
        _state.update {
            it.copy(
                inRangeBssids = inRange,
                lastScanTime = if (results.isNotEmpty()) nowMs else it.lastScanTime,
                lastNewNetworks = result.inserted,
            )
        }
    }

    /**
     * Produttori di apparati radio riconosciuti negli Information Element "vendor specific"
     * (id 221) del beacon. Disponibile da Android 11; utile anche con BSSID randomizzati.
     */
    private fun ieVendors(r: ScanResult): Set<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptySet()
        return try {
            val out = HashSet<String>()
            for (ie in r.informationElements) {
                if (ie.id != VENDOR_SPECIFIC_IE) continue
                val b = ie.bytes
                if (b.remaining() < 3) continue
                val p = b.position()
                val oui = String.format(
                    Locale.ROOT, "%02X%02X%02X",
                    b.get(p).toInt() and 0xFF, b.get(p + 1).toInt() and 0xFF, b.get(p + 2).toInt() and 0xFF,
                )
                RadioLinkDetector.ieVendorForOui(oui)?.let { out += it }
            }
            out
        } catch (e: Exception) {
            emptySet()
        }
    }

    // ---------- Receiver ----------

    private fun registerReceiverIfNeeded() {
        if (receiverRegistered) return
        ContextCompat.registerReceiver(
            appContext,
            scanReceiver,
            IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
            // I broadcast di sistema arrivano anche ai receiver non esportati
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
    }

    private fun unregisterReceiverIfNeeded() {
        if (!receiverRegistered) return
        runCatching { appContext.unregisterReceiver(scanReceiver) }
        receiverRegistered = false
    }

    // ---------- Posizione ----------

    private fun updateLocationUpdates(gpsEnabled: Boolean) = synchronized(lock) {
        val desired = when {
            !gpsEnabled || !isActiveNow || !PermissionUtils.hasAnyLocation(appContext) -> LocationMode.OFF
            isForeground -> LocationMode.FOREGROUND
            else -> LocationMode.BACKGROUND
        }
        applyLocationMode(desired)
    }

    /**
     * FOREGROUND: GPS + rete ogni 30 s. BACKGROUND: solo rete/passivo ogni 2 min,
     * per contenere il consumo di batteria.
     */
    @SuppressLint("MissingPermission")
    private fun applyLocationMode(mode: LocationMode) {
        if (mode == locationMode) return
        val lm = locationManager ?: return
        runCatching { lm.removeUpdates(locationListener) }
        locationMode = LocationMode.OFF
        if (mode == LocationMode.OFF) return

        val enabledProviders = runCatching { lm.getProviders(true) }.getOrDefault(emptyList())
        val wanted = if (mode == LocationMode.FOREGROUND) {
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        } else {
            listOf(LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        }
        val minTime = if (mode == LocationMode.FOREGROUND) 30_000L else 120_000L
        var registered = false
        for (provider in wanted.filter { it in enabledProviders }) {
            registered = runCatching {
                lm.requestLocationUpdates(provider, minTime, 10f, locationListener, Looper.getMainLooper())
            }.isSuccess || registered
        }
        if (registered) locationMode = mode
    }

    @SuppressLint("MissingPermission")
    private fun freshLocation(): Location? {
        if (!PermissionUtils.hasAnyLocation(appContext)) return null
        val lm = locationManager
        val candidates = buildList {
            lastLocation?.let { add(it) }
            if (lm != null) {
                for (p in listOf(
                    LocationManager.GPS_PROVIDER,
                    LocationManager.NETWORK_PROVIDER,
                    LocationManager.PASSIVE_PROVIDER,
                )) {
                    runCatching { lm.getLastKnownLocation(p) }.getOrNull()?.let { add(it) }
                }
            }
        }
        return candidates
            .filter { ageMs(it) <= LOCATION_MAX_AGE_MS }
            .minByOrNull { if (it.hasAccuracy()) it.accuracy else Float.MAX_VALUE }
    }

    private fun ageMs(location: Location): Long =
        (SystemClock.elapsedRealtimeNanos() - location.elapsedRealtimeNanos) / 1_000_000L

    private fun isBetterLocation(candidate: Location, current: Location?): Boolean {
        if (current == null) return true
        val newer = candidate.elapsedRealtimeNanos - current.elapsedRealtimeNanos
        if (newer > 2 * 60_000_000_000L) return true
        if (newer < -2 * 60_000_000_000L) return false
        val candAcc = if (candidate.hasAccuracy()) candidate.accuracy else Float.MAX_VALUE
        val curAcc = if (current.hasAccuracy()) current.accuracy else Float.MAX_VALUE
        return candAcc <= curAcc || newer > 0
    }

    companion object {
        private const val TAG = "WifiScanner"
        /** Una rete è "nel raggio" se il suo ScanResult ha meno di 3 minuti. */
        private const val IN_RANGE_WINDOW_MS = 3 * 60_000L
        private const val LOCATION_MAX_AGE_MS = 10 * 60_000L
        /** Distanza minima tra due richieste automatiche (protegge la quota di 4 ogni 2 min). */
        private const val MIN_GAP_MS = 25_000L
        private const val SCAN_RESULT_TIMEOUT_MS = 12_000L
        private const val MAX_TRACKED_BSSIDS = 50_000
        private const val VENDOR_SPECIFIC_IE = 221
    }
}
