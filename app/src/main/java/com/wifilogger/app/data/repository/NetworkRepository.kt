package com.wifilogger.app.data.repository

import android.location.Location
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.room.withTransaction
import com.wifilogger.app.data.db.AppDatabase
import com.wifilogger.app.data.db.LabelCount
import com.wifilogger.app.data.db.NetworkEntity
import com.wifilogger.app.data.db.ObservationEntity
import com.wifilogger.app.domain.OperatorResolver
import com.wifilogger.app.domain.RadioLinkDetector
import com.wifilogger.app.domain.WifiParsing
import com.wifilogger.app.domain.model.RecordResult
import com.wifilogger.app.domain.model.WifiSighting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

/**
 * Unico punto di accesso ai dati delle reti: lista paginata, upsert dei
 * risultati di scansione, storico, statistiche e manutenzione.
 */
class NetworkRepository(
    private val db: AppDatabase,
    private val resolver: OperatorResolver,
) {
    private val networkDao = db.networkDao()
    private val observationDao = db.observationDao()

    // ---------- Lista ----------

    fun pagedNetworks(query: NetworkQuery): Flow<PagingData<NetworkEntity>> =
        Pager(
            config = PagingConfig(
                pageSize = 80,
                prefetchDistance = 160,
                initialLoadSize = 160,
                enablePlaceholders = false,
            ),
            // Ogni invalidazione crea una nuova sorgente: il filtro "ultime 24h" resta aggiornato
            pagingSourceFactory = { networkDao.pagingSource(NetworkQueryBuilder.select(query)) },
        ).flow

    fun countMatching(query: NetworkQuery): Flow<Int> =
        networkDao.observeCount(NetworkQueryBuilder.count(query))

    fun observeDrill(spec: DrillSpec): Flow<List<NetworkEntity>> =
        networkDao.observeList(NetworkQueryBuilder.drill(spec))

    fun observeRadioLinkCount(): Flow<Int> = networkDao.observeRadioLinkCount()

    fun observeNetwork(bssid: String): Flow<NetworkEntity?> = networkDao.observeByBssid(bssid)

    fun observeHistory(bssid: String, since: Long, limit: Int = HISTORY_LIMIT): Flow<List<ObservationEntity>> =
        observationDao.observeHistory(bssid, since, limit)

    // ---------- Statistiche ----------

    fun observeTotal(): Flow<Int> = networkDao.observeTotal()
    fun observeSeenSince(since: Long): Flow<Int> = networkDao.observeSeenSince(since)
    fun observeOpenCount(): Flow<Int> = networkDao.observeOpenCount()
    fun observeOperators(): Flow<List<String>> = networkDao.observeOperators()
    fun observeSecurities(): Flow<List<String>> = networkDao.observeSecurities()
    fun observeByOperator(): Flow<List<LabelCount>> = networkDao.observeByOperator()
    fun observeByVendor(limit: Int = 12): Flow<List<LabelCount>> = networkDao.observeByVendor(limit)
    fun observeByBand(): Flow<List<LabelCount>> = networkDao.observeByBand()
    fun observeBySecurity(): Flow<List<LabelCount>> = networkDao.observeBySecurity()
    fun observeNewPerDay(since: Long): Flow<List<LabelCount>> = networkDao.observeNewPerDay(since)

    // ---------- Scrittura ----------

    /**
     * Upsert di un blocco di avvistamenti in una sola transazione:
     *  - BSSID nuovo -> inserisce la rete;
     *  - BSSID noto -> aggiorna ultimo rilevamento, RSSI, contatore, posizione;
     *  - ogni avvistamento viene salvato anche nella tabella storica.
     * Gli avvistamenti non più recenti dell'ultimo già registrato vengono ignorati
     * (evita doppi conteggi quando Android riconsegna risultati in cache).
     */
    suspend fun recordSightings(sightings: List<WifiSighting>, location: Location?): RecordResult =
        withContext(Dispatchers.IO) {
            if (sightings.isEmpty()) return@withContext RecordResult(0, 0)
            resolver.awaitReady()

            val unique = sightings.groupBy { it.bssid }.map { (_, group) -> group.maxBy { it.seenAt } }
            val lat = location?.latitude
            val lon = location?.longitude
            var inserted = 0
            var updated = 0

            db.withTransaction {
                val existing = unique.map { it.bssid }
                    .chunked(SQL_IN_CHUNK)
                    .flatMap { networkDao.getByBssids(it) }
                    .associateBy { it.bssid }

                val toInsert = ArrayList<NetworkEntity>()
                val toUpdate = ArrayList<NetworkEntity>()
                val observations = ArrayList<ObservationEntity>()

                for (s in unique) {
                    val old = existing[s.bssid]
                    if (old != null && s.seenAt <= old.lastSeen) continue

                    val band = WifiParsing.bandOf(s.frequency).label
                    val channel = WifiParsing.channelOf(s.frequency)
                    val security = WifiParsing.securityOf(s.capabilities)

                    if (old == null) {
                        val guess = resolver.resolve(s.ssid, s.bssid)
                        val link = RadioLinkDetector.classify(s.ssid, s.frequency, guess.vendor, s.ieVendors)
                        toInsert += NetworkEntity(
                            bssid = s.bssid,
                            ssid = s.ssid,
                            rssi = s.rssi,
                            maxRssi = s.rssi,
                            frequency = s.frequency,
                            band = band,
                            channel = channel,
                            security = security,
                            capabilities = s.capabilities,
                            operator = guess.operator,
                            vendor = guess.vendor,
                            firstSeen = s.seenAt,
                            lastSeen = s.seenAt,
                            seenCount = 1,
                            latitude = lat,
                            longitude = lon,
                            linkScore = link.score,
                            linkReason = link.reason,
                        )
                    } else {
                        // Una rete nascosta può rivelare l'SSID in seguito: non lo cancelliamo mai
                        val effectiveSsid = s.ssid.ifEmpty { old.ssid }
                        val guess = resolver.resolve(effectiveSsid, s.bssid)
                        val link = RadioLinkDetector.classify(effectiveSsid, s.frequency, guess.vendor, s.ieVendors)
                        // Si conserva l'indizio più forte mai visto (gli IE non arrivano sempre)
                        val keepOld = old.linkScore > link.score
                        toUpdate += old.copy(
                            ssid = effectiveSsid,
                            rssi = s.rssi,
                            maxRssi = maxOf(old.maxRssi, s.rssi),
                            frequency = s.frequency,
                            band = band,
                            channel = channel,
                            security = security,
                            capabilities = s.capabilities,
                            operator = guess.operator,
                            vendor = guess.vendor,
                            lastSeen = s.seenAt,
                            seenCount = old.seenCount + 1,
                            // Se in questo giro manca il GPS si conserva l'ultima posizione nota
                            latitude = lat ?: old.latitude,
                            longitude = lon ?: old.longitude,
                            linkScore = if (keepOld) old.linkScore else link.score,
                            linkReason = if (keepOld) old.linkReason else link.reason,
                        )
                    }
                    observations += ObservationEntity(
                        bssid = s.bssid,
                        timestamp = s.seenAt,
                        rssi = s.rssi,
                        frequency = s.frequency,
                        latitude = lat,
                        longitude = lon,
                    )
                }

                if (toInsert.isNotEmpty()) networkDao.insertAll(toInsert)
                if (toUpdate.isNotEmpty()) networkDao.updateAll(toUpdate)
                if (observations.isNotEmpty()) observationDao.insertAll(observations)
                inserted = toInsert.size
                updated = toUpdate.size
            }
            RecordResult(inserted, updated)
        }

    /** Riapplica le regole SSID a tutte le reti salvate (dopo una modifica delle regole). */
    suspend fun recomputeOperators() = withContext(Dispatchers.IO) {
        resolver.awaitReady()
        var afterId = 0L
        while (true) {
            val page = networkDao.page(afterId, PAGE_SIZE)
            if (page.isEmpty()) break
            db.withTransaction {
                for (n in page) {
                    val op = resolver.operatorFromSsid(n.ssid)
                    if (op != n.operator) networkDao.updateOperator(n.id, op)
                }
            }
            afterId = page.last().id
        }
    }

    /**
     * Ricalcola produttore (OUI) e stima ponte radio per tutte le reti salvate.
     * Si usa dopo un aggiornamento del database OUI o dell'app.
     */
    suspend fun reclassifyAll() = withContext(Dispatchers.IO) {
        var afterId = 0L
        while (true) {
            val page = networkDao.page(afterId, PAGE_SIZE)
            if (page.isEmpty()) break
            db.withTransaction {
                for (n in page) {
                    val vendor = resolver.vendorFromBssid(n.bssid)
                    val link = RadioLinkDetector.classify(n.ssid, n.frequency, vendor, emptyList())
                    val keepOld = n.linkScore > link.score
                    val score = if (keepOld) n.linkScore else link.score
                    val reason = if (keepOld) n.linkReason else link.reason
                    if (vendor != n.vendor || score != n.linkScore || reason != n.linkReason) {
                        networkDao.updateVendorAndLink(n.id, vendor, score, reason)
                    }
                }
            }
            afterId = page.last().id
        }
    }

    suspend fun pruneObservations(olderThan: Long): Int = withContext(Dispatchers.IO) {
        observationDao.deleteOlderThan(olderThan)
    }

    suspend fun clearAll() = withContext(Dispatchers.IO) {
        db.withTransaction {
            observationDao.deleteAll()
            networkDao.deleteAll()
        }
    }

    companion object {
        private const val SQL_IN_CHUNK = 500
        private const val PAGE_SIZE = 1000
        const val HISTORY_LIMIT = 2000
    }
}
