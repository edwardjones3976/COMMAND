package com.command.data

import androidx.room.withTransaction
import com.command.data.db.CommandDb
import com.command.data.db.SettingRow
import com.command.domain.model.SettingKeys
import com.command.domain.occurrence.OccurrenceState
import com.command.domain.time.Clock
import javax.inject.Inject
import javax.inject.Singleton

/** What one pass of [HistoryPruner.prune] removed: occurrences, and audit rows (those of the occurrences and the loose ones). */
data class PruneReport(val occurrences: Int, val events: Int)

/**
 * Keeps a year of history and lets the rest go (owner decision 2026-12-03, amendment 46). Before it, nothing was ever removed: every alarm
 * that rang left its occurrence, its audit rows, its check-ins and its handshake attempts behind for good, and the database only grew.
 *
 * An occurrence goes when it was due more than [RETENTION_MS] ago and it is settled (see [isSettled]): it will never ring again, nothing has a
 * follow-up question or a final timeout on the way for it, and no screen is waiting on it. With it go its audit rows (the events table has no
 * foreign key, so they would otherwise stay), its check-ins, its handshake attempts, its calendar link, any conflict that names it, and the
 * settings rows named after it. Three are always kept, whatever their age: the one the alarm volume record names (putting the volume back must
 * never find its ring gone), the parent of a delayed occurrence that is itself still kept, and every occurrence that is not settled. Audit rows
 * that belong to no occurrence (a reading of the permissions, a reboot's summary, a pause) or to one that is already gone go after a year too.
 * Nothing reads them that far back: the refusal count looks back one day.
 *
 * It works in batches of [BATCH] occurrences, each its own transaction that looks for the rows and removes them together, so that a row
 * that moved in between is never taken and a ring that wants the database is never kept waiting for long. A batch that fails is rolled back
 * whole. The missions are left alone, deleted ones too: a mission is one row, and history is what grew.
 *
 * The reconcile calls [pruneIfDue] on its six-hourly run, so it runs at most once a day; the time of the last pass is kept in the settings.
 * Whatever goes wrong here is the caller's to catch and log: the alarms come first, and a pass that fails is tried again on the next run.
 */
@Singleton
class HistoryPruner @Inject constructor(
    private val db: CommandDb,
    private val clock: Clock,
    private val settings: AppSettings,
) {

    /**
     * Prunes when the last pass is a day old or more, or there has never been one, or the clock now says it was in the future (the clock was
     * put back, and waiting for it to catch up could mean waiting for months). Returns what was removed, or null when it was not due.
     */
    suspend fun pruneIfDue(): PruneReport? {
        val now = clock.nowMs()
        val last = db.settings().get(SettingKeys.HISTORY_PRUNED_AT)?.toLongOrNull()
        if (last != null && last <= now && now - last < INTERVAL_MS) return null
        return prune()
    }

    /** One pass, whether due or not. The time of the pass is written only when the whole of it worked, so a pass that failed is tried again on the next run. */
    suspend fun prune(): PruneReport {
        val now = clock.nowMs()
        val before = now - RETENTION_MS
        val keep = settings.volumeRestore()?.occurrenceId
        val dao = db.maintenance()
        var occurrences = 0
        var events = 0
        while (true) {
            val batch = db.withTransaction {
                val ids = dao.prunableOccurrenceIds(SETTLED, SETTLED, before, keep, BATCH)
                if (ids.isEmpty()) return@withTransaction null
                val eventsGone = dao.deleteEventsOf(ids)
                dao.deleteCheckInsOf(ids)
                dao.deleteChallengesOf(ids)
                dao.deleteCalendarLinksOf(ids)
                dao.deleteConflictsFrom(ids)
                dao.deleteConflictsTo(ids)
                for (id in ids) dao.deleteSettingsOf(id)
                PruneReport(dao.deleteOccurrences(ids, SETTLED, before), eventsGone)
            } ?: break
            occurrences += batch.occurrences
            events += batch.events
            // In one transaction the rows found are the rows removed; should that ever not hold, stop rather than find the same rows forever.
            if (batch.occurrences == 0) break
        }
        while (true) {
            val gone = dao.deleteLooseEvents(before, EVENT_BATCH)
            events += gone
            if (gone < EVENT_BATCH) break
        }
        db.settings().put(SettingRow(SettingKeys.HISTORY_PRUNED_AT, now.toString()))
        return PruneReport(occurrences, events)
    }

    companion object {
        /** How long history is kept: 365 days, counted from when the occurrence was due (or, for a loose audit row, when it was written). */
        const val RETENTION_MS = 365L * 24 * 60 * 60 * 1000

        /** At most one pass a day. */
        const val INTERVAL_MS = 24L * 60 * 60 * 1000

        /** Occurrences per transaction. With the two state lists it stays well inside SQLite's limit of 999 bound values. */
        const val BATCH = 200

        /** Loose audit rows per statement. */
        const val EVENT_BATCH = 1_000

        /**
         * Whether an occurrence in [state] is over for good once it is a year old. The finished states are (no command is legal from them), and
         * so are the states that wait on nothing but the person: an alarm acknowledged or silenced, one missed, a start blocked or never
         * confirmed. A command is still legal from those, but only from a ring or a follow-up that is long over; a year on they are history.
         * Kept are the states that something is still under way for: an alarm still to ring or ringing, and the follow-up states, which have a
         * question or a final timeout on the way. Written out state by state, so that a new state cannot be pruned before someone decides.
         */
        fun isSettled(state: OccurrenceState): Boolean = when (state) {
            OccurrenceState.SKIPPED, OccurrenceState.DELAYED, OccurrenceState.COMPLETED_SELF_REPORTED -> true
            OccurrenceState.ACKNOWLEDGED, OccurrenceState.SAFETY_SILENCED, OccurrenceState.MISSED -> true
            OccurrenceState.BLOCKED, OccurrenceState.UNCONFIRMED -> true
            OccurrenceState.SCHEDULED, OccurrenceState.ARMED, OccurrenceState.FIRING -> false
            OccurrenceState.GUIDED_START, OccurrenceState.STARTED_SELF_REPORTED, OccurrenceState.WORKING_SELF_REPORTED -> false
            OccurrenceState.RECOVERY_OFFERED -> false
        }

        /** The settled states, as the queries take them. */
        val SETTLED: List<OccurrenceState> = OccurrenceState.values().filter(::isSettled)
    }
}
