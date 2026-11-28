package com.wifilogger.app.ui.onboarding

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.wifilogger.app.ui.theme.SignalColors
import com.wifilogger.app.util.PermissionUtils
import com.wifilogger.app.util.findActivity

/** Passi della procedura guidata. Quelli non pertinenti alla versione di Android vengono omessi. */
private enum class Step(
    val title: String,
    val icon: ImageVector,
    val description: String,
) {
    WELCOME(
        "Benvenuto in WiFi Logger",
        Icons.Filled.Wifi,
        "WiFi Logger registra le reti WiFi che il telefono rileva nel tempo: SSID, segnale, sicurezza, " +
            "operatore stimato e posizione.\n\nTutti i dati restano solo su questo dispositivo: nessun " +
            "account, nessun tracciamento.\n\nNei prossimi passi ti chiederemo alcuni permessi, spiegando a cosa servono.",
    ),
    LOCATION(
        "Posizione precisa",
        Icons.Filled.LocationOn,
        "Android considera le reti WiFi un'informazione di posizione: senza il permesso di localizzazione " +
            "precisa il sistema non restituisce i risultati delle scansioni.\n\nLa posizione viene usata anche " +
            "(se lo desideri) per salvare dove hai visto ogni rete.",
    ),
    NEARBY(
        "Dispositivi WiFi nelle vicinanze",
        Icons.Filled.Devices,
        "Da Android 13 serve anche questo permesso per avviare le scansioni e leggere le reti vicine.",
    ),
    NOTIFICATIONS(
        "Notifiche",
        Icons.Filled.Notifications,
        "Durante la scansione in background WiFi Logger mostra una notifica persistente con il numero " +
            "di reti trovate e un pulsante \"Interrompi\". Senza questo permesso la notifica resta nascosta.",
    ),
    BACKGROUND(
        "Posizione sempre consentita",
        Icons.Filled.MyLocation,
        "Per registrare le reti con l'app chiusa o dopo il riavvio del telefono, Android richiede la " +
            "posizione \"Consenti sempre\".\n\nNella schermata successiva scegli \"Consenti sempre\". " +
            "Puoi saltare questo passo se userai l'app solo quando è aperta.",
    ),
    BATTERY(
        "Ottimizzazione batteria",
        Icons.Filled.BatteryAlert,
        "Per risparmiare energia Android sospende le app in background. Escludendo WiFi Logger " +
            "dall'ottimizzazione il servizio può continuare a registrare anche a schermo spento, " +
            "con un consumo di batteria un po' maggiore. È facoltativo.",
    ),
    DONE(
        "Tutto pronto",
        Icons.Filled.CheckCircle,
        "Puoi modificare questi permessi in qualsiasi momento da Impostazioni → Gestisci permessi.",
    ),
}

private fun buildSteps(fromSettings: Boolean): List<Step> = buildList {
    if (!fromSettings) add(Step.WELCOME)
    add(Step.LOCATION)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(Step.NEARBY)
        add(Step.NOTIFICATIONS)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) add(Step.BACKGROUND)
    add(Step.BATTERY)
    add(Step.DONE)
}

private fun permissionsFor(step: Step): Array<String> = when (step) {
    Step.LOCATION -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    Step.NEARBY -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
    } else {
        emptyArray()
    }
    Step.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        emptyArray()
    }
    Step.BACKGROUND -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    } else {
        emptyArray()
    }
    else -> emptyArray()
}

private fun isSatisfied(context: Context, step: Step): Boolean = when (step) {
    Step.LOCATION -> PermissionUtils.hasFineLocation(context)
    Step.NEARBY -> PermissionUtils.hasNearbyWifi(context)
    Step.NOTIFICATIONS -> PermissionUtils.hasNotifications(context)
    Step.BACKGROUND -> PermissionUtils.hasBackgroundLocation(context)
    Step.BATTERY -> PermissionUtils.isIgnoringBatteryOptimizations(context)
    Step.WELCOME, Step.DONE -> true
}

/**
 * Procedura guidata dei permessi. Gestisce i rifiuti: se un permesso è stato negato
 * in modo permanente propone di aprire le impostazioni dell'app.
 */
