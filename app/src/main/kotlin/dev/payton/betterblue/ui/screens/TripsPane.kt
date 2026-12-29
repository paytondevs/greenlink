package dev.payton.betterblue.ui.screens

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Eco
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.payton.betterblue.bridge.EvTripSummaryDto
import dev.payton.betterblue.data.DistanceDisplayUnit
import dev.payton.betterblue.ui.BetterBlueUiState
import dev.payton.betterblue.ui.components.TooltipIconButton
import dev.payton.betterblue.ui.components.VerticalLazyListScrollbar
import dev.payton.betterblue.ui.components.VerticalScrollStateBar
import dev.payton.betterblue.ui.theme.GoogleSansRoundedFontFamily
import dev.payton.betterblue.ui.theme.tabular
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Slow, weighted Material 3 Emphasized non-linear container transform curve. */
@OptIn(ExperimentalSharedTransitionApi::class)
internal val TripContainerBoundsTransform = BoundsTransform { _, _ ->
    tween(durationMillis = 680, easing = CubicBezierEasing(0.16f, 0.0f, 0.04f, 1.0f))
}

/**
 * Dedicated EV Trip History list pane (full screen on phone, left pane on >=600dp).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun TripsListPane(
    state: BetterBlueUiState,
    includeSummaryHeader: Boolean,
    onFetchTrips: () -> Unit,
    onSelectTrip: (EvTripSummaryDto) -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier,
) {
    val vehicle = state.selectedVehicle
    val trips = state.selectedTrips
    val distUnit = state.preferences.distanceUnit

    // Auto-load trips on first visit to Trips tab if supported and empty
    LaunchedEffect(vehicle?.vin, state.supportsEvTrips) {
        if (vehicle != null && vehicle.hasElectricCapability && state.supportsEvTrips && trips.isEmpty() && !state.isLoadingTrips) {
            onFetchTrips()
        }
    }

    PullToRefreshBox(
        isRefreshing = state.isLoadingTrips,
        onRefresh = onFetchTrips,
        modifier = modifier.fillMaxSize().testTag("trips_list_pane"),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
            ) {
                Icon(Icons.Outlined.Route, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "EV Trip History",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                if (vehicle?.hasElectricCapability == true && state.supportsEvTrips) {
                    TooltipIconButton(
                        tooltip = "Refresh trips",
                        icon = Icons.Outlined.Refresh,
                        onClick = onFetchTrips,
                        enabled = !state.isLoadingTrips,
                    )
                }
            }

            when {
                vehicle == null -> {
                    EmptyTripsState(
                        title = "No vehicle selected",
                        subtitle = "Sign in and select an electric vehicle to view trip efficiency.",
                        showLoadButton = false,
                        isLoading = false,
                        onLoad = onFetchTrips,
                    )
                }
                !vehicle.hasElectricCapability || !state.supportsEvTrips -> {
                    EmptyTripsState(
                        title = "EV trips unavailable",
                        subtitle = "EV trip history is supported on compatible electric Hyundai, Kia, and Genesis accounts.",
                        showLoadButton = false,
                        isLoading = false,
                        onLoad = onFetchTrips,
                    )
                }
                trips.isEmpty() -> {
                    EmptyTripsState(
                        title = if (state.isLoadingTrips) "Loading recent trips…" else "No trips recorded yet",
                        subtitle = "Swipe down or tap Load Trips to pull your recent EV driving efficiency and energy breakdown.",
                        showLoadButton = !state.isLoadingTrips,
                        isLoading = state.isLoadingTrips,
                        onLoad = onFetchTrips,
                    )
                }
                else -> {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(start = 16.dp, end = 22.dp, top = 8.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            if (includeSummaryHeader) {
                                item(key = "trips_summary_header") {
                                    TripsAggregateCard(trips = trips, distanceUnit = distUnit)
                                }
                            }
                            items(trips, key = { it.id }) { trip ->
                                EvTripCard(
                                    trip = trip,
                                    distanceUnit = distUnit,
                                    onClick = { onSelectTrip(trip) },
                                    sharedTransitionScope = sharedTransitionScope,
                                    animatedVisibilityScope = animatedVisibilityScope,
                                )
                            }
                        }
                        VerticalLazyListScrollbar(
                            listState = listState,
                            modifier = Modifier.align(Alignment.CenterEnd),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Right pane on >=600dp for Trips tab: Aggregate Efficiency & Energy Breakdown Summary.
 */
