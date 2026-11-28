package com.wifilogger.app.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

data class AppSettings(
    /** Intervallo di scansione con l'app aperta: 30, 60 o 120 secondi. */
    val foregroundIntervalSec: Int = 60,
    /** Intervallo dei tentativi di scansione in background, in minuti. */
    val backgroundIntervalMin: Int = 5,
    val gpsEnabled: Boolean = true,
    val serviceEnabled: Boolean = false,
    val startOnBoot: Boolean = false,
    val onboardingDone: Boolean = false,
    val rulesSeeded: Boolean = false,
    /** Versione delle regole predefinite già applicate (per aggiungere quelle nuove). */
    val rulesVersion: Int = 0,
    /** Numero di prefissi OUI dell'ultima riclassificazione (-1 = mai fatta). */
    val ouiEntries: Int = -1,
) {
    companion object {
        val FOREGROUND_INTERVALS = listOf(30, 60, 120)
        val BACKGROUND_INTERVALS = listOf(2, 5, 15, 30)
    }
}

/** Impostazioni persistenti su DataStore (Preferences). */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val FG_INTERVAL = intPreferencesKey("fg_interval_sec")
        val BG_INTERVAL = intPreferencesKey("bg_interval_min")
        val GPS = booleanPreferencesKey("gps_enabled")
        val SERVICE = booleanPreferencesKey("service_enabled")
        val BOOT = booleanPreferencesKey("start_on_boot")
        val ONBOARDING = booleanPreferencesKey("onboarding_done")
        val RULES_SEEDED = booleanPreferencesKey("rules_seeded")
        val RULES_VERSION = intPreferencesKey("rules_version")
        val OUI_ENTRIES = intPreferencesKey("oui_entries")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            val defaults = AppSettings()
            AppSettings(
                foregroundIntervalSec = p[Keys.FG_INTERVAL] ?: defaults.foregroundIntervalSec,
                backgroundIntervalMin = p[Keys.BG_INTERVAL] ?: defaults.backgroundIntervalMin,
                gpsEnabled = p[Keys.GPS] ?: defaults.gpsEnabled,
                serviceEnabled = p[Keys.SERVICE] ?: defaults.serviceEnabled,
                startOnBoot = p[Keys.BOOT] ?: defaults.startOnBoot,
                onboardingDone = p[Keys.ONBOARDING] ?: defaults.onboardingDone,
                rulesSeeded = p[Keys.RULES_SEEDED] ?: defaults.rulesSeeded,
                rulesVersion = p[Keys.RULES_VERSION] ?: defaults.rulesVersion,
                ouiEntries = p[Keys.OUI_ENTRIES] ?: defaults.ouiEntries,
            )
        }
        .distinctUntilChanged()

    suspend fun current(): AppSettings = settings.first()

    suspend fun setForegroundInterval(seconds: Int) = edit { it[Keys.FG_INTERVAL] = seconds }
    suspend fun setBackgroundInterval(minutes: Int) = edit { it[Keys.BG_INTERVAL] = minutes }
    suspend fun setGpsEnabled(enabled: Boolean) = edit { it[Keys.GPS] = enabled }
    suspend fun setServiceEnabled(enabled: Boolean) = edit { it[Keys.SERVICE] = enabled }
    suspend fun setStartOnBoot(enabled: Boolean) = edit { it[Keys.BOOT] = enabled }
    suspend fun setOnboardingDone(done: Boolean) = edit { it[Keys.ONBOARDING] = done }
    suspend fun setRulesSeeded(seeded: Boolean) = edit { it[Keys.RULES_SEEDED] = seeded }
    suspend fun setRulesVersion(version: Int) = edit { it[Keys.RULES_VERSION] = version }
    suspend fun setOuiEntries(count: Int) = edit { it[Keys.OUI_ENTRIES] = count }

    private suspend fun edit(block: (MutablePreferences) -> Unit) {
        context.settingsDataStore.edit { block(it) }
    }
}
