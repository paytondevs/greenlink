package dev.payton.betterblue.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.CircularProgressIndicator
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import dev.payton.betterblue.BetterBlueApplication
import dev.payton.betterblue.R
import dev.payton.betterblue.data.formatChargingDuration
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Material 3 Expressive Range & Charge home screen widget:
 * Range, Battery/Fuel percentage, and live Charging status.
 *
 * - In 2×2: Framed inside a 12-Sided Scalloped Cookie Material Shape with an inner
 *   radial progress ring, bold hero range & percentage, and charging status.
 * - In 4×1: Adapts into an expressive Pill with a mini 12-Sided Cookie % badge.
 * - In 3×2, 4×2, and 2×3: Adapts into an expressive Squircle container featuring
 *   Greenlink's signature M3 Expressive wavy (charging) / capsule (idle) progress bar
 *   with target charge limit tick and manual refresh button.
 */
class VehicleRangeWidget : GlanceAppWidget() {

    companion object {
        val SIZE_COMPACT_2X2 = DpSize(130.dp, 130.dp)
        val SIZE_WIDE_STRIP_4X1 = DpSize(250.dp, 64.dp)
        val SIZE_MEDIUM_3X2 = DpSize(220.dp, 130.dp)
        val SIZE_WIDE_4X2 = DpSize(300.dp, 130.dp)
        val SIZE_TALL_2X3 = DpSize(130.dp, 210.dp)
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(
            SIZE_COMPACT_2X2,
            SIZE_WIDE_STRIP_4X1,
            SIZE_MEDIUM_3X2,
            SIZE_WIDE_4X2,
            SIZE_TALL_2X3,
        ),
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = (context.applicationContext as? BetterBlueApplication)?.createWidgetSnapshotStore()
            ?: DataStoreWidgetSnapshotStore(context.applicationContext)
        val initialSnapshot = runCatching { store.load() }.getOrDefault(WidgetStateSnapshot())

        provideContent {
            val snapshot by store.snapshotFlow.collectAsState(initial = initialSnapshot)
            GreenlinkGlanceTheme {
                VehicleRangeWidgetContent(
                    snapshot = snapshot,
                    size = LocalSize.current,
                )
            }
        }
    }
}

class VehicleRangeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = VehicleRangeWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        runCatching { WidgetRefreshWorker.ensurePeriodicScheduled(context.applicationContext) }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        runCatching { WidgetRefreshWorker.cancelPeriodicIfNoWidgets(context.applicationContext) }
    }
}

internal enum class RangeLayoutMode {
    COMPACT_2X2,
    WIDE_STRIP_4X1,
    MEDIUM_3X2,
    WIDE_4X2,
    TALL_2X3,
}

internal fun resolveRangeLayoutMode(size: DpSize): RangeLayoutMode = when {
    size.height < 96.dp && size.width >= 190.dp -> RangeLayoutMode.WIDE_STRIP_4X1
    size.width >= 285.dp && size.height >= 105.dp -> RangeLayoutMode.WIDE_4X2
    size.width >= 195.dp && size.height >= 105.dp -> RangeLayoutMode.MEDIUM_3X2
    size.height >= 185.dp && size.width < 195.dp -> RangeLayoutMode.TALL_2X3
    else -> RangeLayoutMode.COMPACT_2X2
}

internal data class RangeWidgetDisplayModel(
    val vehicleName: String,
    val displayName: String,
    val vin: String,
    val isEvPrimary: Boolean,
    val percent: Double,
    val percentText: String,
    val rangeText: String,
    val headlineText: String,
    val secondaryText: String,
    val compactChargingStatus: String,
    val detailedChargingStatus: String,
    val chargeLimitLabel: String?,
    val phevGasLabel: String?,
    val freshnessLabel: String,
    val isCharging: Boolean,
    val isPluggedIn: Boolean,
    val isLowBattery: Boolean,
    val targetSocPercent: Double?,
)

