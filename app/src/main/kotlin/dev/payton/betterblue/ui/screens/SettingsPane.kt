package dev.payton.betterblue.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.payton.betterblue.data.DistanceDisplayUnit
import dev.payton.betterblue.data.TemperatureDisplayUnit
import dev.payton.betterblue.data.ThemePreference
import dev.payton.betterblue.ui.BetterBlueUiState
import dev.payton.betterblue.ui.LogFilter
import dev.payton.betterblue.ui.components.TooltipIconButton
import dev.payton.betterblue.ui.components.TouchTargetFilterChip
import dev.payton.betterblue.ui.components.VerticalScrollStateBar

/**
 * Left pane on >=600dp (and top on phone) for Settings:
 * Multi-account switcher + Display & Theme preferences.
 */
@Composable
fun SettingsAccountAndPrefsPane(
    state: BetterBlueUiState,
    includeDiagnosticsBelow: Boolean,
    onSwitchAccount: (String) -> Unit,
    onAddAccount: () -> Unit,
    onRemoveAccount: (String) -> Unit,
    onSignOut: () -> Unit,
    onTemperatureUnitChange: (TemperatureDisplayUnit) -> Unit,
    onDistanceUnitChange: (DistanceDisplayUnit) -> Unit,
    onThemeChange: (ThemePreference) -> Unit,
    onBiometricToConfirmChange: (Boolean) -> Unit,
    onSurroundViewVisibleChange: (String, Boolean) -> Unit,
    onRedactPiiChange: (Boolean) -> Unit,
    onOpenTroubleshooting: () -> Unit,
    onLogFilterChange: (LogFilter) -> Unit,
    onSelectLog: (String) -> Unit,
    onExportLogs: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()

    Box(modifier = modifier.fillMaxSize().testTag("settings_prefs_pane")) {
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(start = 16.dp, end = 22.dp, top = 16.dp, bottom = 24.dp),
        ) {
            Text("Settings", style = MaterialTheme.typography.titleLarge)

            // Accounts Card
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
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Accounts", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        FilledTonalButton(
                            onClick = onAddAccount,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .testTag("add_account_btn"),
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add", maxLines = 1, softWrap = false)
                        }
                    }

                    state.accountsState.accounts.forEach { account ->
                        val isActive = account.accountKey == state.activeAccount?.accountKey
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (isActive) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLowest
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = account.username,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = account.displayTitle + if (isActive) " · Active" else "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (!isActive) {
                                    FilledTonalButton(
                                        onClick = { onSwitchAccount(account.accountKey) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .pointerHoverIcon(PointerIcon.Hand),
                                    ) {
                                        Text("Switch", maxLines = 1, softWrap = false)
                                    }
                                }
                                TooltipIconButton(
                                    tooltip = "Remove ${account.username}",
                                    icon = Icons.Outlined.DeleteOutline,
                                    onClick = { onRemoveAccount(account.accountKey) },
                                )
                            }
                        }
                    }

                    if (state.isSignedIn) {
                        Button(
                            onClick = onSignOut,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .testTag("sign_out_btn"),
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Sign Out", maxLines = 1, softWrap = false)
                        }
                    }
                }
            }

            // Display & Theme Preferences Card
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(16.dp),
                ) {
                    Text("Display & Units", style = MaterialTheme.typography.titleMedium)

                    Text("Temperature", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TemperatureDisplayUnit.entries.forEach { unit ->
                            TouchTargetFilterChip(
                                selected = state.preferences.temperatureUnit == unit,
                                label = unit.symbol,
                                onClick = { onTemperatureUnitChange(unit) },
                            )
                        }
                    }

                    Text("Distance", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DistanceDisplayUnit.entries.forEach { unit ->
                            TouchTargetFilterChip(
                                selected = state.preferences.distanceUnit == unit,
                                label = unit.label,
                                onClick = { onDistanceUnitChange(unit) },
                            )
                        }
                    }

                    Text("Appearance", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemePreference.entries.forEach { theme ->
                            TouchTargetFilterChip(
                                selected = state.preferences.themePreference == theme,
                                label = theme.label,
                                onClick = { onThemeChange(theme) },
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .minimumInteractiveComponentSize()
                            .defaultMinSize(minHeight = 48.dp)
                            .toggleable(
                                value = state.preferences.biometricToConfirm,
                                role = Role.Switch,
                                onValueChange = onBiometricToConfirmChange,
                            )
                            .pointerHoverIcon(PointerIcon.Hand)
                            .testTag("settings_biometric_confirm_toggle"),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Biometric to Confirm", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "Use biometrics instead of confirmation dialogs for Lock, Unlock, Charge, and Start Climate",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = state.preferences.biometricToConfirm, onCheckedChange = null)
                    }

                    val selectedVehicle = state.selectedVehicle
                    if (selectedVehicle != null && state.supportsSurroundView) {
                        val visible = !state.isSurroundViewHiddenForSelected
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minHeight = 48.dp)
                                .toggleable(
                                    value = visible,
                                    role = Role.Switch,
                                    onValueChange = { onSurroundViewVisibleChange(selectedVehicle.vin, it) },
                                )
                                .pointerHoverIcon(PointerIcon.Hand)
                                .testTag("settings_surround_view_toggle"),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Show 360° Surround View", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    text = "Turn off if your ${selectedVehicle.model} trim doesn't have 360° cameras",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(checked = visible, onCheckedChange = null)
                        }
                    }
                }
            }

            if (includeDiagnosticsBelow) {
                DiagnosticsSummaryCard(
                    state = state,
                    onRedactPiiChange = onRedactPiiChange,
                    onOpenTroubleshooting = onOpenTroubleshooting,
                )
                Box(modifier = Modifier.fillMaxWidth().height(420.dp)) {
                    LogsListPane(
                        state = state,
                        onFilterChange = onLogFilterChange,
                        onSelectLog = onSelectLog,
                        onExportLogs = onExportLogs,
                        onClearLogs = onClearLogs,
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

/**
 * Right pane on >=600dp for Settings: Diagnostics, Swift Engine Info, Troubleshooting & Live Logs.
 */
@Composable
fun SettingsDiagnosticsPane(
    state: BetterBlueUiState,
    onRedactPiiChange: (Boolean) -> Unit,
    onOpenTroubleshooting: () -> Unit,
    onLogFilterChange: (LogFilter) -> Unit,
    onSelectLog: (String) -> Unit,
    onExportLogs: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp)
            .testTag("settings_diagnostics_pane"),
    ) {
        DiagnosticsSummaryCard(
            state = state,
            onRedactPiiChange = onRedactPiiChange,
            onOpenTroubleshooting = onOpenTroubleshooting,
        )
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LogsListPane(
                state = state,
                onFilterChange = onLogFilterChange,
                onSelectLog = onSelectLog,
                onExportLogs = onExportLogs,
                onClearLogs = onClearLogs,
            )
        }
    }
}

