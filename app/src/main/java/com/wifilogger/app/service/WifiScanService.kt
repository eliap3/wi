package com.wifilogger.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.wifilogger.app.appContainer
import com.wifilogger.app.util.PermissionUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Foreground Service (tipo "location") che mantiene attivo lo scanner con l'app chiusa.
 * La notifica persistente mostra il numero di reti e un pulsante "Interrompi".
 */
class WifiScanService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = applicationContext.appContainer

        if (intent?.action == ACTION_STOP) {
            container.appScope.launch { container.settingsRepository.setServiceEnabled(false) }
            stopEverything()
            return START_NOT_STICKY
        }

        if (!running) {
            if (!startAsForeground()) {
                stopSelf()
                return START_NOT_STICKY
            }
            running = true
            container.wifiScanner.acquireService()
            observeForNotification()
        }
        return START_STICKY
    }

    private fun startAsForeground(): Boolean {
        if (!PermissionUtils.hasAnyLocation(this)) {
            Log.w(TAG, "Permesso di localizzazione mancante: impossibile avviare il servizio")
            return false
        }
        return try {
            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            } else {
                0
            }
            ServiceCompat.startForeground(
                this,
                NotificationHelper.NOTIFICATION_ID,
                NotificationHelper.build(this, 0, 0, null),
                type,
            )
            true
        } catch (e: Exception) {
            // ForegroundServiceStartNotAllowedException / SecurityException su Android 12+
            Log.e(TAG, "Impossibile avviare il servizio in primo piano", e)
            false
        }
    }

    private fun observeForNotification() {
        val container = applicationContext.appContainer
        serviceScope.launch {
            combine(
                container.networkRepository.observeTotal(),
                container.wifiScanner.state,
            ) { total, state -> Triple(total, state.inRangeBssids.size, state.lastScanTime) }
                .distinctUntilChanged()
                .collect { (total, inRange, lastScan) ->
                    NotificationHelper.update(this@WifiScanService, total, inRange, lastScan)
                }
        }
    }

    private fun stopEverything() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (running) {
            applicationContext.appContainer.wifiScanner.releaseService()
            running = false
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "WifiScanService"
        const val ACTION_STOP = "com.wifilogger.app.action.STOP_SCAN"

        fun start(context: Context): Boolean = try {
            ContextCompat.startForegroundService(context, Intent(context, WifiScanService::class.java))
            true
        } catch (e: Exception) {
            Log.e(TAG, "Avvio del servizio non consentito", e)
            false
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, WifiScanService::class.java))
        }
    }
}
