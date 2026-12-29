package dev.payton.betterblue.widget

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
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
import androidx.glance.action.Action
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
import dev.payton.betterblue.ui.screens.PendingConfirmedAction
import kotlin.math.roundToInt

/**
 * Material 3 Expressive Vehicle Controls home screen widget:
 * Unlock, Lock, Climate, and Charge.
 *
 * - In 2×2: Renders inside a 4-Leaf Clover Material Shape with strictly ONLY the 4 buttons.
 * - In 4×1: Adapts into a sleek horizontal Pill strip with the 4 buttons.
 * - In 3×2, 4×2, and 2×3: Adapts into an expressive Squircle container with vehicle status
 *   header and labeled control tiles.
 */
class VehicleControlsWidget : GlanceAppWidget() {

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
                VehicleControlsWidgetContent(
                    snapshot = snapshot,
                    size = LocalSize.current,
                )
            }
        }
    }
}

class VehicleControlsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = VehicleControlsWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        runCatching { WidgetRefreshWorker.ensurePeriodicScheduled(context.applicationContext) }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        runCatching { WidgetRefreshWorker.cancelPeriodicIfNoWidgets(context.applicationContext) }
    }
}

internal enum class ControlsLayoutMode {
    COMPACT_2X2,
    WIDE_STRIP_4X1,
    MEDIUM_3X2,
    WIDE_4X2,
    TALL_2X3,
}

internal fun resolveControlsLayoutMode(size: DpSize): ControlsLayoutMode = when {
    size.height < 96.dp && size.width >= 190.dp -> ControlsLayoutMode.WIDE_STRIP_4X1
    size.width >= 285.dp && size.height >= 105.dp -> ControlsLayoutMode.WIDE_4X2
    size.width >= 195.dp && size.height >= 105.dp -> ControlsLayoutMode.MEDIUM_3X2
    size.height >= 185.dp && size.width < 195.dp -> ControlsLayoutMode.TALL_2X3
    else -> ControlsLayoutMode.COMPACT_2X2
}

private data class ControlButtonSpec(
    val id: String,
    val label: String,
    val accessibilityLabel: String,
    @DrawableRes val iconRes: Int,
    val isActive: Boolean,
    val isLoading: Boolean,
    val isEnabled: Boolean,
    val activeContainerColor: ColorProvider,
    val activeContentColor: ColorProvider,
    val action: Action?,
)