@Composable
private fun DiagnosticsSummaryCard(
    state: BetterBlueUiState,
    onRedactPiiChange: (Boolean) -> Unit,
    onOpenTroubleshooting: () -> Unit,
) {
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
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Outlined.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("Diagnostics & Swift Engine", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                FilledTonalButton(
                    onClick = onOpenTroubleshooting,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .defaultMinSize(minHeight = 48.dp)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .testTag("troubleshooting_btn"),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.HelpOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Guide", maxLines = 1, softWrap = false)
                }
            }

            val runtime = state.runtimeStatus
            Text(
                text = if (runtime != null) {
                    "${runtime.platformInfo.library} · ${runtime.platformInfo.operatingSystem} (${runtime.platformInfo.architecture}) · " +
                        "${runtime.caCertificateCount} Android CAs · " +
                        if (state.isOnline) "Online" else "Offline"
                } else {
                    state.runtimeError ?: "Initializing Swift BetterBlueKit…"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minHeight = 48.dp)
                    .toggleable(
                        value = state.preferences.redactPII,
                        role = Role.Switch,
                        onValueChange = onRedactPiiChange,
                    )
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Redact PII in HTTP Logs", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "Hides VIN, tokens, and GPS coordinates when exporting logs",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = state.preferences.redactPII, onCheckedChange = null)
            }
        }
    }
}
