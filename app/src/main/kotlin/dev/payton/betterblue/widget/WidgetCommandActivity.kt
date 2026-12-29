package dev.payton.betterblue.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import dev.payton.betterblue.BetterBlueApplication
import dev.payton.betterblue.MainActivity
import dev.payton.betterblue.data.ThemePreference
import dev.payton.betterblue.ui.screens.CommandConfirmationDialog
import dev.payton.betterblue.ui.screens.PendingConfirmedAction
import dev.payton.betterblue.ui.screens.confirmationCopyFor
import dev.payton.betterblue.ui.theme.BetterBlueTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lightweight transparent overlay launched from the Controls home screen widget
 * for commands requiring confirmation (Lock, Unlock, Start/Stop Charge).
 *
 * When "Biometric to Confirm" is enabled in Settings, invokes [androidx.biometric.BiometricPrompt]
 * directly over the home screen wallpaper with zero traditional dialog.
 */
class WidgetCommandActivity : FragmentActivity() {

    private data class OverlayUiState(
        val showTraditionalDialog: Boolean = false,
        val action: PendingConfirmedAction? = null,
        val vehicleName: String = "vehicle",
        val themePreference: ThemePreference = ThemePreference.SYSTEM,
    )

    private val overlayState = MutableStateFlow(OverlayUiState())
    private var targetVin: String? = null
    private var resolvedAction: PendingConfirmedAction? = null

    private val app: BetterBlueApplication
        get() = application as BetterBlueApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val actionName = intent?.getStringExtra(EXTRA_ACTION)
        val action = actionName?.let { runCatching { PendingConfirmedAction.valueOf(it) }.getOrNull() }
        if (action == null) {
            finish()
            return
        }
        resolvedAction = action
        targetVin = intent?.getStringExtra(EXTRA_VIN)
        val intentVehicleName = intent?.getStringExtra(EXTRA_VEHICLE_NAME)
        val forceVerification = intent?.getBooleanExtra(EXTRA_FORCE_VERIFICATION, false) == true

        setContent {
            val state by overlayState.collectAsState()
            if (state.showTraditionalDialog && state.action != null) {
                BetterBlueTheme(themePreference = state.themePreference) {
                    CommandConfirmationDialog(
                        action = state.action!!,
                        vehicleName = state.vehicleName,
                        onConfirm = { dispatchConfirmedCommand() },
                        onDismiss = { finish() },
                    )
                }
            }
        }

        lifecycleScope.launch {
            val (prefs, snapshot, hasAccount) = withContext(Dispatchers.IO) {
                val sessionRepo = app.createSessionRepository()
                val loadedPrefs = runCatching { sessionRepo.loadPreferences() }.getOrDefault(
                    dev.payton.betterblue.data.AppPreferences(),
                )
                val loadedSnap = runCatching { app.createWidgetSnapshotStore().load() }.getOrDefault(
                    WidgetStateSnapshot(),
                )
                val accounts = runCatching { sessionRepo.loadAccountsState() }.getOrDefault(
                    dev.payton.betterblue.data.StoredAccountsState(),
                )
                Triple(loadedPrefs, loadedSnap, accounts.accounts.isNotEmpty())
            }

            if (!hasAccount && !snapshot.isSignedIn) {
                startActivity(
                    Intent(this@WidgetCommandActivity, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    },
                )
                finish()
                return@launch
            }

            val vehicle = snapshot.vehicles.firstOrNull { it.vin == targetVin } ?: snapshot.activeVehicle
            targetVin = targetVin ?: vehicle?.vin
            val vehicleName = intentVehicleName?.takeIf { it.isNotBlank() }
                ?: vehicle?.model
                ?: "vehicle"

            if (prefs.biometricToConfirm || forceVerification) {
                val copy = confirmationCopyFor(action, vehicleName)
                app.createBiometricConfirmer().authenticate(
                    activity = this@WidgetCommandActivity,
                    title = copy.title,
                    subtitle = copy.message,
                    onConfirmed = { dispatchConfirmedCommand() },
                    onCancelled = { finish() },
                    onUnavailable = {
                        overlayState.value = OverlayUiState(
                            showTraditionalDialog = true,
                            action = action,
                            vehicleName = vehicleName,
                            themePreference = prefs.themePreference,
                        )
                    },
                )
            } else {
                overlayState.value = OverlayUiState(
                    showTraditionalDialog = true,
                    action = action,
                    vehicleName = vehicleName,
                    themePreference = prefs.themePreference,
                )
            }
        }
    }

    private fun dispatchConfirmedCommand() {
        val action = resolvedAction ?: run {
            finish()
            return
        }
        val commandType = when (action) {
            PendingConfirmedAction.LOCK -> "lock"
            PendingConfirmedAction.UNLOCK -> "unlock"
            PendingConfirmedAction.START_CHARGE -> "startCharge"
            PendingConfirmedAction.STOP_CHARGE -> "stopCharge"
            PendingConfirmedAction.START_CLIMATE -> return finish()
        }
        app.enqueueWidgetCommand(vin = targetVin, commandType = commandType)
        finish()
    }

    companion object {
        const val EXTRA_ACTION = "dev.payton.betterblue.widget.EXTRA_ACTION"
        const val EXTRA_VIN = "dev.payton.betterblue.widget.EXTRA_VIN"
        const val EXTRA_VEHICLE_NAME = "dev.payton.betterblue.widget.EXTRA_VEHICLE_NAME"
        const val EXTRA_FORCE_VERIFICATION = "dev.payton.betterblue.widget.EXTRA_FORCE_VERIFICATION"

        fun createIntent(
            context: Context,
            action: PendingConfirmedAction,
            vin: String?,
            vehicleName: String?,
            forceVerification: Boolean = false,
        ): Intent = Intent(context, WidgetCommandActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            putExtra(EXTRA_ACTION, action.name)
            putExtra(EXTRA_VIN, vin)
            putExtra(EXTRA_VEHICLE_NAME, vehicleName)
            putExtra(EXTRA_FORCE_VERIFICATION, forceVerification)
        }

        /**
         * Creates an explicit intent for assistant-initiated unlocks that always enforces
         * biometric/device-credential verification (with a confirmation dialog fallback only
         * when no lock screen is enrolled), regardless of the in-app Biometric to Confirm toggle.
         */
        fun createAssistantUnlockIntent(
            context: Context,
            vin: String?,
            vehicleName: String?,
        ): Intent = createIntent(
            context = context,
            action = PendingConfirmedAction.UNLOCK,
            vin = vin,
            vehicleName = vehicleName,
            forceVerification = true,
        ).apply {
            data = Uri.parse("greenlink://verify/unlock/${Uri.encode(vin.orEmpty())}")
        }
    }
}