internal fun buildRangeDisplayModel(
    snapshot: WidgetStateSnapshot,
    vehicle: WidgetVehicleSnapshot,
    nowMs: Long = System.currentTimeMillis(),
): RangeWidgetDisplayModel {
    val status = vehicle.status
    val ev = status?.evStatus
    val gas = status?.gasRange
    val isEvPrimary = ev != null || vehicle.hasElectricCapability
    val rawPercent = (ev?.evRange?.percentage ?: gas?.percentage ?: 0.0).coerceIn(0.0, 100.0)
    val isCharging = ev?.charging == true
    val isPluggedIn = ev?.pluggedIn == true
    val isWaitingScheduled = ev?.waitingForScheduledCharge == true
    val isLowBattery = status != null && rawPercent <= 15.0

    val targetSoc = if (ev != null) {
        if (ev.plugType == 1) ev.targetSocDC else ev.targetSocAC
    } else {
        null
    }?.takeIf { it in 10.0..100.0 }

    val percentText = if (status != null) "${rawPercent.roundToInt()}%" else "--%"
    val rangeText = when {
        ev != null -> snapshot.distanceUnit.format(ev.evRange.range.length, ev.evRange.range.units)
        gas != null -> snapshot.distanceUnit.format(gas.range.length, gas.range.units)
        else -> "-- ${snapshot.distanceUnit.abbreviation}"
    }
    val headlineText = if (snapshot.preferRangeOverPercent) rangeText else percentText
    val secondaryText = if (snapshot.preferRangeOverPercent) percentText else rangeText

    val compactChargingStatus = when {
        status == null -> "Syncing…"
        ev == null -> "Fuel"
        isCharging && ev.chargeTimeSeconds > 0L -> formatChargingDuration(ev.chargeTimeSeconds) + " left"
        isCharging -> "Charging"
        isWaitingScheduled -> "Scheduled"
        isPluggedIn -> "Plugged in"
        else -> "Unplugged"
    }

    val detailedChargingStatus = when {
        status == null -> "Updating status…"
        ev == null -> "Fuel tank"
        isCharging -> buildString {
            append("Charging")
            if (ev.chargeSpeed > 0.1) {
                append(" · ")
                append(String.format(Locale.US, "%.1f kW", ev.chargeSpeed))
            }
            if (ev.chargeTimeSeconds > 0L) {
                append(" · ")
                append(formatChargingDuration(ev.chargeTimeSeconds))
                append(" left")
            }
        }
        isWaitingScheduled -> "Waiting for schedule"
        isPluggedIn -> "Plugged in · ${ev.plugLabel}"
        else -> "Unplugged"
    }

    val chargeLimitLabel = when {
        targetSoc != null && ev?.plugType == 1 -> "DC Limit ${targetSoc.roundToInt()}%"
        targetSoc != null -> "Limit ${targetSoc.roundToInt()}%"
        else -> null
    }

    val phevGasLabel = if (ev != null && gas != null && gas.percentage > 0.0) {
        "Gas ${gas.percentage.roundToInt()}% · ${snapshot.distanceUnit.formatCompact(gas.range.length, gas.range.units)}"
    } else {
        null
    }

    val freshness = formatWidgetFreshness(status?.lastUpdatedMs, nowMs)

    return RangeWidgetDisplayModel(
        vehicleName = vehicle.model,
        displayName = vehicle.displayName,
        vin = vehicle.vin,
        isEvPrimary = isEvPrimary,
        percent = rawPercent,
        percentText = percentText,
        rangeText = rangeText,
        headlineText = headlineText,
        secondaryText = secondaryText,
        compactChargingStatus = compactChargingStatus,
        detailedChargingStatus = detailedChargingStatus,
        chargeLimitLabel = chargeLimitLabel,
        phevGasLabel = phevGasLabel,
        freshnessLabel = freshness,
        isCharging = isCharging,
        isPluggedIn = isPluggedIn,
        isLowBattery = isLowBattery,
        targetSocPercent = targetSoc,
    )
}

