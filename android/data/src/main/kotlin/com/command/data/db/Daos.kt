package com.command.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.command.domain.dials.HandshakeMode
import com.command.domain.dials.Personality
import com.command.domain.dials.Flexibility
import com.command.domain.model.CheckInAnswer
import com.command.domain.model.ConsentKey
import com.command.domain.occurrence.ArmMode
import com.command.domain.occurrence.EventType
import com.command.domain.occurrence.MissReason
import com.command.domain.occurrence.OccurrenceState
import com.command.domain.occurrence.SkipReason
import com.command.domain.model.RingMode
import kotlinx.coroutines.flow.Flow

@Dao
interface MissionDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(mission: MissionRow)

    @Update
    suspend fun update(mission: MissionRow)

    @Query("SELECT * FROM missions WHERE id = :id")
    suspend fun get(id: String): MissionRow?

    @Query("SELECT * FROM missions WHERE deleted_at IS NULL ORDER BY title")
    fun observeActive(): Flow<List<MissionRow>>

    @Query("SELECT * FROM missions WHERE deleted_at IS NULL AND enabled = 1")
    suspend fun enabled(): List<MissionRow>

    @Query("SELECT * FROM missions ORDER BY title")
    suspend fun all(): List<MissionRow>

    @Query("SELECT COUNT(*) FROM missions")
    suspend fun count(): Int

    /** The names of [ids], deleted or not. The caller keeps each call under SQLite's limit on bound values. */
    @Query("SELECT id, title FROM missions WHERE id IN (:ids)")
    suspend fun titles(ids: List<String>): List<MissionTitleRow>

    /** Hides a mission from every list and stops it generating occurrences. Its history stays. */
    @Query("UPDATE missions SET deleted_at = :now, enabled = 0, sync_rev = sync_rev + 1, sync_dirty = 1 WHERE id = :id")
    suspend fun softDelete(id: String, now: Long)
}

private const val SCHEDULE_SELECT = """SELECT o.id AS occurrenceId, o.mission_id AS missionId, m.title AS title, m.flexibility AS flexibility,
           o.scheduled_at_utc AS scheduledAtUtc, o.zone_id AS zoneId, o.state AS state, o.arm_mode AS armMode,
           o.skip_reason AS skipReason, o.miss_reason AS missReason
           FROM occurrences o JOIN missions m ON m.id = o.mission_id"""

/** What the audit log knows about one alarm that rang or was lost: when it rang, or when it was found to have been missed. */
data class AlarmFactRow(
    val occurrenceId: String,
    val title: String,
    val category: String,
    val scheduledAtUtc: Long,
    val firedAtUtc: Long?,
    val missedAtUtc: Long?,
)

/** One occurrence as History counts it: when it was due, in which zone, and how it ended. The title is read apart, only for what is listed. */
data class HistoryFactRow(
    val occurrenceId: String,
    val missionId: String,
    val scheduledAtUtc: Long,
    val zoneId: String,
    val state: OccurrenceState,
    val skipReason: SkipReason?,
    val missReason: MissReason?,
)

/** A mission's name, for a list that holds only mission ids. */
data class MissionTitleRow(val id: String, val title: String)

/** One line of the schedule: an occurrence with the facts about its mission that a list needs. */
data class ScheduleRow(
    val occurrenceId: String,
    val missionId: String,
    val title: String,
    val flexibility: Flexibility,
    val scheduledAtUtc: Long,
    val zoneId: String,
    val state: OccurrenceState,
    val armMode: ArmMode,
    val skipReason: SkipReason?,
    val missReason: MissReason?,
)

