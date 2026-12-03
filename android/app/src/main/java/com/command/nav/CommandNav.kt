package com.command.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.command.accessibility.AccessibilityScreen
import com.command.calendar.CalendarSourcesRoute
import com.command.consents.ConsentCenterRoute
import com.command.domain.dials.HandshakeMode
import com.command.detail.OccurrenceDetailRoute
import com.command.editor.MissionEditorRoute
import com.command.followup.FollowUpRoute
import com.command.handshake.HandshakeEditorRoute
import com.command.handshake.HandshakeProfilesRoute
import com.command.handshake.RegisterTokenRoute
import com.command.handshake.RegisterTokenViewModel
import com.command.history.HistoryRoute
import com.command.onboarding.FirstMissionRoute
import com.command.onboarding.PermissionsRoute
import com.command.onboarding.WelcomeScreen
import com.command.profiles.ActivityRulesRoute
import com.command.profiles.DialsRoute
import com.command.profiles.ProfilesRoute
import com.command.profiles.VoiceRoute
import com.command.rest.RestWindowsRoute
import com.command.reliability.ReliabilityRoute
import com.command.schedule.ScheduleRoute
import com.command.settings.SettingsRoute
import com.command.yourdata.DataRoute

object Routes {
    const val PROFILE_SETUP = "profile_setup"
    const val ALERT_PRESET = "alert_preset"
    const val VOICE_DEBRIEF = "voice_debrief"
    const val MISSIONS = "missions"
    const val COMMAND_POST_PATTERN = "command_post/{id}"
    fun commandPost(id: String) = "command_post/$id"
    const val WELCOME = "welcome"
    const val PERMISSIONS = "permissions"
    const val FIRST_MISSION = "first_mission"
    const val SCHEDULE = "schedule"
    const val RELIABILITY = "reliability"
    const val CONSENTS = "consents"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val DATA = "data"
    const val HANDSHAKES = "handshakes"
    const val CALENDARS = "calendars"
    const val PROFILES = "profiles"
    const val RULES = "activity_rules"
    const val REST_WINDOWS = "rest_windows"
    const val ACCESSIBILITY = "accessibility"

    private const val REGISTER_TOKEN_BASE = "register-token"

    /**
     * The codes that a handshake step which scans a code checks against (mode QR, the default), or the tags that a step which touches a tag
     * checks against (mode NFC). The mode is read by [com.command.handshake.RegisterTokenViewModel]; anything else is the codes.
     */
    const val REGISTER_TOKEN = "$REGISTER_TOKEN_BASE?${RegisterTokenViewModel.ARG_MODE}={${RegisterTokenViewModel.ARG_MODE}}"

    /** The route with no mode, as the profiles list and any older caller have it: the codes. */
    const val REGISTER_TOKEN_BARE = REGISTER_TOKEN_BASE

    fun registerToken(mode: HandshakeMode): String = "$REGISTER_TOKEN_BASE?${RegisterTokenViewModel.ARG_MODE}=${mode.name}"

    val registerTokenArguments = listOf(
        navArgument(RegisterTokenViewModel.ARG_MODE) {
            type = NavType.StringType
            defaultValue = HandshakeMode.QR.name
        },
    )
    const val ARG_ID = "id"
    private const val HANDSHAKE_EDITOR = "handshake"
    private const val DIALS = "dials"
    private const val VOICE = "voice"
    private const val DETAIL = "detail"
    private const val EDITOR = "mission"
    private const val FOLLOW_UP = "followup"

    /** The follow-up questions of the occurrence with this id. */
    const val FOLLOW_UP_PATTERN = "$FOLLOW_UP/{$ARG_ID}"

    fun followUp(occurrenceId: String): String = "$FOLLOW_UP/$occurrenceId"

    /** What is recorded about one occurrence. */
    const val DETAIL_PATTERN = "$DETAIL/{$ARG_ID}"