@Composable
internal fun VehicleRangeWidgetContent(
    snapshot: WidgetStateSnapshot,
    size: DpSize,
) {
    val context = LocalContext.current
    val mode = resolveRangeLayoutMode(size)
    val vehicle = snapshot.activeVehicle

    if (!snapshot.isSignedIn || vehicle == null) {
        RangeSignedOutContent(context = context, mode = mode)
        return
    }

    val model = buildRangeDisplayModel(snapshot, vehicle)
    val accentContainer: ColorProvider = when {
        model.isLowBattery -> GlanceTheme.colors.errorContainer
        model.isCharging -> GlanceTheme.colors.secondaryContainer
        else -> GlanceTheme.colors.primaryContainer
    }
    val accentContent: ColorProvider = when {
        model.isLowBattery -> GlanceTheme.colors.onErrorContainer
        model.isCharging -> GlanceTheme.colors.onSecondaryContainer
        else -> GlanceTheme.colors.onPrimaryContainer
    }

    when (mode) {
        RangeLayoutMode.COMPACT_2X2 -> RangeCompact2x2Cookie(
            context = context,
            model = model,
            containerColor = accentContainer,
            contentColor = accentContent,
        )
        RangeLayoutMode.WIDE_STRIP_4X1 -> RangeWideStrip4x1Pill(
            context = context,
            snapshot = snapshot,
            model = model,
            badgeContainer = accentContainer,
            badgeContent = accentContent,
        )
        RangeLayoutMode.MEDIUM_3X2 -> RangeExpandedSquircle(
            context = context,
            snapshot = snapshot,
            model = model,
            badgeContainer = accentContainer,
            badgeContent = accentContent,
            isWide = false,
        )
        RangeLayoutMode.WIDE_4X2 -> RangeExpandedSquircle(
            context = context,
            snapshot = snapshot,
            model = model,
            badgeContainer = accentContainer,
            badgeContent = accentContent,
            isWide = true,
        )
        RangeLayoutMode.TALL_2X3 -> RangeTall2x3Squircle(
            context = context,
            snapshot = snapshot,
            model = model,
            cookieContainer = accentContainer,
            cookieContent = accentContent,
        )
    }
}

/**
 * 2×2 Range configuration: 12-Sided Scalloped Cookie Material Shape with inner radial
 * progress ring, charging/fuel icon, bold range + percentage, and charging status.
 */
@Composable
private fun RangeCompact2x2Cookie(
    context: Context,
    model: RangeWidgetDisplayModel,
    containerColor: ColorProvider,
    contentColor: ColorProvider,
) {
    val openAction = actionStartActivity(
        openAppIntent(
            context = context,
            vin = model.vin,
            openChargingSheet = model.isCharging || model.isPluggedIn,
        ),
    )
    val ringBitmap = WidgetShapeGeometry.renderCookieRingGaugeBitmap(
        context = context,
        percent = model.percent,
        isCharging = model.isCharging,
        isLowBattery = model.isLowBattery,
        targetSocPercent = model.targetSocPercent,
        sizePx = 220,
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(2.dp)
            .semantics {
                contentDescription = "${model.vehicleName}: ${model.rangeText}, ${model.percentText}, ${model.compactChargingStatus}"
            }
            .clickable(openAction),
    ) {
        Image(
            provider = ImageProvider(R.drawable.widget_shape_cookie_12),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(containerColor),
            modifier = GlanceModifier.fillMaxSize(),
        )
        Image(
            provider = ImageProvider(ringBitmap),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = GlanceModifier.fillMaxSize(),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
            modifier = GlanceModifier.padding(20.dp),
        ) {
            Image(
                provider = ImageProvider(
                    if (model.isEvPrimary) R.drawable.ic_widget_charge else R.drawable.ic_widget_gas,
                ),
                contentDescription = null,
                colorFilter = ColorFilter.tint(contentColor),
                modifier = GlanceModifier.size(16.dp),
            )
            Text(
                text = model.headlineText,
                maxLines = 1,
                style = TextStyle(
                    color = contentColor,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                ),
            )
            Text(
                text = model.secondaryText,
                maxLines = 1,
                style = TextStyle(
                    color = contentColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                ),
            )
            Spacer(GlanceModifier.height(2.dp))
            Text(
                text = model.compactChargingStatus,
                maxLines = 1,
                style = TextStyle(
                    color = contentColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                ),
            )
        }
    }
}

/**
 * 4×1 Range configuration: expressive Pill with a mini 12-Sided Cookie % badge on the left,
 * bold range + charging status + slim bar in the middle, and Refresh on the right.
 */