@Dao
interface OccurrenceDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(row: OccurrenceRow)

    @Query("SELECT * FROM occurrences WHERE id = :id")
    suspend fun get(id: String): OccurrenceRow?

    @Query("SELECT * FROM occurrences WHERE id = :id")
    fun observe(id: String): Flow<OccurrenceRow?>

    /**
     * How many of [missionId]'s occurrences before [beforeUtc] were acknowledged and have no reported start, counting back to the last one
     * that does have one. A start is the person's report (started, working or done), however it ended afterwards; a silence that was picked up
     * again was not acknowledged.
     */
    @Query(
        """SELECT COUNT(*) FROM occurrences o
           WHERE o.mission_id = :missionId AND o.scheduled_at_utc < :beforeUtc
           AND EXISTS (SELECT 1 FROM events e WHERE e.occurrence_id = o.id AND e.type = 'STATE_CHANGED'
               AND e.payload_json LIKE '%"command":"ACKNOWLEDGE"%')
           AND o.scheduled_at_utc > COALESCE((SELECT MAX(s.scheduled_at_utc) FROM occurrences s
               JOIN events e ON e.occurrence_id = s.id
               WHERE s.mission_id = :missionId AND s.scheduled_at_utc < :beforeUtc AND e.type = 'STATE_CHANGED'
               AND (e.payload_json LIKE '%"command":"REPORT_STARTED"%' OR e.payload_json LIKE '%"command":"REPORT_WORKING"%'
                    OR e.payload_json LIKE '%"command":"REPORT_DONE"%')), -9223372036854775808)""",
    )
    suspend fun acknowledgedWithoutStart(missionId: String, beforeUtc: Long): Int

    @Query("SELECT * FROM occurrences WHERE mission_id = :missionId AND scheduled_at_utc = :scheduledAtUtc")
    suspend fun find(missionId: String, scheduledAtUtc: Long): OccurrenceRow?

    @Query("SELECT * FROM occurrences WHERE request_code = :code")
    suspend fun byRequestCode(code: Int): OccurrenceRow?

    @Query("SELECT * FROM occurrences WHERE mission_id = :missionId ORDER BY scheduled_at_utc")
    suspend fun forMission(missionId: String): List<OccurrenceRow>

    /**
     * The mission's occurrences in one of [states] that are due at or after [fromUtc], in time order. A mission keeps up to a year of
     * history, and the reconcile asks after every mission's coming alarms each time it runs, so the filter has to be in SQL: the
     * `(mission_id, scheduled_at_utc)` index takes it straight to [fromUtc], and the year before it is never read. Pass [Long.MIN_VALUE]
     * to have every one in those states, however old.
     */
    @Query(
        """SELECT * FROM occurrences WHERE mission_id = :missionId AND scheduled_at_utc >= :fromUtc AND state IN (:states)
           ORDER BY scheduled_at_utc""",
    )
    suspend fun forMissionInStates(missionId: String, states: List<OccurrenceState>, fromUtc: Long): List<OccurrenceRow>

    /**
     * How many of the mission's occurrences any overlap names, on either side. Counted in SQL so that a mission's year of history is
     * not loaded only to be matched against the overlaps; whatever state an occurrence is in, it counts if an overlap names it.
     */
    @Query(
        """SELECT COUNT(*) FROM occurrences WHERE mission_id = :missionId
           AND id IN (SELECT occ_a FROM conflicts UNION SELECT occ_b FROM conflicts)""",
    )
    suspend fun conflictedCount(missionId: String): Int

    /** Every occurrence there is, for the one job that has to reach all of them: taking back every alarm before everything is erased. */
    @Query("SELECT * FROM occurrences ORDER BY scheduled_at_utc")
    suspend fun all(): List<OccurrenceRow>

    @Query("SELECT * FROM occurrences WHERE state IN (:states) ORDER BY scheduled_at_utc")
    suspend fun inStates(states: List<OccurrenceState>): List<OccurrenceRow>

    @Query("SELECT * FROM occurrences WHERE state IN (:states) AND scheduled_at_utc >= :fromUtc AND scheduled_at_utc < :toUtc ORDER BY scheduled_at_utc")
    suspend fun inStatesBetween(states: List<OccurrenceState>, fromUtc: Long, toUtc: Long): List<OccurrenceRow>

    @Query("SELECT * FROM occurrences WHERE state IN (:states) AND scheduled_at_utc >= :fromUtc ORDER BY scheduled_at_utc LIMIT :limit")
    fun observeFrom(states: List<OccurrenceState>, fromUtc: Long, limit: Int): Flow<List<OccurrenceRow>>

    @Query("SELECT * FROM occurrences WHERE scheduled_at_utc >= :fromUtc AND scheduled_at_utc < :toUtc ORDER BY scheduled_at_utc")
    suspend fun between(fromUtc: Long, toUtc: Long): List<OccurrenceRow>

    @Query("SELECT * FROM occurrences WHERE scheduled_at_utc >= :sinceUtc ORDER BY scheduled_at_utc")
    suspend fun since(sinceUtc: Long): List<OccurrenceRow>

    /**
     * Compare-and-set: succeeds (returns 1) only if the row is still at [expectedVersion]. A stale writer gets 0 and
     * must re-read. The state, its version and the fields that move with it change together.
     */
    @Query(
        """UPDATE occurrences SET state = :state, state_version = state_version + 1, session_json = :sessionJson,
           skip_reason = :skipReason, miss_reason = :missReason, arm_mode = :armMode, ring_mode = COALESCE(:ringMode, ring_mode)
           WHERE id = :id AND state_version = :expectedVersion""",
    )
    suspend fun compareAndSet(
        id: String,
        expectedVersion: Long,
        state: OccurrenceState,
        sessionJson: String,
        skipReason: SkipReason?,
        missReason: MissReason?,
        armMode: ArmMode,
        ringMode: RingMode?,
    ): Int

    @Query("UPDATE occurrences SET arm_mode = :armMode WHERE id = :id")
    suspend fun setArmMode(id: String, armMode: ArmMode)

    /** Only for occurrences that never fired; see OccurrenceRepository.discardUnfired. */
    @Query("DELETE FROM occurrences WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE occurrences SET scheduled_at_utc = :scheduledAtUtc, zone_id = :zoneId WHERE id = :id")
    suspend fun reschedule(id: String, scheduledAtUtc: Long, zoneId: String)

    @Query("SELECT COUNT(*) FROM occurrences")
    suspend fun count(): Int

    /**
     * What the schedule shows, of missions that still exist: the soonest [upcomingLimit] of what is still to come (or ringing), and the newest
     * [recentLimit] of what has happened since [fromUtc] (so the recent past shows what was just missed). One statement, so that both come from one
     * moment of the table: read apart, an occurrence that had just moved could be in both or in neither. In a transaction, because a title has no limit:
     * rows too large for one cursor window run the statement again for each further window, and a row that moved in between would come back twice.
     * The order is the caller's to set.
     */
    @Transaction
    @Query(
        """SELECT * FROM (""" + SCHEDULE_SELECT + """ WHERE m.deleted_at IS NULL AND o.state IN ('SCHEDULED', 'ARMED', 'FIRING')
             ORDER BY o.scheduled_at_utc LIMIT :upcomingLimit)
           UNION ALL
           SELECT * FROM (""" + SCHEDULE_SELECT + """ WHERE m.deleted_at IS NULL AND o.state NOT IN ('SCHEDULED', 'ARMED', 'FIRING') AND o.scheduled_at_utc >= :fromUtc
             ORDER BY o.scheduled_at_utc DESC LIMIT :recentLimit)""",
    )
    fun observeSchedule(upcomingLimit: Int, fromUtc: Long, recentLimit: Int): Flow<List<ScheduleRow>>

    /**
     * The latest alarms (by the time they were due) that rang or were lost while the phone was off, newest first, with the times
     * the audit log recorded. Missions the person deleted are left out, like on every other list; the hidden mission behind a test
     * alarm is marked deleted so that it never shows on the schedule, and its alarms are kept because how a test went is the point.
     */
    @Query(
        """SELECT * FROM (
             SELECT o.id AS occurrenceId, m.title AS title, m.category AS category, o.scheduled_at_utc AS scheduledAtUtc,
                    (SELECT MIN(e.at_utc) FROM events e WHERE e.occurrence_id = o.id AND e.type = 'ALARM_FIRED') AS firedAtUtc,
                    (SELECT MIN(e.at_utc) FROM events e WHERE e.occurrence_id = o.id AND e.type = 'MISSED_WHILE_OFF') AS missedAtUtc
             FROM occurrences o JOIN missions m ON m.id = o.mission_id
             WHERE m.deleted_at IS NULL OR m.category = 'TEST')
           WHERE firedAtUtc IS NOT NULL OR missedAtUtc IS NOT NULL
           ORDER BY scheduledAtUtc DESC LIMIT :limit""",
    )
    fun observeAlarmFacts(limit: Int): Flow<List<AlarmFactRow>>

    /**
     * Everything due in [fromUtc, toUtc) of missions that still exist, newest first: what History is counted from. There is no limit,
     * because a count made from the newest rows only is a wrong count that looks right; what keeps the read small is that each row holds
     * only what the counts need and the mission's id, not its title, which has no limit of its own. In a transaction, because thousands of
     * rows can need more than one cursor window, and each further window runs the statement again: a row that moved in between would be
     * counted twice or not at all.
     */
    @Transaction
    @Query(
        """SELECT o.id AS occurrenceId, o.mission_id AS missionId, o.scheduled_at_utc AS scheduledAtUtc, o.zone_id AS zoneId,
                  o.state AS state, o.skip_reason AS skipReason, o.miss_reason AS missReason
           FROM occurrences o JOIN missions m ON m.id = o.mission_id
           WHERE m.deleted_at IS NULL AND o.scheduled_at_utc >= :fromUtc AND o.scheduled_at_utc < :toUtc
           ORDER BY o.scheduled_at_utc DESC, o.id DESC""",
    )
    fun observeHistoryFacts(fromUtc: Long, toUtc: Long): Flow<List<HistoryFactRow>>
}

