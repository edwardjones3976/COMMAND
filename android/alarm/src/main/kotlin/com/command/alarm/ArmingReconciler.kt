package com.command.alarm

import android.content.Context
import android.util.Log
import com.command.data.HistoryPruner
import com.command.data.MissionRepository
import com.command.data.OccurrenceRepository
import com.command.data.ReconcileReport
import com.command.data.ReconcileTrigger
import com.command.data.SessionPlan
import com.command.domain.model.EventSource
import com.command.domain.time.Clock
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * One pass of "make what is stored and what the platform holds agree again, and write down what the platform currently
 * allows". The app calls it when it opens; the background worker calls it after a reboot, an update, a clock or zone change,
 * a change of the exact-alarm permission, when a ring begins, and every few hours. It is safe to run at any time and as often as you like.
 */
@Singleton
class ArmingReconciler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val missions: MissionRepository,
    private val occurrences: OccurrenceRepository,
    private val monitor: ReliabilityMonitor,
    private val volume: AlarmVolumePolicy,
    private val clock: Clock,
    private val history: HistoryPruner,
    private val latch: ErasureLatch,
) {
    suspend fun run(trigger: ReconcileTrigger): ReconcileReport {
        // What a ring that died raised is put back (a ring that is still going is left alone). Best effort: whatever the platform's volume call
        // throws, the alarms below are still re-armed, and the record stays for the next reconcile (amendment 39).
        try {
            volume.restoreStale()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "the alarm volume could not be put back this time; the alarms are re-armed anyway", e)
        }
        // Then what the platform allows now, so a permission that was just taken away is on the record before alarms are re-armed.
        monitor.refresh()
        val report = missions.reconcile(trigger)
        settleRings()
        // Last, once the alarms are right: history older than a year goes, on the six-hourly run only and at most once a day (amendment 46).
        if (trigger == ReconcileTrigger.PERIODIC) pruneHistory()
        return report
    }

    /**
     * Best effort, like the volume above: whatever the pruning throws is logged and the reconcile still succeeds, so a database that cannot
     * be pruned never costs an alarm or a retry of the reconcile. Nothing is pruned once an erase has begun; the erase takes everything anyway.
     */
    private suspend fun pruneHistory() {
        if (latch.sealed) return
        try {
            val pruned = history.pruneIfDue() ?: return
            if (pruned.occurrences > 0 || pruned.events > 0) {
                Log.i(TAG, "history older than a year pruned: ${pruned.occurrences} occurrences, ${pruned.events} audit rows")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "history could not be pruned this time; the next periodic run tries again", e)
        }
    }

    /**
     * A force-stop or a reboot ends a ring's process and takes its cycle-end alarm with it, and leaves its occurrence FIRING with nothing that
     * could ever end it. One whose plan is over goes the way of a ring that timed out, with the same quiet note. One with time left stays
     * what it is, so it can still be answered, and gets back the alarm that ends it. A ring that really is sounding is no different: its plan
     * says the same, and the alarm is only replaced.
     */
    private suspend fun settleRings() {
        for (row in occurrences.firing()) {
            val plan = SessionPlan.of(row)
            val elapsed = plan?.elapsedMs(clock)
            if (plan == null || elapsed == null || elapsed >= plan.totalMs) {
                timeOutRing(context, occurrences, row.id, row.requestCode, EventSource.SYSTEM)
            } else {
                occurrences.armCycleEnd(row.id, clock.nowMs() + plan.totalMs - elapsed)
            }
        }
    }

    private companion object {
        const val TAG = "ArmingReconciler"
    }
}
