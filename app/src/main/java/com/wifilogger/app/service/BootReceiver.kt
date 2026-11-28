package com.wifilogger.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.wifilogger.app.appContainer
import com.wifilogger.app.util.PermissionUtils
import kotlinx.coroutines.launch

/**
 * Riavvia il servizio dopo l'accensione del telefono (o un aggiornamento dell'app)
 * se l'utente ha attivato sia il servizio sia "avvia all'accensione".
 * Per funzionare in modo affidabile serve la posizione "Consenti sempre".
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        val pending = goAsync()
        val container = context.applicationContext.appContainer
        container.appScope.launch {
            try {
                val s = container.settingsRepository.current()
                val shouldStart = s.serviceEnabled &&
                    (s.startOnBoot || action == Intent.ACTION_MY_PACKAGE_REPLACED) &&
                    PermissionUtils.canScan(context)
                if (shouldStart) WifiScanService.start(context.applicationContext)
            } catch (e: Exception) {
                Log.e("BootReceiver", "Avvio automatico non riuscito", e)
            } finally {
                pending.finish()
            }
        }
    }
}
