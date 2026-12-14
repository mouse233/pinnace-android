package app.pinnace.android.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pinnace.android.AppContainer
import app.pinnace.android.R
import app.pinnace.android.data.DailyDataUsage
import app.pinnace.android.data.HostDataUsage
import app.pinnace.android.data.formatDataUsage
import app.pinnace.android.data.formatDataUsageAxis
import app.pinnace.android.data.summarizeDataUsage
import app.pinnace.android.ui.components.ExpressiveGroupCard
import app.pinnace.android.ui.components.SectionFooter
import app.pinnace.android.ui.components.SectionHeader
import app.pinnace.android.ui.components.TonalCircleIcon
import app.pinnace.android.ui.theme.TrafficColors
import app.pinnace.android.ui.theme.pinnacePageBackground
import app.pinnace.android.ui.theme.pinnaceTopAppBarColors
import app.pinnace.android.ui.theme.pinnaceTrafficColors
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberAxisGuidelineComponent
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberAxisLabelComponent
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberBottom
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberStart
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.stacked
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.common.ProvideVicoTheme
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.fill
import com.patrykandpatrick.vico.compose.m3.common.rememberM3VicoTheme
import com.patrykandpatrick.vico.core.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.core.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.core.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.core.cartesian.data.CartesianLayerRangeProvider
import com.patrykandpatrick.vico.core.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.core.cartesian.data.columnSeries
import com.patrykandpatrick.vico.core.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.core.cartesian.layer.ColumnCartesianLayer.MergeMode
import com.patrykandpatrick.vico.core.cartesian.marker.CartesianMarkerController
import com.patrykandpatrick.vico.core.common.shape.CorneredShape
import com.patrykandpatrick.vico.core.common.shape.Shape
import java.time.LocalDate
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DataUsageScreen(
    container: AppContainer,
    onBack: () -> Unit,
) {
    val entries by container.dataUsage.entries.collectAsStateWithLifecycle(emptyList())
    val hosts by container.hosts.hosts.collectAsStateWithLifecycle(emptyList())
    val hostNames = remember(hosts) { hosts.associate { it.id to it.displayName } }
    val today = LocalDate.now()
    val summary = remember(entries, hostNames, today) {
        entries.summarizeDataUsage(today, currentHostNames = hostNames)
    }
    var confirmingClear by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val trafficColors = pinnaceTrafficColors()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = pinnacePageBackground(),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.data_usage_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.symbol_arrow_back),
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                colors = pinnaceTopAppBarColors(),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = insets.calculateTopPadding())
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionHeader(stringResource(R.string.data_usage_last_7_days))
                ExpressiveGroupCard {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.data_usage_total),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = formatDataUsage(summary.totalBytes),
                            style = MaterialTheme.typography.headlineMedium,
                        )
                    }
                    DataUsageChart(days = summary.days, colors = trafficColors)
                    DataUsageLegend(colors = trafficColors)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    UsageStatTile(
                        label = stringResource(R.string.data_usage_unmetered),
                        value = formatDataUsage(summary.unmeteredBytes),
                        containerColor = trafficColors.unmeteredContainer,
                        contentColor = trafficColors.onUnmeteredContainer,
                        accentColor = trafficColors.unmetered,
                        modifier = Modifier.weight(1f),
                    )
                    UsageStatTile(
                        label = stringResource(R.string.data_usage_metered),
                        value = formatDataUsage(summary.meteredBytes),
                        containerColor = trafficColors.meteredContainer,
                        contentColor = trafficColors.onMeteredContainer,
                        accentColor = trafficColors.metered,
                        modifier = Modifier.weight(1f),
                    )
                }

                SectionFooter {
                    Text(stringResource(R.string.data_usage_metered_footer))
                    if (summary.isEmpty) {
                        Text(stringResource(R.string.data_usage_empty))
                    }
                }
            }

            if (summary.hosts.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionHeader(stringResource(R.string.data_usage_by_mac))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        summary.hosts.forEach { host ->
                            HostUsageCard(host = host, colors = trafficColors)
                        }
                    }
                }
            }

            FilledTonalButton(
                onClick = { confirmingClear = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.symbol_delete_sweep),
                    contentDescription = null,
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.data_usage_clear))
            }

            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }

    if (confirmingClear) {
        AlertDialog(
            onDismissRequest = { confirmingClear = false },
            title = { Text(stringResource(R.string.data_usage_clear_title)) },
            text = { Text(stringResource(R.string.data_usage_clear_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmingClear = false
                        scope.launch { container.dataUsageRecorder.clearUsage() }
                    },
                ) {
                    Text(
                        text = stringResource(R.string.data_usage_clear_confirm),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmingClear = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun UsageStatTile(
    label: String,
    value: String,
    containerColor: Color,
    contentColor: Color,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = containerColor,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(accentColor, CircleShape),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor.copy(alpha = 0.85f),
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                color = contentColor,
            )
        }
    }
}

@Composable
private fun HostUsageCard(
    host: HostDataUsage,
    colors: TrafficColors,
    modifier: Modifier = Modifier,
) {
    ExpressiveGroupCard(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TonalCircleIcon(R.drawable.symbol_computer)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = host.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(
                        R.string.data_usage_host_detail,
                        formatDataUsage(host.unmeteredBytes),
                        formatDataUsage(host.meteredBytes),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = formatDataUsage(host.totalBytes),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        UsageShareBar(
            unmeteredBytes = host.unmeteredBytes,
            meteredBytes = host.meteredBytes,
            colors = colors,
        )
    }
}

/** Small stacked share bar under each host, using the same two series colors as the chart. */
@Composable
private fun UsageShareBar(
    unmeteredBytes: Long,
    meteredBytes: Long,
    colors: TrafficColors,
    modifier: Modifier = Modifier,
) {
    if (unmeteredBytes <= 0L && meteredBytes <= 0L) return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        if (unmeteredBytes > 0L) {
            Box(
                modifier = Modifier
                    .weight(unmeteredBytes.toFloat())
                    .fillMaxHeight()
                    .background(colors.unmetered),
            )
        }
        if (meteredBytes > 0L) {
            Box(
                modifier = Modifier
                    .weight(meteredBytes.toFloat())
                    .fillMaxHeight()
                    .background(colors.metered),
            )
        }
    }
}

@Composable
private fun DataUsageChart(
    days: List<DailyDataUsage>,
    colors: TrafficColors,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val unmeteredColor = colors.unmetered
    val meteredColor = colors.metered
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val guidelineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    val modelProducer = remember { CartesianChartModelProducer() }

    LaunchedEffect(days) {
        if (days.isEmpty()) return@LaunchedEffect
        modelProducer.runTransaction {
            columnSeries {
                series(days.map { it.unmeteredBytes.toDouble() })
                series(days.map { it.meteredBytes.toDouble() })
            }
        }
    }

    val dayLabels = remember(days, locale) {
        days.map { day ->
            day.date.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, locale)
        }
    }
    val xFormatter = remember(dayLabels) {
        CartesianValueFormatter { _, value, _ ->
            dayLabels.getOrNull(value.toInt()) ?: " "
        }
    }
    val yFormatter = remember(locale) {
        CartesianValueFormatter { _, value, _ -> formatDataUsageAxis(value, locale) }
    }
    val maxBytes = days.maxOfOrNull { it.totalBytes } ?: 0L
    val rangeProvider = remember(maxBytes) {
        if (maxBytes == 0L) {
            // An empty chart still needs a readable axis instead of Vico's one-byte fallback.
            CartesianLayerRangeProvider.fixed(minY = 0.0, maxY = 1_000_000.0)
        } else {
            CartesianLayerRangeProvider.auto()
        }
    }
    val vicoTheme = rememberM3VicoTheme(
        columnCartesianLayerColors = listOf(unmeteredColor, meteredColor),
        lineColor = guidelineColor,
        textColor = labelColor,
    )

    ProvideVicoTheme(vicoTheme) {
        CartesianChartHost(
            chart = rememberCartesianChart(
                rememberColumnCartesianLayer(
                    columnProvider = ColumnCartesianLayer.ColumnProvider.series(
                        rememberLineComponent(
                            fill = fill(unmeteredColor),
                            thickness = 20.dp,
                            shape = CorneredShape.rounded(allDp = 3f),
                        ),
                        rememberLineComponent(
                            fill = fill(meteredColor),
                            thickness = 20.dp,
                            shape = CorneredShape.rounded(allDp = 3f),
                        ),
                    ),
                    columnCollectionSpacing = 10.dp,
                    mergeMode = { MergeMode.stacked() },
                    rangeProvider = rangeProvider,
                ),
                startAxis = VerticalAxis.rememberStart(
                    line = null,
                    tick = null,
                    label = rememberAxisLabelComponent(
                        color = labelColor,
                        textSize = MaterialTheme.typography.labelSmall.fontSize,
                    ),
                    valueFormatter = yFormatter,
                    guideline = rememberAxisGuidelineComponent(
                        fill = fill(guidelineColor),
                        thickness = 1.dp,
                        shape = Shape.Rectangle,
                    ),
                    itemPlacer = remember { VerticalAxis.ItemPlacer.count(count = { 4 }) },
                ),
                bottomAxis = HorizontalAxis.rememberBottom(
                    line = null,
                    tick = null,
                    guideline = null,
                    label = rememberAxisLabelComponent(
                        color = labelColor,
                        textSize = MaterialTheme.typography.labelSmall.fontSize,
                    ),
                    valueFormatter = xFormatter,
                    itemPlacer = remember { HorizontalAxis.ItemPlacer.aligned() },
                ),
                markerController = CartesianMarkerController { _, _ -> false },
            ),
            modelProducer = modelProducer,
            scrollState = rememberVicoScrollState(scrollEnabled = false),
            modifier = modifier
                .fillMaxWidth()
                .height(200.dp),
        )
    }
}

@Composable
private fun DataUsageLegend(colors: TrafficColors) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LegendItem(
            color = colors.unmetered,
            text = stringResource(R.string.data_usage_unmetered),
        )
        LegendItem(
            color = colors.metered,
            text = stringResource(R.string.data_usage_metered),
        )
    }
}

@Composable
private fun LegendItem(color: Color, text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
