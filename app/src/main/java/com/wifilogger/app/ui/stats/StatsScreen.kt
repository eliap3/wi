package com.wifilogger.app.ui.stats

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Today
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.wifilogger.app.domain.WifiParsing
import com.wifilogger.app.ui.components.CategoryBarChart
import com.wifilogger.app.ui.components.DailyLineChart
import com.wifilogger.app.ui.components.DonutChart
import com.wifilogger.app.ui.components.EmptyState
import com.wifilogger.app.ui.components.SectionCard
import com.wifilogger.app.ui.theme.SignalColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(viewModel: StatsViewModel = viewModel(factory = StatsViewModel.Factory)) {
    val state by viewModel.state.collectAsStateWithLifecycle()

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
                else -> StatsContent(state)
            }
        }
    }
}

@Composable
private fun StatsContent(state: StatsUiState) {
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
                    )
                    StatTile("Operatore più diffuso", state.topOperator ?: "—", Icons.Filled.Router, Modifier.weight(1f))
                }
            }
        }
        item {
            SectionCard("Reti per operatore", subtitle = "Stima dall'SSID · primi 8, poi \"Altri\"") {
                DonutChart(state.byOperator)
            }
        }
        item {
            SectionCard("Reti per produttore (OUI)", subtitle = "Dal prefisso del BSSID") {
                CategoryBarChart(state.byVendor, horizontal = true)
            }
        }
        item {
            SectionCard("Distribuzione per banda") {
                CategoryBarChart(state.byBand)
            }
        }
        item {
            SectionCard("Tipi di sicurezza", subtitle = "In rosso le reti insicure (Open e WEP)") {
                CategoryBarChart(state.bySecurity, highlight = WifiParsing::isInsecure)
            }
        }
        item {
            SectionCard("Nuove reti scoperte al giorno", subtitle = "Ultimi 30 giorni") {
                DailyLineChart(state.newPerDay)
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    accent: Color? = null,
) {
    Card(
        modifier = modifier,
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
