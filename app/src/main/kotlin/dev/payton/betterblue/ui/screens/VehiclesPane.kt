package dev.payton.betterblue.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.ElectricCar
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.payton.betterblue.bridge.VehicleCommandDto
import dev.payton.betterblue.bridge.VehicleDto
import dev.payton.betterblue.bridge.VehicleStatusDto
import dev.payton.betterblue.ui.BetterBlueUiState
import dev.payton.betterblue.ui.RecoveryAction
import dev.payton.betterblue.ui.components.HeroCarHeader
import dev.payton.betterblue.ui.components.HeroChargeBar
import dev.payton.betterblue.ui.components.TooltipIconButton
import dev.payton.betterblue.ui.components.VehicleLocationMapCard
import dev.payton.betterblue.ui.components.VerticalLazyListScrollbar
import dev.payton.betterblue.ui.theme.ExpressiveMotion
import dev.payton.betterblue.ui.theme.tabular
import kotlin.math.roundToInt

/**
 * 3rd-pane vehicle list sidebar for >=1360dp desktop displays.
 */
@Composable
fun VehicleSidebarPane(
    state: BetterBlueUiState,
    onSelectVehicle: (String) -> Unit,
    onRefreshVehicles: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    Column(modifier = modifier.fillMaxSize().testTag("vehicle_sidebar_pane")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
        ) {
            Text(
                text = "Garage",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            TooltipIconButton(
                tooltip = "Refresh garage",
                icon = Icons.Outlined.Refresh,
                onClick = onRefreshVehicles,
                enabled = !state.isLoadingVehicles,
            )
        }
        if (state.vehicles.isEmpty()) {
            if (state.isLoadingVehicles || state.isRestoringSession || state.isAuthenticating) {
                VehicleSidebarSkeleton(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                )
            } else {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(20.dp),
                ) {
                    Text(
                        text = "No vehicles found",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(state.vehicles, key = { it.vin }) { vehicle ->
                        val selected = state.selectedVehicle?.vin == vehicle.vin
                        val status = state.statusesByVin[vehicle.vin]
                        val pct = status?.evStatus?.evRange?.percentage ?: status?.gasRange?.percentage
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minHeight = 64.dp)
                                .clickable { onSelectVehicle(vehicle.vin) }
                                .pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(14.dp),
                            ) {
                                Icon(
                                    imageVector = if (vehicle.hasElectricCapability) {
                                        Icons.Outlined.ElectricCar
                                    } else {
                                        Icons.Outlined.DirectionsCar
                                    },
                                    contentDescription = null,
                                    tint = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = buildString {
                                            vehicle.modelYear?.let { append("$it ") }
                                            append(vehicle.model)
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = vehicle.vin.takeLast(6),
                                        style = MaterialTheme.typography.labelSmall.tabular(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (pct != null) {
                                    Text(
                                        text = "${pct.roundToInt()}%",
                                        style = MaterialTheme.typography.titleSmall.tabular(),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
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

/**
 * Primary Hero Cockpit Pane: frameless Hero Car Showcase at the very top, borderless
 * horizontal charge bar directly underneath, live modem stepper, and Quick Action tiles
 * (with safety confirmations for Lock, Unlock, Start Charge, and Stop Charge).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleCockpitPane(
    state: BetterBlueUiState,
    showVehicleSwitcherPill: Boolean,
    includeDetailsBelow: Boolean,
    onSelectVehicle: (String) -> Unit,
    onRefreshVehicles: () -> Unit = {},
    onRefreshStatus: (Boolean) -> Unit,
    onSendCommand: (VehicleCommandDto, String) -> Unit,
    onRequestCommandConfirmation: (PendingConfirmedAction) -> Unit,
    onOpenClimateSheet: () -> Unit,
    onOpenVehicleSheet: () -> Unit,
    onOpenChargingSheet: () -> Unit,
    onCycleTitleStyle: () -> Unit,
    onToggleChargeStatPriority: () -> Unit,
    onOpenInMaps: (Double, Double, String) -> Unit,
    onOpenSurroundView: () -> Unit,
    onRequestNewSurroundCapture: () -> Unit,
    onHideSurroundView: (String) -> Unit,
    onRecoveryAction: (RecoveryAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val vehicle = state.selectedVehicle
    val status = state.selectedStatus
    val scrollState = rememberScrollState()
    val isHydratingEmptyGarage = vehicle == null &&
        (state.isLoadingVehicles || state.isRestoringSession || state.isAuthenticating)

    PullToRefreshBox(
        isRefreshing = state.isRefreshingStatus,
        onRefresh = {
            if (vehicle != null) onRefreshStatus(true) else onRefreshVehicles()
        },
        modifier = modifier.fillMaxSize().testTag("vehicle_cockpit_pane"),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                if (vehicle == null) {
                    if (isHydratingEmptyGarage) {
                        VehicleCockpitSkeleton(includeDetailsBelow = includeDetailsBelow)
                    } else {
                        state.errorCard?.let { error ->
                            InlineErrorCard(error = error, onAction = onRecoveryAction)
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("No vehicles loaded", style = MaterialTheme.typography.titleMedium)
                                FilledTonalButton(
                                    onClick = onRefreshVehicles,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .pointerHoverIcon(PointerIcon.Hand),
                                ) {
                                    Text("Retry", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                } else {
                    // 1. Frameless Hero Car Showcase at the very top (tap car to open details/charging/photo sheet)
                    HeroCarHeader(
                        vehicle = vehicle,
                        vehicles = state.vehicles,
                        status = status,
                        customPhoto = state.selectedCustomCarPhoto,
                        titleStyle = state.preferences.vehicleTitleStyle,
                        showVehicleSwitcherPill = showVehicleSwitcherPill,
                        onSelectVehicle = onSelectVehicle,
                        onCycleTitleStyle = onCycleTitleStyle,
                        onOpenVehicleSheet = onOpenVehicleSheet,
                    )

                    // 2. Borderless Horizontal Charge Bar directly below the car
                    HeroChargeBar(
                        status = status,
                        distanceUnit = state.preferences.distanceUnit,
                        preferRangeOverPercent = state.preferences.preferRangeOverPercent,
                        onToggleStatPriority = onToggleChargeStatPriority,
                        onOpenChargingSheet = onOpenChargingSheet,
                    )

                    // Live modem progress stepper
                    state.commandStageLabel?.let { stage ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(14.dp),
                            ) {
                                Text(
                                    text = stage,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }

                    // Friendly error recovery card
                    state.errorCard?.let { error ->
                        InlineErrorCard(error = error, onAction = onRecoveryAction)
                    }

                    // 3. Quick-Action Tiles (Lock, Unlock, Start/Stop Charge all confirm first)
                    val climateRunning = status?.climateStatus?.airControlOn == true
                    val isCharging = status?.evStatus?.charging == true
                    val busy = state.activeCommandType != null

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        LockUnlockSlidingTiles(
                            lockStatus = status?.lockStatus,
                            activeCommandType = state.activeCommandType,
                            enabled = !busy,
                            onLockClick = { onRequestCommandConfirmation(PendingConfirmedAction.LOCK) },
                            onUnlockClick = { onRequestCommandConfirmation(PendingConfirmedAction.UNLOCK) },
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            QuickActionTile(
                                title = if (climateRunning) "Stop Climate" else "Climate",
                                subtitle = if (climateRunning) {
                                    "Running · ${
                                        state.preferences.temperatureUnit.format(
                                            status.climateStatus.temperature.value,
                                            status.climateStatus.temperature.units,
                                        )
                                    }"
                                } else {
                                    "Set temp & options"
                                },
                                icon = Icons.Outlined.AcUnit,
                                active = climateRunning,
                                isLoading = state.activeCommandType == "startClimate" || state.activeCommandType == "stopClimate",
                                enabled = !busy,
                                onClick = {
                                    if (climateRunning) {
                                        onSendCommand(VehicleCommandDto.stopClimate(), "Stop Climate")
                                    } else {
                                        onOpenClimateSheet()
                                    }
                                },
                                modifier = Modifier.weight(1f).testTag("action_climate"),
                            )

                            if (vehicle.hasElectricCapability) {
                                QuickActionTile(
                                    title = if (isCharging) "Stop Charge" else "Start Charge",
                                    subtitle = if (isCharging) {
                                        status.evStatus?.plugLabel ?: "Confirm to stop"
                                    } else {
                                        status?.evStatus?.plugLabel ?: "Confirm to start"
                                    },
                                    icon = Icons.Outlined.Bolt,
                                    active = isCharging,
                                    isLoading = state.activeCommandType == "startCharge" || state.activeCommandType == "stopCharge",
                                    enabled = !busy,
                                    onClick = {
                                        onRequestCommandConfirmation(
                                            if (isCharging) {
                                                PendingConfirmedAction.STOP_CHARGE
                                            } else {
                                                PendingConfirmedAction.START_CHARGE
                                            },
                                        )
                                    },
                                    modifier = Modifier.weight(1f).testTag("action_charge"),
                                )
                            }
                        }
                    }

                    if (includeDetailsBelow) {
                        VehicleDetailsCards(
                            state = state,
                            vehicle = vehicle,
                            status = status,
                            onOpenInMaps = onOpenInMaps,
                            onOpenSurroundView = onOpenSurroundView,
                            onRequestNewSurroundCapture = onRequestNewSurroundCapture,
                            onHideSurroundView = onHideSurroundView,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Side Details Pane for tablets / desktops / foldables:
 * Location Map (top), Health & Security, and optional 360° Surround View.
 */
@Composable
fun VehicleDetailsPane(
    state: BetterBlueUiState,
    onOpenInMaps: (Double, Double, String) -> Unit,
    onOpenSurroundView: () -> Unit,
    onRequestNewSurroundCapture: () -> Unit,
    onHideSurroundView: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val vehicle = state.selectedVehicle
    val status = state.selectedStatus
    val scrollState = rememberScrollState()

    Box(modifier = modifier.fillMaxSize().testTag("vehicle_details_pane")) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 16.dp),
        ) {
            Text(
                text = "Vehicle Details",
                style = MaterialTheme.typography.titleLarge,
            )
            if (vehicle != null) {
                VehicleDetailsCards(
                    state = state,
                    vehicle = vehicle,
                    status = status,
                    onOpenInMaps = onOpenInMaps,
                    onOpenSurroundView = onOpenSurroundView,
                    onRequestNewSurroundCapture = onRequestNewSurroundCapture,
                    onHideSurroundView = onHideSurroundView,
                )
            } else if (state.isLoadingVehicles || state.isRestoringSession || state.isAuthenticating) {
                VehicleDetailsSkeleton()
            } else {
                Text(
                    text = "Select a vehicle to view location, health, and 360° surround view.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun VehicleDetailsCards(
    state: BetterBlueUiState,
    vehicle: VehicleDto,
    status: VehicleStatusDto?,
    onOpenInMaps: (Double, Double, String) -> Unit,
    onOpenSurroundView: () -> Unit,
    onRequestNewSurroundCapture: () -> Unit,
    onHideSurroundView: (String) -> Unit,
) {
    // 1. Location Map Card (pure map, tap anywhere to open in Maps)
    if (status?.hasCoordinates == true) {
        VehicleLocationMapCard(
            latitude = status.location.latitude,
            longitude = status.location.longitude,
            address = state.selectedAddress,
            vehicleName = vehicle.model,
            onOpenInMaps = {
                onOpenInMaps(
                    status.location.latitude,
                    status.location.longitude,
                    vehicle.model,
                )
            },
        )
    }

    // 2. 360° Surround View Card (can be hidden per VIN if vehicle trim doesn't support it)
    if (state.showSurroundViewCard) {
        Card(
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            modifier = Modifier.fillMaxWidth().testTag("surround_view_card"),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(16.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.CameraAlt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "360° Surround View",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TooltipIconButton(
                        tooltip = "Hide 360° Surround View for this vehicle",
                        icon = Icons.Outlined.VisibilityOff,
                        onClick = { onHideSurroundView(vehicle.vin) },
                        modifier = Modifier.testTag("hide_surround_view_btn"),
                    )
                }
                val captures = state.selectedSurroundCaptures
                Text(
                    text = if (captures.isEmpty()) {
                        "View remote camera captures taken around your vehicle. Hide this card if your trim doesn't include 360° cameras."
                    } else {
                        "${captures.size} capture(s) ready to inspect."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onOpenSurroundView,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 48.dp)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .testTag("open_surround_view_btn"),
                    ) {
                        Text("Open Gallery", maxLines = 1, softWrap = false)
                    }
                    if (state.supportsSurroundViewCapture) {
                        FilledTonalButton(
                            onClick = onRequestNewSurroundCapture,
                            enabled = !state.isRequestingSurroundCapture,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Text("New Capture", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Paired Lock & Unlock quick-action tiles with a physically sliding blue indicator box
 * that glides smoothly between Lock and Unlock on both optimistic commands and live refreshes.
 */
@Composable
private fun LockUnlockSlidingTiles(
    lockStatus: String?,
    activeCommandType: String?,
    enabled: Boolean,
    onLockClick: () -> Unit,
    onUnlockClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isLocked = lockStatus.equals("locked", ignoreCase = true)
    val isUnlocked = lockStatus.equals("unlocked", ignoreCase = true)
    val hasKnownState = isLocked || isUnlocked

    val tileHeight = 84.dp
    val gap = 10.dp

    val indicatorAlpha by animateFloatAsState(
        targetValue = if (hasKnownState) 1f else 0f,
        animationSpec = ExpressiveMotion.defaultEffects(),
        label = "lock_indicator_alpha",
    )
    val lockContentColor by animateColorAsState(
        targetValue = if (isLocked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        animationSpec = ExpressiveMotion.defaultEffects(),
        label = "lock_content_color",
    )
    val unlockContentColor by animateColorAsState(
        targetValue = if (isUnlocked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        animationSpec = ExpressiveMotion.defaultEffects(),
        label = "unlock_content_color",
    )

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val tileWidth = ((maxWidth - gap) / 2f).coerceAtLeast(48.dp)
        // Material 3 Expressive springy, nonlinear spatial overshoot curve
        val indicatorOffsetX by animateDpAsState(
            targetValue = if (isUnlocked) tileWidth + gap else 0.dp,
            animationSpec = ExpressiveMotion.defaultSpatial(),
            label = "lock_indicator_offset",
        )

        // Base neutral tile surfaces
        Row(
            horizontalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.weight(1f).height(tileHeight),
            ) {}
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.weight(1f).height(tileHeight),
            ) {}
        }

        // Sliding blue active pill box
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier
                .offset(x = indicatorOffsetX)
                .width(tileWidth)
                .height(tileHeight)
                .alpha(indicatorAlpha),
        ) {}

        // Interactive foreground labels & icons
        Row(
            horizontalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier.fillMaxWidth(),
        ) {
            TileForeground(
                title = "Lock",
                subtitle = if (isLocked) "Doors locked" else "Tap to lock",
                icon = Icons.Outlined.Lock,
                contentColor = lockContentColor,
                isLoading = activeCommandType == "lock",
                enabled = enabled,
                onClick = onLockClick,
                modifier = Modifier
                    .weight(1f)
                    .height(tileHeight)
                    .testTag("action_lock"),
            )
            TileForeground(
                title = "Unlock",
                subtitle = if (isUnlocked) "Doors unlocked" else "Tap to unlock",
                icon = Icons.Outlined.LockOpen,
                contentColor = unlockContentColor,
                isLoading = activeCommandType == "unlock",
                enabled = enabled,
                onClick = onUnlockClick,
                modifier = Modifier
                    .weight(1f)
                    .height(tileHeight)
                    .testTag("action_unlock"),
            )
        }
    }
}

@Composable
private fun TileForeground(
    title: String,
    subtitle: String,
    icon: ImageVector,
    contentColor: Color,
    isLoading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "tile_press_scale",
    )

    Surface(
        shape = MaterialTheme.shapes.large,
        color = Color.Transparent,
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(MaterialTheme.shapes.large)
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = 84.dp)
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(),
                enabled = enabled,
                onClick = onClick,
            )
            .pointerHoverIcon(PointerIcon.Hand),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = contentColor)
                if (isLoading) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = contentColor, modifier = Modifier.size(18.dp))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                AnimatedContent(
                    targetState = subtitle,
                    transitionSpec = {
                        (slideInVertically(ExpressiveMotion.fastSpatial()) { it / 3 } + fadeIn(ExpressiveMotion.fastEffects())) togetherWith
                            (slideOutVertically(ExpressiveMotion.fastSpatial()) { -it / 3 } + fadeOut(ExpressiveMotion.fastEffects()))
                    },
                    label = "tile_subtitle_fade",
                ) { text ->
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    active: Boolean,
    isLoading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "quick_action_press_scale",
    )
    val container by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = ExpressiveMotion.defaultEffects(),
        label = "quick_action_bg_fade",
    )
    val content by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = ExpressiveMotion.defaultEffects(),
        label = "quick_action_fg_fade",
    )

    Surface(
        shape = MaterialTheme.shapes.large,
        color = container,
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(MaterialTheme.shapes.large)
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = 84.dp)
            .clickable(
                interactionSource = interaction,
                indication = androidx.compose.material3.ripple(),
                enabled = enabled,
                onClick = onClick,
            )
            .pointerHoverIcon(PointerIcon.Hand),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = content)
                if (isLoading) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = content, modifier = Modifier.size(18.dp))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                AnimatedContent(
                    targetState = title,
                    transitionSpec = {
                        (slideInVertically(ExpressiveMotion.fastSpatial()) { it / 3 } + fadeIn(ExpressiveMotion.fastEffects())) togetherWith
                            (slideOutVertically(ExpressiveMotion.fastSpatial()) { -it / 3 } + fadeOut(ExpressiveMotion.fastEffects()))
                    },
                    label = "quick_action_title_fade",
                ) { currentTitle ->
                    Text(
                        text = currentTitle,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                AnimatedContent(
                    targetState = subtitle,
                    transitionSpec = {
                        (slideInVertically(ExpressiveMotion.fastSpatial()) { it / 3 } + fadeIn(ExpressiveMotion.fastEffects())) togetherWith
                            (slideOutVertically(ExpressiveMotion.fastSpatial()) { -it / 3 } + fadeOut(ExpressiveMotion.fastEffects()))
                    },
                    label = "quick_action_subtitle_fade",
                ) { currentSubtitle ->
                    Text(
                        text = currentSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = content.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun rememberSkeletonPulseAlpha(): Float {
    val transition = rememberInfiniteTransition(label = "vehicle_skeleton_pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "vehicle_skeleton_alpha",
    )
    return alpha
}

/**
 * Material 3 skeleton mirroring the Vehicle Cockpit layout while refreshing
 * an uncached garage (e.g., first sign-in or freshly cleared cache).
 */
@Composable
private fun VehicleCockpitSkeleton(
    includeDetailsBelow: Boolean,
    modifier: Modifier = Modifier,
) {
    val pulseAlpha = rememberSkeletonPulseAlpha()
    val blockStrong = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = pulseAlpha)
    val blockSoft = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = pulseAlpha)

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Loading vehicle dashboard" }
            .testTag("vehicle_cockpit_skeleton"),
    ) {
        // 1. Header title & freshness placeholders
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 4.dp, top = 8.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(184.dp)
                    .height(28.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(blockStrong),
            )
            Box(
                modifier = Modifier
                    .width(132.dp)
                    .height(14.dp)
                    .clip(CircleShape)
                    .background(blockSoft),
            )
        }

        // 2. Hero car showcase stage placeholder
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(196.dp)
                .clip(MaterialTheme.shapes.extraLarge)
                .background(blockSoft),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.68f)
                    .height(88.dp)
                    .clip(MaterialTheme.shapes.extraLarge)
                    .background(blockStrong),
            )
        }

        // 3. Horizontal charge bar placeholder
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(78.dp)
                        .height(34.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(blockStrong),
                )
                Box(
                    modifier = Modifier
                        .width(56.dp)
                        .height(20.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(blockSoft),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(CircleShape)
                    .background(blockStrong),
            )
            Box(
                modifier = Modifier
                    .width(116.dp)
                    .height(14.dp)
                    .clip(CircleShape)
                    .background(blockSoft),
            )
        }

        // 4. 2x2 Quick-Action tile placeholders
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            repeat(2) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    repeat(2) {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = blockSoft,
                            modifier = Modifier.weight(1f).height(84.dp),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.padding(14.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(blockStrong),
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .width(72.dp)
                                            .height(14.dp)
                                            .clip(CircleShape)
                                            .background(blockStrong),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(96.dp)
                                            .height(10.dp)
                                            .clip(CircleShape)
                                            .background(blockStrong.copy(alpha = pulseAlpha * 0.7f)),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Location map card placeholder on compact single-pane layouts
        if (includeDetailsBelow) {
            VehicleDetailsSkeleton()
        }
    }
}

@Composable
private fun VehicleDetailsSkeleton(modifier: Modifier = Modifier) {
    val pulseAlpha = rememberSkeletonPulseAlpha()
    val blockStrong = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = pulseAlpha)
    val blockSoft = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = pulseAlpha)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(176.dp)
            .clip(MaterialTheme.shapes.large)
            .background(blockSoft),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(12.dp)
                .width(164.dp)
                .height(26.dp)
                .clip(MaterialTheme.shapes.small)
                .background(blockStrong),
        )
    }
}

@Composable
private fun VehicleSidebarSkeleton(modifier: Modifier = Modifier) {
    val pulseAlpha = rememberSkeletonPulseAlpha()
    val blockStrong = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = pulseAlpha)
    val blockSoft = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = pulseAlpha)

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        repeat(2) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = blockSoft,
                modifier = Modifier.fillMaxWidth().height(64.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(14.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(blockStrong),
                    )
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Box(
                            modifier = Modifier
                                .width(110.dp)
                                .height(14.dp)
                                .clip(CircleShape)
                                .background(blockStrong),
                        )
                        Box(
                            modifier = Modifier
                                .width(64.dp)
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(blockStrong.copy(alpha = pulseAlpha * 0.7f)),
                        )
                    }
                }
            }
        }
    }
}
