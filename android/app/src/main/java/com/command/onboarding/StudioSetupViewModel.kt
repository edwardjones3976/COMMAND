package com.command.onboarding

import androidx.lifecycle.ViewModel
import com.command.data.AppSettings
import com.command.data.DirectorResult
import com.command.data.SaveChainResult
import com.command.data.ProfileRepository
import com.command.data.db.CommandDb
import com.command.data.db.SettingRow
import com.command.domain.dials.ChainOp
import com.command.domain.dials.ChainSpec
import com.command.domain.dials.HandshakeMode
import com.command.domain.dials.StepSpec
import com.command.ui.guardedScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class StudioSetupViewModel @Inject constructor(private val db: CommandDb, private val profiles: ProfileRepository, private val settings: AppSettings) : ViewModel() {
    fun saveProfile(coach: String, callSign: String, then: () -> Unit) {
        guardedScope.launch {
            db.settings().put(SettingRow("studio_callsign", callSign.trim().take(80)))
            db.settings().put(SettingRow("studio_coach", coach))
            then()
        }
    }
    fun arm(preset: String, handshake: String, then: () -> Unit) {
        guardedScope.launch {
            val id = when (preset) { "nudge" -> "builtin_nudge"; "steady" -> "builtin_steady"; else -> "builtin_reveille_max" }
            val mode = when (handshake) { "hold" -> HandshakeMode.HOLD; "seq" -> HandshakeMode.CONFIRM_SEQUENCE; else -> HandshakeMode.TYPING }
            // Apply the saved coach to the chosen preset, not the previously active profile.
            val coach = db.settings().get("studio_coach") ?: return@launch
            if (profiles.chooseDirector(coach, id) !is DirectorResult.Chosen) return@launch
            if (profiles.saveChain(id, ChainSpec(ChainOp.SEQUENCE, listOf(StepSpec(mode, 3, 30, if (mode == HandshakeMode.HOLD) 5 else 0)))) != SaveChainResult.Saved) return@launch
            if (!profiles.activate(id)) return@launch
            settings.markOnboardingDone()
            then()
        }
    }
}
