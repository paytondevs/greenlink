package dev.payton.betterblue.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Crop
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.payton.betterblue.bridge.ClimateOptionsDto
import dev.payton.betterblue.bridge.MfaChallenge
import dev.payton.betterblue.bridge.MfaMethod
import dev.payton.betterblue.bridge.TemperatureDto
import dev.payton.betterblue.bridge.VehicleDto
import dev.payton.betterblue.bridge.VehicleStatusDto
import dev.payton.betterblue.data.ClimatePreset
import dev.payton.betterblue.data.CustomCarPhoto
import dev.payton.betterblue.data.DistanceDisplayUnit
import dev.payton.betterblue.data.TemperatureDisplayUnit
import dev.payton.betterblue.ui.components.AdaptiveDialog
import dev.payton.betterblue.ui.components.FocusAwareTextField
import dev.payton.betterblue.ui.components.TooltipIconButton
import dev.payton.betterblue.ui.components.TouchTargetFilterChip
import dev.payton.betterblue.ui.components.VehicleCarImage
import dev.payton.betterblue.ui.components.VerticalScrollStateBar
import dev.payton.betterblue.ui.theme.tabular
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.math.roundToInt

@Composable
fun MfaVerificationDialog(
    challenge: MfaChallenge,
    selectedMethod: MfaMethod,
    codeSent: Boolean,
    code: String,
    isSubmitting: Boolean,
    onSelectMethod: (MfaMethod) -> Unit,
    onSendCode: () -> Unit,
    onCodeChange: (String) -> Unit,
    onVerify: () -> Unit,
    onDismiss: () -> Unit,
    onTextFocusChanged: (Boolean) -> Unit,
) {
    AdaptiveDialog(
        title = "Two-Factor Verification",
        onDismiss = onDismiss,
        actions = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.width(8.dp))
            if (!codeSent) {
                Button(
                    onClick = onSendCode,
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.height(18.dp).width(18.dp))
                    } else {
                        Text("Send Code", maxLines = 1, softWrap = false)
                    }
                }
            } else {
                FilledTonalButton(
                    onClick = onSendCode,
                    enabled = !isSubmitting,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Text("Resend", maxLines = 1, softWrap = false)
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onVerify,
                    enabled = !isSubmitting && code.isNotBlank(),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    if (isSubmitting) {
                        CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.height(18.dp).width(18.dp))
                    } else {
                        Text("Verify", maxLines = 1, softWrap = false)
                    }
                }
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = challenge.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (challenge.hasEmail || !challenge.hasPhone) {
                    TouchTargetFilterChip(
                        selected = selectedMethod == MfaMethod.EMAIL,
                        label = challenge.email?.let { "Email ($it)" } ?: "Email",
                        onClick = { onSelectMethod(MfaMethod.EMAIL) },
                    )
                }
                if (challenge.hasPhone) {
                    TouchTargetFilterChip(
                        selected = selectedMethod == MfaMethod.SMS,
                        label = challenge.phone?.let { "SMS ($it)" } ?: "SMS",
                        onClick = { onSelectMethod(MfaMethod.SMS) },
                    )
                }
            }
            if (codeSent) {
                FocusAwareTextField(
                    value = code,
                    onValueChange = onCodeChange,
                    label = "Verification Code",
                    placeholder = "Enter digits from email or SMS",
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    onTextFocusChanged = onTextFocusChanged,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ResponsiveClimateSheet(
    isCompact: Boolean,
    preferredUnit: TemperatureDisplayUnit,
    presets: List<ClimatePreset>,
    onStartClimate: (ClimateOptionsDto, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val isCelsius = preferredUnit == TemperatureDisplayUnit.CELSIUS
    val range = if (isCelsius) 16f..28f else 62f..82f

    var targetTemp by rememberSaveable(isCelsius) { mutableFloatStateOf(if (isCelsius) 22f else 72f) }
    var duration by rememberSaveable { mutableIntStateOf(10) }
    var frontDefrost by rememberSaveable { mutableStateOf(false) }
    var rearDefrost by rememberSaveable { mutableStateOf(false) }
    var heatedSteering by rememberSaveable { mutableStateOf(false) }
    var driverSeatLevel by rememberSaveable { mutableIntStateOf(0) }
    var driverSeatVent by rememberSaveable { mutableStateOf(false) }
    var passengerSeatLevel by rememberSaveable { mutableIntStateOf(0) }
    var passengerSeatVent by rememberSaveable { mutableStateOf(false) }

    val displayTemp = if (isCelsius) {
        val snapped = (targetTemp * 2f).roundToInt() / 2f
        "${"%.1f".format(snapped)}°C"
    } else {
        "${targetTemp.roundToInt()}°F"
    }

    fun applyPresetToDraft(preset: ClimatePreset) {
        targetTemp = preferredUnit
            .convert(preset.options.temperature.value, preset.options.temperature.units)
            .toFloat()
            .coerceIn(range.start, range.endInclusive)
        duration = preset.options.duration
        frontDefrost = preset.options.defrost
        rearDefrost = preset.options.rearDefrost == true
        heatedSteering = preset.options.steeringWheel > 0
        driverSeatLevel = preset.options.frontLeftSeat
        driverSeatVent = preset.options.frontLeftVentilation == true
        passengerSeatLevel = preset.options.frontRightSeat
        passengerSeatVent = preset.options.frontRightVentilation == true
    }

    fun buildOptions(): ClimateOptionsDto {
        val tempDto = if (isCelsius) {
            TemperatureDto("celsius", ((targetTemp * 2f).roundToInt() / 2.0))
        } else {
            TemperatureDto("fahrenheit", targetTemp.roundToInt().toDouble())
        }
        return ClimateOptionsDto(
            climate = true,
            temperature = tempDto,
            defrost = frontDefrost,
            duration = duration,
            frontLeftSeat = driverSeatLevel,
            frontRightSeat = passengerSeatLevel,
            steeringWheel = if (heatedSteering) 1 else 0,
            frontLeftVentilation = driverSeatVent,
            frontRightVentilation = passengerSeatVent,
            rearDefrost = rearDefrost,
        )
    }

    val sheetBody: @Composable (Modifier) -> Unit = { bodyModifier ->
        val scrollState = rememberScrollState()
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = bodyModifier
                .fillMaxWidth()
                .verticalScroll(scrollState),
        ) {
            if (presets.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    presets.forEach { preset ->
                        TouchTargetFilterChip(
                            selected = false,
                            label = preset.name,
                            onClick = { applyPresetToDraft(preset) },
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Target Temperature", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = displayTemp,
                    style = MaterialTheme.typography.headlineSmall.tabular(),
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Slider(
                value = targetTemp.coerceIn(range.start, range.endInclusive),
                onValueChange = { targetTemp = it },
                valueRange = range,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Duration", style = MaterialTheme.typography.labelLarge)
                listOf(5, 10, 15).forEach { mins ->
                    TouchTargetFilterChip(
                        selected = duration == mins,
                        label = "${mins}m",
                        onClick = { duration = mins },
                    )
                }
            }

            ToggleOptionRow("Front Windshield Defrost", frontDefrost) { frontDefrost = it }
            ToggleOptionRow("Rear Defrost & Heated Mirrors", rearDefrost) { rearDefrost = it }
            ToggleOptionRow("Heated Steering Wheel", heatedSteering) { heatedSteering = it }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Driver Seat", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(96.dp))
                TouchTargetFilterChip(
                    selected = driverSeatLevel == 0,
                    label = "Off",
                    onClick = { driverSeatLevel = 0; driverSeatVent = false },
                )
                TouchTargetFilterChip(
                    selected = driverSeatLevel > 0 && !driverSeatVent,
                    label = "Heat",
                    onClick = { driverSeatLevel = 2; driverSeatVent = false },
                )
                TouchTargetFilterChip(
                    selected = driverSeatLevel > 0 && driverSeatVent,
                    label = "Vent",
                    onClick = { driverSeatLevel = 2; driverSeatVent = true },
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Passenger", style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(96.dp))
                TouchTargetFilterChip(
                    selected = passengerSeatLevel == 0,
                    label = "Off",
                    onClick = { passengerSeatLevel = 0; passengerSeatVent = false },
                )
                TouchTargetFilterChip(
                    selected = passengerSeatLevel > 0 && !passengerSeatVent,
                    label = "Heat",
                    onClick = { passengerSeatLevel = 2; passengerSeatVent = false },
                )
                TouchTargetFilterChip(
                    selected = passengerSeatLevel > 0 && passengerSeatVent,
                    label = "Vent",
                    onClick = { passengerSeatLevel = 2; passengerSeatVent = true },
                )
            }
        }
    }

    if (isCompact) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val sheetScope = rememberCoroutineScope()
        val dismissAnimated: () -> Unit = {
            sheetScope.launch {
                try {
                    sheetState.hide()
                } finally {
                    onDismiss()
                }
            }
        }
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            properties = ModalBottomSheetProperties(shouldDismissOnBackPress = true),
            modifier = Modifier.testTag("climate_sheet"),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text("Climate Control", style = MaterialTheme.typography.headlineSmall)
                sheetBody(Modifier.weight(1f, fill = false))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                ) {
                    TextButton(
                        onClick = dismissAnimated,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Text("Cancel", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = { onStartClimate(buildOptions(), "Climate ($displayTemp)") },
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("start_climate_sheet_btn"),
                    ) {
                        Text("Start Climate ($displayTemp)", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    } else {
        AdaptiveDialog(
            title = "Climate Control",
            onDismiss = onDismiss,
            modifier = Modifier.testTag("climate_sheet"),
            actions = {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Text("Cancel", maxLines = 1, softWrap = false)
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { onStartClimate(buildOptions(), "Climate ($displayTemp)") },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .testTag("start_climate_sheet_btn"),
                ) {
                    Text("Start Climate", maxLines = 1, softWrap = false)
                }
            },
        ) {
            sheetBody(Modifier.heightIn(max = 460.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResponsiveVehicleDetailSheet(
    isCompact: Boolean,
    vehicle: VehicleDto,
    status: VehicleStatusDto?,
    customPhoto: CustomCarPhoto?,
    distanceUnit: DistanceDisplayUnit,
    temperatureUnit: TemperatureDisplayUnit,
    supportsChargingSchedule: Boolean,
    isBusyCommand: Boolean,
    isProcessingPhoto: Boolean,
    photoErrorMessage: String?,
    onPickPhoto: () -> Unit,
    onEditPhoto: () -> Unit,
    onResetPhotoToDefault: () -> Unit,
    onSetTargetSoc: (Int, Int) -> Unit,
    onSetChargingSchedule: (Int, Int, Int, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val ev = status?.evStatus
    var acTarget by rememberSaveable(vehicle.vin) {
        mutableIntStateOf(ev?.targetSocAC?.roundToInt()?.coerceIn(50, 100) ?: 80)
    }
    var dcTarget by rememberSaveable(vehicle.vin) {
        mutableIntStateOf(ev?.targetSocDC?.roundToInt()?.coerceIn(50, 100) ?: 80)
    }
    LaunchedEffect(ev?.targetSocAC, ev?.targetSocDC) {
        ev?.targetSocAC?.roundToInt()?.takeIf { it in 50..100 }?.let { acTarget = it }
        ev?.targetSocDC?.roundToInt()?.takeIf { it in 50..100 }?.let { dcTarget = it }
    }

    val currentSched = ev?.chargingSchedule?.offPeakWindow
    var startHour by rememberSaveable(vehicle.vin) { mutableIntStateOf(currentSched?.start?.hour ?: 23) }
    var startMin by rememberSaveable(vehicle.vin) { mutableIntStateOf(currentSched?.start?.minute ?: 0) }
    var endHour by rememberSaveable(vehicle.vin) { mutableIntStateOf(currentSched?.end?.hour ?: 7) }
    var endMin by rememberSaveable(vehicle.vin) { mutableIntStateOf(currentSched?.end?.minute ?: 0) }

    val vehicleTitle = buildString {
        vehicle.modelYear?.let { append("$it ") }
        append(vehicle.model)
    }

    val sheetBody: @Composable (Modifier) -> Unit = { bodyModifier ->
        val scrollState = rememberScrollState()
        Box(
            modifier = bodyModifier
                .fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(end = 14.dp),
            ) {
                // 1. Health & Security
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth().testTag("sheet_health_security"),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(14.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Outlined.HealthAndSafety, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Health & Security", style = MaterialTheme.typography.titleMedium)
                        }
                        val odo = status?.odometer ?: vehicle.odometer
                        SheetDetailRow("Odometer", distanceUnit.format(odo.length, odo.units))
                        SheetDetailRow("Doors", status?.doorOpen?.summary ?: "—")
                        SheetDetailRow("Trunk / Hood", formatSheetClosures(status?.trunkOpen, status?.hoodOpen))
                        SheetDetailRow("12V Battery", status?.battery12V?.let { "$it%" } ?: "—")
                        SheetDetailRow("Tire Pressure", status?.tirePressureWarning?.summary ?: "OK")
                        status?.climateStatus?.temperature?.let { t ->
                            SheetDetailRow("Cabin Target", temperatureUnit.format(t.value, t.units))
                        }
                    }
                }

                // 2. EV Charging Limits & Off-Peak Schedule (non-climate Controls)
                if (vehicle.hasElectricCapability) {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        modifier = Modifier.fillMaxWidth().testTag("sheet_charging_limits"),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(14.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Outlined.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Target Charge Limits", style = MaterialTheme.typography.titleMedium)
                            }
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("AC Level 1 / 2 Limit", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "$acTarget%",
                                    style = MaterialTheme.typography.titleMedium.tabular(),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Slider(
                                value = acTarget.toFloat(),
                                onValueChange = { acTarget = ((it / 10f).roundToInt() * 10).coerceIn(50, 100) },
                                valueRange = 50f..100f,
                                steps = 4,
                            )
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("DC Fast Charge Limit", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    text = "$dcTarget%",
                                    style = MaterialTheme.typography.titleMedium.tabular(),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Slider(
                                value = dcTarget.toFloat(),
                                onValueChange = { dcTarget = ((it / 10f).roundToInt() * 10).coerceIn(50, 100) },
                                valueRange = 50f..100f,
                                steps = 4,
                            )
                            Button(
                                onClick = { onSetTargetSoc(acTarget, dcTarget) },
                                enabled = !isBusyCommand,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .testTag("apply_target_soc_btn"),
                            ) {
                                Text("Apply Charge Limits", maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    if (supportsChargingSchedule) {
                        Card(
                            shape = MaterialTheme.shapes.large,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier.fillMaxWidth().testTag("sheet_charging_schedule"),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(14.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(Icons.Outlined.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Off-Peak Charging Window", style = MaterialTheme.typography.titleMedium)
                                }
                                SheetTimeStepperRow(
                                    label = "Start Time",
                                    hour = startHour,
                                    minute = startMin,
                                    onAdjustMinutes = { delta ->
                                        val total = ((startHour * 60 + startMin + delta) % 1440 + 1440) % 1440
                                        startHour = total / 60
                                        startMin = total % 60
                                    },
                                )
                                SheetTimeStepperRow(
                                    label = "End Time",
                                    hour = endHour,
                                    minute = endMin,
                                    onAdjustMinutes = { delta ->
                                        val total = ((endHour * 60 + endMin + delta) % 1440 + 1440) % 1440
                                        endHour = total / 60
                                        endMin = total % 60
                                    },
                                )
                                Button(
                                    onClick = { onSetChargingSchedule(startHour, startMin, endHour, endMin) },
                                    enabled = !isBusyCommand,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .testTag("save_schedule_btn"),
                                ) {
                                    Text("Save Off-Peak Schedule", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }
                }

                // 3. Compact Vehicle Photo launcher (opens Select -> Crop / Remove Background pipeline)
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth().testTag("sheet_vehicle_photo"),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(14.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                                modifier = Modifier
                                    .width(88.dp)
                                    .height(52.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    VehicleCarImage(
                                        vehicle = vehicle,
                                        customPhoto = customPhoto,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .padding(4.dp),
                                    )
                                    if (isProcessingPhoto) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Vehicle Photo", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = when {
                                        isProcessingPhoto -> "Opening photo editor…"
                                        customPhoto != null && customPhoto.removeBackground -> "Custom cutout"
                                        customPhoto != null -> "Custom photo"
                                        else -> "Default studio render"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (!photoErrorMessage.isNullOrBlank()) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = photoErrorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Button(
                                onClick = onPickPhoto,
                                enabled = !isProcessingPhoto,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .testTag("pick_car_photo_btn"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.PhotoLibrary,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (customPhoto != null) "Change Photo" else "Choose Photo",
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }

                            if (customPhoto != null) {
                                FilledTonalButton(
                                    onClick = onEditPhoto,
                                    enabled = !isProcessingPhoto,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .testTag("edit_car_photo_btn"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Crop,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Edit", maxLines = 1, softWrap = false)
                                }
                            }
                        }

                        if (customPhoto != null) {
                            TextButton(
                                onClick = onResetPhotoToDefault,
                                enabled = !isProcessingPhoto,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .pointerHoverIcon(PointerIcon.Hand)
                                    .testTag("reset_car_photo_btn"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.RestartAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Reset to Default Render", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
            VerticalScrollStateBar(
                scrollState = scrollState,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }

    if (isCompact) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val sheetScope = rememberCoroutineScope()
        val dismissAnimated: () -> Unit = {
            sheetScope.launch {
                try {
                    sheetState.hide()
                } finally {
                    onDismiss()
                }
            }
        }
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            properties = ModalBottomSheetProperties(shouldDismissOnBackPress = true),
            modifier = Modifier.testTag("vehicle_detail_sheet"),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text(vehicleTitle, style = MaterialTheme.typography.headlineSmall)
                sheetBody(Modifier.weight(1f, fill = false))
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                ) {
                    TextButton(
                        onClick = dismissAnimated,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    ) {
                        Text("Done", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    } else {
        AdaptiveDialog(
            title = vehicleTitle,
            onDismiss = onDismiss,
            modifier = Modifier.testTag("vehicle_detail_sheet"),
            actions = {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Text("Done", maxLines = 1, softWrap = false)
                }
            },
        ) {
            sheetBody(Modifier.heightIn(max = 520.dp))
        }
    }
}

@Composable
private fun SheetDetailRow(label: String, value: String) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium.tabular(), color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun SheetTimeStepperRow(
    label: String,
    hour: Int,
    minute: Int,
    onAdjustMinutes: (Int) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        TooltipIconButton(
            tooltip = "Earlier 30m",
            icon = Icons.Outlined.Remove,
            onClick = { onAdjustMinutes(-30) },
        )
        Text(
            text = "%02d:%02d".format(hour, minute),
            style = MaterialTheme.typography.titleMedium.tabular(),
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        TooltipIconButton(
            tooltip = "Later 30m",
            icon = Icons.Outlined.Add,
            onClick = { onAdjustMinutes(30) },
        )
    }
}

private fun formatSheetClosures(trunkOpen: Boolean?, hoodOpen: Boolean?): String {
    val trunk = when (trunkOpen) {
        true -> "Trunk Open"
        false -> "Trunk Closed"
        null -> "—"
    }
    val hood = when (hoodOpen) {
        true -> "Hood Open"
        false -> "Hood Closed"
        null -> null
    }
    return listOfNotNull(trunk, hood).joinToString(" · ")
}

enum class PendingConfirmedAction {
    LOCK,
    UNLOCK,
    START_CHARGE,
    STOP_CHARGE,
    START_CLIMATE,
}

data class ConfirmationCopy(
    val title: String,
    val message: String,
    val buttonLabel: String,
)

fun confirmationCopyFor(
    action: PendingConfirmedAction,
    vehicleName: String,
    detailLabel: String? = null,
): ConfirmationCopy = when (action) {
    PendingConfirmedAction.LOCK -> ConfirmationCopy(
        title = "Lock $vehicleName?",
        message = "This will remotely lock all doors on your $vehicleName.",
        buttonLabel = "Lock Doors",
    )
    PendingConfirmedAction.UNLOCK -> ConfirmationCopy(
        title = "Unlock $vehicleName?",
        message = "This will remotely unlock all doors on your $vehicleName. Confirm to prevent accidental unlocks.",
        buttonLabel = "Unlock Doors",
    )
    PendingConfirmedAction.START_CHARGE -> ConfirmationCopy(
        title = "Start Charging $vehicleName?",
        message = "This will start charging your $vehicleName if it is currently plugged in.",
        buttonLabel = "Start Charge",
    )
    PendingConfirmedAction.STOP_CHARGE -> ConfirmationCopy(
        title = "Stop Charging $vehicleName?",
        message = "This will stop the active charging session on your $vehicleName.",
        buttonLabel = "Stop Charge",
    )
    PendingConfirmedAction.START_CLIMATE -> {
        val suffix = detailLabel?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        ConfirmationCopy(
            title = "Start Climate on $vehicleName?",
            message = "This will remotely start cabin climate$suffix on your $vehicleName.",
            buttonLabel = "Start Climate",
        )
    }
}

@Composable
fun CommandConfirmationDialog(
    action: PendingConfirmedAction,
    vehicleName: String,
    detailLabel: String? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val copy = confirmationCopyFor(action, vehicleName, detailLabel)

    AdaptiveDialog(
        title = copy.title,
        onDismiss = onDismiss,
        modifier = Modifier.testTag("command_confirm_dialog"),
        actions = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onConfirm,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .testTag("confirm_command_btn"),
            ) {
                Text(copy.buttonLabel, maxLines = 1, softWrap = false)
            }
        },
    ) {
        Text(
            text = copy.message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun ClimatePresetEditorDialog(
    existing: ClimatePreset?,
    preferredUnit: TemperatureDisplayUnit,
    onSave: (ClimatePreset) -> Unit,
    onDelete: ((String) -> Unit)?,
    onDismiss: () -> Unit,
    onTextFocusChanged: (Boolean) -> Unit,
) {
    val isCelsius = preferredUnit == TemperatureDisplayUnit.CELSIUS
    val range = if (isCelsius) 16f..28f else 62f..82f
    val initialTemp = existing?.let {
        preferredUnit.convert(it.options.temperature.value, it.options.temperature.units).toFloat()
    } ?: if (isCelsius) 22f else 72f

    var name by remember(existing) { mutableStateOf(existing?.name.orEmpty()) }
    var temp by remember(existing, isCelsius) { mutableFloatStateOf(initialTemp.coerceIn(range.start, range.endInclusive)) }
    var duration by remember(existing) { mutableIntStateOf(existing?.options?.duration ?: 10) }
    var frontDefrost by remember(existing) { mutableStateOf(existing?.options?.defrost ?: false) }
    var rearDefrost by remember(existing) { mutableStateOf(existing?.options?.rearDefrost ?: false) }
    var heatedSteering by remember(existing) { mutableStateOf((existing?.options?.steeringWheel ?: 0) > 0) }
    var driverSeatHeat by remember(existing) { mutableIntStateOf(existing?.options?.frontLeftSeat ?: 0) }
    var driverSeatVent by remember(existing) { mutableStateOf(existing?.options?.frontLeftVentilation ?: false) }

    val displayTemp = if (isCelsius) {
        val snapped = (temp * 2f).roundToInt() / 2f
        "${"%.1f".format(snapped)}°C"
    } else {
        "${temp.roundToInt()}°F"
    }

    AdaptiveDialog(
        title = if (existing == null) "New Climate Preset" else "Edit Climate Preset",
        onDismiss = onDismiss,
        actions = {
            if (existing != null && onDelete != null) {
                TextButton(
                    onClick = { onDelete(existing.id) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .pointerHoverIcon(PointerIcon.Hand),
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error, maxLines = 1, softWrap = false)
                }
                Spacer(Modifier.width(8.dp))
            }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    val tempDto = if (isCelsius) {
                        TemperatureDto("celsius", ((temp * 2f).roundToInt() / 2.0))
                    } else {
                        TemperatureDto("fahrenheit", temp.roundToInt().toDouble())
                    }
                    onSave(
                        ClimatePreset(
                            id = existing?.id ?: UUID.randomUUID().toString(),
                            name = name.trim().ifBlank { "Custom Climate" },
                            options = ClimateOptionsDto(
                                climate = true,
                                temperature = tempDto,
                                defrost = frontDefrost,
                                duration = duration,
                                steeringWheel = if (heatedSteering) 1 else 0,
                                rearDefrost = rearDefrost,
                                frontLeftSeat = driverSeatHeat,
                                frontLeftVentilation = driverSeatVent,
                            ),
                        ),
                    )
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text("Save", maxLines = 1, softWrap = false)
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FocusAwareTextField(
                value = name,
                onValueChange = { name = it },
                label = "Preset Name",
                placeholder = "e.g., Morning Commute",
                onTextFocusChanged = onTextFocusChanged,
            )
            Text(
                text = "Target Temperature: $displayTemp",
                style = MaterialTheme.typography.titleSmall.tabular(),
            )
            Slider(
                value = temp.coerceIn(range.start, range.endInclusive),
                onValueChange = { temp = it },
                valueRange = range,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Duration:", style = MaterialTheme.typography.labelLarge)
                listOf(5, 10, 15).forEach { mins ->
                    TouchTargetFilterChip(
                        selected = duration == mins,
                        label = "${mins}m",
                        onClick = { duration = mins },
                    )
                }
            }
            ToggleOptionRow("Front Defrost", frontDefrost) { frontDefrost = it }
            ToggleOptionRow("Rear Defrost & Mirrors", rearDefrost) { rearDefrost = it }
            ToggleOptionRow("Heated Steering Wheel", heatedSteering) { heatedSteering = it }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Driver Seat:", style = MaterialTheme.typography.labelLarge)
                TouchTargetFilterChip(
                    selected = driverSeatHeat == 0,
                    label = "Off",
                    onClick = { driverSeatHeat = 0 },
                )
                TouchTargetFilterChip(
                    selected = driverSeatHeat > 0 && !driverSeatVent,
                    label = "Heat",
                    onClick = {
                        driverSeatHeat = 2
                        driverSeatVent = false
                    },
                )
                TouchTargetFilterChip(
                    selected = driverSeatHeat > 0 && driverSeatVent,
                    label = "Vent",
                    onClick = {
                        driverSeatHeat = 2
                        driverSeatVent = true
                    },
                )
            }
        }
    }
}

@Composable
fun TroubleshootingDialog(
    markdown: String,
    onDismiss: () -> Unit,
) {
    val scrollState = rememberScrollState()
    AdaptiveDialog(
        title = "Troubleshooting Guide",
        onDismiss = onDismiss,
        actions = {
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text("Close", maxLines = 1, softWrap = false)
            }
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp),
        ) {
            SelectionContainer {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(scrollState)
                        .padding(end = 16.dp),
                ) {
                    Text(
                        text = markdown.ifBlank { "No troubleshooting guide available." },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            VerticalScrollStateBar(
                scrollState = scrollState,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
private fun ToggleOptionRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .defaultMinSize(minHeight = 48.dp)
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = onCheckedChange,
            )
            .pointerHoverIcon(PointerIcon.Hand),
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
fun KeyboardShortcutsDialog(onDismiss: () -> Unit) {
    AdaptiveDialog(
        title = "Keyboard Shortcuts",
        onDismiss = onDismiss,
        actions = {
            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text("Close", maxLines = 1, softWrap = false)
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ShortcutRow("Ctrl + 1", "Switch to Vehicle")
            ShortcutRow("Ctrl + 2", "Switch to Trips")
            ShortcutRow("Ctrl + 3", "Switch to Settings")
            ShortcutRow("Ctrl + R / F5", "Refresh vehicle status")
            ShortcutRow("F1", "Show keyboard shortcuts")
            ShortcutRow("Esc", "Close open dialog")
            ShortcutRow("Tab / Shift + Tab", "Move between form fields")
        }
    }
}

@Composable
private fun ShortcutRow(keys: String, description: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(keys, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