@Dao
interface EventDao {
    @Insert
    suspend fun insert(row: EventRow): Long

    @Query("SELECT * FROM events WHERE occurrence_id = :occurrenceId ORDER BY seq")
    suspend fun forOccurrence(occurrenceId: String): List<EventRow>

    @Query("SELECT * FROM events ORDER BY seq DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<EventRow>

    @Query("SELECT * FROM events WHERE type = :type ORDER BY seq")
    suspend fun ofType(type: EventType): List<EventRow>

    @Query("SELECT * FROM events ORDER BY seq")
    suspend fun all(): List<EventRow>

    /** Whether anything says that this ring's line was not heard: the phone could not speak, or the route said no. */
    @Query(
        """SELECT EXISTS(SELECT 1 FROM events WHERE occurrence_id = :occurrenceId
           AND (type = 'TTS_UNAVAILABLE' OR (type = 'AUDIO_ROUTE' AND payload_json LIKE '%"spoke":"false"%')))""",
    )
    fun observeLineNotSpoken(occurrenceId: String): Flow<Boolean>

    /** How many occurrences had an alarm refused by the platform since [sinceUtc]. A refusal that goes on is logged again at each try. */
    @Query("SELECT COUNT(DISTINCT occurrence_id) FROM events WHERE type = 'ALARM_CAP' AND at_utc >= :sinceUtc")
    fun observeAlarmsRefused(sinceUtc: Long): Flow<Int>

    /** Whether the occurrence was ever acknowledged: its handshake was passed, as against a silence that was picked up again. */
    @Query(
        """SELECT EXISTS(SELECT 1 FROM events WHERE occurrence_id = :occurrenceId
           AND type = 'STATE_CHANGED' AND payload_json LIKE '%"command":"ACKNOWLEDGE"%')""",
    )
    suspend fun wasAcknowledged(occurrenceId: String): Boolean
}

@Dao
interface CheckInDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: CheckInRow)

    @Query("SELECT * FROM check_ins WHERE occurrence_id = :occurrenceId ORDER BY check_in_index")
    suspend fun forOccurrence(occurrenceId: String): List<CheckInRow>

    /** Closes the most recent question that is still waiting for an answer. */
    @Query(
        """UPDATE check_ins SET answered_at = :answeredAt, answer = :answer, delay_min = :delayMin
           WHERE occurrence_id = :occurrenceId AND answered_at IS NULL AND check_in_index =
             (SELECT MAX(check_in_index) FROM check_ins WHERE occurrence_id = :occurrenceId AND answered_at IS NULL)""",
    )
    suspend fun answerLatest(occurrenceId: String, answeredAt: Long, answer: CheckInAnswer, delayMin: Int?): Int
}

