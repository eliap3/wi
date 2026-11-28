package com.wifilogger.app.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.wifilogger.app.data.db.AppDatabase
import com.wifilogger.app.data.db.SsidRuleEntity
import com.wifilogger.app.domain.model.SsidRule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** Regole SSID -> operatore, salvate in Room e modificabili dall'utente. */
class SsidRuleRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsRepository,
) {
    private val dao = db.ssidRuleDao()

    fun observeRules(): Flow<List<SsidRule>> =
        dao.observeAll().map { list -> list.map { it.toDomain() } }

    /** Al primo avvio copia le regole predefinite (assets) nel database. */
    suspend fun seedDefaultsIfNeeded() {
        if (settings.current().rulesSeeded) return
        if (dao.count() == 0) dao.insertAll(loadDefaults())
        settings.setRulesSeeded(true)
    }

    suspend fun resetToDefaults() {
        val defaults = loadDefaults()
        db.withTransaction {
            dao.deleteAll()
            dao.insertAll(defaults)
        }
    }

    suspend fun save(rule: SsidRule) = dao.upsert(rule.toEntity())

    suspend fun delete(rule: SsidRule) = dao.delete(rule.toEntity())

    private suspend fun loadDefaults(): List<SsidRuleEntity> = withContext(Dispatchers.IO) {
        val json = context.assets.open(DEFAULTS_ASSET).bufferedReader().use { it.readText() }
        val array = JSONArray(json)
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            SsidRuleEntity(
                pattern = o.getString("pattern"),
                operatorName = o.getString("operator"),
                priority = o.optInt("priority", (i + 1) * 10),
                enabled = o.optBoolean("enabled", true),
            )
        }
    }

    private fun SsidRuleEntity.toDomain() = SsidRule(id, pattern, operatorName, priority, enabled)
    private fun SsidRule.toEntity() = SsidRuleEntity(id, pattern, operatorName, priority, enabled)

    companion object {
        private const val DEFAULTS_ASSET = "default_ssid_rules.json"
    }
}
