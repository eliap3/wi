package com.wifilogger.app

import android.content.Context
import android.util.Log
import com.wifilogger.app.data.db.AppDatabase
import com.wifilogger.app.data.repository.NetworkRepository
import com.wifilogger.app.data.repository.SettingsRepository
import com.wifilogger.app.data.repository.SsidRuleRepository
import com.wifilogger.app.domain.OperatorResolver
import com.wifilogger.app.domain.OuiDatabase
import com.wifilogger.app.service.WifiScanner
import com.wifilogger.app.util.ExportManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Contenitore delle dipendenze condivise da UI, servizio e receiver.
 * Tutte le istanze vivono quanto il processo.
 */
class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    /** Scope di processo per lavori che non devono essere legati a una schermata. */
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: AppDatabase = AppDatabase.build(appContext)
    val settingsRepository = SettingsRepository(appContext)
    val ouiDatabase = OuiDatabase(appContext)
    val operatorResolver = OperatorResolver(ouiDatabase)
    val ssidRuleRepository = SsidRuleRepository(appContext, database, settingsRepository)
    val networkRepository = NetworkRepository(database, operatorResolver)
    val wifiScanner = WifiScanner(appContext, networkRepository, settingsRepository, appScope)
    val exportManager = ExportManager(appContext, database)

    fun initialize() {
        // Regole SSID: semina i default al primo avvio e tiene il resolver sincronizzato.
        // Quando l'utente modifica le regole, ricalcola l'operatore di tutte le reti salvate.
        appScope.launch {
            try {
                ssidRuleRepository.seedDefaultsIfNeeded()
            } catch (e: Exception) {
                Log.e(TAG, "Impossibile caricare le regole SSID predefinite", e)
            }
            var firstEmission = true
            ssidRuleRepository.observeRules().collectLatest { rules ->
                operatorResolver.updateRules(rules)
                if (!firstEmission) {
                    delay(RECOMPUTE_DEBOUNCE_MS)
                    networkRepository.recomputeOperators()
                }
                firstEmission = false
            }
        }
        // Carica il database OUI e pulisce lo storico troppo vecchio.
        appScope.launch {
            ouiDatabase.preload()
            try {
                val cutoff = System.currentTimeMillis() -
                    TimeUnit.DAYS.toMillis(OBSERVATION_RETENTION_DAYS)
                networkRepository.pruneObservations(cutoff)
            } catch (e: Exception) {
                Log.w(TAG, "Pulizia dello storico non riuscita", e)
            }
        }
    }

    companion object {
        private const val TAG = "AppContainer"
        private const val RECOMPUTE_DEBOUNCE_MS = 400L

        /** I singoli rilevamenti (grafico del segnale) vengono conservati per 180 giorni. */
        const val OBSERVATION_RETENTION_DAYS = 180L
    }
}
