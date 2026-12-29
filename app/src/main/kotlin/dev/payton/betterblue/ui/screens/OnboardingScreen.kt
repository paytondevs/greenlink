package dev.payton.betterblue.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.payton.betterblue.bridge.Brand
import dev.payton.betterblue.bridge.Region
import dev.payton.betterblue.ui.BetterBlueUiState
import dev.payton.betterblue.ui.OnboardingStep
import dev.payton.betterblue.ui.RecoveryAction
import dev.payton.betterblue.ui.UserFeedbackError
import dev.payton.betterblue.ui.components.FocusAwareTextField
import dev.payton.betterblue.ui.components.TooltipIconButton
import dev.payton.betterblue.ui.components.TouchTargetFilterChip
import dev.payton.betterblue.ui.components.VerticalScrollStateBar

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    state: BetterBlueUiState,
    onSelectBrand: (Brand) -> Unit,
    onSelectRegion: (Region) -> Unit,
    onStepChange: (OnboardingStep) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onPinChange: (String) -> Unit,
    onRefreshTokenChange: (String) -> Unit,
    onStaySignedInChange: (Boolean) -> Unit,
    onSignIn: () -> Unit,
    onCancelAddAccount: () -> Unit,
    onRecoveryAction: (RecoveryAction) -> Unit,
    onTextFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var showPin by rememberSaveable { mutableStateOf(false) }
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    val emailFocus = remember { FocusRequester() }

    LaunchedEffect(state.onboardingStep) {
        if (state.onboardingStep == OnboardingStep.ENTER_CREDENTIALS) {
            runCatching { emailFocus.requestFocus() }
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .testTag("onboarding_screen"),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 24.dp),
        ) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLowest,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.padding(24.dp),
                ) {
                    // Header
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(48.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.DirectionsCar,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (state.isAddingAccount) "Add Vehicle Account" else "Welcome to Greenlink",
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                            )
                            Text(
                                text = if (state.onboardingStep == OnboardingStep.PICK_BRAND_REGION) {
                                    "Step 1 of 2 · Choose your vehicle brand & region"
                                } else {
                                    "Step 2 of 2 · Sign in with your connected services account"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (state.isAddingAccount && state.isSignedIn) {
                            TextButton(
                                onClick = onCancelAddAccount,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .pointerHoverIcon(PointerIcon.Hand),
                            ) {
                                Text("Cancel", maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    state.errorCard?.let { error ->
                        InlineErrorCard(error = error, onAction = onRecoveryAction)
                    }

                    if (state.onboardingStep == OnboardingStep.PICK_BRAND_REGION) {
                        Text(
                            text = "Brand",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Brand.entries.forEach { brand ->
                                val selected = state.brand == brand
                                Surface(
                                    shape = MaterialTheme.shapes.medium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    border = if (selected) {
                                        BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
                                    } else {
                                        null
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(MaterialTheme.shapes.medium)
                                        .minimumInteractiveComponentSize()
                                        .defaultMinSize(minHeight = 64.dp)
                                        .clickable { onSelectBrand(brand) }
                                        .pointerHoverIcon(PointerIcon.Hand)
                                        .testTag("brand_card_${brand.wireValue}"),
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.padding(12.dp),
                                    ) {
                                        Text(
                                            text = brand.displayName,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }

                        Text(
                            text = "Region",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            state.supportedRegions.forEach { region ->
                                val isBeta = region in state.betaRegions
                                TouchTargetFilterChip(
                                    selected = state.region == region,
                                    label = if (isBeta) "${region.displayName} (Beta)" else region.displayName,
                                    onClick = { onSelectRegion(region) },
                                )
                            }
                        }

                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = { onStepChange(OnboardingStep.ENTER_CREDENTIALS) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minHeight = 52.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .testTag("onboarding_continue_btn"),
                        ) {
                            Text("Continue", maxLines = 1, softWrap = false)
                        }
                    } else {
                        // Step 2: Brand & Region summary chip + Credentials
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${state.brand.displayName} · ${state.region.displayName}",
                                        style = MaterialTheme.typography.titleSmall,
                                    )
                                    Text(
                                        text = if (state.requiresPin) "Account + PIN required" else "Email & password sign-in",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(
                                    onClick = { onStepChange(OnboardingStep.PICK_BRAND_REGION) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .pointerHoverIcon(PointerIcon.Hand),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Change", maxLines = 1, softWrap = false)
                                }
                            }
                        }

                        FocusAwareTextField(
                            value = state.username,
                            onValueChange = onUsernameChange,
                            label = "Email / Username",
                            placeholder = "driver@example.com",
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Email,
                                imeAction = ImeAction.Next,
                            ),
                            onTextFocusChanged = onTextFocusChanged,
                            modifier = Modifier
                                .focusRequester(emailFocus)
                                .testTag("onboarding_username"),
                        )

                        FocusAwareTextField(
                            value = state.password,
                            onValueChange = onPasswordChange,
                            label = "Password",
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = if (state.requiresPin) ImeAction.Next else ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(onDone = { onSignIn() }),
                            trailingIcon = {
                                TooltipIconButton(
                                    tooltip = if (showPassword) "Hide password" else "Show password",
                                    icon = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    onClick = { showPassword = !showPassword },
                                )
                            },
                            onTextFocusChanged = onTextFocusChanged,
                            modifier = Modifier.testTag("onboarding_password"),
                        )

                        if (state.requiresPin) {
                            FocusAwareTextField(
                                value = state.pin,
                                onValueChange = onPinChange,
                                label = "Service PIN",
                                supportingText = "4-digit PIN used for remote vehicle commands",
                                visualTransformation = if (showPin) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.NumberPassword,
                                    imeAction = ImeAction.Done,
                                ),
                                keyboardActions = KeyboardActions(onDone = { onSignIn() }),
                                trailingIcon = {
                                    TooltipIconButton(
                                        tooltip = if (showPin) "Hide PIN" else "Show PIN",
                                        icon = if (showPin) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                        onClick = { showPin = !showPin },
                                    )
                                },
                                onTextFocusChanged = onTextFocusChanged,
                                modifier = Modifier.testTag("onboarding_pin"),
                            )
                        }

                        // Stay signed in (Android Keystore AES-256-GCM)
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.medium)
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minHeight = 56.dp)
                                .toggleable(
                                    value = state.staySignedIn,
                                    role = Role.Switch,
                                    onValueChange = onStaySignedInChange,
                                )
                                .pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Stay signed in", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "Encrypted on-device with Android Keystore",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(checked = state.staySignedIn, onCheckedChange = null)
                            }
                        }

                        // Unobtrusive Advanced Refresh Token expander
                        TextButton(
                            onClick = { showAdvanced = !showAdvanced },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minHeight = 48.dp)
                                .pointerHoverIcon(PointerIcon.Hand),
                        ) {
                            Text(
                                text = "Advanced: Use refresh token",
                                maxLines = 1,
                                softWrap = false,
                            )
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = if (showAdvanced) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = null,
                            )
                        }

                        if (showAdvanced) {
                            FocusAwareTextField(
                                value = state.manualRefreshToken,
                                onValueChange = onRefreshTokenChange,
                                label = "Refresh Token (Optional)",
                                supportingText = "For Kia Europe / CCU accounts using a pre-issued refresh token",
                                onTextFocusChanged = onTextFocusChanged,
                            )
                        }

                        Button(
                            onClick = onSignIn,
                            enabled = !state.isAuthenticating && state.username.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .defaultMinSize(minHeight = 52.dp)
                                .pointerHoverIcon(PointerIcon.Hand)
                                .testTag("onboarding_signin_btn"),
                        ) {
                            if (state.isAuthenticating) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("Signing in…", maxLines = 1, softWrap = false)
                            } else {
                                Text("Sign In", maxLines = 1, softWrap = false)
                            }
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

@Composable
fun InlineErrorCard(
    error: UserFeedbackError,
    onAction: (RecoveryAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = modifier
            .fillMaxWidth()
            .testTag("error_recovery_card"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(14.dp),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = error.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = error.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            FilledTonalButton(
                onClick = { onAction(error.action) },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .pointerHoverIcon(PointerIcon.Hand),
            ) {
                Text(error.action.buttonLabel, maxLines = 1, softWrap = false)
            }
        }
    }
}
