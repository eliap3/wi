package com.wifilogger.app.ui.stats

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wifilogger.app.data.db.NetworkEntity
import com.wifilogger.app.data.repository.DrillKind
import com.wifilogger.app.data.repository.DrillSpec
import com.wifilogger.app.data.repository.NetworkQueryBuilder
import com.wifilogger.app.domain.OperatorResolver
import com.wifilogger.app.domain.WifiParsing
import com.wifilogger.app.ui.components.CategoryBarChart
import com.wifilogger.app.ui.components.DailyLineChart
import com.wifilogger.app.ui.components.DonutChart
import com.wifilogger.app.ui.components.EmptyState
import com.wifilogger.app.ui.components.SectionCard
import com.wifilogger.app.ui.components.SignalBars
import com.wifilogger.app.ui.theme.SignalColors
import com.wifilogger.app.util.Formatters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    onOpenNetwork: (String) -> Unit,
    viewModel: StatsViewModel = viewModel(factory = StatsViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val drill by viewModel.drill.collectAsStateWithLifecycle()
    val drillNetworks by viewModel.drillNetworks.collectAsStateWithLifecycle()

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { TopAppBar(title = { Text("Statistiche") }) },
    ) { padding ->
        Box(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            when {
                state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.total == 0 -> EmptyState(
                    icon = Icons.Filled.BarChart,
                    title = "Ancora nessun dato",
                    message = "Le statistiche compariranno dopo le prime scansioni. Vai nella scheda Reti e trascina giù per scansionare.",
                )
                else -> StatsContent(state, onSelect = viewModel::openDrill)
            }
        }
    }

    val spec = drill
    if (spec != null) {
        ModalBottomSheet(
            onDismissRequest = viewModel::closeDrill,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        ) {
            DrillSheetContent(
                spec = spec,
                networks = drillNetworks,
                onOpenNetwork = { bssid ->
                    viewModel.closeDrill()
                    onOpenNetwork(bssid)
                },
            )
        }
    }
}

@Composable
private fun StatsContent(state: StatsUiState, onSelect: (DrillKind, String) -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatTile("Reti totali", state.total.toString(), Icons.Filled.Wifi, Modifier.weight(1f))
                    StatTile("Viste oggi", state.seenToday.toString(), Icons.Filled.Today, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatTile(
                        "Reti aperte",
                        state.open.toString(),
                        Icons.Filled.LockOpen,
                        Modifier.weight(1f),
                        accent = if (state.open > 0) SignalColors.Bad else null,
                        onClick = if (state.open > 0) {
                            { onSelect(DrillKind.SECURITY, "Open") }
                        } else {
                            null
                        },
                    )
                    StatTile(
                        "Operatore più diffuso",
                        state.topOperator ?: "—",
                        Icons.Filled.Router,
                        Modifier.weight(1f),
                        onClick = state.topOperator?.let { op -> { onSelect(DrillKind.OPERATOR, op) } },
                    )
                }
                StatTile(
                    "Possibili ponti radio (5 GHz)",
                    state.radioLinks.toString(),
                    Icons.Filled.SettingsInputAntenna,
                    Modifier.fillMaxWidth(),
                    onClick = if (state.radioLinks > 0) {
                        { onSelect(DrillKind.RADIO_LINKS, "Ponti radio") }
                    } else {
                        null
                    },
                )
            }
        }
        item {
            Text(
                "Tocca una fetta, una barra o un punto per vedere l'elenco delle reti.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            SectionCard("Reti per operatore", subtitle = "Stima dall'SSID · primi 8, poi \"Altri\"") {
                DonutChart(state.byOperator, onSelect = { onSelect(DrillKind.OPERATOR, it) })
            }
        }
        item {
            SectionCard("Reti per produttore (OUI)", subtitle = "Dal prefisso del BSSID") {
                CategoryBarChart(
                    state.byVendor,
                    horizontal = true,
                    onSelect = { onSelect(DrillKind.VENDOR, it) },
                )
            }
        }
        item {
            SectionCard("Distribuzione per banda") {
                CategoryBarChart(state.byBand, onSelect = { onSelect(DrillKind.BAND, it) })
            }
        }
        item {
            SectionCard("Tipi di sicurezza", subtitle = "In rosso le reti insicure (Open e WEP)") {
                CategoryBarChart(
                    state.bySecurity,
                    highlight = WifiParsing::isInsecure,
                    onSelect = { onSelect(DrillKind.SECURITY, it) },
                )
            }
        }
        item {
            SectionCard("Nuove reti scoperte al giorno", subtitle = "Ultimi 30 giorni") {
                DailyLineChart(state.newPerDay, onSelect = { onSelect(DrillKind.DAY, it) })
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

private fun drillTitle(spec: DrillSpec): String = when (spec.kind) {
    DrillKind.OPERATOR, DrillKind.OPERATOR_OTHERS -> "Operatore: ${spec.label}"
    DrillKind.VENDOR -> "Produttore: ${spec.label}"
    DrillKind.BAND -> "Banda: ${spec.label}"
    DrillKind.SECURITY -> "Sicurezza: ${spec.label}"
    DrillKind.DAY -> "Nuove reti del ${Formatters.dayLabel(spec.label)}"
    DrillKind.RADIO_LINKS -> "Possibili ponti radio"
}

@Composable
private fun DrillSheetContent(
    spec: DrillSpec,
    networks: List<NetworkEntity>?,
    onOpenNetwork: (String) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
    ) {
        Text(
            drillTitle(spec),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        val subtitle = when {
            networks == null -> "Caricamento…"
            networks.size >= NetworkQueryBuilder.DRILL_LIMIT -> "Prime ${networks.size} reti, ordinate per segnale"
            else -> "${networks.size} reti, ordinate per segnale"
        }
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        HorizontalDivider(Modifier.padding(top = 8.dp))
        if (networks == null) {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(Modifier.heightIn(max = 560.dp)) {
                items(networks, key = { it.id }) { n ->
                    DrillRow(n, onClick = { onOpenNetwork(n.bssid) })
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }
        }
    }
}

@Composable
private fun DrillRow(network: NetworkEntity, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SignalBars(network.rssi)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                Formatters.ssid(network.ssid),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${network.bssid} · ${OperatorResolver.displayBrand(network.operator, network.vendor)}",
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text("${network.rssi} dBm", style = MaterialTheme.typography.bodyMedium)
            Text(
                "${network.band} · ch ${network.channel}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    accent: Color? = null,
    onClick: (() -> Unit)? = null,
) {
    Card(
        modifier = if (onClick != null) modifier.clickable(onClick = onClick) else modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Icon(
                icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = accent ?: MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                value,
                style = MaterialTheme.typography.headlineSmall,
                color = accent ?: MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}
