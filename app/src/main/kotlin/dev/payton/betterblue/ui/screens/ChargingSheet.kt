package dev.payton.betterblue.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.payton.betterblue.bridge.EvStatusDto
import dev.payton.betterblue.data.ChargingEstimatorModel
import dev.payton.betterblue.data.DistanceDisplayUnit
import dev.payton.betterblue.data.RateCalibrationSource
import dev.payton.betterblue.data.formatArrivalClock
import dev.payton.betterblue.data.formatChargingDuration
import dev.payton.betterblue.ui.components.AdaptiveDialog
import dev.payton.betterblue.ui.components.TouchTargetFilterChip
import dev.payton.betterblue.ui.theme.ExpressiveMotion
import dev.payton.betterblue.ui.theme.GoogleSansRoundedFontFamily
import dev.payton.betterblue.ui.theme.tabular
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ResponsiveChargingSheet(
    isCompact: Boolean,
    vehicleName: String,
    evStatus: EvStatusDto,
    distanceUnit: DistanceDisplayUnit,
    onDismiss: () -> Unit,
) {
    val currentPct = evStatus.evRange.percentage.coerceIn(0.0, 100.0)
    val speedOptions = remember { listOf(7.2, 11.0, 150.0) }
    var fallbackKw by rememberSaveable { mutableDoubleStateOf(7.2) }
    val model = remember(evStatus, fallbackKw) { ChargingEstimatorModel.from(evStatus, fallbackKw) }

    val minPct = currentPct.toFloat().coerceIn(0f, 100f)
    val initialTarget = model.chargeLimitPercent
        .coerceAtLeast(currentPct)
        .coerceIn(currentPct, 100.0)
        .toFloat()

    // Unified bidirectional state:
    // - Drag the 0..100% slider (clamped >= currentPct) -> clears customTargetTimeMs, computes arrival time & range
    // - Pick a Date & Time -> sets customTargetTimeMs AND projects targetPct so the 0..100% bar glides directly to it!
    var targetPct by rememberSaveable(evStatus.evRange.percentage) { mutableFloatStateOf(initialTarget) }
    var customTargetTimeMs by rememberSaveable { mutableStateOf<Long?>(null) }
    var showDateTimePicker by rememberSaveable { mutableStateOf(false) }

    val nowMs = remember(targetPct, customTargetTimeMs, fallbackKw) { System.currentTimeMillis() }

    val activeTargetTimeMs: Long
    val activeDurationSecs: Long
    val activeProjectedPct: Double
    val activeRangeLength: Double
    val activeRangeUnit: String
    val exceedsLimit: Boolean

    val pinnedTime = customTargetTimeMs
    if (pinnedTime != null) {
        val timeEst = model.estimateAtTime(pinnedTime, nowMs)
        activeTargetTimeMs = pinnedTime
        activeDurationSecs = timeEst.durationSeconds
        activeProjectedPct = timeEst.projectedPercentUncapped
        activeRangeLength = timeEst.projectedRangeUncapped
        activeRangeUnit = timeEst.rangeSourceUnit
        exceedsLimit = timeEst.hitsChargeLimit
    } else {
        val pctEst = model.estimateToPercent(targetPct.coerceIn(minPct, 100f).toDouble(), nowMs)
        activeTargetTimeMs = pctEst.arrivalTimeMs
        activeDurationSecs = pctEst.durationSeconds
        activeProjectedPct = pctEst.targetPercent
        activeRangeLength = pctEst.estimatedRangeLength
        activeRangeUnit = pctEst.rangeSourceUnit
        exceedsLimit = pctEst.exceedsChargeLimit
    }

    val animatedBarPct by animateFloatAsState(
        targetValue = activeProjectedPct.toFloat().coerceIn(0f, 100f),
        animationSpec = ExpressiveMotion.fastSpatial(),
        label = "estimator_unified_pct",
    )
    val estRange = distanceUnit.formatCompact(activeRangeLength, activeRangeUnit)

    val sheetBody: @Composable () -> Unit = {
        Column(
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            // 1. Clean Circular Charging Status Ring + compact inline stats
            CircularChargingHero(
                evStatus = evStatus,
                model = model,
                distanceUnit = distanceUnit,
                nowMs = nowMs,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            // 2. Unified, minimalist bidirectional estimator (drag bar OR tap date/time!)
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("charging_estimator_card"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Estimate",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (model.calibrationSource == RateCalibrationSource.ASSUMED_SPEED) {
                        TextButton(
                            onClick = {
                                val nextIdx = (speedOptions.indexOf(fallbackKw) + 1) % speedOptions.size
                                fallbackKw = speedOptions[nextIdx]
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Text(
                                text = "at ${"%.1f".format(fallbackKw)} kW",
                                style = MaterialTheme.typography.labelLarge.tabular(),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }

                // Single clean readout: Estimated % & Range (left) <-> Tappable Date/Time & Duration (right)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        Text(
                            text = "${activeProjectedPct.roundToInt()}%",
                            style = MaterialTheme.typography.headlineMedium
                                .tabular()
                                .copy(
                                    fontFamily = GoogleSansRoundedFontFamily,
                                    fontWeight = FontWeight.Bold,
                                ),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("estimator_target_percent"),
                        )
                        Text(
                            text = estRange,
                            style = MaterialTheme.typography.bodyMedium.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("estimator_target_range"),
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        FilledTonalButton(
                            onClick = { showDateTimePicker = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .testTag("estimator_pick_time_btn"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Schedule,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = formatArrivalClock(activeTargetTimeMs, nowMs),
                                style = MaterialTheme.typography.titleSmall.tabular(),
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = if (activeDurationSecs > 0L) {
                                "in ${formatChargingDuration(activeDurationSecs)}"
                            } else {
                                "Now"
                            },
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("estimator_duration_text"),
                        )
                    }
                }

                // True 0%..100% progress bar slider (clamped >= currentPct on drag, and animates to estimated %!)
                Slider(
                    value = animatedBarPct.coerceIn(0f, 100f),
                    onValueChange = { raw ->
                        customTargetTimeMs = null
                        targetPct = raw.coerceIn(minPct, 100f).roundToInt().toFloat()
                    },
                    valueRange = 0f..100f,
                    modifier = Modifier.testTag("estimator_percent_slider"),
                )

                Text(
                    text = if (exceedsLimit) {
                        "Drag for target %, or tap date & time · Above your ${model.chargeLimitPercent.roundToInt()}% limit"
                    } else {
                        "Drag for target %, or tap date & time to estimate"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (isCompact) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            properties = ModalBottomSheetProperties(shouldDismissOnBackPress = true),
            modifier = Modifier.testTag("charging_detail_sheet"),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                Text("$vehicleName Charging", style = MaterialTheme.typography.headlineSmall)
                sheetBody()
                Spacer(Modifier.height(8.dp))
            }
        }
    } else {
        AdaptiveDialog(
            title = "$vehicleName Charging",
            onDismiss = onDismiss,
            modifier = Modifier.testTag("charging_detail_sheet"),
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
            sheetBody()
        }
    }

    if (showDateTimePicker) {
        DateAndTimeEstimateDialog(
            initialTimeMs = activeTargetTimeMs,
            onApply = { chosenMs ->
                val now = System.currentTimeMillis()
                val safeMs = chosenMs.coerceAtLeast(now)
                val projected = model.estimateAtTime(safeMs, now)
                customTargetTimeMs = safeMs
                targetPct = projected.projectedPercentUncapped
                    .roundToInt()
                    .toFloat()
                    .coerceIn(minPct, 100f)
                showDateTimePicker = false
            },
            onDismiss = { showDateTimePicker = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun DateAndTimeEstimateDialog(
    initialTimeMs: Long,
    onApply: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val todayMidnight = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
    val initialCal = remember(initialTimeMs) {
        Calendar.getInstance().apply { timeInMillis = initialTimeMs }
    }
    val initialDayOffset = remember(initialTimeMs) {
        val targetMid = Calendar.getInstance().apply {
            timeInMillis = initialTimeMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        kotlin.math.round((targetMid - todayMidnight) / 86_400_000.0).toInt().coerceAtLeast(0)
    }

    var selectedDayOffset by rememberSaveable { mutableIntStateOf(initialDayOffset) }
    var showCalendarDialog by rememberSaveable { mutableStateOf(false) }

    val pickerState = rememberTimePickerState(
        initialHour = initialCal.get(Calendar.HOUR_OF_DAY),
        initialMinute = initialCal.get(Calendar.MINUTE),
    )

    val dayNameFmt = remember { SimpleDateFormat("EEE, MMM d", Locale.US) }
    val quickDays = remember(todayMidnight) {
        listOf(
            0 to "Today",
            1 to "Tomorrow",
            2 to dayNameFmt.format(Date(todayMidnight + 2L * 86_400_000L)),
            3 to dayNameFmt.format(Date(todayMidnight + 3L * 86_400_000L)),
        )
    }
    val customDateLabel = if (selectedDayOffset > 3) {
        dayNameFmt.format(Date(todayMidnight + selectedDayOffset * 86_400_000L))
    } else {
        "Pick date"
    }

    AdaptiveDialog(
        title = "Estimate by Date & Time",
        onDismiss = onDismiss,
        modifier = Modifier.testTag("estimate_datetime_dialog"),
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
                onClick = {
                    val nowCal = Calendar.getInstance()
                    val chosenCal = Calendar.getInstance().apply {
                        timeInMillis = todayMidnight
                        add(Calendar.DAY_OF_YEAR, selectedDayOffset)
                        set(Calendar.HOUR_OF_DAY, pickerState.hour)
                        set(Calendar.MINUTE, pickerState.minute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                        // If user kept "Today" with an earlier time, advance to tomorrow
                        if (selectedDayOffset == 0 && timeInMillis <= nowCal.timeInMillis) {
                            add(Calendar.DAY_OF_YEAR, 1)
                        }
                    }
                    onApply(chosenCal.timeInMillis)
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .testTag("apply_datetime_estimate_btn"),
            ) {
                Text("Apply", maxLines = 1, softWrap = false)
            }
        },
    ) {
        val scrollState = rememberScrollState()
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .verticalScroll(scrollState),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                quickDays.forEach { (offset, label) ->
                    TouchTargetFilterChip(
                        selected = selectedDayOffset == offset,
                        label = label,
                        onClick = { selectedDayOffset = offset },
                    )
                }
                TouchTargetFilterChip(
                    selected = selectedDayOffset > 3,
                    label = customDateLabel,
                    onClick = { showCalendarDialog = true },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.CalendarMonth,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    modifier = Modifier.testTag("pick_custom_date_chip"),
                )
            }

            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                TimePicker(state = pickerState)
            }
        }
    }

    if (showCalendarDialog) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = todayMidnight + selectedDayOffset * 86_400_000L,
        )
        DatePickerDialog(
            onDismissRequest = { showCalendarDialog = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val utcMillis = datePickerState.selectedDateMillis
                        if (utcMillis != null) {
                            val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                timeInMillis = utcMillis
                            }
                            val localPickedMidnight = Calendar.getInstance().apply {
                                set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                                set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                                set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                                set(Calendar.HOUR_OF_DAY, 0)
                                set(Calendar.MINUTE, 0)
                                set(Calendar.SECOND, 0)
                                set(Calendar.MILLISECOND, 0)
                            }.timeInMillis
                            selectedDayOffset = kotlin.math.round(
                                (localPickedMidnight - todayMidnight) / 86_400_000.0,
                            ).toInt().coerceAtLeast(0)
                        }
                        showCalendarDialog = false
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text("OK")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCalendarDialog = false },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Text("Cancel")
                }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

@Composable
private fun CircularChargingHero(
    evStatus: EvStatusDto,
    model: ChargingEstimatorModel,
    distanceUnit: DistanceDisplayUnit,
    nowMs: Long,
) {
    val pct = evStatus.evRange.percentage.coerceIn(0.0, 100.0)
    val rangeText = distanceUnit.formatCompact(evStatus.evRange.range.length, evStatus.evRange.range.units)
    val animatedProgress by animateFloatAsState(
        targetValue = (pct / 100.0).toFloat(),
        animationSpec = ExpressiveMotion.defaultSpatial(),
        label = "circular_charging_progress",
    )
    val infiniteTransition = rememberInfiniteTransition(label = "circular_charging_pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "circular_charging_pulse_alpha",
    )

    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val activeColor = if (evStatus.charging) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
    val markerColor = MaterialTheme.colorScheme.onSurface

    val remainingSecs = if (evStatus.chargeTimeSeconds > 0L) {
        evStatus.chargeTimeSeconds
    } else if (evStatus.charging && model.chargeLimitPercent > pct) {
        model.estimateToPercent(model.chargeLimitPercent, nowMs).durationSeconds
    } else {
        0L
    }
    val speedLabel = when {
        evStatus.chargeSpeed > 0.05 -> "${"%.1f".format(evStatus.chargeSpeed)} kW"
        evStatus.charging -> "~${"%.1f".format(model.effectiveKw)} kW"
        else -> evStatus.plugLabel
    }
    val timeLabel = when {
        remainingSecs > 0L -> "${formatChargingDuration(remainingSecs)} left"
        evStatus.charging -> "Charging…"
        else -> "Not charging"
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(188.dp)
                .semantics {
                    contentDescription = "Battery ${pct.roundToInt()} percent, range $rangeText"
                }
                .testTag("circular_charging_ring"),
        ) {
            Canvas(modifier = Modifier.size(188.dp)) {
                if (size.minDimension <= 0f) return@Canvas
                val strokeWidth = size.minDimension * 0.085f
                val inset = strokeWidth / 2f + 6f
                val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                val topLeft = Offset(inset, inset)
                val startAngle = 135f
                val maxSweep = 270f

                drawArc(
                    color = trackColor,
                    startAngle = startAngle,
                    sweepAngle = maxSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                )

                if (animatedProgress > 0f) {
                    drawArc(
                        color = if (evStatus.charging) activeColor.copy(alpha = pulseAlpha) else activeColor,
                        startAngle = startAngle,
                        sweepAngle = (maxSweep * animatedProgress.coerceIn(0f, 1f)).coerceAtLeast(2f),
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
                    )
                }

                // Target charge limit tick marker
                val angleDeg = startAngle + (maxSweep * (model.chargeLimitPercent / 100.0)).toFloat()
                val angleRad = Math.toRadians(angleDeg.toDouble())
                val radius = arcSize.minDimension / 2f
                val center = Offset(size.width / 2f, size.height / 2f)
                val innerR = radius - strokeWidth * 0.65f
                val outerR = radius + strokeWidth * 0.65f
                drawLine(
                    color = markerColor,
                    start = Offset(
                        x = center.x + (innerR * cos(angleRad)).toFloat(),
                        y = center.y + (innerR * sin(angleRad)).toFloat(),
                    ),
                    end = Offset(
                        x = center.x + (outerR * cos(angleRad)).toFloat(),
                        y = center.y + (outerR * sin(angleRad)).toFloat(),
                    ),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "${pct.roundToInt()}%",
                    style = MaterialTheme.typography.displaySmall
                        .tabular()
                        .copy(
                            fontFamily = GoogleSansRoundedFontFamily,
                            fontWeight = FontWeight.Bold,
                        ),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = rangeText,
                    style = MaterialTheme.typography.titleMedium.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Compact single-line status summary below the ring
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Bolt,
                contentDescription = null,
                tint = if (evStatus.charging) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = "$timeLabel · $speedLabel",
                style = MaterialTheme.typography.titleSmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
