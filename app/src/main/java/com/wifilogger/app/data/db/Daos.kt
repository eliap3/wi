package com.wifilogger.app.data.db

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Update
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

// Nota: la stringa 'Sconosciuto' nelle query deve coincidere con OperatorResolver.UNKNOWN.

@Dao
interface NetworkDao {

    @Query("SELECT * FROM networks WHERE bssid IN (:bssids)")
    suspend fun getByBssids(bssids: List<String>): List<NetworkEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<NetworkEntity>)

    @Update
    suspend fun updateAll(items: List<NetworkEntity>)

    /** Sorgente paginata con ordinamento e filtri dinamici (vedi NetworkQueryBuilder). */
    @RawQuery(observedEntities = [NetworkEntity::class])
    fun pagingSource(query: SupportSQLiteQuery): PagingSource<Int, NetworkEntity>

    /** Conteggio delle righe che soddisfano gli stessi filtri della lista. */
    @RawQuery(observedEntities = [NetworkEntity::class])
    fun observeCount(query: SupportSQLiteQuery): Flow<Int>

    /** Lista non paginata con filtri dinamici (dettaglio dei grafici, max qualche centinaio di righe). */
    @RawQuery(observedEntities = [NetworkEntity::class])
    fun observeList(query: SupportSQLiteQuery): Flow<List<NetworkEntity>>

    @Query("SELECT * FROM networks WHERE bssid = :bssid LIMIT 1")
    fun observeByBssid(bssid: String): Flow<NetworkEntity?>

    @Query("SELECT COUNT(*) FROM networks")
    fun observeTotal(): Flow<Int>

    @Query("SELECT COUNT(*) FROM networks WHERE lastSeen >= :since")
    fun observeSeenSince(since: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM networks WHERE security = 'Open'")
    fun observeOpenCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM networks WHERE linkScore >= 2")
    fun observeRadioLinkCount(): Flow<Int>

    @Query("SELECT DISTINCT COALESCE(operator, 'Sconosciuto') AS op FROM networks ORDER BY op COLLATE NOCASE")
    fun observeOperators(): Flow<List<String>>

    @Query("SELECT DISTINCT security FROM networks ORDER BY security")
    fun observeSecurities(): Flow<List<String>>

    @Query(
        "SELECT COALESCE(operator, 'Sconosciuto') AS label, COUNT(*) AS count " +
            "FROM networks GROUP BY label ORDER BY count DESC"
    )
    fun observeByOperator(): Flow<List<LabelCount>>

    @Query(
        "SELECT COALESCE(vendor, 'Sconosciuto') AS label, COUNT(*) AS count " +
            "FROM networks GROUP BY label ORDER BY count DESC LIMIT :limit"
    )
    fun observeByVendor(limit: Int): Flow<List<LabelCount>>

    @Query("SELECT band AS label, COUNT(*) AS count FROM networks GROUP BY band")
    fun observeByBand(): Flow<List<LabelCount>>

    @Query("SELECT security AS label, COUNT(*) AS count FROM networks GROUP BY security ORDER BY count DESC")
    fun observeBySecurity(): Flow<List<LabelCount>>

    @Query(
        "SELECT strftime('%Y-%m-%d', firstSeen / 1000, 'unixepoch', 'localtime') AS label, " +
            "COUNT(*) AS count FROM networks WHERE firstSeen >= :since GROUP BY label ORDER BY label"
    )
    fun observeNewPerDay(since: Long): Flow<List<LabelCount>>

    /** Lettura a blocchi per id (export e ricalcolo operatori senza caricare tutto in memoria). */
    @Query("SELECT * FROM networks WHERE id > :afterId ORDER BY id LIMIT :limit")
    suspend fun page(afterId: Long, limit: Int): List<NetworkEntity>

    @Query("UPDATE networks SET operator = :operator WHERE id = :id")
    suspend fun updateOperator(id: Long, operator: String?)

    @Query("UPDATE networks SET vendor = :vendor, linkScore = :score, linkReason = :reason WHERE id = :id")
    suspend fun updateVendorAndLink(id: Long, vendor: String?, score: Int, reason: String?)

    @Query("DELETE FROM networks")
    suspend fun deleteAll()
}

@Dao
interface ObservationDao {

    @Insert
    suspend fun insertAll(items: List<ObservationEntity>)

    /** Ultimi [limit] rilevamenti dal momento [since], restituiti in ordine cronologico. */
    @Query(
        "SELECT * FROM (SELECT * FROM observations WHERE bssid = :bssid AND timestamp >= :since " +
            "ORDER BY timestamp DESC LIMIT :limit) ORDER BY timestamp ASC"
    )
    fun observeHistory(bssid: String, since: Long, limit: Int): Flow<List<ObservationEntity>>

    @Query("SELECT * FROM observations WHERE id > :afterId ORDER BY id LIMIT :limit")
    suspend fun page(afterId: Long, limit: Int): List<ObservationEntity>

    @Query("DELETE FROM observations WHERE timestamp < :before")
    suspend fun deleteOlderThan(before: Long): Int

    @Query("DELETE FROM observations")
    suspend fun deleteAll()
}

@Dao
interface SsidRuleDao {

    @Query("SELECT * FROM ssid_rules ORDER BY priority ASC, id ASC")
    fun observeAll(): Flow<List<SsidRuleEntity>>

    @Query("SELECT pattern FROM ssid_rules")
    suspend fun allPatterns(): List<String>

    @Query("SELECT COUNT(*) FROM ssid_rules")
    suspend fun count(): Int

    @Insert
    suspend fun insertAll(items: List<SsidRuleEntity>)

    @Upsert
    suspend fun upsert(item: SsidRuleEntity)

    @Delete
    suspend fun delete(item: SsidRuleEntity)

    @Query("DELETE FROM ssid_rules")
    suspend fun deleteAll()
}