@Composable
private fun RangeWideStrip4x1Pill(
    context: Context,
    snapshot: WidgetStateSnapshot,
    model: RangeWidgetDisplayModel,
    badgeContainer: ColorProvider,
    badgeContent: ColorProvider,
) {
    val openAction = actionStartActivity(
        openAppIntent(context, vin = model.vin, openChargingSheet = model.isCharging || model.isPluggedIn),
    )
    val refreshAction = actionRunCallback<RefreshWidgetActionCallback>(
        actionParametersOf(WidgetActionParams.VIN to model.vin),
    )
    val barBitmap = WidgetShapeGeometry.renderExpressiveProgressBarBitmap(
        context = context,
        percent = model.percent,
        isCharging = model.isCharging,
        isLowBattery = model.isLowBattery,
        targetSocPercent = model.targetSocPercent,
        widthPx = 300,
        heightPx = 22,
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = GlanceModifier.fillMaxSize().padding(2.dp),
    ) {
        Image(
            provider = ImageProvider(R.drawable.widget_shape_pill),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            colorFilter = ColorFilter.tint(GlanceTheme.colors.widgetBackground),
            modifier = GlanceModifier.fillMaxSize(),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            // Mini 12-Sided Cookie badge with percentage
            Box(
                contentAlignment = Alignment.Center,
                modifier = GlanceModifier.size(48.dp).clickable(openAction),
            ) {
                Image(
                    provider = ImageProvider(R.drawable.widget_shape_cookie_12),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(badgeContainer),
                    modifier = GlanceModifier.fillMaxSize(),
                )
                Text(
                    text = model.percentText,
                    maxLines = 1,
                    style = TextStyle(
                        color = badgeContent,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    ),
                )
            }
            Spacer(GlanceModifier.width(10.dp))
            Column(
                verticalAlignment = Alignment.CenterVertically,
                modifier = GlanceModifier.defaultWeight().clickable(openAction),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = GlanceModifier.fillMaxWidth(),
                ) {
                    Text(
                        text = model.rangeText,
                        maxLines = 1,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                    Spacer(GlanceModifier.width(6.dp))
                    Text(
                        text = model.compactChargingStatus,
                        maxLines = 1,
                        style = TextStyle(
                            color = if (model.isCharging) {
                                GlanceTheme.colors.secondary
                            } else {
                                GlanceTheme.colors.onSurfaceVariant
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                    )
                }
                Spacer(GlanceModifier.height(4.dp))
                Image(
                    provider = ImageProvider(barBitmap),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = GlanceModifier.fillMaxWidth().height(10.dp),
                )
            }
            Spacer(GlanceModifier.width(8.dp))
            WidgetRefreshButton(
                isRefreshing = snapshot.isRefreshing,
                onClick = refreshAction,
                sizeDp = 42,
            )
        }
    }
}

/**
 * 3×2 and 4×2 Range configurations: expressive Squircle card with header, hero range + %,
 * charging status badge, mini Cookie emblem, and M3 Expressive wavy/capsule progress bar.
 */
@Composable
private fun RangeExpandedSquircle(
    context: Context,
    snapshot: WidgetStateSnapshot,
    model: RangeWidgetDisplayModel,
    badgeContainer: ColorProvider,
    badgeContent: ColorProvider,
    isWide: Boolean,
) {
    val openAction = actionStartActivity(
        openAppIntent(context, vin = model.vin, openChargingSheet = model.isCharging || model.isPluggedIn),
    )
    val refreshAction = actionRunCallback<RefreshWidgetActionCallback>(
        actionParametersOf(WidgetActionParams.VIN to model.vin),
    )
    val barBitmap = WidgetShapeGeometry.renderExpressiveProgressBarBitmap(
        context = context,
        percent = model.percent,
        isCharging = model.isCharging,
        isLowBattery = model.isLowBattery,
        targetSocPercent = model.targetSocPercent,
        widthPx = if (isWide) 540 else 360,
        heightPx = 36,
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = GlanceModifier.fillMaxSize().padding(2.dp),
    ) {
        Image(
            provider = ImageProvider(R.drawable.widget_shape_squircle),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            colorFilter = ColorFilter.tint(GlanceTheme.colors.widgetBackground),
            modifier = GlanceModifier.fillMaxSize(),
        )
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(horizontal = if (isWide) 16.dp else 14.dp, vertical = 12.dp)
                .clickable(openAction),
        ) {
            // Header row: vehicle name + freshness + refresh button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = GlanceModifier.fillMaxWidth(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = GlanceModifier.size(30.dp),
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.widget_shape_cookie_12),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        colorFilter = ColorFilter.tint(badgeContainer),
                        modifier = GlanceModifier.fillMaxSize(),
                    )
                    Image(
                        provider = ImageProvider(
                            if (model.isEvPrimary) R.drawable.ic_widget_charge else R.drawable.ic_widget_gas,
                        ),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(badgeContent),
                        modifier = GlanceModifier.size(16.dp),
                    )
                }
                Spacer(GlanceModifier.width(8.dp))
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(
                        text = if (isWide) model.displayName else model.vehicleName,
                        maxLines = 1,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                    Text(
                        text = model.freshnessLabel,
                        maxLines = 1,
                        style = TextStyle(
                            color = GlanceTheme.colors.onSurfaceVariant,
                            fontSize = 10.sp,
                        ),
                    )
                }
                WidgetRefreshButton(
                    isRefreshing = snapshot.isRefreshing,
                    onClick = refreshAction,
                    sizeDp = 34,
                )
            }

            Spacer(GlanceModifier.defaultWeight())

            // Hero stat row: Range & % + Charging status
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = GlanceModifier.fillMaxWidth(),
            ) {
                Text(
                    text = model.headlineText,
                    maxLines = 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = if (isWide) 28.sp else 24.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                )
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    text = model.secondaryText,
                    maxLines = 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = if (isWide) 15.sp else 14.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    modifier = GlanceModifier.padding(bottom = 3.dp),
                )
                Spacer(GlanceModifier.defaultWeight())
                Text(
                    text = if (isWide) model.detailedChargingStatus else model.compactChargingStatus,
                    maxLines = 1,
                    style = TextStyle(
                        color = when {
                            model.isLowBattery -> GlanceTheme.colors.error
                            model.isCharging -> GlanceTheme.colors.secondary
                            else -> GlanceTheme.colors.onSurfaceVariant
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    modifier = GlanceModifier.padding(bottom = 3.dp),
                )
            }

            Spacer(GlanceModifier.height(6.dp))

            // Expressive wavy (charging) / capsule (idle) progress bar with limit tick
            Image(
                provider = ImageProvider(barBitmap),
                contentDescription = "${model.percentText} charge level",
                contentScale = ContentScale.FillBounds,
                modifier = GlanceModifier.fillMaxWidth().height(16.dp),
            )

            // Optional footer: charge limit & PHEV gas summary
            val footerLeft = model.chargeLimitLabel
            val footerRight = if (isWide) model.phevGasLabel else null
            if (footerLeft != null || footerRight != null) {
                Spacer(GlanceModifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = GlanceModifier.fillMaxWidth(),
                ) {
                    if (footerLeft != null) {
                        Text(
                            text = footerLeft,
                            maxLines = 1,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                    }
                    Spacer(GlanceModifier.defaultWeight())
                    if (footerRight != null) {
                        Text(
                            text = footerRight,
                            maxLines = 1,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                    }
                }
            }
        }
    }
}