@Dao
interface ChallengeDao {
    @Insert
    suspend fun insert(row: ChallengeRow): Long

    @Query("SELECT * FROM challenges WHERE occurrence_id = :occurrenceId ORDER BY id")
    suspend fun forOccurrence(occurrenceId: String): List<ChallengeRow>
}

/** The registered QR and NFC targets. Only their hashes are kept; [TokenRepository][com.command.data.TokenRepository] is the one writer. */
@Dao
interface HandshakeTokenDao {
    @Insert
    suspend fun insert(row: HandshakeTokenRow)

    @Query("SELECT * FROM handshake_tokens WHERE mode = :mode ORDER BY created_at, rowid")
    fun observe(mode: HandshakeMode): Flow<List<HandshakeTokenRow>>

    @Query("SELECT * FROM handshake_tokens WHERE mode = :mode ORDER BY created_at, rowid")
    suspend fun forMode(mode: HandshakeMode): List<HandshakeTokenRow>

    @Query("SELECT COUNT(*) FROM handshake_tokens WHERE mode = :mode")
    suspend fun count(mode: HandshakeMode): Int

    /** The label of the code of [mode] with [hash], or null if there is none. */
    @Query("SELECT label FROM handshake_tokens WHERE mode = :mode AND hash = :hash ORDER BY created_at, rowid LIMIT 1")
    suspend fun labelOf(mode: HandshakeMode, hash: String): String?