@Composable
internal fun VehicleControlsWidgetContent(
    snapshot: WidgetStateSnapshot,
    size: DpSize,
) {
    val context = LocalContext.current
    val mode = resolveControlsLayoutMode(size)
    val vehicle = snapshot.activeVehicle

    if (!snapshot.isSignedIn || vehicle == null) {
        ControlsSignedOutContent(context = context, mode = mode)
        return
    }

    val status = vehicle.status
    val isLocked = status?.lockStatus.equals("locked", ignoreCase = true)
    val isUnlocked = status?.lockStatus.equals("unlocked", ignoreCase = true)
    val isClimateOn = status?.climateStatus?.airControlOn == true
    val isCharging = status?.evStatus?.charging == true
    val supportsCharge = vehicle.hasElectricCapability
    val pendingCmd = snapshot.isCommandPendingFor(vehicle.vin)

    val buttons = listOf(
        ControlButtonSpec(
            id = "unlock",
            label = "Unlock",
            accessibilityLabel = if (isUnlocked) "Unlock vehicle (currently unlocked)" else "Unlock vehicle",
            iconRes = R.drawable.ic_widget_unlock,
            isActive = isUnlocked,
            isLoading = pendingCmd == "unlock",
            isEnabled = pendingCmd == null,
            activeContainerColor = GlanceTheme.colors.primaryContainer,
            activeContentColor = GlanceTheme.colors.onPrimaryContainer,
            action = actionStartActivity(
                WidgetCommandActivity.createIntent(
                    context = context,
                    action = PendingConfirmedAction.UNLOCK,
                    vin = vehicle.vin,
                    vehicleName = vehicle.model,
                ),
            ),
        ),
        ControlButtonSpec(
            id = "lock",
            label = "Lock",
            accessibilityLabel = if (isLocked) "Lock vehicle (currently locked)" else "Lock vehicle",
            iconRes = R.drawable.ic_widget_lock,
            isActive = isLocked,
            isLoading = pendingCmd == "lock",
            isEnabled = pendingCmd == null,
            activeContainerColor = GlanceTheme.colors.primaryContainer,
            activeContentColor = GlanceTheme.colors.onPrimaryContainer,
            action = actionStartActivity(
                WidgetCommandActivity.createIntent(
                    context = context,
                    action = PendingConfirmedAction.LOCK,
                    vin = vehicle.vin,
                    vehicleName = vehicle.model,
                ),
            ),
        ),
        ControlButtonSpec(
            id = "climate",
            label = if (isClimateOn) "Stop" else "Climate",
            accessibilityLabel = if (isClimateOn) "Stop climate" else "Open climate controls",
            iconRes = R.drawable.ic_widget_climate,
            isActive = isClimateOn,
            isLoading = pendingCmd == "startClimate" || pendingCmd == "stopClimate",
            isEnabled = pendingCmd == null,
            activeContainerColor = GlanceTheme.colors.tertiaryContainer,
            activeContentColor = GlanceTheme.colors.onTertiaryContainer,
            action = if (isClimateOn) {
                actionRunCallback<StopClimateActionCallback>(
                    actionParametersOf(WidgetActionParams.VIN to vehicle.vin),
                )
            } else {
                actionStartActivity(
                    openAppIntent(
                        context = context,
                        vin = vehicle.vin,
                        openClimateSheet = true,
                    ),
                )
            },
        ),
        ControlButtonSpec(
            id = "charge",
            label = if (isCharging) "Stop" else "Charge",
            accessibilityLabel = when {
                !supportsCharge -> "Charging unavailable for gas vehicle"
                isCharging -> "Stop charging"
                else -> "Start charging"
            },
            iconRes = R.drawable.ic_widget_charge,
            isActive = isCharging && supportsCharge,
            isLoading = pendingCmd == "startCharge" || pendingCmd == "stopCharge",
            isEnabled = supportsCharge && pendingCmd == null,
            activeContainerColor = GlanceTheme.colors.secondaryContainer,
            activeContentColor = GlanceTheme.colors.onSecondaryContainer,
            action = if (supportsCharge) {
                actionStartActivity(
                    WidgetCommandActivity.createIntent(
                        context = context,
                        action = if (isCharging) {
                            PendingConfirmedAction.STOP_CHARGE
                        } else {
                            PendingConfirmedAction.START_CHARGE
                        },
                        vin = vehicle.vin,
                        vehicleName = vehicle.model,
                    ),
                )
            } else {
                null
            },
        ),
    )

    when (mode) {
        ControlsLayoutMode.COMPACT_2X2 -> ControlsCompact2x2Clover(buttons = buttons)
        ControlsLayoutMode.WIDE_STRIP_4X1 -> ControlsWideStrip4x1Pill(buttons = buttons)
        ControlsLayoutMode.MEDIUM_3X2 -> ControlsMedium3x2Squircle(
            context = context,
            snapshot = snapshot,
            vehicle = vehicle,
            buttons = buttons,
        )
        ControlsLayoutMode.WIDE_4X2 -> ControlsWide4x2Squircle(
            context = context,
            snapshot = snapshot,
            vehicle = vehicle,
            buttons = buttons,
        )
        ControlsLayoutMode.TALL_2X3 -> ControlsTall2x3Squircle(
            context = context,
            snapshot = snapshot,
            vehicle = vehicle,
            buttons = buttons,
        )
    }
}

/**
 * 2×2 Controls configuration: 4-Leaf Clover Material Shape containing strictly ONLY the 4 buttons.
 */
