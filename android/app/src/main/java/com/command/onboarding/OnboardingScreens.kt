package com.command.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.command.domain.reliability.Fix
import com.command.reliability.ItemCard
import com.command.reliability.rememberFixHandler
import com.command.R

object OnboardingTags {
    const val WELCOME_CONTINUE = "onboarding_welcome_continue"
    const val PERMISSIONS_LIST = "onboarding_permissions_list"
    const val PERMISSIONS_ALL_SET = "onboarding_permissions_all_set"
    const val PERMISSIONS_CONTINUE = "onboarding_permissions_continue"
    const val FIRST_CREATE = "onboarding_first_create"
    const val FIRST_SKIP = "onboarding_first_skip"
    const val FIRST_DONE = "onboarding_first_done"
    const val PROFILE_CALLSIGN = "onboarding_profile_callsign"
    const val PROFILE_SAVE = "onboarding_profile_save"
    const val PRESET_ARM = "onboarding_preset_arm"
    const val PRESET_REVEILLE_MAX = "onboarding_preset_reveille_max"
    const val PRESET_STEADY = "onboarding_preset_steady"
    const val PRESET_NUDGE = "onboarding_preset_nudge"
}

/** The first thing a new install shows: what COMMAND does, and that the person stays in charge. */
@Composable
fun WelcomeScreen(onContinue: () -> Unit) {
    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.onboarding_welcome_title), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.onboarding_welcome_lead), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.onboarding_welcome_point_ring), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.onboarding_welcome_point_control), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.onboarding_welcome_point_private), style = MaterialTheme.typography.bodyLarge)
            Button(
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag(OnboardingTags.WELCOME_CONTINUE),
            ) { Text(stringResource(R.string.onboarding_continue), style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
fun PermissionsRoute(onContinue: () -> Unit, viewModel: OnboardingViewModel = hiltViewModel(), finishOnContinue: Boolean = true) {
    val state by viewModel.permissions.collectAsStateWithLifecycle()
    val canAsk = (state as? PermissionsUiState.Ready)?.canAskNotifications ?: false
    val onFix = rememberFixHandler(canAsk, viewModel::onNotificationRequestResult)

    // The person can come back from Android's settings with something changed, so look again whenever this screen returns.
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    PermissionsScreen(state = state, onFix = onFix, onContinue = { if (finishOnContinue) viewModel.finish(onContinue) else onContinue() })
}

/**
 * Asks for what alarms need, one reason at a time. Nothing here is required: Continue is always available, and what a refusal
 * costs is said next to the thing that was refused.
 */
@Composable
fun PermissionsScreen(state: PermissionsUiState, onFix: (Fix) -> Unit, onContinue: () -> Unit) {
    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.onboarding_permissions_title), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.onboarding_permissions_lead), style = MaterialTheme.typography.bodyLarge)
            when (state) {
                PermissionsUiState.Loading -> Box(Modifier.fillMaxWidth().padding(vertical = 16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                is PermissionsUiState.Ready -> {
                    if (state.allAllowed) {
                        Text(
                            stringResource(R.string.onboarding_permissions_all_set),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag(OnboardingTags.PERMISSIONS_ALL_SET),
                        )
                    }
                    Column(modifier = Modifier.testTag(OnboardingTags.PERMISSIONS_LIST), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        for (item in state.items) ItemCard(item, state.canAskNotifications, onFix)
                    }
                }
            }

            val context = androidx.compose.ui.platform.LocalContext.current
            val oemHelper = androidx.compose.runtime.remember { com.command.reliability.OemAutostart(context) }
            val oemLink = androidx.compose.runtime.remember { oemHelper.find() }
            if (oemLink != null) {
                androidx.compose.material3.Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            stringResource(R.string.oem_autostart_banner_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                        Text(
                            stringResource(R.string.oem_autostart_banner_body, oemLink.maker),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                        Button(
                            onClick = {
                                try {
                                    context.startActivity(oemLink.intent)
                                } catch (_: Exception) {}
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            Text(stringResource(R.string.oem_autostart_banner_action))
                        }
                    }
                }
            }

            Text(stringResource(R.string.onboarding_permissions_later), style = MaterialTheme.typography.bodyLarge)
            Button(
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag(OnboardingTags.PERMISSIONS_CONTINUE),
            ) { Text(stringResource(R.string.onboarding_continue), style = MaterialTheme.typography.labelLarge) }
        }
    }
}

/**
 * The last step: make a first mission, or leave it for later. When missions already exist (they came across from the previous
 * version) it says so instead of asking for one.
 */
@Composable
fun FirstMissionScreen(hasMissions: Boolean?, onCreate: () -> Unit, onSkip: () -> Unit) {
    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (hasMissions == null) {
                Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else if (hasMissions) {
                Text(stringResource(R.string.onboarding_have_title), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.onboarding_have_lead), style = MaterialTheme.typography.bodyLarge)
                Button(
                    onClick = onSkip,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag(OnboardingTags.FIRST_DONE),
                ) { Text(stringResource(R.string.onboarding_have_done), style = MaterialTheme.typography.labelLarge) }
            } else {
                Text(stringResource(R.string.onboarding_first_title), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
                Text(stringResource(R.string.onboarding_first_lead), style = MaterialTheme.typography.bodyLarge)
                Button(
                    onClick = onCreate,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag(OnboardingTags.FIRST_CREATE),
                ) { Text(stringResource(R.string.onboarding_first_create), style = MaterialTheme.typography.labelLarge) }
                OutlinedButton(
                    onClick = onSkip,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag(OnboardingTags.FIRST_SKIP),
                ) { Text(stringResource(R.string.onboarding_first_skip), style = MaterialTheme.typography.labelLarge) }
            }
        }
    }
}