/**
 * 2×3 Range configuration: tall Squircle container showcasing the 12-Sided Cookie
 * hero gauge on top and vehicle name + charging status + limit + refresh below.
 */
@Composable
private fun RangeTall2x3Squircle(
    context: Context,
    snapshot: WidgetStateSnapshot,
    model: RangeWidgetDisplayModel,
    cookieContainer: ColorProvider,
    cookieContent: ColorProvider,
) {
    val openAction = actionStartActivity(
        openAppIntent(context, vin = model.vin, openChargingSheet = model.isCharging || model.isPluggedIn),
    )
    val refreshAction = actionRunCallback<RefreshWidgetActionCallback>(
        actionParametersOf(WidgetActionParams.VIN to model.vin),
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = GlanceModifier.fillMaxSize().padding(2.dp),
    ) {
        Image(
            provider = ImageProvider(R.drawable.widget_shape_squircle),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            colorFilter = ColorFilter.tint(GlanceTheme.colors.widgetBackground),
            modifier = GlanceModifier.fillMaxSize(),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = GlanceModifier.fillMaxSize().padding(10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            ) {
                RangeCompact2x2Cookie(
                    context = context,
                    model = model,
                    containerColor = cookieContainer,
                    contentColor = cookieContent,
                )
            }
            Spacer(GlanceModifier.height(6.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = GlanceModifier.fillMaxWidth().clickable(openAction),
            ) {
                Text(
                    text = model.vehicleName,
                    maxLines = 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    ),
                )
                Text(
                    text = model.chargeLimitLabel ?: model.freshnessLabel,
                    maxLines = 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                    ),
                )
            }
            Spacer(GlanceModifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .semantics { contentDescription = "Refresh range and charge status" }
                    .clickable(refreshAction),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = GlanceModifier.fillMaxSize(),
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.widget_shape_pill),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.surfaceVariant),
                        modifier = GlanceModifier.fillMaxSize(),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (snapshot.isRefreshing) {
                            CircularProgressIndicator(
                                color = GlanceTheme.colors.primary,
                                modifier = GlanceModifier.size(14.dp),
                            )
                        } else {
                            Image(
                                provider = ImageProvider(R.drawable.ic_widget_refresh),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                                modifier = GlanceModifier.size(14.dp),
                            )
                        }
                        Spacer(GlanceModifier.width(4.dp))
                        Text(
                            text = if (snapshot.isRefreshing) "Syncing…" else "Refresh",
                            maxLines = 1,
                            style = TextStyle(
                                color = GlanceTheme.colors.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetRefreshButton(
    isRefreshing: Boolean,
    onClick: androidx.glance.action.Action,
    sizeDp: Int,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = GlanceModifier
            .size(sizeDp.dp)
            .semantics { contentDescription = "Refresh vehicle status" }
            .clickable(onClick),
    ) {
        Image(
            provider = ImageProvider(R.drawable.widget_shape_btn_circle),
            contentDescription = null,
            colorFilter = ColorFilter.tint(GlanceTheme.colors.surfaceVariant),
            modifier = GlanceModifier.fillMaxSize(),
        )
        if (isRefreshing) {
            CircularProgressIndicator(
                color = GlanceTheme.colors.primary,
                modifier = GlanceModifier.size(16.dp),
            )
        } else {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_refresh),
                contentDescription = null,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                modifier = GlanceModifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun RangeSignedOutContent(
    context: Context,
    mode: RangeLayoutMode,
) {
    val openAction = actionStartActivity(openAppIntent(context))
    val shapeRes = when (mode) {
        RangeLayoutMode.COMPACT_2X2 -> R.drawable.widget_shape_cookie_12
        RangeLayoutMode.WIDE_STRIP_4X1 -> R.drawable.widget_shape_pill
        else -> R.drawable.widget_shape_squircle
    }
    val scale = if (mode == RangeLayoutMode.COMPACT_2X2) ContentScale.Fit else ContentScale.FillBounds

    Box(
        contentAlignment = Alignment.Center,
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(2.dp)
            .semantics { contentDescription = "Sign in to Greenlink" }
            .clickable(openAction),
    ) {
        Image(
            provider = ImageProvider(shapeRes),
            contentDescription = null,
            contentScale = scale,
            colorFilter = ColorFilter.tint(GlanceTheme.colors.primaryContainer),
            modifier = GlanceModifier.fillMaxSize(),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
            modifier = GlanceModifier.padding(14.dp),
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_charge),
                contentDescription = null,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
                modifier = GlanceModifier.size(24.dp),
            )
            if (mode != RangeLayoutMode.WIDE_STRIP_4X1) {
                Spacer(GlanceModifier.height(4.dp))
            }
            Text(
                text = if (mode == RangeLayoutMode.COMPACT_2X2) "Sign in" else "Sign in to Greenlink",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onPrimaryContainer,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                ),
            )
        }
    }
}

internal fun formatWidgetFreshness(lastUpdatedMs: Long?, nowMs: Long = System.currentTimeMillis()): String {
    if (lastUpdatedMs == null || lastUpdatedMs <= 0L) return "Not synced yet"
    val diffSec = ((nowMs - lastUpdatedMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "Just now"
        diffSec < 3_600L -> "Updated ${diffSec / 60L}m ago"
        diffSec < 86_400L -> "Updated ${diffSec / 3_600L}h ago"
        else -> "Updated ${diffSec / 86_400L}d ago"
    }
}