    @Query("UPDATE handshake_tokens SET label = :label WHERE id = :id")
    suspend fun rename(id: String, label: String): Int

    @Query("DELETE FROM handshake_tokens WHERE id = :id")
    suspend fun delete(id: String): Int
}

@Dao
interface ConsentDao {
    @Insert
    suspend fun insert(row: ConsentRow): Long

    @Query("SELECT * FROM consents WHERE key = :key ORDER BY seq DESC LIMIT 1")
    suspend fun latest(key: ConsentKey): ConsentRow?

    @Query("SELECT * FROM consents WHERE key = :key ORDER BY seq DESC LIMIT 1")
    fun observeLatest(key: ConsentKey): Flow<ConsentRow?>

    @Query("SELECT * FROM consents WHERE key = :key ORDER BY seq")
    suspend fun history(key: ConsentKey): List<ConsentRow>

    @Query("SELECT * FROM consents ORDER BY seq")
    suspend fun all(): List<ConsentRow>

    @Query("SELECT * FROM consents ORDER BY seq")
    fun observeAll(): Flow<List<ConsentRow>>
}

@Dao
interface SettingDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(row: SettingRow)

    @Query("SELECT value_json FROM settings WHERE key = :key")
    suspend fun get(key: String): String?

    @Query("SELECT value_json FROM settings WHERE key = :key")
    fun observe(key: String): Flow<String?>

    @Query("DELETE FROM settings WHERE key = :key")
    suspend fun remove(key: String)

    /**
     * The keys of every overlap the person accepted, in one read: working the overlaps out needs all of them, and there can be tens of
     * thousands of overlaps to check. A range on the key rather than a LIKE, so the primary key's index finds them; ';' is the character
     * after ':', so the range holds exactly the keys that start with "accepted_overlap:". Only those whose value is "true" count, as
     * when each was read on its own.
     */
    @Query("SELECT key FROM settings WHERE key >= 'accepted_overlap:' AND key < 'accepted_overlap;' AND value_json = 'true'")
    suspend fun acceptedOverlapKeys(): List<String>
}

