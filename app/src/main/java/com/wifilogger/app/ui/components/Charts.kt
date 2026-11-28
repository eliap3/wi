package com.wifilogger.app.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.charts.HorizontalBarChart
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.charts.PieChart
import com.github.mikephil.charting.components.Legend
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.data.PieData
import com.github.mikephil.charting.data.PieDataSet
import com.github.mikephil.charting.data.PieEntry
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter
import com.github.mikephil.charting.formatter.ValueFormatter
import com.github.mikephil.charting.charts.Chart
import com.github.mikephil.charting.highlight.Highlight
import com.github.mikephil.charting.listener.OnChartValueSelectedListener
import com.wifilogger.app.data.db.LabelCount
import com.wifilogger.app.data.db.ObservationEntity
import com.wifilogger.app.util.Formatters
import kotlin.math.roundToInt

/*
 * Grafici basati su MPAndroidChart, incapsulati in AndroidView.
 * I colori vengono presi dal tema Material corrente (chiaro/scuro).
 */

private val Palette: List<Int> = listOf(
    0xFF4E79A7, 0xFFF28E2B, 0xFF59A14F, 0xFFE15759, 0xFF76B7B2,
    0xFFEDC948, 0xFFB07AA1, 0xFFFF9DA7, 0xFF9C755F,
).map { it.toInt() }

private data class ChartStyle(val text: Int, val grid: Int, val primary: Int, val error: Int)

@Composable
private fun chartStyle(): ChartStyle {
    val cs = MaterialTheme.colorScheme
    return ChartStyle(
        text = cs.onSurface.toArgb(),
        grid = cs.outlineVariant.toArgb(),
        primary = cs.primary.toArgb(),
        error = cs.error.toArgb(),
    )
}

/**
 * Collega il tocco su fetta/barra/punto a [onLabel]. L'evidenziazione viene subito
 * annullata così un secondo tocco sulla stessa voce funziona di nuovo.
 */
private fun Chart<*>.onEntryTap(labelOf: (Entry) -> String?, onLabel: (String) -> Unit) {
    val chart = this
    setOnChartValueSelectedListener(object : OnChartValueSelectedListener {
        override fun onValueSelected(e: Entry?, h: Highlight?) {
            val label = e?.let(labelOf)
            chart.highlightValues(null)
            if (label != null) onLabel(label)
        }

        override fun onNothingSelected() = Unit
    })
}

private object IntFormatter : ValueFormatter() {
    override fun getFormattedValue(value: Float): String = value.roundToInt().toString()
}

/** Grafico ad anello (percentuali); le fette sotto il 4% non mostrano l'etichetta. */
@Composable
fun DonutChart(
    data: List<LabelCount>,
    modifier: Modifier = Modifier,
    onSelect: ((String) -> Unit)? = null,
) {
    val style = chartStyle()
    val currentOnSelect by rememberUpdatedState(onSelect)
    AndroidView(
        modifier = modifier.fillMaxWidth().height(320.dp),
        factory = { ctx ->
            PieChart(ctx).apply {
                description.isEnabled = false
                isDrawHoleEnabled = true
                holeRadius = 55f
                transparentCircleRadius = 0f
                setHoleColor(android.graphics.Color.TRANSPARENT)
                setDrawEntryLabels(false)
                setUsePercentValues(true)
                isRotationEnabled = false
                setExtraOffsets(4f, 4f, 4f, 4f)
                setNoDataText("Nessun dato")
                legend.apply {
                    isWordWrapEnabled = true
                    verticalAlignment = Legend.LegendVerticalAlignment.BOTTOM
                    horizontalAlignment = Legend.LegendHorizontalAlignment.CENTER
                    orientation = Legend.LegendOrientation.HORIZONTAL
                    setDrawInside(false)
                    textSize = 12f
                }
                onEntryTap({ (it as? PieEntry)?.label }) { currentOnSelect?.invoke(it) }
            }
        },
        update = { chart ->
            chart.legend.textColor = style.text
            chart.setNoDataTextColor(style.text)
            if (data.isEmpty()) {
                chart.clear()
                return@AndroidView
            }
            val set = PieDataSet(data.map { PieEntry(it.count.toFloat(), it.label) }, "").apply {
                setColors(Palette)
                sliceSpace = 2f
                valueTextSize = 11f
                valueTextColor = android.graphics.Color.WHITE
                valueFormatter = object : ValueFormatter() {
                    override fun getFormattedValue(value: Float): String =
                        if (value < 4f) "" else "${value.roundToInt()}%"
                }
            }
            chart.data = PieData(set)
            chart.centerText = "${data.sumOf { it.count }}\nreti"
            chart.setCenterTextColor(style.text)
            chart.setCenterTextSize(16f)
            chart.invalidate()
        },
    )
}