@Composable
fun TripsSummaryPane(
    state: BetterBlueUiState,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val trips = state.selectedTrips
    val distUnit = state.preferences.distanceUnit

    Box(modifier = modifier.fillMaxSize().testTag("trips_summary_pane")) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(start = 16.dp, end = 22.dp, top = 16.dp, bottom = 24.dp),
        ) {
            Text("Efficiency Summary", style = MaterialTheme.typography.titleLarge)
            if (trips.isEmpty()) {
                Text(
                    text = "Load trips on the left to inspect average efficiency, total distance, and energy usage breakdown.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                TripsAggregateCard(trips = trips, distanceUnit = distUnit)
            }
        }
        VerticalScrollStateBar(
            scrollState = scrollState,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

/**
 * Fullscreen EV Trip Detail view that expands directly out of the tapped [EvTripCard]
 * via Material 3 Shared Bounds Container Transform and supports interactive Predictive Back.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun TripDetailFullscreenScreen(
    trip: EvTripSummaryDto,
    allTrips: List<EvTripSummaryDto>,
    distanceUnit: DistanceDisplayUnit,
    vehicleName: String?,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dayFmt = remember { SimpleDateFormat("EEEE, MMM d", Locale.US) }
    val timeFmt = remember { SimpleDateFormat("h:mm a", Locale.US) }
    val scrollState = rememberScrollState()

    val startMs = trip.startDateMs
    val endMs = startMs + trip.durationSeconds * 1000L
    val distValue = distanceUnit.convert(trip.distance.length, trip.distance.units)
    val kwhUsed = trip.totalEnergyUsed / 1000.0
    val regenKwh = trip.regenEnergy / 1000.0
    val netKwh = ((trip.totalEnergyUsed - trip.regenEnergy).coerceAtLeast(0)) / 1000.0
    val efficiencyVal = if (kwhUsed > 0.05) distValue / kwhUsed else null
    val efficiencyText = efficiencyVal?.let { "${"%.1f".format(it)} ${distanceUnit.abbreviation}/kWh" } ?: "—"
    val whPerUnit = if (distValue > 0.05 && trip.totalEnergyUsed > 0) {
        "${(trip.totalEnergyUsed / distValue).roundToInt()} Wh/${distanceUnit.abbreviation}"
    } else {
        "—"
    }
    val regenSharePct = if (trip.totalEnergyUsed > 0) {
        ((trip.regenEnergy.toDouble() / trip.totalEnergyUsed.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
    } else {
        0
    }

    val speedUnit = if (distanceUnit == DistanceDisplayUnit.MILES) "mph" else "km/h"
    val avgSpeedText = if (trip.avgSpeed > 0.05) {
        "${distanceUnit.convert(trip.avgSpeed, trip.distance.units).roundToInt()} $speedUnit"
    } else {
        "—"
    }
    val maxSpeedText = if (trip.maxSpeed > 0.05) {
        "${distanceUnit.convert(trip.maxSpeed, trip.distance.units).roundToInt()} $speedUnit"
    } else {
        "—"
    }
    val odoText = if (trip.odometer.length > 0.05) {
        distanceUnit.format(trip.odometer.length, trip.odometer.units)
    } else {
        "—"
    }
    val durationLabel = formatTripDuration(trip.durationSeconds)

    // Compare against the user's recent trips average
    val avgComparisonBadge = remember(trip.id, allTrips, distanceUnit) {
        if (efficiencyVal == null || allTrips.size < 2) return@remember null
        val totalD = allTrips.sumOf { distanceUnit.convert(it.distance.length, it.distance.units) }
        val totalK = allTrips.sumOf { it.totalEnergyUsed } / 1000.0
        if (totalK <= 0.05) return@remember null
        val fleetAvg = totalD / totalK
        val delta = efficiencyVal - fleetAvg
        when {
            abs(delta) < 0.05 -> "On par with average"
            delta > 0 -> "+${"%.1f".format(delta)} vs recent avg"
            else -> "${"%.1f".format(delta)} vs recent avg"
        }
    }

    val totalParts = (trip.drivetrainEnergy + trip.climateEnergy + trip.batteryCareEnergy + trip.accessoriesEnergy)
        .coerceAtLeast(1)

    with(sharedTransitionScope) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = modifier
                .fillMaxSize()
                .sharedBounds(
                    sharedContentState = rememberSharedContentState(key = "trip_container_${trip.id}"),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = TripContainerBoundsTransform,
                    resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                    clipInOverlayDuringTransition = OverlayClip(MaterialTheme.shapes.large),
                )
                .testTag("trip_detail_fullscreen"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                // Fullscreen top app bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                ) {
                    TooltipIconButton(
                        tooltip = "Back to trips",
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        onClick = onBack,
                        modifier = Modifier.testTag("trip_detail_back_btn"),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = dayFmt.format(Date(startMs)),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val timeWindow = "${timeFmt.format(Date(startMs))} – ${timeFmt.format(Date(endMs))}"
                        val sub = listOfNotNull(timeWindow, vehicleName).joinToString(" · ")
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Box(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier
                            .widthIn(max = 820.dp)
                            .fillMaxWidth()
                            .verticalScroll(scrollState)
                            .padding(start = 16.dp, end = 22.dp, top = 8.dp, bottom = 28.dp),
                    ) {
                        // 1. Hero Efficiency Card
                        Card(
                            shape = MaterialTheme.shapes.extraLarge,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(20.dp),
                            ) {
                                Text(
                                    text = "Trip Efficiency",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = efficiencyText,
                                        style = MaterialTheme.typography.displaySmall
                                            .tabular()
                                            .copy(
                                                fontFamily = GoogleSansRoundedFontFamily,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .sharedElement(
                                                sharedContentState = rememberSharedContentState(key = "trip_efficiency_${trip.id}"),
                                                animatedVisibilityScope = animatedVisibilityScope,
                                                boundsTransform = TripContainerBoundsTransform,
                                            )
                                            .testTag("trip_detail_efficiency"),
                                    )
                                    if (avgComparisonBadge != null) {
                                        Surface(
                                            shape = MaterialTheme.shapes.medium,
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                        ) {
                                            Text(
                                                text = avgComparisonBadge,
                                                style = MaterialTheme.typography.labelMedium.tabular(),
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "Consumption rate: $whPerUnit",
                                    style = MaterialTheme.typography.bodyMedium.tabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        // 2. Key Driving Telemetry 2x2 Grid
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            TripMetricTile(
                                icon = Icons.Outlined.Straighten,
                                label = "Distance",
                                value = "${"%.1f".format(distValue)} ${distanceUnit.abbreviation}",
                                modifier = Modifier.weight(1f),
                            )
                            TripMetricTile(
                                icon = Icons.Outlined.Schedule,
                                label = "Duration",
                                value = durationLabel,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            TripMetricTile(
                                icon = Icons.Outlined.Speed,
                                label = "Avg Speed",
                                value = avgSpeedText,
                                modifier = Modifier.weight(1f).testTag("trip_detail_avg_speed"),
                            )
                            TripMetricTile(
                                icon = Icons.Outlined.Speed,
                                label = "Top Speed",
                                value = maxSpeedText,
                                modifier = Modifier.weight(1f).testTag("trip_detail_max_speed"),
                            )
                        }

                        // 3. Energy & Regeneration Summary Card
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(16.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Outlined.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Energy & Regeneration", style = MaterialTheme.typography.titleMedium)
                                }
                                TripKeyValueRow("Total Energy Used", "${"%.2f".format(kwhUsed)} kWh")
                                TripKeyValueRow(
                                    label = "Regenerated Energy",
                                    value = "+${"%.2f".format(regenKwh)} kWh ($regenSharePct%)",
                                    valueColor = MaterialTheme.colorScheme.secondary,
                                    leadingIcon = Icons.Outlined.Eco,
                                )
                                TripKeyValueRow("Net Battery Draw", "${"%.2f".format(netKwh)} kWh")
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                TripKeyValueRow("Odometer at End", odoText)
                            }
                        }

                        // 4. Detailed 4-Subsystem Energy Breakdown Card
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                            modifier = Modifier.fillMaxWidth().testTag("trip_detail_breakdown"),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(16.dp),
                            ) {
                                Text("Energy Breakdown", style = MaterialTheme.typography.titleMedium)
                                EnergyBreakdownBar(
                                    drivetrain = trip.drivetrainEnergy,
                                    climate = trip.climateEnergy,
                                    batteryCare = trip.batteryCareEnergy,
                                    accessories = trip.accessoriesEnergy,
                                    total = totalParts,
                                    barHeight = 14.dp,
                                    modifier = Modifier.sharedBounds(
                                        sharedContentState = rememberSharedContentState(key = "trip_energy_bar_${trip.id}"),
                                        animatedVisibilityScope = animatedVisibilityScope,
                                        boundsTransform = TripContainerBoundsTransform,
                                    ),
                                )

                                EnergyBreakdownDetailRow(
                                    label = "Drivetrain",
                                    energyWh = trip.drivetrainEnergy,
                                    totalWh = totalParts,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                EnergyBreakdownDetailRow(
                                    label = "Climate Control",
                                    energyWh = trip.climateEnergy,
                                    totalWh = totalParts,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                                EnergyBreakdownDetailRow(
                                    label = "Battery Care",
                                    energyWh = trip.batteryCareEnergy,
                                    totalWh = totalParts,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                                EnergyBreakdownDetailRow(
                                    label = "Electronics & Accessories",
                                    energyWh = trip.accessoriesEnergy,
                                    totalWh = totalParts,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                    }

                    VerticalScrollStateBar(
                        scrollState = scrollState,
                        modifier = Modifier.align(Alignment.CenterEnd),
                    )
                }
            }
        }
    }
}

@Composable
private fun TripMetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = modifier,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.tabular().copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TripKeyValueRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    leadingIcon: ImageVector? = null,
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = valueColor,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.tabular().copy(fontWeight = FontWeight.Medium),
            color = valueColor,
        )
    }
}

@Composable
private fun EnergyBreakdownDetailRow(
    label: String,
    energyWh: Int,
    totalWh: Int,
    color: Color,
) {
    val share = (energyWh.toFloat() / totalWh.toFloat()).coerceIn(0f, 1f)
    val sharePct = (share * 100f).roundToInt()
    val energyText = if (energyWh >= 100) {
        "${"%.2f".format(energyWh / 1000.0)} kWh"
    } else {
        "$energyWh Wh"
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(color))
                Text(label, style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                text = "$energyText · $sharePct%",
                style = MaterialTheme.typography.bodyMedium.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            if (share > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(share)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(color),
                )
            }
        }
    }
}

@Composable
private fun TripsAggregateCard(
    trips: List<EvTripSummaryDto>,
    distanceUnit: DistanceDisplayUnit,
) {
    val totalDist = trips.sumOf { distanceUnit.convert(it.distance.length, it.distance.units) }
    val totalKwh = trips.sumOf { it.totalEnergyUsed } / 1000.0
    val totalRegenKwh = trips.sumOf { it.regenEnergy } / 1000.0
    val avgEff = if (totalKwh > 0.05) "${"%.1f".format(totalDist / totalKwh)} ${distanceUnit.abbreviation}/kWh" else "—"

    val drive = trips.sumOf { it.drivetrainEnergy }
    val clim = trips.sumOf { it.climateEnergy }
    val batt = trips.sumOf { it.batteryCareEnergy }
    val acc = trips.sumOf { it.accessoriesEnergy }
    val totalParts = (drive + clim + batt + acc).coerceAtLeast(1)

    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    Text(
                        text = avgEff,
                        style = MaterialTheme.typography.headlineSmall.tabular().copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "${trips.size} recent trips",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${"%.1f".format(totalDist)} ${distanceUnit.abbreviation}",
                        style = MaterialTheme.typography.titleMedium.tabular(),
                    )
                    Text(
                        text = "${"%.1f".format(totalKwh)} kWh · +${"%.1f".format(totalRegenKwh)} regen",
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            EnergyBreakdownBar(
                drivetrain = drive,
                climate = clim,
                batteryCare = batt,
                accessories = acc,
                total = totalParts,
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                LegendDot("Drive", MaterialTheme.colorScheme.primary)
                LegendDot("Climate", MaterialTheme.colorScheme.secondary)
                LegendDot("Battery", MaterialTheme.colorScheme.tertiary)
                LegendDot("Elec.", MaterialTheme.colorScheme.outline)
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun EvTripCard(
    trip: EvTripSummaryDto,
    distanceUnit: DistanceDisplayUnit,
    onClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    val dateFmt = remember { SimpleDateFormat("MMM d, HH:mm", Locale.US) }
    val distValue = distanceUnit.convert(trip.distance.length, trip.distance.units)
    val kwhUsed = trip.totalEnergyUsed / 1000.0
    val efficiency = if (kwhUsed > 0.05) {
        "${"%.1f".format(distValue / kwhUsed)} ${distanceUnit.abbreviation}/kWh"
    } else {
        "—"
    }
    val durationLabel = formatTripDuration(trip.durationSeconds)

    val containerModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = "trip_container_${trip.id}"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = TripContainerBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                clipInOverlayDuringTransition = OverlayClip(MaterialTheme.shapes.large),
            )
        }
    } else {
        Modifier
    }

    val efficiencyModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedElement(
                sharedContentState = rememberSharedContentState(key = "trip_efficiency_${trip.id}"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = TripContainerBoundsTransform,
            )
        }
    } else {
        Modifier
    }

    val barModifier = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = "trip_energy_bar_${trip.id}"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = TripContainerBoundsTransform,
            )
        }
    } else {
        Modifier
    }

    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = containerModifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .pointerHoverIcon(PointerIcon.Hand)
            .testTag("trip_card_${trip.id}"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "${dateFmt.format(Date(trip.startDateMs))} · $durationLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = efficiency,
                        style = MaterialTheme.typography.titleMedium.tabular().copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = efficiencyModifier,
                    )
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Text(
                text = "${distanceUnit.format(trip.distance.length, trip.distance.units)} · " +
                    "${"%.2f".format(kwhUsed)} kWh used · +${"%.2f".format(trip.regenEnergy / 1000.0)} kWh regen",
                style = MaterialTheme.typography.bodySmall.tabular(),
            )
            val totalParts = (trip.drivetrainEnergy + trip.climateEnergy + trip.batteryCareEnergy + trip.accessoriesEnergy)
                .coerceAtLeast(1)
            EnergyBreakdownBar(
                drivetrain = trip.drivetrainEnergy,
                climate = trip.climateEnergy,
                batteryCare = trip.batteryCareEnergy,
                accessories = trip.accessoriesEnergy,
                total = totalParts,
                modifier = barModifier,
            )
        }
    }
}

@Composable
private fun EnergyBreakdownBar(
    drivetrain: Int,
    climate: Int,
    batteryCare: Int,
    accessories: Int,
    total: Int,
    barHeight: Dp = 8.dp,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .clip(MaterialTheme.shapes.extraSmall),
    ) {
        TripEnergySegment(drivetrain.toFloat() / total, MaterialTheme.colorScheme.primary)
        TripEnergySegment(climate.toFloat() / total, MaterialTheme.colorScheme.secondary)
        TripEnergySegment(batteryCare.toFloat() / total, MaterialTheme.colorScheme.tertiary)
        TripEnergySegment(accessories.toFloat() / total, MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun RowScope.TripEnergySegment(weight: Float, color: Color) {
    if (weight > 0.01f) {
        Box(
            modifier = Modifier
                .weight(weight)
                .fillMaxHeight()
                .background(color),
        )
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptyTripsState(
    title: String,
    subtitle: String,
    showLoadButton: Boolean,
    isLoading: Boolean,
    onLoad: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize().padding(24.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (isLoading) {
                CircularProgressIndicator()
            }
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (showLoadButton) {
                Button(
                    onClick = onLoad,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minHeight = 48.dp)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .testTag("load_trips_btn"),
                ) {
                    Text("Load Trips", maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

private fun formatTripDuration(durationSeconds: Long): String {
    val totalMins = (durationSeconds / 60L).coerceAtLeast(1L)
    val hours = totalMins / 60L
    val mins = totalMins % 60L
    return when {
        hours > 0L && mins > 0L -> "${hours}h ${mins}m"
        hours > 0L -> "${hours}h"
        else -> "${mins}m"
    }
}
