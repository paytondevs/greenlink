package dev.payton.betterblue

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.Menu
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo
import dev.payton.betterblue.data.BiometricConfirmer
import dev.payton.betterblue.data.VehicleSummaryPrinter
import dev.payton.betterblue.data.buildMapsGeoUri
import dev.payton.betterblue.ui.BetterBlueApp
import dev.payton.betterblue.ui.BetterBlueViewModel
import dev.payton.betterblue.ui.WidgetDeepLink
import dev.payton.betterblue.ui.theme.BetterBlueTheme
import dev.payton.betterblue.widget.WidgetCommandActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    companion object {
        const val EXTRA_OPEN_CLIMATE_SHEET = "dev.payton.betterblue.EXTRA_OPEN_CLIMATE_SHEET"
        const val EXTRA_OPEN_CHARGING_SHEET = "dev.payton.betterblue.EXTRA_OPEN_CHARGING_SHEET"
        const val EXTRA_TARGET_VIN = "dev.payton.betterblue.EXTRA_TARGET_VIN"
        const val EXTRA_TARGET_VEHICLE_NAME = "dev.payton.betterblue.EXTRA_TARGET_VEHICLE_NAME"
        const val EXTRA_ASSISTANT_FEATURE = "dev.payton.betterblue.EXTRA_ASSISTANT_FEATURE"
    }

    private val app: BetterBlueApplication
        get() = application as BetterBlueApplication

    private lateinit var summaryPrinter: VehicleSummaryPrinter
    private lateinit var biometricConfirmer: BiometricConfirmer

    private val viewModel: BetterBlueViewModel by viewModels {
        BetterBlueViewModel.Factory(
            gateway = app.createGateway(),
            sessionRepository = app.createSessionRepository(),
            credentialVault = app.createCredentialVault(),
            locationResolver = app.createLocationResolver(),
            networkMonitor = app.createNetworkMonitor(),
            carPhotoProcessor = app.createCarPhotoProcessor(),
            widgetSnapshotStore = app.createWidgetSnapshotStore(),
            widgetRefresher = app.createWidgetRefresher(),
            shortcutPublisher = app.createShortcutPublisher(),
            launchCacheStore = app.createLaunchCacheStore(),
        )
    }

    internal val windowLayoutInfoState = MutableStateFlow<WindowLayoutInfo?>(null)
    private val pendingDeepLinkState = MutableStateFlow<WidgetDeepLink?>(null)
    private var pendingExportJson: String? = null

    private val exportLogsLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val payload = pendingExportJson ?: return@registerForActivityResult
        if (uri != null) {
            runCatching {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(payload.toByteArray(Charsets.UTF_8))
                }
            }
        }
        pendingExportJson = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        super.onCreate(savedInstanceState)

        summaryPrinter = app.createSummaryPrinter()
        biometricConfirmer = app.createBiometricConfirmer()
        handleWidgetDeepLink(intent)

        lifecycleScope.launch {
            WindowInfoTracker.getOrCreate(this@MainActivity)
                .windowLayoutInfo(this@MainActivity)
                .collect { info ->
                    windowLayoutInfoState.value = info
                }
        }

        setContent {
            val layoutInfo by windowLayoutInfoState.collectAsState()
            val pendingDeepLink by pendingDeepLinkState.collectAsState()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            BetterBlueTheme(themePreference = uiState.preferences.themePreference) {
                BetterBlueApp(
                    viewModel = viewModel,
                    windowLayoutInfo = layoutInfo,
                    pendingDeepLink = pendingDeepLink,
                    onConsumeDeepLink = { pendingDeepLinkState.value = null },
                    onExportLogs = { json ->
                        pendingExportJson = json
                        exportLogsLauncher.launch("greenlink_http_logs.json")
                    },
                    onPrintSummary = { vehicle, status ->
                        summaryPrinter.printSummary(this@MainActivity, vehicle, status)
                    },
                    onOpenInMaps = { lat, lng, label ->
                        val intent = Intent(Intent.ACTION_VIEW, buildMapsGeoUri(lat, lng, label))
                        runCatching { startActivity(intent) }
                    },
                    onBiometricConfirm = { title, subtitle, onConfirmed, onUnavailable ->
                        biometricConfirmer.authenticate(
                            activity = this@MainActivity,
                            title = title,
                            subtitle = subtitle,
                            onConfirmed = onConfirmed,
                            onUnavailable = onUnavailable,
                        )
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetDeepLink(intent)
    }

    override fun onResume() {
        super.onResume()
        viewModel.syncFromWidgetSnapshot()
    }

    private fun handleWidgetDeepLink(intent: Intent?) {
        intent ?: return
        val vin = intent.getStringExtra(EXTRA_TARGET_VIN)
        val feature = intent.getStringExtra(EXTRA_ASSISTANT_FEATURE)?.trim()?.lowercase()
        if (!feature.isNullOrEmpty()) {
            intent.removeExtra(EXTRA_ASSISTANT_FEATURE)
            val vehicleName = intent.getStringExtra(EXTRA_TARGET_VEHICLE_NAME)
            when (feature) {
                "lock" -> {
                    app.enqueueWidgetCommand(vin = vin, commandType = "lock")
                    if (!vin.isNullOrBlank()) {
                        pendingDeepLinkState.value = WidgetDeepLink.SelectVehicle(vin = vin)
                    }
                }
                "unlock" -> {
                    startActivity(
                        WidgetCommandActivity.createAssistantUnlockIntent(
                            context = this,
                            vin = vin,
                            vehicleName = vehicleName,
                        ),
                    )
                }
                "climate" -> {
                    pendingDeepLinkState.value = WidgetDeepLink.OpenClimateSheet(vin = vin)
                }
                "charging", "charge" -> {
                    pendingDeepLinkState.value = WidgetDeepLink.OpenChargingSheet(vin = vin)
                }
                "status" -> {
                    if (!vin.isNullOrBlank()) {
                        pendingDeepLinkState.value = WidgetDeepLink.SelectVehicle(vin = vin)
                    }
                }
            }
            return
        }
        when {
            intent.getBooleanExtra(EXTRA_OPEN_CLIMATE_SHEET, false) -> {
                pendingDeepLinkState.value = WidgetDeepLink.OpenClimateSheet(vin = vin)
                intent.removeExtra(EXTRA_OPEN_CLIMATE_SHEET)
            }
            intent.getBooleanExtra(EXTRA_OPEN_CHARGING_SHEET, false) -> {
                pendingDeepLinkState.value = WidgetDeepLink.OpenChargingSheet(vin = vin)
                intent.removeExtra(EXTRA_OPEN_CHARGING_SHEET)
            }
            !vin.isNullOrBlank() -> {
                pendingDeepLinkState.value = WidgetDeepLink.SelectVehicle(vin = vin)
                intent.removeExtra(EXTRA_TARGET_VIN)
            }
        }
    }

    override fun onProvideKeyboardShortcuts(
        data: MutableList<KeyboardShortcutGroup>?,
        menu: Menu?,
        deviceId: Int,
    ) {
        val navGroup = KeyboardShortcutGroup(
            "Navigation",
            listOf(
                KeyboardShortcutInfo("Vehicle", KeyEvent.KEYCODE_1, KeyEvent.META_CTRL_ON),
                KeyboardShortcutInfo("Trips", KeyEvent.KEYCODE_2, KeyEvent.META_CTRL_ON),
                KeyboardShortcutInfo("Settings", KeyEvent.KEYCODE_3, KeyEvent.META_CTRL_ON),
            ),
        )
        val actionsGroup = KeyboardShortcutGroup(
            "Actions",
            listOf(
                KeyboardShortcutInfo("Refresh Vehicle Status", KeyEvent.KEYCODE_R, KeyEvent.META_CTRL_ON),
                KeyboardShortcutInfo("Refresh Vehicle Status", KeyEvent.KEYCODE_F5, 0),
                KeyboardShortcutInfo("Keyboard Shortcuts", KeyEvent.KEYCODE_F1, 0),
            ),
        )
        data?.add(navGroup)
        data?.add(actionsGroup)
    }
}
