package com.wifilogger.app.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.wifilogger.app.WifiLoggerApp
import com.wifilogger.app.data.db.LabelCount
import com.wifilogger.app.data.db.NetworkEntity
import com.wifilogger.app.data.repository.DrillKind
import com.wifilogger.app.data.repository.DrillSpec
import com.wifilogger.app.data.repository.NetworkRepository
import com.wifilogger.app.domain.OperatorResolver
import com.wifilogger.app.domain.model.WifiBand
import com.wifilogger.app.util.TimeUtils
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.format.DateTimeFormatter

data class StatsUiState(
    val loading: Boolean = true,
    val total: Int = 0,
    val seenToday: Int = 0,
    val open: Int = 0,
    val radioLinks: Int = 0,
    val topOperator: String? = null,
    val byOperator: List<LabelCount> = emptyList(),
    val byVendor: List<LabelCount> = emptyList(),
    val byBand: List<LabelCount> = emptyList(),
    val bySecurity: List<LabelCount> = emptyList(),
    val newPerDay: List<LabelCount> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModel(repository: NetworkRepository) : ViewModel() {

    /** Inizio della giornata corrente, ricontrollato ogni minuto (cambio data a mezzanotte). */
    private val startOfToday = flow {
        while (true) {
            emit(TimeUtils.startOfToday())
            delay(60_000)
        }
    }.distinctUntilChanged()

    private data class Headline(val total: Int, val today: Int, val open: Int, val radioLinks: Int)

    private val headline = combine(
        repository.observeTotal(),
        startOfToday.flatMapLatest { repository.observeSeenSince(it) },
        repository.observeOpenCount(),
        repository.observeRadioLinkCount(),
    ) { total, today, open, links -> Headline(total, today, open, links) }

    private val perDay = startOfToday.flatMapLatest {
        repository.observeNewPerDay(TimeUtils.startOfDayDaysAgo(DAYS - 1L)).map { fillDays(it) }
    }

    val state: StateFlow<StatsUiState> = combine(
        headline,
        repository.observeByOperator(),
        repository.observeByVendor(VENDOR_LIMIT),
        combine(repository.observeByBand(), repository.observeBySecurity()) { b, s -> b to s },
        perDay,
    ) { h, operators, vendors, (bands, securities), days ->
        StatsUiState(
            loading = false,
            total = h.total,
            seenToday = h.today,
            open = h.open,
            radioLinks = h.radioLinks,
            topOperator = operators.firstOrNull { it.label != OperatorResolver.UNKNOWN }?.label,
            byOperator = topWithOthers(operators, TOP_OPERATORS),
            byVendor = vendors,
            byBand = orderBands(bands),
            bySecurity = securities,
            newPerDay = days,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsUiState())

    // ---------- Dettaglio di una voce toccata nel grafico ----------

    private val _drill = MutableStateFlow<DrillSpec?>(null)
    val drill: StateFlow<DrillSpec?> = _drill

    val drillNetworks: StateFlow<List<NetworkEntity>?> = _drill
        .flatMapLatest { spec ->
            if (spec == null) flowOf<List<NetworkEntity>?>(null) else repository.observeDrill(spec)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun openDrill(kind: DrillKind, label: String) {
        _drill.value = if (kind == DrillKind.OPERATOR && label == OTHERS_LABEL) {
            val shown = state.value.byOperator.map { it.label }.filter { it != OTHERS_LABEL }
            DrillSpec(DrillKind.OPERATOR_OTHERS, OTHERS_LABEL, shown)
        } else {
            DrillSpec(kind, label)
        }
    }

    fun closeDrill() {
        _drill.value = null
    }

    companion object {
        const val OTHERS_LABEL = "Altri"
        private const val TOP_OPERATORS = 8
        private const val VENDOR_LIMIT = 12
        private const val DAYS = 30

        /** Primi [n] elementi, il resto sommato in "Altri". */
        fun topWithOthers(list: List<LabelCount>, n: Int): List<LabelCount> {
            if (list.size <= n) return list
            val others = list.drop(n).sumOf { it.count }
            return list.take(n) + LabelCount(OTHERS_LABEL, others)
        }

        /** Bande sempre nello stesso ordine, comprese quelle con zero reti. */
        fun orderBands(list: List<LabelCount>): List<LabelCount> {
            val map = list.associate { it.label to it.count }
            val ordered = WifiBand.orderedLabels.map { LabelCount(it, map[it] ?: 0) }
            val other = map[WifiBand.OTHER.label]
            return if (other != null && other > 0) ordered + LabelCount(WifiBand.OTHER.label, other) else ordered
        }

        /** Riempie i giorni senza nuove reti con zero (ultimi [DAYS] giorni). */
        fun fillDays(list: List<LabelCount>): List<LabelCount> {
            val map = list.associate { it.label to it.count }
            val fmt = DateTimeFormatter.ISO_LOCAL_DATE
            val today = LocalDate.now()
            return (DAYS - 1 downTo 0).map { back ->
                val day = today.minusDays(back.toLong()).format(fmt)
                LabelCount(day, map[day] ?: 0)
            }
        }

        val Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as WifiLoggerApp).container
                StatsViewModel(container.networkRepository)
            }
        }
    }
}
