package cl.smartsense.smartsenseiot.feature.dashboard

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.smartsense.smartsenseiot.core.designsystem.components.HelperText
import cl.smartsense.smartsenseiot.core.designsystem.components.InfoBanner
import cl.smartsense.smartsenseiot.core.designsystem.components.KeyValueRow
import cl.smartsense.smartsenseiot.core.designsystem.components.ScreenScaffold
import cl.smartsense.smartsenseiot.core.designsystem.components.SectionCard
import cl.smartsense.smartsenseiot.core.designsystem.theme.AppColors
import cl.smartsense.smartsenseiot.domain.model.SensorReadings
import cl.smartsense.smartsenseiot.domain.model.TemperatureUnit
import cl.smartsense.smartsenseiot.domain.model.formatTemperature
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** Variable que se grafica. */
enum class HistoryMetric(val label: String) { TEMPERATURE("Temperatura"), HUMIDITY("Humedad"), LIGHT("Luz") }

private enum class HistoryPeriod(val label: String, val days: Int) {
    DAY("24 horas", 1), WEEK("7 días", 7), MONTH("30 días", 30), CUSTOM("Elegir fechas", 0)
}

private const val DAY_MILLIS = 24 * 60 * 60_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    onBackClick: () -> Unit,
    iotViewModel: IoTViewModel
) {
    val readings by iotViewModel.historyReadings.collectAsStateWithLifecycle()
    val loading by iotViewModel.historyLoading.collectAsStateWithLifecycle()
    val error by iotViewModel.historyError.collectAsStateWithLifecycle()
    val range by iotViewModel.historyRange.collectAsStateWithLifecycle()
    val configuration by iotViewModel.configuration.collectAsStateWithLifecycle()
    val settings by iotViewModel.settings.collectAsStateWithLifecycle()
    val unit = settings.temperatureUnit
    val status = AppColors.status
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var period by rememberSaveable { mutableStateOf(HistoryPeriod.DAY) }
    var metric by rememberSaveable { mutableStateOf(HistoryMetric.TEMPERATURE) }
    var showList by rememberSaveable { mutableStateOf(false) }
    var listLimit by rememberSaveable { mutableIntStateOf(50) }
    var showPicker by remember { mutableStateOf(false) }
    var exportMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(period) {
        if (period != HistoryPeriod.CUSTOM) iotViewModel.loadMeasurementHistory(period.days)
    }

    // Exportación: el usuario elige dónde guardar el archivo (no se comparte nada automáticamente).
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val snapshot = readings
        scope.launch {
            exportMessage = withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(buildCsv(snapshot, unit).toByteArray(Charsets.UTF_8))
                    }
                    "Se exportaron ${snapshot.size} mediciones."
                } catch (e: Exception) {
                    "No se pudo guardar el archivo."
                }
            }
        }
    }

    ScreenScaffold(
        title = "Historial",
        subtitle = range?.let { "${formatDate(it.fromMillis)} al ${formatDate(it.toMillis)}" } ?: "Mediciones guardadas en la nube",
        onBack = onBackClick,
        actions = {
            IconButton(
                onClick = { exportLauncher.launch("smartsense_${formatDate(System.currentTimeMillis())}.csv") },
                enabled = readings.isNotEmpty()
            ) {
                Icon(Icons.Filled.Download, contentDescription = "Exportar CSV")
            }
        }
    ) {
        // ------------------------------------------------------------ Filtros
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HistoryPeriod.entries.forEach { option ->
                FilterChip(
                    selected = period == option,
                    onClick = {
                        if (option == HistoryPeriod.CUSTOM) showPicker = true else period = option
                    },
                    label = { Text(option.label) },
                    leadingIcon = if (option == HistoryPeriod.CUSTOM) {
                        { Icon(Icons.Filled.DateRange, contentDescription = null) }
                    } else {
                        null
                    }
                )
            }
        }

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            HistoryMetric.entries.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = metric == option,
                    onClick = { metric = option },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = HistoryMetric.entries.size)
                ) { Text(option.label) }
            }
        }

        exportMessage?.let { HelperText(it, MaterialTheme.colorScheme.primary) }

        when {
            loading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            error != null -> InfoBanner(error!!, Icons.Filled.ErrorOutline, status.critical, status.criticalContainer)
            readings.isEmpty() -> SectionCard(title = "Sin mediciones en este período") {
                HelperText(
                    "El historial se llena con una medición cada 5 minutos, enviada por la app (Bluetooth) " +
                        "o por el propio dispositivo (WiFi)."
                )
            }
            else -> {
                val values = readings.mapNotNull { r -> metricValue(r, metric, unit)?.let { (r.timestamp ?: 0L) to it } }
                val color = metricColor(metric)

                SectionCard(title = metric.label, icon = metricIcon(metric)) {
                    if (values.isEmpty()) {
                        HelperText("No hay datos de ${metric.label.lowercase(Locale.ROOT)} en este período.")
                    } else {
                        val limits = if (metric == HistoryMetric.TEMPERATURE) {
                            listOf(
                                unit.fromCelsius(configuration.warningTemperature) to status.warning,
                                unit.fromCelsius(configuration.criticalTemperature) to status.critical
                            )
                        } else {
                            emptyList()
                        }
                        HistoryChart(points = values, color = color, limits = limits)
                        Row {
                            Text(formatDateTime(values.first().first), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            Text(formatDateTime(values.last().first), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (limits.isNotEmpty()) HelperText("Líneas: límite de advertencia (ámbar) y crítico (rojo).")
                    }
                }

                SectionCard(title = "Resumen") {
                    val nums = values.map { it.second }
                    if (nums.isNotEmpty()) {
                        KeyValueRow("Mínimo", formatMetric(nums.min(), metric, unit))
                        KeyValueRow("Máximo", formatMetric(nums.max(), metric, unit))
                        KeyValueRow("Promedio", formatMetric(nums.average().toFloat(), metric, unit))
                    }
                    KeyValueRow("Mediciones", readings.size.toString())
                    if (metric == HistoryMetric.TEMPERATURE) {
                        val above = readings.count { (it.temperature ?: -999f) >= configuration.warningTemperature }
                        KeyValueRow(
                            "Sobre el límite de advertencia",
                            if (readings.isEmpty()) "--" else "${above * 100 / readings.size} % del tiempo",
                            if (above > 0) status.warning else Color.Unspecified
                        )
                    }
                }

                SectionCard(
                    title = "Lista de mediciones",
                    trailing = {
                        TextButton(onClick = { showList = !showList }) { Text(if (showList) "Ocultar" else "Ver") }
                    }
                ) {
                    if (showList) {
                        readings.sortedByDescending { it.timestamp ?: 0L }.take(listLimit).forEach { r ->
                            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Text(
                                    r.timestamp?.let(::formatDateTime) ?: "--",
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "${formatTemperature(r.temperature, unit)}  ·  ${formatPercent(r.humidity)}  ·  ${formatPercent(r.luminosity)}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            HorizontalDivider()
                        }
                        if (readings.size > listLimit) {
                            TextButton(onClick = { listLimit += 50 }) { Text("Mostrar más") }
                        }
                    } else {
                        HelperText("Temperatura · humedad · luz de cada medición, de la más nueva a la más antigua.")
                    }
                }
            }
        }
    }

    if (showPicker) {
        val pickerState = rememberDateRangePickerState()
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val start = pickerState.selectedStartDateMillis
                        val end = pickerState.selectedEndDateMillis ?: start
                        if (start != null && end != null) {
                            period = HistoryPeriod.CUSTOM
                            // Las fechas del selector están en UTC a medianoche: se cubre el día completo.
                            iotViewModel.loadMeasurementHistory(
                                HistoryRange(start, (end + DAY_MILLIS - 1).coerceAtMost(System.currentTimeMillis()))
                            )
                        }
                        showPicker = false
                    }
                ) { Text("Aplicar") }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("Cancelar") } }
        ) {
            DateRangePicker(
                state = pickerState,
                title = { Text("Elige hasta 31 días", modifier = Modifier.padding(16.dp)) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** Gráfico de línea con eje de tiempo proporcional y líneas de límite. */
@Composable
private fun HistoryChart(points: List<Pair<Long, Float>>, color: Color, limits: List<Pair<Float, Color>>) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val minValue = (points.minOf { it.second }).let { v -> limits.minOfOrNull { it.first }?.let { minOf(it, v) } ?: v }
    val maxValue = (points.maxOf { it.second }).let { v -> limits.maxOfOrNull { it.first }?.let { maxOf(it, v) } ?: v }
    val span = (maxValue - minValue).coerceAtLeast(1f)
    val low = minValue - span * 0.1f
    val high = maxValue + span * 0.1f
    val t0 = points.first().first
    val t1 = points.last().first.coerceAtLeast(t0 + 1)

    Row {
        Column(modifier = Modifier.height(180.dp).padding(end = 6.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text(String.format(Locale.getDefault(), "%.0f", high), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(String.format(Locale.getDefault(), "%.0f", low), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Canvas(modifier = Modifier.fillMaxWidth().height(180.dp)) {
            fun x(t: Long) = (t - t0).toFloat() / (t1 - t0).toFloat() * size.width
            fun y(v: Float) = size.height * (1f - (v - low) / (high - low))

            for (i in 0..3) {
                val gy = size.height * i / 3f
                drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1.dp.toPx())
            }
            limits.forEach { (value, limitColor) ->
                drawLine(
                    limitColor,
                    Offset(0f, y(value)),
                    Offset(size.width, y(value)),
                    strokeWidth = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                )
            }
            if (points.size == 1) {
                drawCircle(color, radius = 5.dp.toPx(), center = Offset(size.width / 2, y(points[0].second)))
            } else {
                val line = Path()
                val area = Path()
                points.forEachIndexed { index, (t, v) ->
                    val px = x(t)
                    val py = y(v)
                    if (index == 0) {
                        line.moveTo(px, py); area.moveTo(px, size.height); area.lineTo(px, py)
                    } else {
                        // Un corte de más de 20 min (sin datos) se dibuja como hueco.
                        val gap = t - points[index - 1].first > 20 * 60_000L
                        if (gap) line.moveTo(px, py) else line.lineTo(px, py)
                        area.lineTo(px, py)
                    }
                }
                area.lineTo(x(points.last().first), size.height)
                area.close()
                drawPath(area, color.copy(alpha = 0.12f))
                drawPath(line, color, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}

private fun metricValue(r: SensorReadings, metric: HistoryMetric, unit: TemperatureUnit): Float? = when (metric) {
    HistoryMetric.TEMPERATURE -> r.temperature?.let(unit::fromCelsius)
    HistoryMetric.HUMIDITY -> r.humidity
    HistoryMetric.LIGHT -> r.luminosity
}

/** [value] ya está en la unidad de visualización. */
private fun formatMetric(value: Float, metric: HistoryMetric, unit: TemperatureUnit): String = when (metric) {
    HistoryMetric.TEMPERATURE -> String.format(Locale.getDefault(), "%.1f %s", value, unit.symbol)
    else -> "${value.toInt()} %"
}

@Composable
private fun metricColor(metric: HistoryMetric): Color = when (metric) {
    HistoryMetric.TEMPERATURE -> AppColors.status.temperature
    HistoryMetric.HUMIDITY -> AppColors.status.humidity
    HistoryMetric.LIGHT -> AppColors.status.light
}

private fun metricIcon(metric: HistoryMetric): ImageVector = when (metric) {
    HistoryMetric.TEMPERATURE -> Icons.Filled.Thermostat
    HistoryMetric.HUMIDITY -> Icons.Filled.WaterDrop
    HistoryMetric.LIGHT -> Icons.Filled.WbSunny
}

/** CSV con separador ";" (abre bien en Excel en español). Sin datos personales: solo mediciones. */
internal fun buildCsv(readings: List<SensorReadings>, unit: TemperatureUnit): String = buildString {
    append("fecha_hora;temperatura_${if (unit == TemperatureUnit.CELSIUS) "c" else "f"};humedad_pct;luz_pct\n")
    readings.sortedBy { it.timestamp ?: 0L }.forEach { r ->
        append(r.timestamp?.let(::formatDateTime) ?: "")
        append(';')
        append(r.temperature?.let { String.format(Locale.ROOT, "%.1f", unit.fromCelsius(it)).replace('.', ',') } ?: "")
        append(';')
        append(r.humidity?.let { String.format(Locale.ROOT, "%.1f", it).replace('.', ',') } ?: "")
        append(';')
        append(r.luminosity?.let { String.format(Locale.ROOT, "%.1f", it).replace('.', ',') } ?: "")
        append('\n')
    }
}
