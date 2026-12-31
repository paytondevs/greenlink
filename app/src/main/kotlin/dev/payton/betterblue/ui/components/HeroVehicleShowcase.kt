package dev.payton.betterblue.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.LocalGasStation
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.payton.betterblue.bridge.VehicleDto
import dev.payton.betterblue.bridge.VehicleStatusDto
import dev.payton.betterblue.data.CarPhotoBitmapCache
import dev.payton.betterblue.data.CustomCarPhoto
import dev.payton.betterblue.data.DistanceDisplayUnit
import dev.payton.betterblue.data.VehicleImageMatcher
import dev.payton.betterblue.data.VehicleTitleStyle
import dev.payton.betterblue.data.formatChargingDuration
import dev.payton.betterblue.ui.theme.ExpressiveMotion
import dev.payton.betterblue.ui.theme.GoogleSansRoundedFontFamily
import dev.payton.betterblue.ui.theme.tabular
import dev.payton.betterblue.ui.theme.targetAxes
import dev.payton.betterblue.ui.theme.variableGoogleSansFlexFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Full-width Hero Car Showcase placed at the very top of the Vehicle Cockpit.
 * Renders either the user's custom car photo (original or ML Kit background-removed cutout)
 * or a model-matched bundled studio render over a subtle theme-adaptive studio stage.
 */
@Composable
fun HeroCarHeader(
    vehicle: VehicleDto,
    vehicles: List<VehicleDto>,
    status: VehicleStatusDto?,
    customPhoto: CustomCarPhoto?,
    titleStyle: VehicleTitleStyle,
    showVehicleSwitcherPill: Boolean,
    onSelectVehicle: (String) -> Unit,
    onCycleTitleStyle: () -> Unit,
    onOpenVehicleSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var switcherExpanded by remember { mutableStateOf(false) }

    val floorShadow = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)

    val vehicleTitle = buildString {
        vehicle.modelYear?.let { append("$it ") }
        append(vehicle.model)
    }
    val lockLabel = when {
        status == null -> "Checking status…"
        status.lockStatus.equals("locked", ignoreCase = true) -> "Locked"
        status.lockStatus.equals("unlocked", ignoreCase = true) -> "Unlocked"
        else -> status.lockStatus.replaceFirstChar { it.uppercase() }
    }
    val freshness = formatHeroFreshness(status?.lastUpdatedMs)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("hero_car_showcase"),
    ) {
        // Top header bar: Model / switcher + lock & freshness + Customize Photo button
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 0.dp, top = 4.dp),
        ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val targetAxes = titleStyle.targetAxes()
                        val animatedWeight by animateFloatAsState(
                            targetValue = targetAxes.weight,
                            animationSpec = ExpressiveMotion.defaultSpatial(),
                            label = "title_var_wght",
                        )
                        val animatedWidth by animateFloatAsState(
                            targetValue = targetAxes.width,
                            animationSpec = ExpressiveMotion.defaultSpatial(),
                            label = "title_var_wdth",
                        )
                        val animatedRoundness by animateFloatAsState(
                            targetValue = targetAxes.roundness,
                            animationSpec = ExpressiveMotion.defaultSpatial(),
                            label = "title_var_rond",
                        )
                        // Quantize gently to keep frame-by-frame Typeface cache crisp and 60-120fps fluid
                        val qWeight = ((animatedWeight / 5f).roundToInt() * 5).coerceIn(100, 1000)
                        val qWidth = animatedWidth.roundToInt().coerceIn(25, 151).toFloat()
                        val qRound = ((animatedRoundness / 2f).roundToInt() * 2).coerceIn(0, 100).toFloat()
                        val morphingFamily = remember(qWeight, qWidth, qRound) {
                            variableGoogleSansFlexFamily(
                                weight = qWeight.toFloat(),
                                width = qWidth,
                                roundness = qRound,
                            )
                        }

                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clip(MaterialTheme.shapes.small)
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clickable(onClick = onCycleTitleStyle)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                                .semantics {
                                    contentDescription = "$vehicleTitle, style ${titleStyle.label}. Tap to cycle style."
                                }
                                .testTag("vehicle_title_style_tap"),
                        ) {
                            Text(
                                text = vehicleTitle,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = morphingFamily,
                                    fontWeight = FontWeight(qWeight),
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (showVehicleSwitcherPill && vehicles.size > 1) {
                            Box {
                                TooltipIconButton(
                                    tooltip = "Switch vehicle",
                                    icon = Icons.Outlined.ArrowDropDown,
                                    onClick = { switcherExpanded = true },
                                    modifier = Modifier.testTag("vehicle_switcher_pill"),
                                )
                                DropdownMenu(
                                    expanded = switcherExpanded,
                                    onDismissRequest = { switcherExpanded = false },
                                ) {
                                    vehicles.forEach { v ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = buildString {
                                                        v.modelYear?.let { append("$it ") }
                                                        append(v.model)
                                                    },
                                                )
                                            },
                                            onClick = {
                                                switcherExpanded = false
                                                onSelectVehicle(v.vin)
                                            },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .defaultMinSize(minHeight = 48.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Text(
                        text = "$lockLabel · $freshness",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }

            // Car visual stage (tappable to open Vehicle Details, Health, Charging & Photo sheet)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(196.dp)
                    .minimumInteractiveComponentSize()
                    .clickable(onClick = onOpenVehicleSheet)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .semantics { contentDescription = "Open details and settings for $vehicleTitle" }
                    .testTag("hero_car_image_tap"),
            ) {
                val showFloorShadow = customPhoto == null || customPhoto.removeBackground
                if (showFloorShadow) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 36.dp, vertical = 6.dp),
                    ) {
                        if (size.minDimension <= 0f) return@Canvas
                        drawOval(
                            brush = Brush.radialGradient(
                                colors = listOf(floorShadow, Color.Transparent),
                                center = Offset(size.width / 2f, size.height / 2f),
                                radius = (size.width / 2f).coerceAtLeast(1f),
                            ),
                            topLeft = Offset(0f, size.height * 0.2f),
                            size = Size(size.width, size.height * 0.65f),
                        )
                    }
                }

                VehicleCarImage(
                    vehicle = vehicle,
                    customPhoto = customPhoto,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = if (customPhoto != null && !customPhoto.removeBackground) 8.dp else 4.dp,
                            vertical = 6.dp,
                        ),
                )
            }
    }
}