@Dao
interface ProfileDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: ProfileRow)

    @Query("SELECT * FROM execution_profiles WHERE id = :id")
    suspend fun get(id: String): ProfileRow?

    @Query("SELECT * FROM execution_profiles ORDER BY is_builtin DESC, name")
    suspend fun all(): List<ProfileRow>

    /** Only the ids, so that which profile a ring has does not depend on every other row being readable. */
    @Query("SELECT id FROM execution_profiles")
    suspend fun ids(): List<String>

    @Query("SELECT id FROM execution_profiles")
    fun observeIds(): Flow<List<String>>

    /** In the order a person thinks of them: the built-in ones first, by how hard a handshake they ask for and then by name, then the rest in the same order. */
    @Query("SELECT * FROM execution_profiles ORDER BY is_builtin DESC, handshake_difficulty, name")
    fun observeAll(): kotlinx.coroutines.flow.Flow<List<ProfileRow>>

    /**
     * Sets the chain of one profile and nothing else, in one statement: reading the row and writing it back would undo a change that
     * another writer made to the rest of it in between. Returns the number of profiles changed (0 when there is no such profile).
     */
    @Query("UPDATE execution_profiles SET handshake_chain_json = :json WHERE id = :id")
    suspend fun setChainJson(id: String, json: String?): Int

    /** One profile, followed for as long as it is collected; null while there is no such profile. */
    @Query("SELECT * FROM execution_profiles WHERE id = :id")
    fun observe(id: String): Flow<ProfileRow?>

    // One statement for one column, as for the chain: a dial that is set cannot undo a change another writer made to the rest of the row.
    @Query("UPDATE execution_profiles SET firmness = :value WHERE id = :id")
    suspend fun setFirmness(id: String, value: Int): Int

    @Query("UPDATE execution_profiles SET obnoxiousness = :value WHERE id = :id")
    suspend fun setObnoxiousness(id: String, value: Int): Int

    @Query("UPDATE execution_profiles SET alert_intensity = :value WHERE id = :id")
    suspend fun setAlertIntensity(id: String, value: Int): Int

    @Query("UPDATE execution_profiles SET follow_up_persistence = :value WHERE id = :id")
    suspend fun setFollowUpPersistence(id: String, value: Int): Int

    @Query("UPDATE execution_profiles SET handshake_difficulty = :value WHERE id = :id")
    suspend fun setHandshakeDifficulty(id: String, value: Int): Int

    @Query("UPDATE execution_profiles SET schedule_rigidity = :value WHERE id = :id")
    suspend fun setScheduleRigidity(id: String, value: Int): Int

    @Query("UPDATE execution_profiles SET recovery_structure = :value WHERE id = :id")
    suspend fun setRecoveryStructure(id: String, value: Int): Int

    /** Sets who a profile speaks as, both columns in one statement: there is no moment at which it has the words of one director and the voice of another. */
    @Query("UPDATE execution_profiles SET personality = :personality, voice_pack_id = :packId WHERE id = :id")
    suspend fun setDirector(id: String, personality: Personality, packId: String): Int
}

@Dao
interface ActivityProfileDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: ActivityProfileRow)

    @Query("SELECT * FROM activity_profiles")
    suspend fun all(): List<ActivityProfileRow>

    @Query("SELECT * FROM activity_profiles")
    fun observeAll(): Flow<List<ActivityProfileRow>>

    /** Returns the number of rules changed: 0 when the rule is gone, so that saving it cannot bring it back. */
    @Query("UPDATE activity_profiles SET match_category = :category, match_title_contains = :words, profile_id = :profileId WHERE id = :id")
    suspend fun update(id: String, category: String, words: String?, profileId: String): Int

    @Query("DELETE FROM activity_profiles WHERE id = :id")
    suspend fun delete(id: String): Int
}

@Dao
interface RestWindowDao {
    @Insert
    suspend fun insert(row: RestWindowRow): Long

    @Query("SELECT * FROM rest_windows")
    suspend fun all(): List<RestWindowRow>

    @Query("SELECT * FROM rest_windows")
    fun observeAll(): Flow<List<RestWindowRow>>

    @Query("DELETE FROM rest_windows WHERE id IN (:ids)")
    suspend fun delete(ids: List<Long>): Int
}

@Dao
interface VoicePackDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: VoicePackRow)

    @Query("SELECT * FROM voice_packs ORDER BY name")
    suspend fun all(): List<VoicePackRow>

    @Query("SELECT * FROM voice_packs WHERE id = :id")
    suspend fun get(id: String): VoicePackRow?

    @Query("SELECT * FROM voice_packs ORDER BY name")
    fun observeAll(): Flow<List<VoicePackRow>>

    /** Sets one pack's trim and nothing else of it. Returns the number of packs changed: 0 when there is no such pack. */
    @Query("UPDATE voice_packs SET loudness_trim_db = :trimDb WHERE id = :id")
    suspend fun setLoudnessTrim(id: String, trimDb: Float): Int
}