/**
 * Grafico a barre per categorie. [highlight] colora in rosso le barre indicate
 * (es. reti insicure). [horizontal] è utile con etichette lunghe (produttori).
 */
@Composable
fun CategoryBarChart(
    data: List<LabelCount>,
    modifier: Modifier = Modifier,
    horizontal: Boolean = false,
    highlight: (String) -> Boolean = { false },
    onSelect: ((String) -> Unit)? = null,
) {
    val style = chartStyle()
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentData by rememberUpdatedState(data)
    val height = if (horizontal) (60 + data.size * 34).coerceAtLeast(160) else 260
    AndroidView(
        modifier = modifier.fillMaxWidth().height(height.dp),
        factory = { ctx ->
            val chart = if (horizontal) HorizontalBarChart(ctx) else BarChart(ctx)
            chart.apply {
                description.isEnabled = false
                legend.isEnabled = false
                setScaleEnabled(false)
                setPinchZoom(false)
                isDoubleTapToZoomEnabled = false
                setDrawGridBackground(false)
                setFitBars(true)
                axisRight.isEnabled = false
                xAxis.position = XAxis.XAxisPosition.BOTTOM
                xAxis.setDrawGridLines(false)
                xAxis.granularity = 1f
                xAxis.isGranularityEnabled = true
                axisLeft.axisMinimum = 0f
                axisLeft.granularity = 1f
                axisLeft.valueFormatter = IntFormatter
                setNoDataText("Nessun dato")
                onEntryTap({ currentData.getOrNull(it.x.roundToInt())?.label }) { currentOnSelect?.invoke(it) }
            }
        },
        update = { chart ->
            chart.setNoDataTextColor(style.text)
            if (data.isEmpty()) {
                chart.clear()
                return@AndroidView
            }
            val labels = data.map { it.label }
            val set = BarDataSet(
                data.mapIndexed { i, d -> BarEntry(i.toFloat(), d.count.toFloat()) },
                "",
            ).apply {
                setColors(data.map { if (highlight(it.label)) style.error else style.primary })
                valueTextColor = style.text
                valueTextSize = 10f
                valueFormatter = IntFormatter
            }
            chart.xAxis.apply {
                valueFormatter = IndexAxisValueFormatter(labels)
                setLabelCount(labels.size, false)
                textColor = style.text
                labelRotationAngle = if (!horizontal && labels.size > 4) -35f else 0f
            }
            chart.axisLeft.textColor = style.text
            chart.axisLeft.gridColor = style.grid
            chart.data = BarData(set).apply { barWidth = 0.7f }
            chart.invalidate()
        },
    )
}