@Composable
fun FirstMissionRoute(onCreate: () -> Unit, onSkip: () -> Unit, viewModel: OnboardingViewModel = hiltViewModel()) {
    val hasMissions by viewModel.hasMissions.collectAsStateWithLifecycle()
    FirstMissionScreen(hasMissions = hasMissions, onCreate = onCreate, onSkip = onSkip)
}

/** Step 3: Profile Setup */
@Composable
fun ProfileSetupScreen(
    onContinue: (coachId: String, callSign: String) -> Unit,
) {
    var callSign by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("Operator 1") }
    var selectedCoachId by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("pack_major_stone") }

    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.onboarding_profile_title), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.onboarding_profile_lead), style = MaterialTheme.typography.bodyLarge)

            androidx.compose.material3.OutlinedTextField(
                value = callSign,
                onValueChange = { callSign = it },
                label = { Text(stringResource(R.string.onboarding_profile_callsign_label)) },
                modifier = Modifier.fillMaxWidth().testTag(OnboardingTags.PROFILE_CALLSIGN),
                singleLine = true,
            )

            Text(stringResource(R.string.onboarding_profile_coach_label), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)

            com.command.ui.spirit.TacticalCoachRosterCard(
                activeFlexibility = com.command.domain.dials.Flexibility.RIGID,
                selectedCoachOverrideId = selectedCoachId,
                onSelectCoachOverride = { if (it != null) selectedCoachId = it },
            )

            Button(
                onClick = { onContinue(selectedCoachId, callSign) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag(OnboardingTags.PROFILE_SAVE),
            ) {
                Text(stringResource(R.string.onboarding_profile_save_continue), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Step 4: Alert Preset & Reveille Max */
@Composable
fun AlertPresetScreen(
    onArmSystem: () -> Unit,
    onArmSettings: (String, String) -> Unit = { _, _ -> onArmSystem() },
) {
    var selectedPreset by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("reveille_max") }
    var selectedHandshake by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf("hold") }

    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.onboarding_preset_title), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
            Text(stringResource(R.string.onboarding_preset_lead), style = MaterialTheme.typography.bodyLarge)

            // Reveille Max Option
            androidx.compose.material3.Card(
                onClick = { selectedPreset = "reveille_max" },
                modifier = Modifier.fillMaxWidth().testTag(OnboardingTags.PRESET_REVEILLE_MAX),
                colors = androidx.compose.material3.CardDefaults.cardColors(
                    containerColor = if (selectedPreset == "reveille_max") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                ),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.onboarding_preset_reveille_max),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    )
                    Text(stringResource(R.string.onboarding_preset_reveille_max_desc), style = MaterialTheme.typography.bodyMedium)
                }
            }

            // Command Steady Option
            androidx.compose.material3.Card(
                onClick = { selectedPreset = "steady" },
                modifier = Modifier.fillMaxWidth().testTag(OnboardingTags.PRESET_STEADY),
                colors = androidx.compose.material3.CardDefaults.cardColors(
                    containerColor = if (selectedPreset == "steady") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                ),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.onboarding_preset_steady),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    )
                    Text(stringResource(R.string.onboarding_preset_steady_desc), style = MaterialTheme.typography.bodyMedium)
                }
            }

            // Tactical Nudge Option
            androidx.compose.material3.Card(
                onClick = { selectedPreset = "nudge" },
                modifier = Modifier.fillMaxWidth().testTag(OnboardingTags.PRESET_NUDGE),
                colors = androidx.compose.material3.CardDefaults.cardColors(
                    containerColor = if (selectedPreset == "nudge") MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                ),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(R.string.onboarding_preset_nudge),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    )
                    Text(stringResource(R.string.onboarding_preset_nudge_desc), style = MaterialTheme.typography.bodyMedium)
                }
            }

            androidx.compose.material3.HorizontalDivider()

            Text(
                stringResource(R.string.onboarding_preset_custom_header),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                ),
                color = MaterialTheme.colorScheme.primary,
            )

            Text(stringResource(R.string.onboarding_preset_handshake_label), style = MaterialTheme.typography.titleSmall)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                androidx.compose.material3.FilterChip(
                    selected = selectedHandshake == "hold",
                    onClick = { selectedHandshake = "hold" },
                    label = { Text(stringResource(R.string.onboarding_preset_handshake_hold)) },
                )
                androidx.compose.material3.FilterChip(
                    selected = selectedHandshake == "seq",
                    onClick = { selectedHandshake = "seq" },
                    label = { Text(stringResource(R.string.onboarding_preset_handshake_seq)) },
                )
                androidx.compose.material3.FilterChip(
                    selected = selectedHandshake == "typing",
                    onClick = { selectedHandshake = "typing" },
                    label = { Text(stringResource(R.string.onboarding_preset_handshake_typing)) },
                )
            }

            Button(
                onClick = { onArmSettings(selectedPreset, selectedHandshake) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag(OnboardingTags.PRESET_ARM),
            ) {
                Text(stringResource(R.string.onboarding_preset_arm_button), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