@Composable
private fun ControlsCompact2x2Clover(
    buttons: List<ControlButtonSpec>,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = GlanceModifier.fillMaxSize().padding(2.dp),
    ) {
        Image(
            provider = ImageProvider(R.drawable.widget_shape_clover_4leaf),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(GlanceTheme.colors.widgetBackground),
            modifier = GlanceModifier.fillMaxSize(),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
            modifier = GlanceModifier.fillMaxSize().padding(14.dp),
        ) {
            Row(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically,
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(3.dp),
                ) {
                    ExpressiveIconButton(spec = buttons[0], buttonSize = 48.dp)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(3.dp),
                ) {
                    ExpressiveIconButton(spec = buttons[1], buttonSize = 48.dp)
                }
            }
            Row(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically,
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(3.dp),
                ) {
                    ExpressiveIconButton(spec = buttons[2], buttonSize = 48.dp)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight().padding(3.dp),
                ) {
                    ExpressiveIconButton(spec = buttons[3], buttonSize = 48.dp)
                }
            }
        }
    }
}

/**
 * 4×1 Controls configuration: full stadium Pill container holding the 4 expressive buttons in a row.
 */
@Composable
private fun ControlsWideStrip4x1Pill(
    buttons: List<ControlButtonSpec>,
) {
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
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp),
        ) {
            buttons.forEach { spec ->
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                ) {
                    ExpressiveIconButton(spec = spec, buttonSize = 48.dp)
                }
            }
        }
    }
}

/**
 * 3×2 Controls configuration: expressive Squircle container with compact vehicle header + 2×2 labeled tiles.
 */
@Composable
private fun ControlsMedium3x2Squircle(
    context: Context,
    snapshot: WidgetStateSnapshot,
    vehicle: WidgetVehicleSnapshot,
    buttons: List<ControlButtonSpec>,
) {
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
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            ControlsHeaderRow(
                context = context,
                snapshot = snapshot,
                vehicle = vehicle,
                compact = true,
            )
            Spacer(GlanceModifier.height(6.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            ) {
                ExpressiveLabeledTile(
                    spec = buttons[0],
                    horizontal = true,
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                )
                Spacer(GlanceModifier.width(6.dp))
                ExpressiveLabeledTile(
                    spec = buttons[1],
                    horizontal = true,
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                )
            }
            Spacer(GlanceModifier.height(6.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            ) {
                ExpressiveLabeledTile(
                    spec = buttons[2],
                    horizontal = true,
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                )
                Spacer(GlanceModifier.width(6.dp))
                ExpressiveLabeledTile(
                    spec = buttons[3],
                    horizontal = true,
                    modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                )
            }
        }
    }
}

/**
 * 4×2 Controls configuration: expressive Squircle container with header + 4 side-by-side tall labeled buttons.
 */
@Composable
private fun ControlsWide4x2Squircle(
    context: Context,
    snapshot: WidgetStateSnapshot,
    vehicle: WidgetVehicleSnapshot,
    buttons: List<ControlButtonSpec>,
) {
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
            modifier = GlanceModifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            ControlsHeaderRow(
                context = context,
                snapshot = snapshot,
                vehicle = vehicle,
                compact = false,
            )
            Spacer(GlanceModifier.height(10.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            ) {
                buttons.forEachIndexed { index, spec ->
                    ExpressiveLabeledTile(
                        spec = spec,
                        horizontal = false,
                        modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                    )
                    if (index < buttons.lastIndex) {
                        Spacer(GlanceModifier.width(8.dp))
                    }
                }
            }
        }
    }
}

/**
 * 2×3 Controls configuration: tall Squircle container framing the vehicle title,
 * the 4-Leaf Clover button cluster, and a concise status footer.
 */
@Composable
private fun ControlsTall2x3Squircle(
    context: Context,
    snapshot: WidgetStateSnapshot,
    vehicle: WidgetVehicleSnapshot,
    buttons: List<ControlButtonSpec>,
) {
    val openAction = actionStartActivity(openAppIntent(context, vin = vehicle.vin))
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
            Text(
                text = vehicle.model,
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                ),
                modifier = GlanceModifier.fillMaxWidth().clickable(openAction),
            )
            Spacer(GlanceModifier.height(4.dp))
            Box(
                contentAlignment = Alignment.Center,
                modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            ) {
                ControlsCompact2x2Clover(buttons = buttons)
            }
            Spacer(GlanceModifier.height(4.dp))
            Text(
                text = buildControlsStatusSummary(snapshot, vehicle),
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                ),
                modifier = GlanceModifier.fillMaxWidth().clickable(openAction),
            )
        }
    }
}

