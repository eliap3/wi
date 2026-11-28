package com.wifilogger.app.ui.networks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.SettingsInputAntenna
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.wifilogger.app.data.db.NetworkEntity
import com.wifilogger.app.data.repository.SortColumn
import com.wifilogger.app.domain.OperatorResolver
import com.wifilogger.app.domain.RadioLinkDetector
import com.wifilogger.app.domain.WifiParsing
import com.wifilogger.app.ui.components.InRangeDot
import com.wifilogger.app.ui.components.SignalBars
import com.wifilogger.app.ui.theme.SignalColors
import com.wifilogger.app.util.Formatters

@Immutable
private data class ColumnSpec(val title: String, val width: Dp, val sort: SortColumn?)

private val Columns = listOf(
    ColumnSpec("", 64.dp, null),
    ColumnSpec("SSID", 170.dp, SortColumn.SSID),
    ColumnSpec("BSSID", 150.dp, SortColumn.BSSID),
    ColumnSpec("Segnale", 96.dp, SortColumn.RSSI),
    ColumnSpec("Banda / canale", 120.dp, SortColumn.BAND),
    ColumnSpec("Sicurezza", 130.dp, SortColumn.SECURITY),
    ColumnSpec("Operatore / brand", 180.dp, SortColumn.OPERATOR),
    ColumnSpec("Primo rilevamento", 130.dp, SortColumn.FIRST_SEEN),
    ColumnSpec("Ultimo rilevamento", 130.dp, SortColumn.LAST_SEEN),
    ColumnSpec("Visto", 72.dp, SortColumn.SEEN_COUNT),
    ColumnSpec("Posizione GPS", 170.dp, SortColumn.LOCATION),
)

private val TableWidth: Dp = Columns.fold(0.dp) { acc, c -> acc + c.width }
private val RowHeight = 56.dp

/**
 * Tabella a colonne fisse, scorrevole in orizzontale; le righe sono in una
 * LazyColumn alimentata da Paging (solo le righe visibili vengono composte).
 */
@Composable
fun NetworkTable(
    items: LazyPagingItems<NetworkEntity>,
    inRange: Set<String>,
    sort: SortColumn,
    ascending: Boolean,
    onSortClick: (SortColumn) -> Unit,
    onRowClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val horizontalScroll = rememberScrollState()
    val listState = rememberLazyListState()
    Box(
        modifier
            .fillMaxSize()
            .horizontalScroll(horizontalScroll)
    ) {
        Column(
            Modifier
                .width(TableWidth)
                .fillMaxHeight()
        ) {
            TableHeader(sort, ascending, onSortClick)
            HorizontalDivider()
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                items(
                    count = items.itemCount,
                    key = items.itemKey { it.id },
                    contentType = items.itemContentType { "network" },
                ) { index ->
                    val network = items[index]
                    if (network != null) {
                        NetworkRow(
                            network = network,
                            inRange = network.bssid in inRange,
                            onClick = { onRowClick(network.bssid) },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
                if (items.loadState.append is LoadState.Loading) {
                    item(key = "loading", contentType = "loading") {
                        Box(
                            Modifier
                                .width(TableWidth)
                                .padding(16.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            CircularProgressIndicator(Modifier.size(24.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TableHeader(sort: SortColumn, ascending: Boolean, onSortClick: (SortColumn) -> Unit) {
    Row(
        Modifier
            .width(TableWidth)
            .height(48.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Columns.forEach { col ->
            val sortable = col.sort != null
            Row(
                Modifier
                    .width(col.width)
                    .fillMaxHeight()
                    .clickable(enabled = sortable) { col.sort?.let(onSortClick) }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    col.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (col.sort == sort) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (col.sort != null && col.sort == sort) {
                    Icon(
                        if (ascending) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                        contentDescription = if (ascending) "crescente" else "decrescente",
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun NetworkRow(network: NetworkEntity, inRange: Boolean, onClick: () -> Unit) {
    val rowBackground = if (inRange) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    val insecure = WifiParsing.isInsecure(network.security)
    Row(
        Modifier
            .width(TableWidth)
            .height(RowHeight)
            .background(rowBackground)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Stato: nel raggio + tacche
        Cell(Columns[0].width) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                InRangeDot(inRange)
                SignalBars(network.rssi, active = inRange)
            }
        }
        Cell(Columns[1].width) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (RadioLinkDetector.isPossible(network.linkScore)) {
                    Icon(
                        Icons.Filled.SettingsInputAntenna,
                        contentDescription = RadioLinkDetector.label(network.linkScore),
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                    Spacer(Modifier.width(4.dp))
                }
                if (network.ssid.isEmpty()) {
                    CellText(Formatters.HIDDEN_SSID, fontStyle = FontStyle.Italic, dim = true)
                } else {
                    CellText(network.ssid, bold = true)
                }
            }
        }
        Cell(Columns[2].width) { CellText(network.bssid, monospace = true) }
        Cell(Columns[3].width) { CellText("${network.rssi} dBm") }
        Cell(Columns[4].width) {
            Column {
                CellText(network.band)
                CellText("canale ${network.channel}", small = true, dim = true)
            }
        }
        Cell(Columns[5].width) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (insecure) Icons.Filled.LockOpen else Icons.Filled.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (insecure) SignalColors.Bad else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(4.dp))
                CellText(network.security, color = if (insecure) SignalColors.Bad else null)
            }
        }
        Cell(Columns[6].width) {
            Column {
                CellText(OperatorResolver.displayBrand(network.operator, network.vendor))
                if (network.operator != null && network.vendor != null) {
                    CellText(network.vendor, small = true, dim = true)
                }
            }
        }
        Cell(Columns[7].width) { CellText(Formatters.dateTime(network.firstSeen), small = true) }
        Cell(Columns[8].width) { CellText(Formatters.dateTime(network.lastSeen), small = true) }
        Cell(Columns[9].width) { CellText("×${network.seenCount}") }
        Cell(Columns[10].width) {
            CellText(Formatters.coordinates(network.latitude, network.longitude), small = true, monospace = true)
        }
    }
}

@Composable
private fun Cell(width: Dp, content: @Composable () -> Unit) {
    Box(
        Modifier
            .width(width)
            .fillMaxHeight()
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) { content() }
}

@Composable
private fun CellText(
    text: String,
    bold: Boolean = false,
    small: Boolean = false,
    dim: Boolean = false,
    monospace: Boolean = false,
    fontStyle: FontStyle? = null,
    color: androidx.compose.ui.graphics.Color? = null,
) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth(),
        style = if (small) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
        fontWeight = if (bold) FontWeight.SemiBold else null,
        fontFamily = if (monospace) FontFamily.Monospace else null,
        fontStyle = fontStyle,
        color = color ?: if (dim) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
