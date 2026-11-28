package com.wifilogger.app.ui.networks

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.wifilogger.app.data.repository.NetworkFilters
import com.wifilogger.app.data.repository.SortColumn
import com.wifilogger.app.ui.components.EmptyState
import com.wifilogger.app.ui.components.SystemStatusBanners
import com.wifilogger.app.ui.components.rememberSystemStatus
import com.wifilogger.app.util.Formatters

/** Voci del menu "Ordina per", nell'ordine mostrato. */
private val SortOptions = listOf(
    SortColumn.RSSI to "Potenza del segnale",
    SortColumn.SSID to "Nome (SSID)",
    SortColumn.SECURITY to "Sicurezza",
    SortColumn.OPERATOR to "Operatore / brand",
    SortColumn.BAND to "Banda / canale",
    SortColumn.LAST_SEEN to "Ultimo rilevamento",
    SortColumn.FIRST_SEEN to "Primo rilevamento",
    SortColumn.SEEN_COUNT to "Volte vista",
    SortColumn.BSSID to "BSSID",
    SortColumn.LOCATION to "Posizione GPS",
)

private fun sortLabel(column: SortColumn): String =
    SortOptions.firstOrNull { it.first == column }?.second ?: column.name

/** Schermata principale: tabella delle reti con ricerca, filtri, ordinamento e pull-to-refresh. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworksScreen(
    onOpenNetwork: (String) -> Unit,
    onOpenPermissions: () -> Unit,
    viewModel: NetworksViewModel = viewModel(factory = NetworksViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val scanner by viewModel.scannerState.collectAsStateWithLifecycle()
    val items = viewModel.networks.collectAsLazyPagingItems()
    val systemStatus = rememberSystemStatus()
    val snackbarHostState = remember { SnackbarHostState() }
    var searchText by rememberSaveable { mutableStateOf("") }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Reti")
                        val subtitle = buildString {
                            if (state.filters.isActive || searchText.isNotBlank()) {
                                append("${state.matchingCount} di ")
                            }
                            append("${state.totalCount} reti · ${scanner.inRangeBssids.size} nel raggio")
                        }
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::refresh, enabled = !scanner.isRefreshing) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Scansiona ora")
                    }
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "Ordina per")
                        }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            Text(
                                "Ordina per",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                            SortOptions.forEach { (column, label) ->
                                val selected = state.sort == column
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        viewModel.onSortClick(column)
                                        showSortMenu = false
                                    },
                                    leadingIcon = {
                                        if (selected) Icon(Icons.Filled.Check, contentDescription = null)
                                    },
                                    trailingIcon = {
                                        if (selected) {
                                            Icon(
                                                if (state.ascending) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
                                                contentDescription = if (state.ascending) "crescente" else "decrescente",
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }
                    IconButton(onClick = { showFilters = true }) {
                        BadgedBox(badge = {
                            if (state.filters.isActive) Badge { Text("${state.filters.activeCount}") }
                        }) {
                            Icon(Icons.Filled.FilterList, contentDescription = "Filtri")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            SystemStatusBanners(systemStatus, onOpenPermissions)

            OutlinedTextField(
                value = searchText,
                onValueChange = {
                    searchText = it
                    viewModel.onSearchChange(it)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                placeholder = { Text("Cerca SSID o BSSID") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchText.isNotEmpty()) {
                        IconButton(onClick = {
                            searchText = ""
                            viewModel.onSearchChange("")
                        }) { Icon(Icons.Filled.Clear, contentDescription = "Cancella ricerca") }
                    }
                },
                singleLine = true,
            )

            Text(
                text = (
                    scanner.lastScanTime?.let {
                        "Ultima scansione: ${Formatters.time(it)}" +
                            if (scanner.lastNewNetworks > 0) " · ${scanner.lastNewNetworks} nuove" else ""
                    } ?: "In attesa della prima scansione… (trascina giù)"
                    ) + " · Ordine: ${sortLabel(state.sort)} ${if (state.ascending) "↑" else "↓"}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )

            PullToRefreshBox(
                isRefreshing = scanner.isRefreshing,
                onRefresh = viewModel::refresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                val refreshState = items.loadState.refresh
                when {
                    refreshState is LoadState.Error -> EmptyState(
                        icon = Icons.Filled.ErrorOutline,
                        title = "Errore nel caricamento",
                        message = refreshState.error.localizedMessage ?: "Errore sconosciuto",
                        actionLabel = "Riprova",
                        onAction = items::retry,
                    )
                    refreshState is LoadState.NotLoading && items.itemCount == 0 -> {
                        if (state.totalCount == 0) {
                            EmptyState(
                                icon = Icons.Filled.Wifi,
                                title = "Nessuna rete ancora rilevata",
                                message = "Trascina verso il basso per avviare una scansione. " +
                                    "Le reti trovate verranno salvate qui.",
                            )
                        } else {
                            EmptyState(
                                icon = Icons.Filled.SearchOff,
                                title = "Nessun risultato",
                                message = "Nessuna rete corrisponde alla ricerca o ai filtri attivi.",
                                actionLabel = "Azzera filtri",
                                onAction = {
                                    searchText = ""
                                    viewModel.onSearchChange("")
                                    viewModel.setFilters(NetworkFilters())
                                },
                            )
                        }
                    }
                    else -> NetworkTable(
                        items = items,
                        inRange = scanner.inRangeBssids,
                        sort = state.sort,
                        ascending = state.ascending,
                        onSortClick = viewModel::onSortClick,
                        onRowClick = onOpenNetwork,
                    )
                }
            }
        }
    }

    if (showFilters) {
        ModalBottomSheet(
            onDismissRequest = { showFilters = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            FilterSheetContent(
                filters = state.filters,
                availableSecurities = state.availableSecurities,
                availableOperators = state.availableOperators,
                onChange = viewModel::setFilters,
            )
        }
    }
}