@Composable
private fun ControlsHeaderRow(
    context: Context,
    snapshot: WidgetStateSnapshot,
    vehicle: WidgetVehicleSnapshot,
    compact: Boolean,
) {
    val openAction = actionStartActivity(openAppIntent(context, vin = vehicle.vin))
    val refreshAction = actionRunCallback<RefreshWidgetActionCallback>(
        actionParametersOf(WidgetActionParams.VIN to vehicle.vin),
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = GlanceModifier.fillMaxWidth(),
    ) {
        if (!compact) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = GlanceModifier.size(28.dp).clickable(openAction),
            ) {
                Image(
                    provider = ImageProvider(R.drawable.widget_shape_clover_4leaf),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.primaryContainer),
                    modifier = GlanceModifier.fillMaxSize(),
                )
                Image(
                    provider = ImageProvider(R.drawable.ic_widget_car),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
                    modifier = GlanceModifier.size(15.dp),
                )
            }
            Spacer(GlanceModifier.width(8.dp))
        }
        Column(
            modifier = GlanceModifier.defaultWeight().clickable(openAction),
        ) {
            Text(
                text = if (compact) vehicle.model else vehicle.displayName,
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = if (compact) 13.sp else 14.sp,
                    fontWeight = FontWeight.Bold,
                ),
            )
            Text(
                text = snapshot.recentError() ?: buildControlsStatusSummary(snapshot, vehicle),
                maxLines = 1,
                style = TextStyle(
                    color = if (snapshot.recentError() != null) {
                        GlanceTheme.colors.error
                    } else {
                        GlanceTheme.colors.onSurfaceVariant
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                ),
            )
        }
        if (!compact) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = GlanceModifier
                    .size(34.dp)
                    .semantics { contentDescription = "Refresh vehicle status" }
                    .clickable(refreshAction),
            ) {
                Image(
                    provider = ImageProvider(R.drawable.widget_shape_btn_circle),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.surfaceVariant),
                    modifier = GlanceModifier.fillMaxSize(),
                )
                if (snapshot.isRefreshing) {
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
    }
}