@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    fromSettings: Boolean = false,
) {
    val context = LocalContext.current
    val steps = remember(fromSettings) { buildSteps(fromSettings) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var refreshTick by remember { mutableIntStateOf(0) }
    val permanentlyDenied = remember { mutableStateMapOf<Step, Boolean>() }
    var coarseOnly by remember { mutableStateOf(false) }

    // Ricontrolla lo stato al ritorno dalle impostazioni di sistema
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refreshTick++ }

    val step = steps[index.coerceIn(0, steps.lastIndex)]
    val satisfied = remember(step, refreshTick) { isSatisfied(context, step) }

    fun next() {
        if (index < steps.lastIndex) index++
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        refreshTick++
        val granted = isSatisfied(context, step)
        if (step == Step.LOCATION) {
            coarseOnly = !granted && result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        }
        if (granted) {
            permanentlyDenied.remove(step)
            next()
        } else {
            // Se Android non mostrerebbe più la richiesta, il rifiuto è permanente
            val activity = context.findActivity()
            val canAskAgain = activity != null && permissionsFor(step).any {
                ActivityCompat.shouldShowRequestPermissionRationale(activity, it)
            }
            if (!canAskAgain) permanentlyDenied[step] = true
        }
    }

    BackHandler(enabled = index > 0) { index-- }

    Column(
        Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(24.dp)
    ) {
        LinearProgressIndicator(
            progress = { (index + 1f) / steps.size },
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "Passo ${index + 1} di ${steps.size}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Spacer(Modifier.height(24.dp))
            Icon(
                step.icon,
                contentDescription = null,
                modifier = Modifier.size(72.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(20.dp))
            Text(step.title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(
                step.description,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))

            if (step != Step.WELCOME && step != Step.DONE && satisfied) {
                StatusPill("Concesso", ok = true)
            }
            if (step == Step.LOCATION && coarseOnly && !satisfied) {
                StatusPill("Hai concesso solo la posizione approssimativa: per le scansioni WiFi serve quella precisa", ok = false)
            }
            if (permanentlyDenied[step] == true && !satisfied) {
                StatusPill("Permesso negato. Puoi concederlo dalle impostazioni dell'app.", ok = false)
            }
            if (step == Step.BACKGROUND && !PermissionUtils.hasFineLocation(context)) {
                StatusPill("Concedi prima la posizione precisa (passo precedente)", ok = false)
            }
            if (step == Step.DONE) {
                Summary(steps.filter { it != Step.WELCOME && it != Step.DONE }, refreshTick)
            }
        }

        // Pulsanti
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (index > 0 && step != Step.DONE) {
                TextButton(onClick = { index-- }) { Text("Indietro") }
            }
            Spacer(Modifier.weight(1f))
            when {
                step == Step.WELCOME -> Button(onClick = ::next) { Text("Inizia") }
                step == Step.DONE -> Button(onClick = onFinished) { Text(if (fromSettings) "Chiudi" else "Inizia a usare l'app") }
                satisfied -> Button(onClick = ::next) { Text("Avanti") }
                else -> {
                    TextButton(onClick = ::next) { Text("Salta") }
                    Spacer(Modifier.width(8.dp))
                    when {
                        step == Step.BATTERY -> Button(onClick = {
                            PermissionUtils.safeStart(
                                context,
                                PermissionUtils.batteryOptimizationIntent(context),
                                PermissionUtils.batteryOptimizationSettingsIntent(),
                            )
                        }) { Text("Escludi l'app") }
                        permanentlyDenied[step] == true -> OutlinedButton(onClick = {
                            PermissionUtils.safeStart(context, PermissionUtils.appSettingsIntent(context))
                        }) { Text("Apri impostazioni") }
                        else -> Button(
                            enabled = step != Step.BACKGROUND || PermissionUtils.hasFineLocation(context),
                            onClick = { launcher.launch(permissionsFor(step)) },
                        ) { Text("Concedi") }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(text: String, ok: Boolean) {
    Surface(
        color = if (ok) SignalColors.Excellent.copy(alpha = 0.15f) else MaterialTheme.colorScheme.errorContainer,
        contentColor = if (ok) SignalColors.Excellent else MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.padding(vertical = 4.dp),
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Summary(items: List<Step>, refreshTick: Int) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { s ->
            val ok = remember(s, refreshTick) { isSatisfied(context, s) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (ok) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (ok) SignalColors.Excellent else MaterialTheme.colorScheme.outline,
                )
                Spacer(Modifier.width(12.dp))
                Text(s.title, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
