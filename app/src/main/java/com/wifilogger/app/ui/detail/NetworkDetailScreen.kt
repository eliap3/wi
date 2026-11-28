package com.wifilogger.app.ui.detail

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wifilogger.app.data.db.NetworkEntity
import com.wifilogger.app.data.db.ObservationEntity
import com.wifilogger.app.domain.OperatorResolver
import com.wifilogger.app.domain.RadioLinkDetector
import com.wifilogger.app.domain.WifiParsing
import com.wifilogger.app.ui.components.EmptyState
import com.wifilogger.app.ui.components.InRangeDot
import com.wifilogger.app.ui.components.InfoRow
import com.wifilogger.app.ui.components.SectionCard
import com.wifilogger.app.ui.components.SignalBars
import com.wifilogger.app.ui.components.SignalHistoryChart
import com.wifilogger.app.ui.theme.SignalColors
import com.wifilogger.app.util.Formatters
import java.util.Locale

/** Dettaglio di una rete con lo storico del segnale nel tempo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkDetailScreen(
    onBack: () -> Unit,
    viewModel: NetworkDetailViewModel = viewModel(factory = NetworkDetailViewModel.Factory),
) {
    val networkResult by viewModel.network.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val range by viewModel.selectedRange.collectAsStateWithLifecycle()
    val inRange by viewModel.inRange.collectAsStateWithLifecycle()
    val network = networkResult?.getOrNull()

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        network?.let { Formatters.ssid(it.ssid) } ?: viewModel.bssid,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Indietro")
                    }
                },
            )
        },
    ) { padding ->
        Box(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            when {
                networkResult == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                network == null -> EmptyState(
                    icon = Icons.Filled.WifiOff,
                    title = "Rete non trovata",
                    message = "La rete potrebbe essere stata eliminata dal database.",
                    actionLabel = "Torna indietro",
                    onAction = onBack,
                )
                else -> DetailContent(network, inRange, history, range, viewModel::setRange)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailContent(
    network: NetworkEntity,
    inRange: Boolean,
    history: List<ObservationEntity>,
    range: HistoryRange,
    onRangeChange: (HistoryRange) -> Unit,
) {
    val context = LocalContext.current
    val insecure = WifiParsing.isInsecure(network.security)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard(title = "Stato") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SignalBars(network.rssi, active = inRange, size = 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${network.rssi} dBm", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Miglior segnale: ${network.maxRssi} dBm",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    AssistChip(
                        onClick = {},
                        label = { Text(if (inRange) "Nel raggio" else "Fuori portata") },
                        leadingIcon = { InRangeDot(inRange) },
                    )
                }
            }
        }

        val linkLabel = RadioLinkDetector.label(network.linkScore)
        if (linkLabel != null) {
            item {
                SectionCard(title = linkLabel, subtitle = "Stima automatica, non una certezza") {
                    network.linkReason?.split("; ")?.forEach { reason ->
                        Text("• $reason", style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "I ponti radio (collegamenti punto-punto o dei provider wireless) usano antenne " +
                            "direttive: il telefono li rileva solo se si trova nel loro fascio o molto vicino.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item {
            SectionCard(title = "Informazioni") {
                InfoRow("SSID", Formatters.ssid(network.ssid))
                InfoRow("BSSID", network.bssid)
                InfoRow("Banda", network.band)
                InfoRow("Canale", network.channel.toString())
                InfoRow("Frequenza", "${network.frequency} MHz")
                InfoRow(
                    "Sicurezza",
                    if (insecure) "${network.security} (insicura)" else network.security,
                    valueColor = if (insecure) SignalColors.Bad else MaterialTheme.colorScheme.onSurface,
                )
                InfoRow("Capabilities", network.capabilities.ifEmpty { "—" })
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                InfoRow("Operatore (SSID)", network.operator ?: OperatorResolver.UNKNOWN)
                InfoRow("Produttore (OUI)", network.vendor ?: OperatorResolver.UNKNOWN)
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
                InfoRow("Primo rilevamento", Formatters.fullDateTime(network.firstSeen))
                InfoRow("Ultimo rilevamento", Formatters.fullDateTime(network.lastSeen))
                InfoRow("Volte vista", network.seenCount.toString())
                InfoRow("Posizione", Formatters.coordinates(network.latitude, network.longitude))
                if (network.latitude != null && network.longitude != null) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = {
                        val lat = String.format(Locale.US, "%.6f", network.latitude)
                        val lon = String.format(Locale.US, "%.6f", network.longitude)
                        val label = Uri.encode(Formatters.ssid(network.ssid))
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lon?q=$lat,$lon($label)"))
                        try {
                            context.startActivity(intent)
                        } catch (e: Exception) {
                            Toast.makeText(context, "Nessuna app per le mappe installata", Toast.LENGTH_SHORT).show()
                        }
                    }) {
                        Icon(Icons.Filled.Map, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Apri sulla mappa")
                    }
                }
            }
        }

        item {
            SectionCard(
                title = "Storico del segnale",
                subtitle = "${history.size} rilevamenti nel periodo selezionato",
            ) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    HistoryRange.entries.forEachIndexed { index, r ->
                        SegmentedButton(
                            selected = r == range,
                            onClick = { onRangeChange(r) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = HistoryRange.entries.size),
                        ) { Text(r.label, maxLines = 1) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (history.size < 2) {
                    Text(
                        "Servono almeno due rilevamenti per disegnare il grafico.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                } else {
                    SignalHistoryChart(history)
                }
            }
        }

        if (history.isNotEmpty()) {
            item {
                SectionCard(title = "Ultimi rilevamenti") {
                    history.takeLast(10).asReversed().forEach { o ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(
                                Formatters.fullDateTime(o.timestamp),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                "${o.rssi} dBm",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }
        }
    }
}