/**
 * Shared car image loader used both in [HeroCarHeader] and [ResponsiveCarPhotoSheet].
 */
@Composable
fun VehicleCarImage(
    vehicle: VehicleDto,
    customPhoto: CustomCarPhoto?,
    modifier: Modifier = Modifier,
) {
    val activePath = customPhoto?.activePath
    val updatedAtMs = customPhoto?.updatedAtMs ?: 0L
    val cachedBitmap = remember(activePath, updatedAtMs) {
        activePath?.takeIf { it.isNotBlank() }
            ?.let { CarPhotoBitmapCache.get(it, updatedAtMs)?.asImageBitmap() }
    }
    val customBitmap by produceState<ImageBitmap?>(
        initialValue = cachedBitmap,
        key1 = activePath,
        key2 = updatedAtMs,
    ) {
        if (cachedBitmap != null) {
            value = cachedBitmap
            return@produceState
        }
        value = if (!activePath.isNullOrBlank()) {
            withContext(Dispatchers.Default) {
                CarPhotoBitmapCache.getOrDecode(activePath, updatedAtMs)?.asImageBitmap()
            }
        } else {
            null
        }
    }

    val fallbackRes = remember(vehicle.model, vehicle.fuelType) {
        VehicleImageMatcher.resolveDrawableRes(vehicle.model, vehicle.fuelType)
    }
    val hasOpaquePhoto = customBitmap != null && customPhoto?.removeBackground == false

    Crossfade(
        targetState = customBitmap to fallbackRes,
        label = "car_image_crossfade",
        modifier = modifier,
    ) { (bitmap, drawableRes) ->
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = vehicle.model,
                contentScale = if (hasOpaquePhoto) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (hasOpaquePhoto) Modifier.clip(MaterialTheme.shapes.large) else Modifier),
            )
        } else {
            Image(
                painter = painterResource(id = drawableRes),
                contentDescription = vehicle.model,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Sleek horizontal battery / fuel progress bar directly underneath the Hero Car Showcase.
 * Displays percentage, estimated range, live charging stats, and a target charge limit tick marker.
 */
@Composable
fun HeroChargeBar(
    status: VehicleStatusDto?,
    distanceUnit: DistanceDisplayUnit,
    preferRangeOverPercent: Boolean,
    onToggleStatPriority: () -> Unit,
    onOpenChargingSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ev = status?.evStatus
    val gas = status?.gasRange
    val primaryPercent = (ev?.evRange?.percentage ?: gas?.percentage ?: 0.0).coerceIn(0.0, 100.0)
    val isEvPrimary = ev != null
    val isCharging = ev?.charging == true
    val isPluggedIn = ev?.pluggedIn == true
    val isWaitingScheduled = ev?.waitingForScheduledCharge == true
    val targetSoc = if (ev != null) {
        if (ev.plugType == 1) ev.targetSocDC else ev.targetSocAC
    } else {
        null
    }?.takeIf { it in 1.0..100.0 }

    val percentText = if (status != null) "${primaryPercent.roundToInt()}%" else "--%"
    val rangeText = when {
        ev != null -> distanceUnit.formatCompact(ev.evRange.range.length, ev.evRange.range.units)
        gas != null -> distanceUnit.formatCompact(gas.range.length, gas.range.units)
        else -> "--${distanceUnit.abbreviation}"
    }
    val headlineStat = if (preferRangeOverPercent) rangeText else percentText
    val secondaryStat = if (preferRangeOverPercent) percentText else rangeText

    val animatedProgress by animateFloatAsState(
        targetValue = (primaryPercent / 100.0).toFloat(),
        animationSpec = ExpressiveMotion.defaultSpatial(),
        label = "charge_bar_progress",
    )
    val animatedTargetSoc by animateFloatAsState(
        targetValue = ((targetSoc ?: 0.0) / 100.0).toFloat(),
        animationSpec = ExpressiveMotion.defaultSpatial(),
        label = "charge_limit_progress",
    )
    // Smoothly unfurls the Material 3 wave with expressive spring physics when charging starts
    val waveMorph by animateFloatAsState(
        targetValue = if (isCharging) 1f else 0f,
        animationSpec = ExpressiveMotion.defaultSpatial(),
        label = "charge_bar_wave_morph",
    )

    val infiniteTransition = rememberInfiniteTransition(label = "charge_bar_wave")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "charge_bar_wave_phase",
    )

    val trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val activeColor by animateColorAsState(
        targetValue = when {
            status == null -> MaterialTheme.colorScheme.outlineVariant
            primaryPercent <= 15.0 -> MaterialTheme.colorScheme.error
            isCharging -> MaterialTheme.colorScheme.secondary
            else -> MaterialTheme.colorScheme.primary
        },
        animationSpec = ExpressiveMotion.defaultEffects(),
        label = "charge_bar_color",
    )
    val limitMarkerColor = MaterialTheme.colorScheme.onSurface

    val a11ySummary = buildString {
        if (status == null) {
            append("Vehicle charge loading")
        } else {
            append(if (isEvPrimary) "Battery " else "Fuel ")
            append("${primaryPercent.roundToInt()} percent, range $rangeText")
            if (targetSoc != null) append(", charge limit ${targetSoc.roundToInt()} percent")
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .semantics { contentDescription = a11ySummary }
            .testTag("hero_charge_bar"),
    ) {
        // Top row: Tappable % / Range priority swap | Charging status pill
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clickable(onClick = onToggleStatPriority)
                    .pointerHoverIcon(PointerIcon.Hand)
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .semantics { contentDescription = "Swap battery percent and range display priority" }
                    .testTag("charge_stat_priority_toggle"),
            ) {
                AnimatedContent(
                    targetState = headlineStat,
                    transitionSpec = {
                        (slideInVertically(ExpressiveMotion.fastSpatial()) { it / 3 } + fadeIn(ExpressiveMotion.fastEffects())) togetherWith
                            (slideOutVertically(ExpressiveMotion.fastSpatial()) { -it / 3 } + fadeOut(ExpressiveMotion.fastEffects()))
                    },
                    label = "charge_primary_stat_swap",
                ) { primaryText ->
                    Text(
                        text = primaryText,
                        style = MaterialTheme.typography.headlineLarge
                            .tabular()
                            .copy(
                                fontFamily = GoogleSansRoundedFontFamily,
                                fontWeight = FontWeight.Bold,
                            ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("charge_primary_stat"),
                    )
                }
                AnimatedContent(
                    targetState = secondaryStat,
                    transitionSpec = {
                        (slideInVertically(ExpressiveMotion.fastSpatial()) { -it / 3 } + fadeIn(ExpressiveMotion.fastEffects())) togetherWith
                            (slideOutVertically(ExpressiveMotion.fastSpatial()) { it / 3 } + fadeOut(ExpressiveMotion.fastEffects()))
                    },
                    label = "charge_secondary_stat_swap",
                ) { secText ->
                    Text(
                        text = secText,
                        style = MaterialTheme.typography.titleMedium.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(bottom = 4.dp)
                            .testTag("charge_secondary_stat"),
                    )
                }
            }

            // Right side above the charge bar: clean tappable Time Remaining (opens Charging Sheet)
            val timeRemainingLabel = when {
                ev == null -> null
                isCharging && ev.chargeTimeSeconds > 0L -> "${formatChargingDuration(ev.chargeTimeSeconds)} left"
                isCharging -> "Charging…"
                isWaitingScheduled -> "Scheduled"
                isPluggedIn -> "Plugged in"
                else -> null
            }
            if (timeRemainingLabel != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.small)
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(onClick = onOpenChargingSheet)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .semantics { contentDescription = "$timeRemainingLabel. Tap for charging details and time estimator." }
                        .testTag("charge_time_remaining_tap"),
                ) {
                    Text(
                        text = timeRemainingLabel,
                        style = MaterialTheme.typography.titleSmall.tabular().copy(fontWeight = FontWeight.Medium),
                        color = if (isCharging) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = if (isCharging) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        // Material 3 Expressive wiggly progress bar while charging; smoothly morphs to flat capsule when idle
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp),
        ) {
            if (size.minDimension <= 0f) return@Canvas
            val centerY = size.height / 2f

            if (waveMorph > 0.02f) {
                val clampedMorph = waveMorph.coerceIn(0f, 1.15f)
                val strokePx = (12.dp.toPx() + (6.dp.toPx() - 12.dp.toPx()) * clampedMorph.coerceAtMost(1f))
                val amplitudePx = (4.dp.toPx() * clampedMorph).coerceAtMost((size.height - strokePx) / 2f - 1f).coerceAtLeast(0f)
                val wavelengthPx = 28.dp.toPx()
                val padX = strokePx / 2f
                val usableW = (size.width - strokePx).coerceAtLeast(1f)
                val fillEndX = padX + (usableW * animatedProgress.coerceIn(0f, 1f)).coerceIn(strokePx, usableW)
                val gapPx = 8.dp.toPx() * clampedMorph.coerceAtMost(1f)

                // Remaining flat track segment after the active wave
                val trackStartX = (fillEndX + gapPx).coerceAtMost(size.width - padX)
                if (trackStartX < size.width - padX) {
                    drawLine(
                        color = trackColor,
                        start = Offset(trackStartX, centerY),
                        end = Offset(size.width - padX, centerY),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round,
                    )
                }

                // Active animated Material 3 Expressive wavy path
                if (animatedProgress > 0f) {
                    val wavePath = Path()
                    val stepPx = 2.dp.toPx().coerceAtLeast(1f)
                    var x = padX
                    var first = true
                    while (x <= fillEndX) {
                        val theta = ((x - padX) / wavelengthPx) * (2.0 * PI) - wavePhase
                        val y = centerY + (amplitudePx * sin(theta)).toFloat()
                        if (first) {
                            wavePath.moveTo(x, y)
                            first = false
                        } else {
                            wavePath.lineTo(x, y)
                        }
                        if (x == fillEndX) break
                        x = (x + stepPx).coerceAtMost(fillEndX)
                    }
                    drawPath(
                        path = wavePath,
                        color = activeColor,
                        style = Stroke(
                            width = strokePx,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )
                }
            } else {
                val barHeight = 12.dp.toPx().coerceAtMost(size.height)
                val barTop = (size.height - barHeight) / 2f
                val corner = CornerRadius(barHeight / 2f, barHeight / 2f)

                // Flat track
                drawRoundRect(
                    color = trackColor,
                    topLeft = Offset(0f, barTop),
                    size = Size(size.width, barHeight),
                    cornerRadius = corner,
                )

                // Flat active fill
                if (status != null && animatedProgress > 0f) {
                    val fillW = (size.width * animatedProgress).coerceAtLeast(barHeight)
                    drawRoundRect(
                        color = activeColor,
                        topLeft = Offset(0f, barTop),
                        size = Size(fillW.coerceAtMost(size.width), barHeight),
                        cornerRadius = corner,
                    )
                }
            }

            // Target Charge Limit tick marker (smoothly animates when limits change)
            if (targetSoc != null) {
                val tickX = (size.width * animatedTargetSoc.coerceIn(0f, 1f))
                    .coerceIn(4.dp.toPx(), size.width - 4.dp.toPx())
                drawLine(
                    color = limitMarkerColor,
                    start = Offset(tickX, 1.dp.toPx()),
                    end = Offset(tickX, size.height - 1.dp.toPx()),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }

            // Footer metadata row: Charge Limit and optional PHEV gas summary (AC/DC summary removed)
            val hasFooter = targetSoc != null || (ev != null && gas != null && gas.percentage > 0.0)
            if (hasFooter) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val leftMeta = when {
                        targetSoc != null && ev?.plugType == 1 -> "DC Limit ${targetSoc.roundToInt()}%"
                        targetSoc != null -> "Charge Limit ${targetSoc.roundToInt()}%"
                        else -> ""
                    }
                    if (leftMeta.isNotEmpty()) {
                        Text(
                            text = leftMeta,
                            style = MaterialTheme.typography.labelMedium.tabular(),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    if (ev != null && gas != null && gas.percentage > 0.0) {
                        ChargeStatusPill(
                            icon = Icons.Outlined.LocalGasStation,
                            text = "Gas ${gas.percentage.roundToInt()}% · ${distanceUnit.formatCompact(gas.range.length, gas.range.units)}",
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
    }
}

@Composable
private fun ChargeStatusPill(
    icon: ImageVector,
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = containerColor,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium.tabular(),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun formatHeroFreshness(lastUpdatedMs: Long?): String {
    if (lastUpdatedMs == null || lastUpdatedMs <= 0L) return "Not synced yet"
    val diffSec = ((System.currentTimeMillis() - lastUpdatedMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60 -> "Just now"
        diffSec < 3600 -> "Updated ${diffSec / 60}m ago"
        diffSec < 86_400 -> "Updated ${diffSec / 3600}h ago"
        else -> SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(lastUpdatedMs))
    }
}
