
package cl.smartsense.smartsenseiot.feature.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import cl.smartsense.smartsenseiot.core.designsystem.theme.AppColors
import cl.smartsense.smartsenseiot.domain.model.SensorReadings
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    onBackClick: () -> Unit,
    iotViewModel: IoTViewModel = viewModel()
) {
    var selectedPeriod by remember { mutableStateOf("Hoy") }

    val historyReadings by
    iotViewModel.historyReadings.collectAsState()
    val historyLoading by
    iotViewModel.historyLoading.collectAsState()
    val historyError by
    iotViewModel.historyError.collectAsState()

    val periodDays = when (selectedPeriod) {
        "Hoy" -> 1
        "7 días" -> 7
        else -> 30
    }

    LaunchedEffect(selectedPeriod) {
        iotViewModel.loadMeasurementHistory(periodDays)
    }

    val temperatures = historyReadings.mapNotNull { it.temperature }
    val minimum = temperatures.minOrNull()
    val maximum = temperatures.maxOrNull()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBackClick) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Volver",
                    tint = AppColors.TextPrimary
                )
            }

            Text(
                text = "SmartSense",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary
            )
        }

        Column {
            Text(
                text = "Historial de datos",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary
            )

            Text(
                text = "Consulta las mediciones del dispositivo",
                style = MaterialTheme.typography.bodyMedium,
                color = AppColors.TextSecondary
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("Hoy", "7 días", "30 días").forEach { period ->
                Button(
                    onClick = { selectedPeriod = period },
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selectedPeriod == period) {
                            AppColors.Primary
                        } else {
                            AppColors.Surface
                        },
                        contentColor = if (selectedPeriod == period) {
                            AppColors.Background
                        } else {
                            AppColors.TextPrimary
                        }
                    )
                ) {
                    Text(
                        text = period,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = AppColors.Surface
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Temperatura",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = AppColors.TextPrimary
                )

                Text(
                    text = "Período: $selectedPeriod",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppColors.TextSecondary
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .background(
                            AppColors.Background,
                            RoundedCornerShape(12.dp)
                        )
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        historyLoading -> {
                            CircularProgressIndicator(
                                color = AppColors.Primary
                            )
                        }

                        historyError != null -> {
                            Text(
                                text = historyError
                                    ?: "Error al cargar el historial",
                                color = AppColors.TextSecondary
                            )
                        }

                        temperatures.isEmpty() -> {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector =
                                        Icons.AutoMirrored.Filled.ShowChart,
                                    contentDescription = null,
                                    modifier = Modifier.size(38.dp),
                                    tint = AppColors.Primary
                                )
                                Text(
                                    text = "Sin datos para graficar",
                                    color = AppColors.TextSecondary
                                )
                            }
                        }

                        else -> {
                            TemperatureChart(
                                readings = historyReadings
                            )
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HistoryStatistic(
                title = "Mínima",
                value = minimum?.let {
                    String.format(Locale.getDefault(), "%.1f °C", it)
                } ?: "-- °C",
                modifier = Modifier.weight(1f)
            )

            HistoryStatistic(
                title = "Máxima",
                value = maximum?.let {
                    String.format(Locale.getDefault(), "%.1f °C", it)
                } ?: "-- °C",
                modifier = Modifier.weight(1f)
            )
        }

        Text(
            text = "Registros recientes",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = AppColors.TextPrimary
        )

        when {
            historyLoading -> {
                Text(
                    text = "Cargando mediciones...",
                    color = AppColors.TextSecondary
                )
            }

            historyError != null -> {
                Text(
                    text = historyError ?: "No se pudo cargar el historial.",
                    color = AppColors.TextSecondary
                )
            }

            historyReadings.isEmpty() -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = AppColors.Surface
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "No hay registros disponibles",
                            fontWeight = FontWeight.SemiBold,
                            color = AppColors.TextPrimary
                        )
                        Text(
                            text = "Las mediciones aparecerán aquí cuando " +
                                    "el dispositivo guarde datos en Firebase.",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppColors.TextSecondary
                        )
                    }
                }
            }

            else -> {
                historyReadings
                    .sortedByDescending { it.timestamp ?: 0L }
                    .take(20)
                    .forEach { reading ->
                        HistoryReadingCard(reading)
                    }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun TemperatureChart(
    readings: List<SensorReadings>
) {
    val points = readings.mapNotNull { reading ->
        reading.temperature?.let { temperature ->
            temperature
        }
    }

    if (points.isEmpty()) return

    val minimum = points.minOrNull() ?: return
    val maximum = points.maxOrNull() ?: return
    val range = (maximum - minimum).coerceAtLeast(1f)

    Canvas(modifier = Modifier.fillMaxSize()) {
        val horizontalPadding = 8.dp.toPx()
        val verticalPadding = 12.dp.toPx()

        val chartWidth = size.width - horizontalPadding * 2
        val chartHeight = size.height - verticalPadding * 2

        if (points.size == 1) {
            val y = verticalPadding +
                    chartHeight * (1f - (points[0] - minimum) / range)

            drawCircle(
                color = AppColors.Primary,
                radius = 5.dp.toPx(),
                center = androidx.compose.ui.geometry.Offset(
                    size.width / 2,
                    y
                )
            )
            return@Canvas
        }

        val path = Path()

        points.forEachIndexed { index, value ->
            val x = horizontalPadding +
                    chartWidth * index / (points.size - 1).toFloat()

            val y = verticalPadding +
                    chartHeight * (1f - (value - minimum) / range)

            if (index == 0) {
                path.moveTo(x, y)
            } else {
                path.lineTo(x, y)
            }
        }

        drawPath(
            path = path,
            color = AppColors.Primary,
            style = Stroke(
                width = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
        )
    }
}

@Composable
private fun HistoryReadingCard(
    reading: SensorReadings
) {
    val dateText = reading.timestamp?.let { timestamp ->
        SimpleDateFormat(
            "dd/MM/yyyy HH:mm:ss",
            Locale.getDefault()
        ).format(Date(timestamp))
    } ?: "Fecha desconocida"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = AppColors.Surface
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = dateText,
                fontWeight = FontWeight.SemiBold,
                color = AppColors.TextPrimary
            )

            Text(
                text = "Temperatura: ${
                    reading.temperature?.let {
                        String.format(Locale.getDefault(), "%.1f °C", it)
                    } ?: "--"
                }",
                color = AppColors.TextSecondary
            )

            Text(
                text = "Humedad: ${
                    reading.humidity?.let {
                        String.format(Locale.getDefault(), "%.1f %%", it)
                    } ?: "--"
                }",
                color = AppColors.TextSecondary
            )

            Text(
                text = "Luminosidad: ${
                    reading.luminosity?.let {
                        String.format(Locale.getDefault(), "%.1f", it)
                    } ?: "--"
                }",
                color = AppColors.TextSecondary
            )
        }
    }
}

@Composable
private fun HistoryStatistic(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = AppColors.Surface
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                color = AppColors.TextSecondary
            )

            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = AppColors.TextPrimary
            )
        }
    }
}