    fun detail(occurrenceId: String): String = "$DETAIL/$occurrenceId"

    /** The editor for a new mission, or for the mission with this id. */
    const val EDITOR_PATTERN = "$EDITOR?$ARG_ID={$ARG_ID}"

    fun editor(missionId: String? = null): String = if (missionId == null) EDITOR else "$EDITOR?$ARG_ID=$missionId"

    /** The handshake editor of the profile with this id. */
    const val HANDSHAKE_EDITOR_PATTERN = "$HANDSHAKE_EDITOR/{$ARG_ID}"

    fun handshakeEditor(profileId: String): String = "$HANDSHAKE_EDITOR/$profileId"

    /** The dials of the profile with this id. */
    const val DIALS_PATTERN = "$DIALS/{$ARG_ID}"

    fun dials(profileId: String): String = "$DIALS/$profileId"

    /** Who speaks for the profile with this id. */
    const val VOICE_PATTERN = "$VOICE/{$ARG_ID}"

    fun voice(profileId: String): String = "$VOICE/$profileId"
}

/** The screens of the app and the ways between them. The lock-screen flow is a separate activity and is not part of this. */
@Composable
fun CommandNav(openOccurrence: String? = null, onOpenedOccurrence: () -> Unit = {}, entry: AppEntryViewModel = hiltViewModel()) {
    val start by entry.start.collectAsStateWithLifecycle()
    val destination = start
    if (destination == null) {
        // The setting is read in a moment; until then show the app's own background rather than a screen that is about to change.
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
    } else {
        CommandNavHost(startDestination = destination, openOccurrence = openOccurrence, onOpenedOccurrence = onOpenedOccurrence)
    }
}