@Dao
interface MaintenanceDao {
    @Query("DELETE FROM directive_cache")
    suspend fun clearDirectiveCache(): Int

    @Query("SELECT path FROM voice_renders WHERE engine = 'GEMINI_STUDIO'")
    suspend fun geminiRenderPaths(): List<String>

    @Query("DELETE FROM voice_renders WHERE engine = 'GEMINI_STUDIO'")
    suspend fun clearGeminiRenders(): Int

    @Query("DELETE FROM sync_outbox")
    suspend fun clearSyncOutbox(): Int

    @Query("SELECT occurrence_id FROM calendar_links")
    suspend fun linkedOccurrenceIds(): List<String>

    @Query("DELETE FROM calendar_links")
    suspend fun clearCalendarLinks(): Int

    @Query("UPDATE calendar_sources SET selected = 0")
    suspend fun deselectCalendars(): Int

    // History kept for a year (amendment 46). Only HistoryPruner calls these, each batch inside one transaction.

    /**
     * Up to [limit] occurrences, oldest first, that are in one of [states] and were due before [beforeUtc], other than [keepId] (the occurrence
     * the alarm volume record names, if any). One that is the parent of a delayed occurrence is left while that child is not itself going in the
     * same way, so that no row is ever left pointing at a parent that is gone. [childStates] is the same list as [states]: it is passed twice
     * so that each list is bound once.
     */
    @Query(
        """SELECT o.id FROM occurrences o
           WHERE o.state IN (:states) AND o.scheduled_at_utc < :beforeUtc AND (:keepId IS NULL OR o.id != :keepId)
           AND NOT EXISTS (SELECT 1 FROM occurrences c WHERE c.parent_occurrence_id = o.id
               AND (c.state NOT IN (:childStates) OR c.scheduled_at_utc >= :beforeUtc))
           ORDER BY o.scheduled_at_utc LIMIT :limit""",
    )
    suspend fun prunableOccurrenceIds(states: List<OccurrenceState>, childStates: List<OccurrenceState>, beforeUtc: Long, keepId: String?, limit: Int): List<String>

    /** The audit rows of [ids]. The events table has no foreign key to occurrences, so nothing else removes them. */
    @Query("DELETE FROM events WHERE occurrence_id IN (:ids)")
    suspend fun deleteEventsOf(ids: List<String>): Int

    // The next three would go with their occurrence by the foreign key's cascade anyway; they are removed by name so that this never depends on it.
    @Query("DELETE FROM check_ins WHERE occurrence_id IN (:ids)")
    suspend fun deleteCheckInsOf(ids: List<String>): Int

    @Query("DELETE FROM challenges WHERE occurrence_id IN (:ids)")
    suspend fun deleteChallengesOf(ids: List<String>): Int

    @Query("DELETE FROM calendar_links WHERE occurrence_id IN (:ids)")
    suspend fun deleteCalendarLinksOf(ids: List<String>): Int

    // A conflict names two occurrences and has no foreign key; either side going takes the row with it. Two statements, so each list is bound once.
    @Query("DELETE FROM conflicts WHERE occ_a IN (:ids)")
    suspend fun deleteConflictsFrom(ids: List<String>): Int

    @Query("DELETE FROM conflicts WHERE occ_b IN (:ids)")
    suspend fun deleteConflictsTo(ids: List<String>): Int

    /**
     * The settings rows named after the occurrence [id]: the command post's first-open instant and any overlap the person accepted with it on
     * either side. Occurrence ids are UUIDs, so they hold neither of LIKE's wildcards.
     */
    @Query(
        """DELETE FROM settings WHERE key = 'command_post_start:' || :id
           OR key LIKE 'accepted_overlap:' || :id || ':%' OR key LIKE 'accepted_overlap:%:' || :id || ':%'""",
    )
    suspend fun deleteSettingsOf(id: String): Int