@Composable
private fun ExpressiveIconButton(
    spec: ControlButtonSpec,
    buttonSize: Dp,
) {
    val bgRes = if (spec.isActive) R.drawable.widget_shape_btn_squircle else R.drawable.widget_shape_btn_circle
    val bgTint = if (spec.isActive) spec.activeContainerColor else GlanceTheme.colors.surfaceVariant
    val iconTint = when {
        !spec.isEnabled && !spec.isLoading -> GlanceTheme.colors.outline
        spec.isActive -> spec.activeContentColor
        else -> GlanceTheme.colors.onSurfaceVariant
    }

    val baseMod = GlanceModifier
        .size(buttonSize)
        .semantics { contentDescription = spec.accessibilityLabel }
    val finalMod = if (spec.isEnabled && spec.action != null) {
        baseMod.clickable(spec.action)
    } else {
        baseMod
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = finalMod,
    ) {
        Image(
            provider = ImageProvider(bgRes),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            colorFilter = ColorFilter.tint(bgTint),
            modifier = GlanceModifier.fillMaxSize(),
        )
        if (spec.isLoading) {
            CircularProgressIndicator(
                color = iconTint,
                modifier = GlanceModifier.size(20.dp),
            )
        } else {
            Image(
                provider = ImageProvider(spec.iconRes),
                contentDescription = null,
                colorFilter = ColorFilter.tint(iconTint),
                modifier = GlanceModifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun ExpressiveLabeledTile(
    spec: ControlButtonSpec,
    horizontal: Boolean,
    modifier: GlanceModifier = GlanceModifier,
) {
    val bgRes = if (spec.isActive) R.drawable.widget_shape_btn_squircle else R.drawable.widget_shape_pill
    val bgTint = if (spec.isActive) spec.activeContainerColor else GlanceTheme.colors.surfaceVariant
    val contentTint = when {
        !spec.isEnabled && !spec.isLoading -> GlanceTheme.colors.outline
        spec.isActive -> spec.activeContentColor
        else -> GlanceTheme.colors.onSurfaceVariant
    }

    val baseMod = modifier.semantics { contentDescription = spec.accessibilityLabel }
    val finalMod = if (spec.isEnabled && spec.action != null) {
        baseMod.clickable(spec.action)
    } else {
        baseMod
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = finalMod,
    ) {
        Image(
            provider = ImageProvider(bgRes),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            colorFilter = ColorFilter.tint(bgTint),
            modifier = GlanceModifier.fillMaxSize(),
        )
        if (horizontal) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = GlanceModifier.padding(horizontal = 8.dp),
            ) {
                if (spec.isLoading) {
                    CircularProgressIndicator(
                        color = contentTint,
                        modifier = GlanceModifier.size(16.dp),
                    )
                } else {
                    Image(
                        provider = ImageProvider(spec.iconRes),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(contentTint),
                        modifier = GlanceModifier.size(18.dp),
                    )
                }
                Spacer(GlanceModifier.width(5.dp))
                Text(
                    text = spec.label,
                    maxLines = 1,
                    style = TextStyle(
                        color = contentTint,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                )
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically,
                modifier = GlanceModifier.padding(horizontal = 4.dp, vertical = 6.dp),
            ) {
                if (spec.isLoading) {
                    CircularProgressIndicator(
                        color = contentTint,
                        modifier = GlanceModifier.size(20.dp),
                    )
                } else {
                    Image(
                        provider = ImageProvider(spec.iconRes),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(contentTint),
                        modifier = GlanceModifier.size(22.dp),
                    )
                }
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    text = spec.label,
                    maxLines = 1,
                    style = TextStyle(
                        color = contentTint,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    ),
                )
            }
        }
    }
}

@Composable
private fun ControlsSignedOutContent(
    context: Context,
    mode: ControlsLayoutMode,
) {
    val openAction = actionStartActivity(openAppIntent(context))
    val shapeRes = when (mode) {
        ControlsLayoutMode.COMPACT_2X2 -> R.drawable.widget_shape_clover_4leaf
        ControlsLayoutMode.WIDE_STRIP_4X1 -> R.drawable.widget_shape_pill
        else -> R.drawable.widget_shape_squircle
    }
    val scale = if (mode == ControlsLayoutMode.COMPACT_2X2) ContentScale.Fit else ContentScale.FillBounds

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
            colorFilter = ColorFilter.tint(GlanceTheme.colors.widgetBackground),
            modifier = GlanceModifier.fillMaxSize(),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
            modifier = GlanceModifier.padding(14.dp),
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_widget_car),
                contentDescription = null,
                colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                modifier = GlanceModifier.size(26.dp),
            )
            if (mode != ControlsLayoutMode.WIDE_STRIP_4X1) {
                Spacer(GlanceModifier.height(4.dp))
            }
            Text(
                text = if (mode == ControlsLayoutMode.COMPACT_2X2) "Sign in" else "Sign in to Greenlink",
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                ),
            )
        }
    }
}

internal fun buildControlsStatusSummary(
    snapshot: WidgetStateSnapshot,
    vehicle: WidgetVehicleSnapshot,
): String {
    val status = vehicle.status ?: return "Tap to open"
    val lockLabel = when {
        status.lockStatus.equals("locked", ignoreCase = true) -> "Locked"
        status.lockStatus.equals("unlocked", ignoreCase = true) -> "Unlocked"
        else -> status.lockStatus.replaceFirstChar { it.uppercase() }
    }
    val secondary = when {
        status.climateStatus.airControlOn -> {
            val temp = snapshot.temperatureUnit.format(
                status.climateStatus.temperature.value,
                status.climateStatus.temperature.units,
            )
            "Climate $temp"
        }
        status.evStatus?.charging == true -> "Charging"
        else -> {
            val pct = status.evStatus?.evRange?.percentage ?: status.gasRange?.percentage
            pct?.let { "${it.roundToInt()}%" }
        }
    }
    return if (secondary != null) "$lockLabel · $secondary" else lockLabel
}
