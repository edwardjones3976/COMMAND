package com.command.accountability

import androidx.room.withTransaction
import com.command.data.ApplyResult
import com.command.data.OccurrenceRepository
import com.command.domain.model.EventSource
import com.command.domain.occurrence.OccurrenceCommand
import com.command.data.db.CommandDb
import com.command.data.db.SettingRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

enum class EvidenceType { NONE, PHOTO, STATEMENT }

data class VerifiableEvidence(
    val type: EvidenceType,
    val summary: String,
    val timestampUtc: Long,
)

data class TacticalIntegrityState(
    val score: Int = 100,
    val completedWithProofCount: Int = 0,
    val forfeitCount: Int = 0,
    val penanceCompletedCount: Int = 0,
    val latestEvidenceSummary: String? = null,
) {
    val rank: TacticalRank
        get() = when {
            score >= 90 -> TacticalRank.HONOR_GUARD
            score >= 70 -> TacticalRank.DISCIPLINED
            score >= 40 -> TacticalRank.PROBATION
            else -> TacticalRank.COMPROMISED
        }

    fun toJson(): String {
        val json = JSONObject()
        json.put("score", score)
        json.put("completedWithProofCount", completedWithProofCount)
        json.put("forfeitCount", forfeitCount)
        json.put("penanceCompletedCount", penanceCompletedCount)
        if (latestEvidenceSummary != null) {
            json.put("latestEvidenceSummary", latestEvidenceSummary)
        }
        return json.toString()
    }

    companion object {
        fun fromJson(jsonStr: String?): TacticalIntegrityState {
            if (jsonStr.isNullOrBlank()) return TacticalIntegrityState()
            return runCatching {
                val json = JSONObject(jsonStr)
                TacticalIntegrityState(
                    score = json.optInt("score", 100),
                    completedWithProofCount = json.optInt("completedWithProofCount", 0),
                    forfeitCount = json.optInt("forfeitCount", 0),
                    penanceCompletedCount = json.optInt("penanceCompletedCount", 0),
                    latestEvidenceSummary = if (json.has("latestEvidenceSummary")) json.getString("latestEvidenceSummary") else null,
                )
            }.getOrDefault(TacticalIntegrityState())
        }
    }
}

enum class TacticalRank { HONOR_GUARD, DISCIPLINED, PROBATION, COMPROMISED }

@Singleton
class TacticalIntegrityManager @Inject constructor(
    private val db: CommandDb,
) {
    val integrity: Flow<TacticalIntegrityState> = db.settings()
        .observe(KEY_TACTICAL_INTEGRITY)
        .map { stored: String? ->
            TacticalIntegrityState.fromJson(stored)
        }
        .distinctUntilChanged()

    suspend fun getSnapshot(): TacticalIntegrityState {
        val stored = db.settings().get(KEY_TACTICAL_INTEGRITY)
        return TacticalIntegrityState.fromJson(stored)
    }

    /** A durable first-open instant: reopening or process death never grants another timer. */
    suspend fun commandPostStart(occurrenceId: String, nowUtc: Long): Long = db.withTransaction {
        val key = "command_post_start:$occurrenceId"
        db.settings().get(key)?.toLongOrNull() ?: nowUtc.also {
            db.settings().put(SettingRow(key, it.toString()))
        }
    }

    /** The state machine is authoritative; a rejected or duplicate tap cannot change accounting. */
    suspend fun settle(
        repository: OccurrenceRepository,
        occurrenceId: String,
        command: OccurrenceCommand,
        evidence: VerifiableEvidence? = null,
    ): ApplyResult = repository.applyAndRecord(occurrenceId, command, EventSource.USER) {
        val current = getSnapshot()
        val updated = when (command) {
            OccurrenceCommand.ReportDone -> current.copy(
                score = (current.score + 5).coerceAtMost(100),
                completedWithProofCount = current.completedWithProofCount + if (evidence != null && evidence.type != EvidenceType.NONE && evidence.summary.isNotBlank()) 1 else 0,
                latestEvidenceSummary = evidence?.takeIf { it.type != EvidenceType.NONE && it.summary.isNotBlank() }?.let { "${it.type.name}: ${it.summary.take(2000)}" } ?: current.latestEvidenceSummary,
            )
            is OccurrenceCommand.Skip -> current.copy(score = (current.score - 20).coerceAtLeast(0), forfeitCount = current.forfeitCount + 1)
            is OccurrenceCommand.Delay -> current.copy(penanceCompletedCount = current.penanceCompletedCount + 1)
            else -> error("Unsupported accountability command")
        }
        db.settings().put(SettingRow(KEY_TACTICAL_INTEGRITY, updated.toJson()))
    }

    companion object {
        const val KEY_TACTICAL_INTEGRITY = "tactical_integrity_ledger"
    }
}
