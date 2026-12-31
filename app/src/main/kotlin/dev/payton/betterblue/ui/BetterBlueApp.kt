package dev.payton.betterblue.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowLayoutInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import dev.payton.betterblue.bridge.ClimateOptionsDto
import dev.payton.betterblue.bridge.EvTripSummaryDto
import dev.payton.betterblue.bridge.VehicleCommandDto
import dev.payton.betterblue.bridge.VehicleDto
import dev.payton.betterblue.bridge.VehicleStatusDto
import dev.payton.betterblue.ui.components.DraggableSplitDivider
import dev.payton.betterblue.ui.components.PaneContainer
import dev.payton.betterblue.ui.components.TooltipIconButton
import dev.payton.betterblue.ui.screens.CommandConfirmationDialog
import dev.payton.betterblue.ui.screens.KeyboardShortcutsDialog
import dev.payton.betterblue.ui.screens.MfaVerificationDialog
import dev.payton.betterblue.ui.screens.OnboardingScreen
import dev.payton.betterblue.ui.screens.PendingConfirmedAction
import dev.payton.betterblue.ui.screens.ResponsiveCarPhotoEditorSheet
import dev.payton.betterblue.ui.screens.ResponsiveChargingSheet
import dev.payton.betterblue.ui.screens.ResponsiveClimateSheet
import dev.payton.betterblue.ui.screens.ResponsiveVehicleDetailSheet
import dev.payton.betterblue.ui.screens.SettingsAccountAndPrefsPane
import dev.payton.betterblue.ui.screens.SettingsDiagnosticsPane
import dev.payton.betterblue.ui.screens.SurroundViewDialog
import dev.payton.betterblue.ui.screens.TripDetailFullscreenScreen
import dev.payton.betterblue.ui.screens.TripsListPane
import dev.payton.betterblue.ui.screens.TripsSummaryPane
import dev.payton.betterblue.ui.screens.TroubleshootingDialog
import dev.payton.betterblue.ui.screens.VehicleCockpitPane
import dev.payton.betterblue.ui.screens.VehicleDetailsPane
import dev.payton.betterblue.ui.screens.VehicleSidebarPane
import dev.payton.betterblue.ui.screens.confirmationCopyFor
import dev.payton.betterblue.ui.theme.ExpressiveMotion

sealed interface WidgetDeepLink {
    val vin: String?

