package com.wifilogger.app.ui.networks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wifilogger.app.data.repository.NetworkFilters
import com.wifilogger.app.domain.model.WifiBand

/** Contenuto del bottom sheet dei filtri. Ogni modifica viene applicata subito. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FilterSheetContent(
    filters: NetworkFilters,
    availableSecurities: List<String>,
    availableOperators: List<String>,
    onChange: (NetworkFilters) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .navigationBarsPadding()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Filtri", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = { onChange(NetworkFilters()) }, enabled = filters.isActive) {
                Text("Azzera")
            }
        }

        SwitchRow("Solo reti aperte", filters.onlyOpen) { onChange(filters.copy(onlyOpen = it)) }
        SwitchRow("Viste nelle ultime 24 ore", filters.last24h) { onChange(filters.copy(last24h = it)) }
        SwitchRow("Nascondi reti nascoste", filters.hideHidden) { onChange(filters.copy(hideHidden = it)) }
        SwitchRow("Solo possibili ponti radio (5 GHz)", filters.onlyRadioLinks) {
            onChange(filters.copy(onlyRadioLinks = it))
        }

        SectionTitle("Banda")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (WifiBand.orderedLabels + WifiBand.OTHER.label).forEach { band ->
                FilterChip(
                    selected = band in filters.bands,
                    onClick = { onChange(filters.copy(bands = filters.bands.toggle(band))) },
                    label = { Text(band) },
                )
            }
        }

        SectionTitle("Sicurezza")
        if (availableSecurities.isEmpty()) {
            EmptyHint()
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                availableSecurities.forEach { sec ->
                    FilterChip(
                        selected = sec in filters.securities,
                        onClick = { onChange(filters.copy(securities = filters.securities.toggle(sec))) },
                        label = { Text(sec) },
                    )
                }
            }
        }

        SectionTitle("Operatore")
        if (availableOperators.isEmpty()) {
            EmptyHint()
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                availableOperators.forEach { op ->
                    FilterChip(
                        selected = op in filters.operators,
                        onClick = { onChange(filters.copy(operators = filters.operators.toggle(op))) },
                        label = { Text(op) },
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun Set<String>.toggle(value: String): Set<String> = if (value in this) this - value else this + value

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun EmptyHint() {
    Text(
        "Nessun valore disponibile finché non vengono rilevate reti",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
