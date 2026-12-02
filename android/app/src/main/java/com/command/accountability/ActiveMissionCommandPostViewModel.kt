package com.command.accountability

import androidx.lifecycle.ViewModel
import com.command.ui.guardedScope
import com.command.domain.dials.FrictionEvidence
import com.command.reveille.FrictionPrompt
import com.command.reveille.FrictionAction
import com.command.data.ApplyResult
import com.command.data.OccurrenceRepository
import com.command.domain.time.Clock
import com.command.data.db.OccurrenceRow
import com.command.domain.model.EventSource
import com.command.domain.occurrence.OccurrenceCommand
import com.command.domain.occurrence.OccurrenceState
import com.command.domain.occurrence.SkipReason
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CommandPostUiState(
    val occurrenceId: String = "",
    val missionTitle: String = "",
    val firstAction: String = "",
    val currentStepIndex: Int = 0,
    val stepSecondsRemaining: Int = 120,
    val totalSecondsRemaining: Int = 1800,
    val isFocusShieldActive: Boolean = false,
    val evidence: VerifiableEvidence? = null,
    val isCompleted: Boolean = false,
    val showEvidenceDialog: Boolean = false,
    val showPenanceDialog: Boolean = false,
    val coachMessage: String = "",
    val actionRejected: Boolean = false,
)

@HiltViewModel
class ActiveMissionCommandPostViewModel @Inject constructor(
    private val repository: OccurrenceRepository,
    private val integrityManager: TacticalIntegrityManager,
    private val clock: Clock,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CommandPostUiState())
    val uiState: StateFlow<CommandPostUiState> = _uiState.asStateFlow()

    private val _friction = MutableStateFlow<FrictionPrompt?>(null)
    val friction: StateFlow<FrictionPrompt?> = _friction.asStateFlow()
    fun dismissFriction() { _friction.value = null }
    fun confirmFriction(evidence: FrictionEvidence) {
        val prompt = _friction.value ?: return
        _friction.value = null
        prompt.retry(evidence)
    }

    private var timerJob: Job? = null
    private var observerJob: Job? = null
    private var occurrenceRow: OccurrenceRow? = null
    private var settling = false

    fun load(occurrenceId: String) {
        if (_uiState.value.occurrenceId == occurrenceId) return
        observerJob?.cancel()
        timerJob?.cancel()
        occurrenceRow = null
        _friction.value = null
        _uiState.value = CommandPostUiState(occurrenceId = occurrenceId)
        observerJob = guardedScope.launch {
            val initial = repository.get(occurrenceId)
            if (_uiState.value.occurrenceId != occurrenceId) return@launch
            if (initial == null) {
                _uiState.value = _uiState.value.copy(actionRejected = true)
                return@launch
            }
            val start = integrityManager.commandPostStart(occurrenceId, clock.nowMs())
            if (_uiState.value.occurrenceId != occurrenceId) return@launch
            timerJob = guardedScope.launch {
                while (true) {
                    if (_uiState.value.occurrenceId != occurrenceId || _uiState.value.isCompleted) break
                    val elapsed = ((clock.nowMs() - start).coerceAtLeast(0) / 1000).coerceAtMost(1800).toInt()
                    val step = when { elapsed < 120 -> 0; elapsed < 420 -> 1; else -> 2 }
                    val deadline = when (step) { 0 -> 120; 1 -> 420; else -> 1800 }
                    _uiState.value = _uiState.value.copy(currentStepIndex = step,
                        stepSecondsRemaining = (deadline - elapsed).coerceAtLeast(0), totalSecondsRemaining = 1800 - elapsed)
                    if (elapsed >= 1800) break
                    delay(1000)
                }
            }
            repository.observe(occurrenceId).collectLatest { row ->
                if (_uiState.value.occurrenceId != occurrenceId) return@collectLatest
                occurrenceRow = row
                val brief = row?.let { repository.missionBrief(it.missionId) }
                if (_uiState.value.occurrenceId == occurrenceId) {
                    _uiState.value = _uiState.value.copy(missionTitle = brief?.title.orEmpty(),
                        firstAction = brief?.firstAction.orEmpty(), isCompleted = row?.state?.isFinished == true)
                }
            }
        }
    }

    fun toggleFocusShield(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(isFocusShieldActive = enabled)
    }

    fun openEvidenceDialog() {
        _uiState.value = _uiState.value.copy(showEvidenceDialog = true)
    }

    fun dismissEvidenceDialog() {
        _uiState.value = _uiState.value.copy(showEvidenceDialog = false)
    }

    fun openPenanceDialog() {
        _uiState.value = _uiState.value.copy(showPenanceDialog = true)
    }

    fun dismissPenanceDialog() {
        _uiState.value = _uiState.value.copy(showPenanceDialog = false)
    }

    fun submitEvidence(evidence: VerifiableEvidence) {
        _uiState.value = _uiState.value.copy(
            evidence = evidence,
            showEvidenceDialog = false,
        )
        completeMission()
    }

    fun completeMission() = settle(OccurrenceCommand.ReportDone, _uiState.value.evidence)

    fun handlePenanceCompleted() = settle(OccurrenceCommand.Delay(15))

    fun handleForfeit() = settle(OccurrenceCommand.Skip(SkipReason.USER))

    private fun settle(command: OccurrenceCommand, evidence: VerifiableEvidence? = null) {
        val occurrence = occurrenceRow ?: return
        if (settling || occurrence.id != _uiState.value.occurrenceId) return
        settling = true
        guardedScope.launch {
            try {
                val result = integrityManager.settle(repository, occurrence.id, command, evidence)
                if (_uiState.value.occurrenceId == occurrence.id && result is ApplyResult.Applied) {
                    _uiState.value = _uiState.value.copy(isCompleted = true, showPenanceDialog = false, showEvidenceDialog = false)
                } else if (_uiState.value.occurrenceId == occurrence.id && result is ApplyResult.NeedsFriction) {
                    _uiState.value = _uiState.value.copy(showPenanceDialog = false, actionRejected = false)
                    val action = if (command is OccurrenceCommand.Delay) FrictionAction.DELAY else FrictionAction.SKIP
                    _friction.value = FrictionPrompt(result.required, action) { given ->
                        if (_uiState.value.occurrenceId == occurrence.id) {
                            val retry = when (command) {
                                is OccurrenceCommand.Delay -> command.copy(friction = given)
                                is OccurrenceCommand.Skip -> command.copy(friction = given)
                                else -> command
                            }
                            settle(retry, evidence)
                        }
                    }
                } else if (_uiState.value.occurrenceId == occurrence.id) {
                    _uiState.value = _uiState.value.copy(actionRejected = true)
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled
            } catch (failure: Exception) {
                if (_uiState.value.occurrenceId == occurrence.id) _uiState.value = _uiState.value.copy(actionRejected = true)
            } finally { settling = false }
        }
    }
}
