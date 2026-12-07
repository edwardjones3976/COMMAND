package com.command.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.command.data.MissionRepository
import com.command.data.ReconcileTrigger
import com.command.data.db.CommandDb
import com.command.data.db.MissionRow
import com.command.domain.dials.Flexibility
import com.command.domain.model.MissionSource
import com.command.domain.model.StartKind
import com.command.domain.model.ZoneMode
import com.command.domain.time.Clock
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID

/**
 * Debug builds only (this file is in the debug source set): fills the app with a few hundred missions from a shell, so that the alarm budget
 * (the soonest [MissionRepository.FIRE_ALARM_BUDGET] armed, the rest waiting) can be watched on a real emulator or phone. Used by the `budget`
 * case of scripts/reliability.sh. Its missions' ids start with "synthetic-", like [DebugRingReceiver]'s.
 *
 *   adb shell am broadcast -a com.command.debug.SEED -p com.aistudio.command.vtxrpl --ei missions 500 --ei rings 5 --ei first 180 --ei gap 45
 *
 * It makes [missions] daily missions titled "relbudgetdaily<n>", the first at [lead] minutes from now (default 120) and each the next
 * [spacing] minutes later (default 2), and [rings] one-off missions titled "relbudgetring<n>", the first [first] seconds from now and each
 * the next [gap] seconds later. Then it runs one reconcile, the same the backstop runs, which decides what is armed. Nothing is armed here.
 */
class DebugSeedReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Graph {
        fun missions(): MissionRepository
        fun clock(): Clock
        fun database(): CommandDb
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val daily = intent.getIntExtra("missions", 500).coerceIn(0, 2000)
        val leadMin = intent.getIntExtra("lead", 120).coerceIn(61, 24 * 60)
        val spacingMin = intent.getIntExtra("spacing", 2).coerceIn(1, 60)
        val rings = intent.getIntExtra("rings", 5).coerceIn(0, 50)
        val firstS = intent.getIntExtra("first", 180).coerceIn(5, 3600)
        val gapS = intent.getIntExtra("gap", 45).coerceIn(5, 3600)
        // Not held with goAsync: seeding a week of a few hundred missions can outlast a background broadcast's minute, and the system kills a
        // receiver that does. The case opens the app first, so the process is in the foreground (neither frozen nor killed) while this runs.
        val graph = EntryPointAccessors.fromApplication(context.applicationContext, Graph::class.java)
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            val clock = graph.clock()
            val now = clock.nowMs()
            val zone = clock.zone()
            val db = graph.database()
            // Whole minutes, so that every daily start is an instant the rule can give back exactly.
            val base = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone).withSecond(0).withNano(0).plusMinutes(leadMin.toLong())
            for (i in 0 until daily) {
                val start = base.plusMinutes(i.toLong() * spacingMin)
                db.missions().insert(row("relbudgetdaily$i", StartKind.RRULE, startAt = null, dtstart = start.toString(), rrule = "FREQ=DAILY"))
            }
            for (j in 0 until rings) {
                val at = now + (firstS + j * gapS) * 1000L
                db.missions().insert(row("relbudgetring$j", StartKind.ONE_OFF, startAt = at, dtstart = null, rrule = null))
            }
            val report = graph.missions().reconcile(ReconcileTrigger.PERIODIC)
            Log.i(TAG, "seeded $daily daily and $rings one-off missions; $report")
        }
    }

    private fun row(title: String, kind: StartKind, startAt: Long?, dtstart: String?, rrule: String?) = MissionRow(
        id = "synthetic-" + UUID.randomUUID(), title = title, firstAction = "Open the first thing and give it five minutes",
        category = "Debug", priority = 2, flexibility = Flexibility.FLEXIBLE, rigidWeekdays = null,
        source = MissionSource.MANUAL, startKind = kind, startAtUtc = startAt, dtstartLocal = dtstart, rrule = rrule,
        zoneMode = ZoneMode.DEVICE, zoneId = null, durationMin = 30, starterMinutes = 5, profileId = null, lockPolicy = null,
        launcherPackage = null, firstActionVariantsJson = "[]", enabled = true, deletedAt = null, syncRev = 0, syncDirty = false,
    )

    companion object {
        const val ACTION = "com.command.debug.SEED"
        private const val TAG = "DebugSeedReceiver"
    }
}
