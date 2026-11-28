package com.wifilogger.app.ui.settings

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryAlert
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wifilogger.app.BuildConfig
import com.wifilogger.app.data.repository.AppSettings
import com.wifilogger.app.util.ExportFormat
import com.wifilogger.app.util.ExportManager
import com.wifilogger.app.util.PermissionUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenRules: () -> Unit,
    onOpenPermissions: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val total by viewModel.totalNetworks.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var ignoringBattery by remember { mutableStateOf(PermissionUtils.isIgnoringBatteryOptimizations(context)) }
    var hasBackground by remember { mutableStateOf(PermissionUtils.hasBackgroundLocation(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        ignoringBattery = PermissionUtils.isIgnoringBatteryOptimizations(context)
        hasBackground = PermissionUtils.hasBackgroundLocation(context)
    }

    var showBatteryDialog by rememberSaveable { mutableStateOf(false) }
    var showClearDialog by rememberSaveable { mutableStateOf(false) }

    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.CSV.mimeType)) { uri ->
        if (uri != null) viewModel.exportTo(uri, ExportFormat.CSV)
    }
    val jsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.JSON.mimeType)) { uri ->
        if (uri != null) viewModel.exportTo(uri, ExportFormat.JSON)
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is SettingsEvent.Message -> snackbarHostState.showSnackbar(event.text)
                is SettingsEvent.Share -> {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = event.mimeType
                        putExtra(Intent.EXTRA_STREAM, event.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    PermissionUtils.safeStart(context, Intent.createChooser(send, "Condividi export"))
                }
                SettingsEvent.NeedPermissions -> {
                    snackbarHostState.showSnackbar("Concedi prima i permessi di posizione e dispositivi nelle vicinanze")
                    onOpenPermissions()
                }
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { TopAppBar(title = { Text("Impostazioni") }) },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

            SectionHeader("Scansione")
            SwitchItem(
                icon = Icons.Filled.Wifi,
                title = "Scansione in background",
                subtitle = "Servizio con notifica persistente: continua a registrare con l'app chiusa",
                checked = settings.serviceEnabled,
                onCheckedChange = viewModel::setServiceEnabled,
            )
            SwitchItem(
                icon = Icons.Filled.PowerSettingsNew,
                title = "Avvia all'accensione del telefono",
                subtitle = if (hasBackground) "Riavvia il servizio dopo il riavvio del dispositivo"
                else "Richiede la posizione \"Consenti sempre\"",
                checked = settings.startOnBoot,
                enabled = settings.serviceEnabled,
                onCheckedChange = viewModel::setStartOnBoot,
            )
            IntervalSelector(
                title = "Intervallo con l'app aperta",
                note = "Android consente al massimo 4 scansioni ogni 2 minuti in primo piano.",
                options = AppSettings.FOREGROUND_INTERVALS,
                selected = settings.foregroundIntervalSec,
                label = { if (it < 60) "$it s" else "${it / 60} min" },
                onSelect = viewModel::setForegroundInterval,
            )
            IntervalSelector(
                title = "Tentativi in background",
                note = "In background Android concede circa 1 scansione ogni 30 minuti; " +
                    "le scansioni avviate dal sistema o da altre app vengono comunque registrate.",
                options = AppSettings.BACKGROUND_INTERVALS,
                selected = settings.backgroundIntervalMin,
                label = { "$it min" },
                onSelect = viewModel::setBackgroundInterval,
            )

            SectionHeader("Posizione")
            SwitchItem(
                icon = Icons.Filled.LocationOn,
                title = "Salva posizione GPS",
                subtitle = "Associa a ogni rilevamento le coordinate correnti",
                checked = settings.gpsEnabled,
                onCheckedChange = viewModel::setGpsEnabled,
            )

            SectionHeader("Permessi e batteria")
            ClickItem(
                icon = Icons.Filled.Security,
                title = "Gestisci permessi",
                subtitle = "Rivedi la procedura guidata di concessione dei permessi",
                onClick = onOpenPermissions,
            )
            ClickItem(
                icon = Icons.Filled.BatteryAlert,
                title = "Ottimizzazione batteria",
                subtitle = if (ignoringBattery) "L'app è esclusa: il servizio non verrà sospeso"
                else "Attiva: Android potrebbe sospendere le scansioni in background. Tocca per escludere l'app",
                onClick = {
                    if (ignoringBattery) {
                        PermissionUtils.safeStart(context, PermissionUtils.batteryOptimizationSettingsIntent())
                    } else {
                        showBatteryDialog = true
                    }
                },
            )

            SectionHeader("Riconoscimento operatore")
            ClickItem(
                icon = Icons.Filled.Tune,
                title = "Regole SSID",
                subtitle = "Modifica i pattern che associano l'SSID a un operatore",
                onClick = onOpenRules,
            )

            SectionHeader("Dati ($total reti)")
            ClickItem(
                icon = Icons.Filled.Save,
                title = "Esporta in CSV",
                subtitle = "Salva la tabella delle reti in un file",
                enabled = !busy,
                onClick = { csvLauncher.launch(ExportManager.defaultFileName(ExportFormat.CSV)) },
            )
            ClickItem(
                icon = Icons.Filled.Save,
                title = "Esporta in JSON",
                subtitle = "Reti e storico completo dei rilevamenti",
                enabled = !busy,
                onClick = { jsonLauncher.launch(ExportManager.defaultFileName(ExportFormat.JSON)) },
            )
            ClickItem(
                icon = Icons.Filled.Share,
                title = "Condividi CSV",
                enabled = !busy,
                onClick = { viewModel.share(ExportFormat.CSV) },
            )
            ClickItem(
                icon = Icons.Filled.Share,
                title = "Condividi JSON",
                enabled = !busy,
                onClick = { viewModel.share(ExportFormat.JSON) },
            )
            ClickItem(
                icon = Icons.Filled.DeleteForever,
                title = "Cancella tutti i dati",
                subtitle = "Elimina reti e storico (le regole SSID restano)",
                enabled = !busy,
                destructive = true,
                onClick = { showClearDialog = true },
            )

            SectionHeader("Informazioni")
            ClickItem(
                icon = Icons.Filled.Info,
                title = "WiFi Logger ${BuildConfig.VERSION_NAME}",
                subtitle = "Nessun tracciamento né analytics: tutti i dati restano sul dispositivo.",
                onClick = {},
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showBatteryDialog) {
        AlertDialog(
            onDismissRequest = { showBatteryDialog = false },
            title = { Text("Escludere dall'ottimizzazione batteria?") },
            text = {
                Text(
                    "Per risparmiare energia Android sospende le app in background (modalità Doze). " +
                        "Escludendo WiFi Logger il servizio potrà continuare a registrare le reti anche " +
                        "a schermo spento, con un consumo di batteria leggermente maggiore."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showBatteryDialog = false
                    PermissionUtils.safeStart(
                        context,
                        PermissionUtils.batteryOptimizationIntent(context),
                        PermissionUtils.batteryOptimizationSettingsIntent(),
                    )
                }) { Text("Continua") }
            },
            dismissButton = { TextButton(onClick = { showBatteryDialog = false }) { Text("Annulla") } },
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            icon = { Icon(Icons.Filled.DeleteForever, contentDescription = null) },
            title = { Text("Cancellare tutti i dati?") },
            text = { Text("Verranno eliminate definitivamente $total reti e tutto lo storico dei rilevamenti. L'operazione non può essere annullata.") },
            confirmButton = {
                TextButton(onClick = {
                    showClearDialog = false
                    viewModel.clearAllData()
                }) { Text("Cancella", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showClearDialog = false }) { Text("Annulla") } },
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
    )
}

@Composable
private fun SwitchItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    ListItem(
        modifier = Modifier.clickable(enabled = enabled) { onCheckedChange(!checked) },
        leadingContent = { Icon(icon, contentDescription = null) },
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled) },
    )
}

@Composable
private fun ClickItem(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    ListItem(
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
        leadingContent = { Icon(icon, contentDescription = null, tint = color) },
        headlineContent = { Text(title, color = color) },
        supportingContent = if (subtitle != null) {
            { Text(subtitle) }
        } else {
            null
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IntervalSelector(
    title: String,
    note: String,
    options: List<Int>,
    selected: Int,
    label: (Int) -> String,
    onSelect: (Int) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, value ->
                SegmentedButton(
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                ) { Text(label(value)) }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    HorizontalDivider(Modifier.padding(top = 8.dp))
}