/** Linea delle nuove reti scoperte al giorno (etichette "yyyy-MM-dd"). */
@Composable
fun DailyLineChart(
    data: List<LabelCount>,
    modifier: Modifier = Modifier,
    onSelect: ((String) -> Unit)? = null,
) {
    val style = chartStyle()
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentData by rememberUpdatedState(data)
    AndroidView(
        modifier = modifier.fillMaxWidth().height(240.dp),
        factory = { ctx ->
            LineChart(ctx).apply {
                description.isEnabled = false
                legend.isEnabled = false
                setScaleEnabled(false)
                axisRight.isEnabled = false
                xAxis.position = XAxis.XAxisPosition.BOTTOM
                xAxis.setDrawGridLines(false)
                xAxis.granularity = 1f
                axisLeft.axisMinimum = 0f
                axisLeft.granularity = 1f
                axisLeft.valueFormatter = IntFormatter
                setNoDataText("Nessun dato")
                onEntryTap({ currentData.getOrNull(it.x.roundToInt())?.label }) { currentOnSelect?.invoke(it) }
            }
        },
        update = { chart ->
            chart.setNoDataTextColor(style.text)
            if (data.isEmpty()) {
                chart.clear()
                return@AndroidView
            }
            val set = LineDataSet(
                data.mapIndexed { i, d -> Entry(i.toFloat(), d.count.toFloat()) },
                "",
            ).apply {
                setColor(style.primary)
                setCircleColor(style.primary)
                lineWidth = 2f
                circleRadius = 2.5f
                setDrawCircleHole(false)
                setDrawValues(false)
                setDrawFilled(true)
                fillColor = style.primary
                fillAlpha = 40
            }
            chart.xAxis.apply {
                valueFormatter = IndexAxisValueFormatter(data.map { Formatters.dayLabel(it.label) })
                setLabelCount(6, false)
                textColor = style.text
            }
            chart.axisLeft.textColor = style.text
            chart.axisLeft.gridColor = style.grid
            chart.data = LineData(set)
            chart.invalidate()
        },
    )
}

/** Storico RSSI di una rete. Asse X in minuti dal primo punto, etichettato con data/ora. */
@Composable
fun SignalHistoryChart(points: List<ObservationEntity>, modifier: Modifier = Modifier) {
    val style = chartStyle()
    AndroidView(
        modifier = modifier.fillMaxWidth().height(260.dp),
        factory = { ctx ->
            LineChart(ctx).apply {
                description.isEnabled = false
                legend.isEnabled = false
                isDragEnabled = true
                setScaleXEnabled(true)
                setScaleYEnabled(false)
                setPinchZoom(false)
                axisRight.isEnabled = false
                xAxis.position = XAxis.XAxisPosition.BOTTOM
                xAxis.setDrawGridLines(false)
                xAxis.setAvoidFirstLastClipping(true)
                xAxis.setLabelCount(4, false)
                axisLeft.valueFormatter = object : ValueFormatter() {
                    override fun getFormattedValue(value: Float): String = "${value.roundToInt()} dBm"
                }
                setNoDataText("Nessun rilevamento nel periodo")
            }
        },
        update = { chart ->
            chart.setNoDataTextColor(style.text)
            if (points.isEmpty()) {
                chart.clear()
                return@AndroidView
            }
            val t0 = points.first().timestamp
            val entries = points.map { Entry(((it.timestamp - t0) / 60_000.0).toFloat(), it.rssi.toFloat()) }
            val set = LineDataSet(entries, "RSSI").apply {
                setColor(style.primary)
                setCircleColor(style.primary)
                lineWidth = 2f
                circleRadius = 2.5f
                setDrawCircles(points.size <= 80)
                setDrawCircleHole(false)
                setDrawValues(false)
                highLightColor = style.text
            }
            chart.xAxis.apply {
                valueFormatter = object : ValueFormatter() {
                    override fun getFormattedValue(value: Float): String =
                        Formatters.shortDateTime(t0 + (value * 60_000.0).toLong())
                }
                textColor = style.text
            }
            val minRssi = points.minOf { it.rssi }
            val maxRssi = points.maxOf { it.rssi }
            chart.axisLeft.apply {
                axisMinimum = minOf(-100, minRssi - 5).toFloat()
                axisMaximum = maxOf(-20, maxRssi + 5).toFloat()
                textColor = style.text
                gridColor = style.grid
            }
            chart.data = LineData(set)
            chart.fitScreen()
            chart.invalidate()
        },
    )
}