@Composable
private fun CommandNavHost(
    startDestination: String,
    openOccurrence: String?,
    onOpenedOccurrence: () -> Unit,
    navController: NavHostController = rememberNavController(),
) {
    // A check-in notification's Open action asks for one occurrence's questions. It waits here until the host exists, then goes.
    LaunchedEffect(openOccurrence) {
        if (openOccurrence != null) {
            navController.navigate(Routes.followUp(openOccurrence))
            onOpenedOccurrence()
        }
    }
    NavHost(navController = navController, startDestination = startDestination) {
        composable(Routes.WELCOME) {
            WelcomeScreen(onContinue = { navController.navigate(Routes.PERMISSIONS) })
        }
        composable(Routes.PERMISSIONS) {
            PermissionsRoute(
                finishOnContinue = false,
                onContinue = {
                    navController.navigate(Routes.PROFILE_SETUP)
                },
            )
        }
        composable(Routes.PROFILE_SETUP) {
            val setup: com.command.onboarding.StudioSetupViewModel = androidx.hilt.navigation.compose.hiltViewModel()
            com.command.onboarding.ProfileSetupScreen { coach, callSign ->
                setup.saveProfile(coach, callSign) { navController.navigate(Routes.ALERT_PRESET) }
            }
        }
        composable(Routes.ALERT_PRESET) {
            val setup: com.command.onboarding.StudioSetupViewModel = androidx.hilt.navigation.compose.hiltViewModel()
            com.command.onboarding.AlertPresetScreen(onArmSystem = {}, onArmSettings = { preset, handshake ->
                setup.arm(preset, handshake) { navController.navigate(Routes.FIRST_MISSION) { popUpTo(Routes.WELCOME) { inclusive = true } } }
            })
        }
        composable(Routes.FIRST_MISSION) {
            val toSchedule = { navController.navigate(Routes.SCHEDULE) { popUpTo(Routes.FIRST_MISSION) { inclusive = true } } }
            FirstMissionRoute(
                onCreate = {
                    // The schedule goes underneath, so saving the mission lands there.
                    toSchedule()
                    navController.navigate(Routes.editor())
                },
                onSkip = { toSchedule() },
            )
        }
        composable(Routes.SCHEDULE) {
            ScheduleRoute(
                onAdd = { navController.navigate(Routes.editor()) },
                onOpen = { missionId -> navController.navigate(Routes.editor(missionId)) },
                onOpenOccurrence = { occurrenceId -> navController.navigate(Routes.followUp(occurrenceId)) },
                onOpenReliability = { navController.navigate(Routes.RELIABILITY) },
                onOpenConsents = { navController.navigate(Routes.CONSENTS) },
                onOpenHistory = { navController.navigate(Routes.HISTORY) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenMissions = { navController.navigate(Routes.MISSIONS) },
                onOpenCalendars = { navController.navigate(Routes.CALENDARS) },
                onOpenProfiles = { navController.navigate(Routes.PROFILES) },
                onOpenHandshakes = { navController.navigate(Routes.HANDSHAKES) },
                onOpenRules = { navController.navigate(Routes.RULES) },
                onOpenRestWindows = { navController.navigate(Routes.REST_WINDOWS) },
                onOpenData = { navController.navigate(Routes.DATA) },
                onOpenTranscribe = { navController.navigate(Routes.VOICE_DEBRIEF) },
                onOpenCommandPost = { navController.navigate(Routes.commandPost(it)) },
            )
        }
        composable(Routes.VOICE_DEBRIEF) {
            val context = androidx.compose.ui.platform.LocalContext.current
            val recorder = androidx.compose.runtime.remember { com.command.cloud.VoiceAudioRecorder(context) }
            val repository = androidx.compose.runtime.remember { com.command.cloud.AudioTranscriptionRepository(context) }
            com.command.cloud.VoiceDebriefScreen(onBack = { navController.popBackStack() }, recorder = recorder, repository = repository,
                onCreateMission = { title, action ->
                    navController.navigate(Routes.editor())
                    navController.currentBackStackEntry?.savedStateHandle?.set("studio_draft_title", title)
                    navController.currentBackStackEntry?.savedStateHandle?.set("studio_draft_action", action)
                })
        }
        composable(Routes.MISSIONS) {
            com.command.schedule.MissionsRoute(
                onBack = { navController.popBackStack() },
                onOpenEditor = { navController.navigate(Routes.editor(it)) },
                onAddNewMission = { navController.navigate(Routes.editor()) },
            )
        }
        composable(Routes.COMMAND_POST_PATTERN, arguments = listOf(navArgument(Routes.ARG_ID) { type = NavType.StringType })) { entry ->
            com.command.accountability.CommandPostRoute(entry.arguments?.getString(Routes.ARG_ID).orEmpty(), onBack = { navController.popBackStack() })
        }
        composable(Routes.HISTORY) {
            HistoryRoute(onBack = { navController.popBackStack() }, onOpenOccurrence = { navController.navigate(Routes.detail(it)) })
        }
        composable(Routes.SETTINGS) {
            SettingsRoute(
                onBack = { navController.popBackStack() },
                onOpenHistory = { navController.navigate(Routes.HISTORY) },
                onOpenReliability = { navController.navigate(Routes.RELIABILITY) },
                onOpenConsents = { navController.navigate(Routes.CONSENTS) },
                onOpenData = { navController.navigate(Routes.DATA) },
                onOpenHandshakes = { navController.navigate(Routes.HANDSHAKES) },
                onOpenCalendars = { navController.navigate(Routes.CALENDARS) },
                onOpenProfiles = { navController.navigate(Routes.PROFILES) },
                onOpenRestWindows = { navController.navigate(Routes.REST_WINDOWS) },
                onOpenAccessibility = { navController.navigate(Routes.ACCESSIBILITY) },
            )
        }
        composable(Routes.ACCESSIBILITY) { AccessibilityScreen(onBack = { navController.popBackStack() }) }
        composable(Routes.CALENDARS) {
            CalendarSourcesRoute(onBack = { navController.popBackStack() })
        }
        composable(Routes.HANDSHAKES) {
            HandshakeProfilesRoute(
                onBack = { navController.popBackStack() },
                onEdit = { navController.navigate(Routes.handshakeEditor(it)) },
                onOpenCodes = { navController.navigate(Routes.REGISTER_TOKEN_BARE) },
            )
        }
        composable(Routes.REGISTER_TOKEN, arguments = Routes.registerTokenArguments) { RegisterTokenRoute(onBack = { navController.popBackStack() }) }
        composable(
            Routes.HANDSHAKE_EDITOR_PATTERN,
            arguments = listOf(navArgument(Routes.ARG_ID) { type = NavType.StringType }),
        ) { entry ->
            HandshakeEditorRoute(
                profileId = entry.arguments?.getString(Routes.ARG_ID).orEmpty(),
                onBack = { navController.popBackStack() },
                onOpenCodes = { mode -> navController.navigate(Routes.registerToken(mode)) },
                onOpenConsents = { navController.navigate(Routes.CONSENTS) },
            )
        }
        composable(Routes.PROFILES) {
            ProfilesRoute(
                onBack = { navController.popBackStack() },
                onOpenDials = { navController.navigate(Routes.dials(it)) },
                onOpenVoice = { navController.navigate(Routes.voice(it)) },
                onOpenHandshake = { navController.navigate(Routes.handshakeEditor(it)) },
                onOpenRules = { navController.navigate(Routes.RULES) },
            )
        }
        composable(
            Routes.DIALS_PATTERN,
            arguments = listOf(navArgument(Routes.ARG_ID) { type = NavType.StringType }),
        ) { entry ->
            DialsRoute(
                profileId = entry.arguments?.getString(Routes.ARG_ID).orEmpty(),
                onBack = { navController.popBackStack() },
                onOpenHandshake = { navController.navigate(Routes.handshakeEditor(it)) },
            )
        }
        composable(
            Routes.VOICE_PATTERN,
            arguments = listOf(navArgument(Routes.ARG_ID) { type = NavType.StringType }),
        ) { entry ->
            VoiceRoute(profileId = entry.arguments?.getString(Routes.ARG_ID).orEmpty(), onBack = { navController.popBackStack() })
        }
        composable(Routes.RULES) { ActivityRulesRoute(onBack = { navController.popBackStack() }) }
        composable(Routes.REST_WINDOWS) { RestWindowsRoute(onBack = { navController.popBackStack() }) }
        composable(Routes.DATA) { DataRoute(onBack = { navController.popBackStack() }) }
        composable(
            Routes.DETAIL_PATTERN,
            arguments = listOf(navArgument(Routes.ARG_ID) { type = NavType.StringType }),
        ) { entry ->
            OccurrenceDetailRoute(occurrenceId = entry.arguments?.getString(Routes.ARG_ID).orEmpty(), onBack = { navController.popBackStack() })
        }
        composable(Routes.RELIABILITY) { ReliabilityRoute(onBack = { navController.popBackStack() }) }
        composable(Routes.CONSENTS) { ConsentCenterRoute(onBack = { navController.popBackStack() }) }
        composable(
            Routes.FOLLOW_UP_PATTERN,
            arguments = listOf(navArgument(Routes.ARG_ID) { type = NavType.StringType }),
        ) { entry ->
            FollowUpRoute(occurrenceId = entry.arguments?.getString(Routes.ARG_ID).orEmpty(), onClose = { navController.popBackStack() })
        }
        composable(
            Routes.EDITOR_PATTERN,
            arguments = listOf(
                navArgument(Routes.ARG_ID) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            MissionEditorRoute(onDone = { navController.popBackStack() },
                initialTitle = entry.savedStateHandle.get<String>("studio_draft_title"),
                initialAction = entry.savedStateHandle.get<String>("studio_draft_action"))
        }
    }
}