    data class OpenClimateSheet(override val vin: String? = null) : WidgetDeepLink
    data class OpenChargingSheet(override val vin: String? = null) : WidgetDeepLink
    data class SelectVehicle(override val vin: String) : WidgetDeepLink
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun BetterBlueApp(
    viewModel: BetterBlueViewModel,
    windowLayoutInfo: WindowLayoutInfo?,
    pendingDeepLink: WidgetDeepLink? = null,
    onConsumeDeepLink: () -> Unit = {},
    onExportLogs: (String) -> Unit,
    @Suppress("UNUSED_PARAMETER") onPrintSummary: (VehicleDto, VehicleStatusDto?) -> Unit,
    onOpenInMaps: (Double, Double, String) -> Unit,
    onBiometricConfirm: (
        title: String,
        subtitle: String,
        onConfirmed: () -> Unit,
        onUnavailable: () -> Unit,
    ) -> Unit = { _, _, _, onUnavailable -> onUnavailable() },
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    var pendingConfirmAction by rememberSaveable { mutableStateOf<PendingConfirmedAction?>(null) }
    var pendingClimateOptions by remember { mutableStateOf<ClimateOptionsDto?>(null) }
    var pendingClimateLabel by rememberSaveable { mutableStateOf<String?>(null) }
    var showClimateSheet by rememberSaveable { mutableStateOf(false) }
    var showVehicleDetailSheet by rememberSaveable { mutableStateOf(false) }
    var showChargingSheet by rememberSaveable { mutableStateOf(false) }
    var showSurroundViewDialog by rememberSaveable { mutableStateOf(false) }
    var showTroubleshootingDialog by rememberSaveable { mutableStateOf(false) }
    var showShortcutsDialog by rememberSaveable { mutableStateOf(false) }
    var expandedTripId by rememberSaveable { mutableStateOf<String?>(null) }
    var splitFraction by rememberSaveable { mutableFloatStateOf(0.54f) }
    var isCompactLayout by remember { mutableStateOf(true) }
    val tripsListState = rememberLazyListState()
    val appScope = rememberCoroutineScope()

    val expandedTrip = state.selectedTrips.firstOrNull { it.id == expandedTripId }
    LaunchedEffect(state.selectedVin, state.isSignedIn) {
        if (!state.isSignedIn) {
            expandedTripId = null
        }
    }

    LaunchedEffect(pendingDeepLink, state.isSignedIn, state.vehicles, state.selectedStatus) {
        val link = pendingDeepLink ?: return@LaunchedEffect
        if (!state.isSignedIn || state.vehicles.isEmpty()) return@LaunchedEffect
        val targetVin = link.vin?.takeIf { vin -> state.vehicles.any { it.vin == vin } }
        if (targetVin != null && targetVin != state.selectedVin) {
            viewModel.selectVehicle(targetVin)
        }
        viewModel.selectSection(AppSection.VEHICLE)
        when (link) {
            is WidgetDeepLink.OpenClimateSheet -> {
                showClimateSheet = true
                onConsumeDeepLink()
            }
            is WidgetDeepLink.OpenChargingSheet -> {
                if (state.selectedStatus?.evStatus != null) {
                    showChargingSheet = true
                    onConsumeDeepLink()
                }
            }
            is WidgetDeepLink.SelectVehicle -> {
                onConsumeDeepLink()
            }
        }
    }

    val pickCarPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        val vin = state.selectedVehicle?.vin ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            viewModel.startCarPhotoEditFromUri(
                vin = vin,
                sourceUri = uri.toString(),
            )
        }
    }

    var isTextInputFocused by remember { mutableStateOf(false) }
    val rootFocus = remember { FocusRequester() }

    LaunchedEffect(state.selectedSection, state.showOnboarding) {
        if (!state.showOnboarding) {
            isTextInputFocused = false
            runCatching { rootFocus.requestFocus() }
        }
    }

    // Automatically dismiss transient top status banners after 4 seconds
    LaunchedEffect(state.statusBanner) {
        if (state.statusBanner != null) {
            delay(4_000L)
            viewModel.dismissBanners()
        }
    }

    val foldingFeature = remember(windowLayoutInfo) {
        windowLayoutInfo?.displayFeatures?.filterIsInstance<FoldingFeature>()?.firstOrNull()
    }
    val isTabletop = foldingFeature?.state == FoldingFeature.State.HALF_OPENED &&
        foldingFeature.orientation == FoldingFeature.Orientation.HORIZONTAL

    fun executeConfirmedCommand(
        action: PendingConfirmedAction,
        climateOptions: ClimateOptionsDto? = pendingClimateOptions,
        climateLabel: String? = pendingClimateLabel,
    ) {
        when (action) {
            PendingConfirmedAction.LOCK -> viewModel.sendCommand(VehicleCommandDto.lock(), "Lock")
            PendingConfirmedAction.UNLOCK -> viewModel.sendCommand(VehicleCommandDto.unlock(), "Unlock")
            PendingConfirmedAction.START_CHARGE -> viewModel.sendCommand(VehicleCommandDto.startCharge(), "Start Charge")
            PendingConfirmedAction.STOP_CHARGE -> viewModel.sendCommand(VehicleCommandDto.stopCharge(), "Stop Charge")
            PendingConfirmedAction.START_CLIMATE -> {
                val opts = climateOptions ?: return
                viewModel.sendCommand(VehicleCommandDto.startClimate(opts), climateLabel ?: "Start Climate")
            }
        }
    }

    fun requestConfirmedAction(
        action: PendingConfirmedAction,
        climateOptions: ClimateOptionsDto? = null,
        climateLabel: String? = null,
    ) {
        val vehicleName = state.selectedVehicle?.model ?: "vehicle"
        if (state.preferences.biometricToConfirm) {
            val copy = confirmationCopyFor(action, vehicleName, climateLabel)
            onBiometricConfirm(
                copy.title,
                copy.message,
                { executeConfirmedCommand(action, climateOptions, climateLabel) },
                {
                    // Fallback to traditional dialog only if device has no biometric/screen-lock enrolled
                    pendingClimateOptions = climateOptions
                    pendingClimateLabel = climateLabel
                    pendingConfirmAction = action
                },
            )
        } else {
            pendingClimateOptions = climateOptions
            pendingClimateLabel = climateLabel
            pendingConfirmAction = action
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (event.key == Key.F1) {
                    showShortcutsDialog = true
                    return@onPreviewKeyEvent true
                }
                if (event.key == Key.Escape && expandedTripId != null) {
                    expandedTripId = null
                    return@onPreviewKeyEvent true
                }
                if (isTextInputFocused || state.showOnboarding) {
                    return@onPreviewKeyEvent false
                }
                val ctrlOrMeta = event.isCtrlPressed || event.isMetaPressed
                when {
                    ctrlOrMeta && event.key == Key.One -> {
                        viewModel.selectSection(AppSection.VEHICLE)
                        true
                    }
                    ctrlOrMeta && event.key == Key.Two -> {
                        viewModel.selectSection(AppSection.TRIPS)
                        true
                    }
                    ctrlOrMeta && event.key == Key.Three -> {
                        viewModel.selectSection(AppSection.SETTINGS)
                        true
                    }
                    (ctrlOrMeta && event.key == Key.R) || event.key == Key.F5 -> {
                        if (state.isSignedIn) viewModel.refreshSelectedVehicleStatus(cached = true)
                        true
                    }
                    else -> false
                }
            },
    ) {
        val isCompact = maxWidth < 600.dp
        isCompactLayout = isCompact
        val isThreePaneDesktop = maxWidth >= 1360.dp
        val density = LocalDensity.current

        when {
            state.isBootstrapping -> {
                // Keep bootstrap visually calm; only show a subtle indicator if local DataStore
                // somehow takes longer than 250ms (returning users with LaunchCache skip this completely).
                var showDelayedSpinner by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    delay(250L)
                    showDelayedSpinner = true
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .testTag("bootstrap_surface"),
                ) {
                    AnimatedVisibility(
                        visible = showDelayedSpinner,
                        enter = fadeIn(ExpressiveMotion.defaultEffects()),
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            state.showOnboarding -> {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    contentWindowInsets = WindowInsets.safeDrawing,
                ) { innerPadding ->
                    OnboardingScreen(
                        state = state,
                        onSelectBrand = viewModel::selectBrand,
                        onSelectRegion = viewModel::selectRegion,
                        onStepChange = viewModel::setOnboardingStep,
                        onUsernameChange = viewModel::updateUsername,
                        onPasswordChange = viewModel::updatePassword,
                        onPinChange = viewModel::updatePin,
                        onRefreshTokenChange = viewModel::updateManualRefreshToken,
                        onStaySignedInChange = viewModel::updateStaySignedIn,
                        onSignIn = { viewModel.signIn(forceFreshLogin = false) },
                        onCancelAddAccount = viewModel::cancelAddAccount,
                        onRecoveryAction = viewModel::triggerRecoveryAction,
                        onTextFocusChanged = { isTextInputFocused = it },
                        modifier = Modifier.padding(innerPadding),
                    )
                }
            }

            else -> {
                val tripTransitionState = remember { SeekableTransitionState<EvTripSummaryDto?>(expandedTrip) }
                var isSeekingTripBack by remember { mutableStateOf(false) }

                val tripExpandCurve = remember { CubicBezierEasing(0.16f, 0.0f, 0.04f, 1.0f) }
                val tripCollapseCurve = remember { CubicBezierEasing(0.22f, 0.0f, 0.06f, 1.0f) }
                val tripPredictiveScrubCurve = remember { CubicBezierEasing(0.10f, 0.65f, 0.25f, 1.0f) }
                val tripSettleCurve = remember { CubicBezierEasing(0.05f, 0.70f, 0.10f, 1.0f) }

                LaunchedEffect(expandedTrip) {
                    if (!isSeekingTripBack && tripTransitionState.targetState != expandedTrip) {
                        val animSpec = if (expandedTrip != null) {
                            tween<Float>(durationMillis = 680, easing = tripExpandCurve)
                        } else {
                            tween<Float>(durationMillis = 580, easing = tripCollapseCurve)
                        }
                        tripTransitionState.animateTo(
                            targetState = expandedTrip,
                            animationSpec = animSpec,
                        )
                    }
                }

                // Live interactive Predictive Back: scrubs the non-linear Material container transform + blur live!
                PredictiveBackHandler(enabled = expandedTrip != null) { progressFlow ->
                    val activeTrip = expandedTrip
                    isSeekingTripBack = true
                    try {
                        progressFlow.collect { event ->
                            val eased = tripPredictiveScrubCurve.transform(event.progress.coerceIn(0f, 1f))
                            tripTransitionState.seekTo(
                                fraction = eased * 0.75f,
                                targetState = null,
                            )
                        }
                        tripTransitionState.animateTo(
                            targetState = null,
                            animationSpec = tween(durationMillis = 440, easing = tripSettleCurve),
                        )
                        expandedTripId = null
                    } catch (_: CancellationException) {
                        appScope.launch {
                            tripTransitionState.animateTo(
                                targetState = activeTrip,
                                animationSpec = ExpressiveMotion.slowSpatial(),
                            )
                            isSeekingTripBack = false
                        }
                        return@PredictiveBackHandler
                    }
                    isSeekingTripBack = false
                }

                val tripTransition = rememberTransition(tripTransitionState, label = "trip_detail_container_transform")

                // Live motion-blur & depth metrics driven directly by the SeekableTransitionState fraction
                val isTripTransitioning = tripTransitionState.currentState != tripTransitionState.targetState
                val rawFraction = if (isTripTransitioning) tripTransitionState.fraction.coerceIn(0f, 1f) else 0f
                val isExpandingTrip = isTripTransitioning && tripTransitionState.targetState != null
                val isCollapsingTrip = isTripTransitioning && tripTransitionState.targetState == null
                val motionBell = sin(rawFraction * PI).toFloat().coerceIn(0f, 1f)
                val backgroundBlurDp = when {
                    isExpandingTrip -> 18.dp * rawFraction
                    isCollapsingTrip -> 18.dp * (1f - rawFraction)
                    else -> 0.dp
                }
                val backgroundDepthScale = when {
                    isExpandingTrip -> 1f - (0.04f * rawFraction)
                    isCollapsingTrip -> 0.96f + (0.04f * rawFraction)
                    else -> 1f
                }
                val detailMotionBlurDp = if (isTripTransitioning) 6.dp * (motionBell * motionBell) else 0.dp

                SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                    tripTransition.AnimatedContent(
                        transitionSpec = {
                            fadeIn(
                                tween(
                                    durationMillis = 520,
                                    delayMillis = 80,
                                    easing = tripSettleCurve,
                                ),
                            ) togetherWith fadeOut(
                                tween(
                                    durationMillis = 420,
                                    easing = CubicBezierEasing(0.30f, 0.0f, 0.80f, 0.15f),
                                ),
                            )
                        },
                        contentKey = { it?.id ?: "main_workspace" },
                        modifier = Modifier.fillMaxSize(),
                    ) { detailTrip ->
                        if (detailTrip != null) {
                            TripDetailFullscreenScreen(
                                trip = detailTrip,
                                allTrips = state.selectedTrips,
                                distanceUnit = state.preferences.distanceUnit,
                                vehicleName = state.selectedVehicle?.model,
                                sharedTransitionScope = this@SharedTransitionLayout,
                                animatedVisibilityScope = this@AnimatedContent,
                                onBack = { expandedTripId = null },
                                modifier = if (detailMotionBlurDp > 0.15.dp) {
                                    Modifier.blur(
                                        radius = detailMotionBlurDp,
                                        edgeTreatment = BlurredEdgeTreatment.Rectangle,
                                    )
                                } else {
                                    Modifier
                                },
                            )
                        } else {
                            Scaffold(
                                modifier = Modifier
                                    .graphicsLayer(
                                        scaleX = backgroundDepthScale,
                                        scaleY = backgroundDepthScale,
                                    )
                                    .then(
                                        if (backgroundBlurDp > 0.15.dp) {
                                            Modifier.blur(
                                                radius = backgroundBlurDp,
                                                edgeTreatment = BlurredEdgeTreatment.Rectangle,
                                            )
                                        } else {
                                            Modifier
                                        },
                                    ),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    bottomBar = {
                        if (isCompact) {
                            NavigationBar(
                                modifier = Modifier
                                    .windowInsetsPadding(WindowInsets.navigationBars)
                                    .testTag("bottom_nav_bar"),
                            ) {
                                AppSection.entries.forEach { section ->
                                    NavigationBarItem(
                                        selected = state.selectedSection == section,
                                        onClick = { viewModel.selectSection(section) },
                                        icon = { Icon(sectionIcon(section), contentDescription = section.label) },
                                        label = {
                                            Text(
                                                text = section.label,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                                    )
                                }
                            }
                        }
                    },
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        if (!isCompact) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                header = {
                                    TooltipIconButton(
                                        tooltip = "Keyboard shortcuts (F1)",
                                        icon = Icons.Outlined.Keyboard,
                                        onClick = { showShortcutsDialog = true },
                                    )
                                },
                                modifier = Modifier
                                    .widthIn(min = 88.dp)
                                    .windowInsetsPadding(WindowInsets.statusBars)
                                    .windowInsetsPadding(WindowInsets.navigationBars)
                                    .testTag("nav_rail"),
                            ) {
                                AppSection.entries.forEach { section ->
                                    NavigationRailItem(
                                        selected = state.selectedSection == section,
                                        onClick = { viewModel.selectSection(section) },
                                        icon = { Icon(sectionIcon(section), contentDescription = section.label) },
                                        label = {
                                            Text(
                                                text = section.label,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                            .pointerHoverIcon(PointerIcon.Hand),
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(horizontal = if (isCompact) 8.dp else 12.dp, vertical = 8.dp),
                        ) {
                            AnimatedVisibility(
                                visible = state.statusBanner != null,
                                enter = fadeIn(ExpressiveMotion.defaultEffects()) + expandVertically(ExpressiveMotion.defaultSpatial()),
                                exit = fadeOut(ExpressiveMotion.fastEffects()) + shrinkVertically(ExpressiveMotion.fastSpatial()),
                            ) {
                                state.statusBanner?.let { banner ->
                                    StatusBannerBar(
                                        text = banner,
                                        onDismiss = viewModel::dismissBanners,
                                    )
                                }
                            }

                            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                val contentWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)

                                val openSurroundViewAction = {
                                    showSurroundViewDialog = true
                                    viewModel.loadSurroundViewCaptures()
                                }
                                val openVehicleSheetAction = {
                                    viewModel.clearCarPhotoError()
                                    showVehicleDetailSheet = true
                                }
                                val hideSurroundViewAction: (String) -> Unit = { vin ->
                                    viewModel.setSurroundViewHidden(vin, hidden = true)
                                }

                                when {
                                    isCompact -> {
                                        PaneContainer(modifier = Modifier.fillMaxSize()) {
                                            when (state.selectedSection) {
                                                AppSection.VEHICLE -> VehicleCockpitPane(
                                                    state = state,
                                                    showVehicleSwitcherPill = true,
                                                    includeDetailsBelow = true,
                                                    onSelectVehicle = viewModel::selectVehicle,
                                                    onRefreshVehicles = viewModel::refreshVehicles,
                                                    onRefreshStatus = viewModel::refreshSelectedVehicleStatus,
                                                    onSendCommand = { cmd, lbl -> viewModel.sendCommand(cmd, lbl) },
                                                    onRequestCommandConfirmation = { requestConfirmedAction(it) },
                                                    onOpenClimateSheet = { showClimateSheet = true },
                                                    onOpenVehicleSheet = openVehicleSheetAction,
                                                    onOpenChargingSheet = { showChargingSheet = true },
                                                    onCycleTitleStyle = viewModel::cycleVehicleTitleStyle,
                                                    onToggleChargeStatPriority = viewModel::toggleChargeStatPriority,
                                                    onOpenInMaps = onOpenInMaps,
                                                    onOpenSurroundView = openSurroundViewAction,
                                                    onRequestNewSurroundCapture = viewModel::requestNewSurroundViewCapture,
                                                    onHideSurroundView = hideSurroundViewAction,
                                                    onRecoveryAction = viewModel::triggerRecoveryAction,
                                                )

                                                AppSection.TRIPS -> TripsListPane(
                                                    state = state,
                                                    includeSummaryHeader = true,
                                                    onFetchTrips = { viewModel.fetchEvTrips() },
                                                    onSelectTrip = { expandedTripId = it.id },
                                                    sharedTransitionScope = this@SharedTransitionLayout,
                                                    animatedVisibilityScope = this@AnimatedContent,
                                                    listState = tripsListState,
                                                )

                                                AppSection.SETTINGS -> SettingsAccountAndPrefsPane(
                                                    state = state,
                                                    includeDiagnosticsBelow = true,
                                                    onSwitchAccount = viewModel::switchAccount,
                                                    onAddAccount = viewModel::startAddAccount,
                                                    onRemoveAccount = viewModel::removeAccount,
                                                    onSignOut = viewModel::signOut,
                                                    onTemperatureUnitChange = viewModel::setTemperatureUnit,
                                                    onDistanceUnitChange = viewModel::setDistanceUnit,
                                                    onThemeChange = viewModel::setThemePreference,
                                                    onBiometricToConfirmChange = viewModel::setBiometricToConfirm,
                                                    onSurroundViewVisibleChange = { vin, visible ->
                                                        viewModel.setSurroundViewHidden(vin, hidden = !visible)
                                                    },
                                                    onRedactPiiChange = viewModel::setRedactPii,
                                                    onOpenTroubleshooting = { showTroubleshootingDialog = true },
                                                    onLogFilterChange = viewModel::setLogFilter,
                                                    onSelectLog = viewModel::selectLog,
                                                    onExportLogs = { onExportLogs(viewModel.buildExportableLogsJson()) },
                                                    onClearLogs = viewModel::clearLogs,
                                                )
                                            }
                                        }
                                    }

                                    isTabletop -> {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.fillMaxSize().testTag("tabletop_layout"),
                                        ) {
                                            PaneContainer(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                                VehicleCockpitPane(
                                                    state = state,
                                                    showVehicleSwitcherPill = true,
                                                    includeDetailsBelow = false,
                                                    onSelectVehicle = viewModel::selectVehicle,
                                                    onRefreshVehicles = viewModel::refreshVehicles,
                                                    onRefreshStatus = viewModel::refreshSelectedVehicleStatus,
                                                    onSendCommand = { cmd, lbl -> viewModel.sendCommand(cmd, lbl) },
                                                    onRequestCommandConfirmation = { requestConfirmedAction(it) },
                                                    onOpenClimateSheet = { showClimateSheet = true },
                                                    onOpenVehicleSheet = openVehicleSheetAction,
                                                    onOpenChargingSheet = { showChargingSheet = true },
                                                    onCycleTitleStyle = viewModel::cycleVehicleTitleStyle,
                                                    onToggleChargeStatPriority = viewModel::toggleChargeStatPriority,
                                                    onOpenInMaps = onOpenInMaps,
                                                    onOpenSurroundView = openSurroundViewAction,
                                                    onRequestNewSurroundCapture = viewModel::requestNewSurroundViewCapture,
                                                    onHideSurroundView = hideSurroundViewAction,
                                                    onRecoveryAction = viewModel::triggerRecoveryAction,
                                                )
                                            }
                                            PaneContainer(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                                VehicleDetailsPane(
                                                    state = state,
                                                    onOpenInMaps = onOpenInMaps,
                                                    onOpenSurroundView = openSurroundViewAction,
                                                    onRequestNewSurroundCapture = viewModel::requestNewSurroundViewCapture,
                                                    onHideSurroundView = hideSurroundViewAction,
                                                )
                                            }
                                        }
                                    }

                                    isThreePaneDesktop && state.selectedSection == AppSection.VEHICLE -> {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.fillMaxSize().testTag("three_pane_workspace"),
                                        ) {
                                            PaneContainer(modifier = Modifier.width(280.dp).fillMaxHeight()) {
                                                VehicleSidebarPane(
                                                    state = state,
                                                    onSelectVehicle = viewModel::selectVehicle,
                                                    onRefreshVehicles = viewModel::refreshVehicles,
                                                )
                                            }
                                            PaneContainer(modifier = Modifier.weight(1.15f).fillMaxHeight()) {
                                                VehicleCockpitPane(
                                                    state = state,
                                                    showVehicleSwitcherPill = false,
                                                    includeDetailsBelow = false,
                                                    onSelectVehicle = viewModel::selectVehicle,
                                                    onRefreshVehicles = viewModel::refreshVehicles,
                                                    onRefreshStatus = viewModel::refreshSelectedVehicleStatus,
                                                    onSendCommand = { cmd, lbl -> viewModel.sendCommand(cmd, lbl) },
                                                    onRequestCommandConfirmation = { requestConfirmedAction(it) },
                                                    onOpenClimateSheet = { showClimateSheet = true },
                                                    onOpenVehicleSheet = openVehicleSheetAction,
                                                    onOpenChargingSheet = { showChargingSheet = true },
                                                    onCycleTitleStyle = viewModel::cycleVehicleTitleStyle,
                                                    onToggleChargeStatPriority = viewModel::toggleChargeStatPriority,
                                                    onOpenInMaps = onOpenInMaps,
                                                    onOpenSurroundView = openSurroundViewAction,
                                                    onRequestNewSurroundCapture = viewModel::requestNewSurroundViewCapture,
                                                    onHideSurroundView = hideSurroundViewAction,
                                                    onRecoveryAction = viewModel::triggerRecoveryAction,
                                                )
                                            }
                                            PaneContainer(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                                VehicleDetailsPane(
                                                    state = state,
                                                    onOpenInMaps = onOpenInMaps,
                                                    onOpenSurroundView = openSurroundViewAction,
                                                    onRequestNewSurroundCapture = viewModel::requestNewSurroundViewCapture,
                                                    onHideSurroundView = hideSurroundViewAction,
                                                )
                                            }
                                        }
                                    }

                                    else -> {
                                        // 2-pane responsive workspace (600..1359dp, or Trips/Settings at >=1360dp)
                                        val totalDp = maxWidth
                                        val dividerDp = 12.dp
                                        val usableDp = (totalDp - dividerDp).coerceAtLeast(520.dp)
                                        val minLeftFraction = (340.dp / usableDp).coerceIn(0.32f, 0.68f)
                                        val maxLeftFraction = (1f - (280.dp / usableDp)).coerceIn(minLeftFraction, 0.72f)
                                        val clampedFraction = splitFraction.coerceIn(minLeftFraction, maxLeftFraction)

                                        Row(modifier = Modifier.fillMaxSize().testTag("two_pane_workspace")) {
                                            PaneContainer(
                                                modifier = Modifier
                                                    .weight(clampedFraction)
                                                    .fillMaxHeight()
                                                    .testTag("left_pane"),
                                            ) {
                                                when (state.selectedSection) {
                                                    AppSection.VEHICLE -> VehicleCockpitPane(
                                                        state = state,
                                                        showVehicleSwitcherPill = true,
                                                        includeDetailsBelow = false,
                                                        onSelectVehicle = viewModel::selectVehicle,
                                                        onRefreshVehicles = viewModel::refreshVehicles,
                                                        onRefreshStatus = viewModel::refreshSelectedVehicleStatus,
                                                        onSendCommand = { cmd, lbl -> viewModel.sendCommand(cmd, lbl) },
                                                        onRequestCommandConfirmation = { requestConfirmedAction(it) },
                                                        onOpenClimateSheet = { showClimateSheet = true },
                                                        onOpenVehicleSheet = openVehicleSheetAction,
                                                    onOpenChargingSheet = { showChargingSheet = true },
                                                    onCycleTitleStyle = viewModel::cycleVehicleTitleStyle,
                                                    onToggleChargeStatPriority = viewModel::toggleChargeStatPriority,
                                                        onOpenInMaps = onOpenInMaps,
                                                        onOpenSurroundView = openSurroundViewAction,
                                                        onRequestNewSurroundCapture = viewModel::requestNewSurroundViewCapture,
                                                        onHideSurroundView = hideSurroundViewAction,
                                                        onRecoveryAction = viewModel::triggerRecoveryAction,
                                                    )

                                                    AppSection.TRIPS -> TripsListPane(
                                                        state = state,
                                                        includeSummaryHeader = false,
                                                        onFetchTrips = { viewModel.fetchEvTrips() },
                                                        onSelectTrip = { expandedTripId = it.id },
                                                        sharedTransitionScope = this@SharedTransitionLayout,
                                                        animatedVisibilityScope = this@AnimatedContent,
                                                        listState = tripsListState,
                                                    )

                                                    AppSection.SETTINGS -> SettingsAccountAndPrefsPane(
                                                        state = state,
                                                        includeDiagnosticsBelow = false,
                                                        onSwitchAccount = viewModel::switchAccount,
                                                        onAddAccount = viewModel::startAddAccount,
                                                        onRemoveAccount = viewModel::removeAccount,
                                                        onSignOut = viewModel::signOut,
                                                        onTemperatureUnitChange = viewModel::setTemperatureUnit,
                                                        onDistanceUnitChange = viewModel::setDistanceUnit,
                                                        onThemeChange = viewModel::setThemePreference,
                                                    onBiometricToConfirmChange = viewModel::setBiometricToConfirm,
                                                        onSurroundViewVisibleChange = { vin, visible ->
                                                            viewModel.setSurroundViewHidden(vin, hidden = !visible)
                                                        },
                                                        onRedactPiiChange = viewModel::setRedactPii,
                                                        onOpenTroubleshooting = { showTroubleshootingDialog = true },
                                                        onLogFilterChange = viewModel::setLogFilter,
                                                        onSelectLog = viewModel::selectLog,
                                                        onExportLogs = { onExportLogs(viewModel.buildExportableLogsJson()) },
                                                        onClearLogs = viewModel::clearLogs,
                                                    )
                                                }
                                            }

                                            DraggableSplitDivider(
                                                onDragDeltaPx = { deltaPx ->
                                                    splitFraction = (clampedFraction + deltaPx / contentWidthPx)
                                                        .coerceIn(minLeftFraction, maxLeftFraction)
                                                },
                                            )

                                            PaneContainer(
                                                modifier = Modifier
                                                    .weight(1f - clampedFraction)
                                                    .fillMaxHeight()
                                                    .testTag("right_pane"),
                                            ) {
                                                when (state.selectedSection) {
                                                    AppSection.VEHICLE -> VehicleDetailsPane(
                                                        state = state,
                                                        onOpenInMaps = onOpenInMaps,
                                                        onOpenSurroundView = openSurroundViewAction,
                                                        onRequestNewSurroundCapture = viewModel::requestNewSurroundViewCapture,
                                                        onHideSurroundView = hideSurroundViewAction,
                                                    )

                                                    AppSection.TRIPS -> TripsSummaryPane(state = state)

                                                    AppSection.SETTINGS -> SettingsDiagnosticsPane(
                                                        state = state,
                                                        onRedactPiiChange = viewModel::setRedactPii,
                                                        onOpenTroubleshooting = { showTroubleshootingDialog = true },
                                                        onLogFilterChange = viewModel::setLogFilter,
                                                        onSelectLog = viewModel::selectLog,
                                                        onExportLogs = { onExportLogs(viewModel.buildExportableLogsJson()) },
                                                        onClearLogs = viewModel::clearLogs,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                            }
                        }
                    }
                }
            }
        }
    }

    // Dialogs (all use AdaptiveDialog with immediate Escape dismissal)
    state.mfaChallenge?.let { challenge ->
        MfaVerificationDialog(
            challenge = challenge,
            selectedMethod = state.selectedMfaMethod,
            codeSent = state.mfaCodeSent,
            code = state.mfaCode,
            isSubmitting = state.isSubmittingMfa,
            onSelectMethod = viewModel::selectMfaMethod,
            onSendCode = viewModel::sendMfaCode,
            onCodeChange = viewModel::updateMfaCode,
            onVerify = viewModel::submitMfaCode,
            onDismiss = viewModel::dismissMfaDialog,
            onTextFocusChanged = { isTextInputFocused = it },
        )
    }

    pendingConfirmAction?.let { action ->
        val name = state.selectedVehicle?.model ?: "vehicle"
        CommandConfirmationDialog(
            action = action,
            vehicleName = name,
            detailLabel = pendingClimateLabel,
            onConfirm = {
                val opts = pendingClimateOptions
                val lbl = pendingClimateLabel
                pendingConfirmAction = null
                pendingClimateOptions = null
                pendingClimateLabel = null
                executeConfirmedCommand(action, opts, lbl)
            },
            onDismiss = {
                pendingConfirmAction = null
                pendingClimateOptions = null
                pendingClimateLabel = null
            },
        )
    }

    if (showClimateSheet) {
        ResponsiveClimateSheet(
            isCompact = isCompactLayout,
            preferredUnit = state.preferences.temperatureUnit,
            presets = state.preferences.climatePresets,
            onStartClimate = { options, label ->
                showClimateSheet = false
                requestConfirmedAction(
                    action = PendingConfirmedAction.START_CLIMATE,
                    climateOptions = options,
                    climateLabel = label,
                )
            },
            onDismiss = { showClimateSheet = false },
        )
    }

    if (showVehicleDetailSheet && state.carPhotoDraft == null) {
        val activeVehicle = state.selectedVehicle
        if (activeVehicle != null) {
            ResponsiveVehicleDetailSheet(
                isCompact = isCompactLayout,
                vehicle = activeVehicle,
                status = state.selectedStatus,
                customPhoto = state.selectedCustomCarPhoto,
                distanceUnit = state.preferences.distanceUnit,
                temperatureUnit = state.preferences.temperatureUnit,
                supportsChargingSchedule = state.supportsChargingSchedule,
                isBusyCommand = state.activeCommandType != null,
                isProcessingPhoto = state.isProcessingCarPhoto,
                photoErrorMessage = state.carPhotoError,
                onPickPhoto = {
                    pickCarPhotoLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                onEditPhoto = {
                    viewModel.startCarPhotoEditExisting(activeVehicle.vin)
                },
                onResetPhotoToDefault = {
                    viewModel.resetCustomCarPhoto(activeVehicle.vin)
                },
                onSetTargetSoc = { ac, dc ->
                    viewModel.setTargetSoc(ac, dc)
                },
                onSetChargingSchedule = { sh, sm, eh, em ->
                    viewModel.setChargingSchedule(sh, sm, eh, em)
                },
                onDismiss = {
                    viewModel.clearCarPhotoError()
                    showVehicleDetailSheet = false
                },
            )
        }
    }

    state.carPhotoDraft?.let { draft ->
        ResponsiveCarPhotoEditorSheet(
            isCompact = isCompactLayout,
            draft = draft,
            onToggleRemoveBackground = { enabled, cropRect ->
                viewModel.toggleDraftRemoveBackground(enabled, cropRect)
            },
            onSave = { cropRect, maskStrokes ->
                viewModel.commitCarPhotoDraft(cropRect, maskStrokes)
                showVehicleDetailSheet = false
            },
            onCancel = viewModel::cancelCarPhotoDraft,
        )
    }

    if (showChargingSheet) {
        val activeVehicle = state.selectedVehicle
        val evStatus = state.selectedStatus?.evStatus
        if (activeVehicle != null && evStatus != null) {
            ResponsiveChargingSheet(
                isCompact = isCompactLayout,
                vehicleName = activeVehicle.model,
                evStatus = evStatus,
                distanceUnit = state.preferences.distanceUnit,
                onDismiss = { showChargingSheet = false },
            )
        }
    }

    if (showSurroundViewDialog) {
        SurroundViewDialog(
            captures = state.selectedSurroundCaptures,
            isLoading = state.isLoadingSurroundView,
            isRequestingCapture = state.isRequestingSurroundCapture,
            supportsCaptureRequest = state.supportsSurroundViewCapture,
            onRefreshCaptures = viewModel::loadSurroundViewCaptures,
            onLoadImagery = viewModel::loadSurroundViewImagery,
            onRequestNewCapture = viewModel::requestNewSurroundViewCapture,
            onDismiss = { showSurroundViewDialog = false },
        )
    }

    if (showTroubleshootingDialog) {
        TroubleshootingDialog(
            markdown = state.troubleshootingMarkdown,
            onDismiss = { showTroubleshootingDialog = false },
        )
    }

    if (showShortcutsDialog) {
        KeyboardShortcutsDialog(onDismiss = { showShortcutsDialog = false })
    }
}

@Composable
private fun StatusBannerBar(
    text: String,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.weight(1f),
            )
            TooltipIconButton(
                tooltip = "Dismiss message",
                icon = Icons.Outlined.Close,
                onClick = onDismiss,
            )
        }
    }
}

private fun sectionIcon(section: AppSection) = when (section) {
    AppSection.VEHICLE -> Icons.Outlined.DirectionsCar
    AppSection.TRIPS -> Icons.Outlined.Route
    AppSection.SETTINGS -> Icons.Outlined.Settings
}