    /** The occurrences themselves, with the same conditions as [prunableOccurrenceIds] said again, so that a row that moved in between stays. */
    @Query("DELETE FROM occurrences WHERE id IN (:ids) AND state IN (:states) AND scheduled_at_utc < :beforeUtc")
    suspend fun deleteOccurrences(ids: List<String>, states: List<OccurrenceState>, beforeUtc: Long): Int

    /**
     * Up to [limit] audit rows from before [beforeUtc] that belong to no occurrence: rows about the app as a whole (a reading of the permissions,
     * a reboot's summary, a pause), and rows of an occurrence that is already gone (one discarded before it rang). Rows of an occurrence that is
     * still kept stay with it, however old.
     */
    @Query(
        """DELETE FROM events WHERE seq IN (SELECT e.seq FROM events e WHERE e.at_utc < :beforeUtc
           AND (e.occurrence_id IS NULL OR NOT EXISTS (SELECT 1 FROM occurrences o WHERE o.id = e.occurrence_id)) LIMIT :limit)""",
    )
    suspend fun deleteLooseEvents(beforeUtc: Long, limit: Int): Int
}

@Dao
interface CalendarDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSource(row: CalendarSourceRow)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLink(row: CalendarLinkRow)

    /** Fails on a duplicate, so that a second link to one instance is an error and never a second alarm. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun addLink(row: CalendarLinkRow)

    @Update
    suspend fun updateLink(row: CalendarLinkRow)

    @Query("DELETE FROM calendar_links WHERE occurrence_id = :occurrenceId")
    suspend fun deleteLink(occurrenceId: String)

    @Query("SELECT * FROM calendar_links")
    suspend fun links(): List<CalendarLinkRow>

    @Query("SELECT * FROM calendar_sources ORDER BY display_name")
    suspend fun sources(): List<CalendarSourceRow>

    @Query("SELECT * FROM calendar_sources ORDER BY display_name")
    fun observeSources(): Flow<List<CalendarSourceRow>>

    @Query("DELETE FROM calendar_sources WHERE calendar_id = :id")
    suspend fun deleteSource(id: Long)

    @Query("UPDATE calendar_sources SET selected = :selected WHERE calendar_id = :id")
    suspend fun setSelected(id: Long, selected: Boolean)

    @Query("UPDATE calendar_sources SET default_flexibility = :flexibility, default_profile_id = :profileId WHERE calendar_id = :id")
    suspend fun setDefaults(id: Long, flexibility: Flexibility, profileId: String?)

    @Query("SELECT * FROM conflicts")
    suspend fun conflicts(): List<ConflictRow>

    @Query("SELECT * FROM conflicts")
    fun observeConflicts(): Flow<List<ConflictRow>>

    @Query("DELETE FROM conflicts")
    suspend fun clearConflicts()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConflicts(rows: List<ConflictRow>)

    @Query("SELECT COUNT(*) FROM calendar_links")
    suspend fun linkCount(): Int

    @Query("SELECT COUNT(*) > 0 FROM calendar_sources WHERE selected = 1")
    suspend fun anySelected(): Boolean
}

@Dao
interface DirectiveCacheDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(row: DirectiveCacheRow)

    @Query("SELECT COUNT(*) FROM directive_cache")
    suspend fun count(): Int
}

@Dao
interface TemplateOverrideDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: TemplateOverrideRow)

    @Query("SELECT * FROM template_overrides")
    suspend fun all(): List<TemplateOverrideRow>

    @Query("DELETE FROM template_overrides WHERE personality = :personality AND phase = :phase AND variant = :variant")
    suspend fun delete(personality: Personality, phase: String, variant: Int)
}

@Dao
interface VoiceRenderDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(row: VoiceRenderRow)

    @Query("SELECT key FROM voice_renders ORDER BY key")
    suspend fun keys(): List<String>
}

@Dao
interface SyncOutboxDao {
    @Insert
    suspend fun insert(row: SyncOutboxRow): Long

    @Query("SELECT COUNT(*) FROM sync_outbox")
    suspend fun count(): Int
}
