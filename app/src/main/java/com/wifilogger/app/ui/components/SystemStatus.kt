package com.wifilogger.app.ui.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.net.wifi.WifiManager
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.wifilogger.app.util.PermissionUtils

/** Condizioni di sistema necessarie perché le scansioni restituiscano risultati. */
data class SystemStatus(
    val hasPermissions: Boolean,
    val wifiAvailable: Boolean,
    val locationEnabled: Boolean,
)

private fun readStatus(context: Context) = SystemStatus(
    hasPermissions = PermissionUtils.canScan(context),
    wifiAvailable = PermissionUtils.isWifiScanAvailable(context),
    locationEnabled = PermissionUtils.isLocationEnabled(context),
)

/** Stato aggiornato in tempo reale (broadcast di sistema + ritorno in primo piano). */
@Composable
fun rememberSystemStatus(): SystemStatus {
    val context = LocalContext.current
    var status by remember { mutableStateOf(readStatus(context)) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { status = readStatus(context) }

    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                status = readStatus(context)
            }
        }
        val filter = IntentFilter().apply {
            addAction(LocationManager.PROVIDERS_CHANGED_ACTION)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return status
}

/** Mostra gli avvisi pertinenti con un pulsante per risolverli. */
@Composable
fun SystemStatusBanners(status: SystemStatus, onOpenPermissions: () -> Unit) {
    val context = LocalContext.current
    Column {
        if (!status.hasPermissions) {
            WarningBanner(
                title = "Permessi mancanti",
                message = "Servono la posizione precisa e (Android 13+) i dispositivi nelle vicinanze per leggere le reti WiFi.",
                actionLabel = "Concedi",
                onAction = onOpenPermissions,
            )
        }
        if (!status.locationEnabled) {
            WarningBanner(
                title = "Localizzazione disattivata",
                message = "Senza localizzazione attiva Android non restituisce i risultati della scansione WiFi.",
                actionLabel = "Attiva",
                onAction = { PermissionUtils.safeStart(context, PermissionUtils.locationSettingsIntent()) },
            )
        }
        if (!status.wifiAvailable) {
            WarningBanner(
                title = "WiFi disattivato",
                message = "Accendi il WiFi (o la \"scansione sempre disponibile\") per rilevare le reti.",
                actionLabel = "Attiva",
                onAction = {
                    PermissionUtils.safeStart(
                        context,
                        PermissionUtils.wifiSettingsIntent(),
                        Intent(android.provider.Settings.ACTION_WIFI_SETTINGS),
                    )
                },
            )
        }
    }
}
