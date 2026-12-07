#!/usr/bin/env python3
"""Times the hot queries of COMMAND's Room schema in plain SQLite at a given number of daily missions (5 = normal, 500 = 100x).

Usage: python3 scripts/stress/bench_db.py android/data/schemas/com.command.data.db.CommandDb/1.json 500
Desktop SQLite; a phone is several times slower. See docs/STRESS-100X.html."""
import json, sqlite3, sys, time, uuid, random
SCHEMA = sys.argv[1]; MISSIONS = int(sys.argv[2]); DAYS = 365
d = json.load(open(SCHEMA))['database']
db = sqlite3.connect(':memory:')
for e in d['entities']:
    t = e['tableName']; db.execute(e['createSql'].replace('${TABLE_NAME}', t))
    for i in e.get('indices', []): db.execute(i['createSql'].replace('${TABLE_NAME}', t))
for extra in sys.argv[3:]: db.execute(extra)
random.seed(1)
DAY = 86400000; now = 1_800_000_000_000
rc = 1; occ = []; ev = []; mids = []
for m in range(MISSIONS):
    mid = str(uuid.uuid4()); mids.append(mid)
    db.execute("INSERT INTO missions VALUES (?,?,?,?,2,'FIRM',NULL,'MANUAL','RRULE',NULL,'2025-01-01T07:00','FREQ=DAILY','FLOATING',NULL,30,5,NULL,NULL,NULL,'[]',1,NULL,0,0)", (mid, f't{m}', 'a', 'WORK'))
    base = now - DAYS*DAY + random.randrange(DAY)
    for day in range(DAYS + 7):
        at = base + day*DAY; oid = str(uuid.uuid4())
        past = at < now
        st = random.choice(['DONE_SELF_REPORTED','DONE_SELF_REPORTED','MISSED','SKIPPED','BLOCKED']) if past else 'ARMED'
        occ.append((oid, mid, at, 'UTC', st, 3, rc, 'EXACT', None, '{}', None, None, None)); rc += 1
        if past:
            for typ, pl in [('OCCURRENCE_CREATED','{}'),('STATE_CHANGED','{"command":"ARM"}'),('ALARM_FIRED','{}'),('STATE_CHANGED','{"command":"FIRE"}'),
                            ('STATE_CHANGED','{"command":"ACKNOWLEDGE"}'),('STATE_CHANGED','{"command":"REPORT_STARTED"}'),('STATE_CHANGED','{"command":"REPORT_DONE"}')]:
                ev.append((oid, mid, typ, at, 0, None, 'USER', pl))
db.executemany("INSERT INTO occurrences VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)", occ)
db.executemany("INSERT INTO events(occurrence_id,mission_id,type,at_utc,elapsed_realtime,boot_id,source,payload_json) VALUES (?,?,?,?,?,?,?,?)", ev)
for i in range(2000): db.execute("INSERT INTO settings VALUES (?, 'true')", (f'accepted_overlap:{uuid.uuid4()}:{uuid.uuid4()}:1:2',))
db.commit(); db.execute('ANALYZE')
print(f'missions={MISSIONS} occurrences={len(occ)} events={len(ev)}')
def t(name, sql, args=(), reps=1):
    s = time.perf_counter()
    for _ in range(reps): r = db.execute(sql, args).fetchall()
    ms = (time.perf_counter()-s)*1000/reps
    print(f'{ms:9.2f} ms  {name}  rows={len(r)}')
SEL = "SELECT o.id, o.mission_id, m.title, m.flexibility, o.scheduled_at_utc, o.zone_id, o.state, o.arm_mode, o.skip_reason, o.miss_reason FROM occurrences o JOIN missions m ON m.id=o.mission_id"
t('observeAlarmFacts(50)', """SELECT * FROM (SELECT o.id AS occurrenceId, m.title, m.category, o.scheduled_at_utc AS scheduledAtUtc,
 (SELECT MIN(e.at_utc) FROM events e WHERE e.occurrence_id=o.id AND e.type='ALARM_FIRED') AS firedAtUtc,
 (SELECT MIN(e.at_utc) FROM events e WHERE e.occurrence_id=o.id AND e.type='MISSED_WHILE_OFF') AS missedAtUtc
 FROM occurrences o JOIN missions m ON m.id=o.mission_id WHERE m.deleted_at IS NULL OR m.category='TEST')
 WHERE firedAtUtc IS NOT NULL OR missedAtUtc IS NOT NULL ORDER BY scheduledAtUtc DESC LIMIT 50""")
t('observeSchedule', f"""SELECT * FROM ({SEL} WHERE m.deleted_at IS NULL AND o.state IN ('SCHEDULED','ARMED','FIRING') ORDER BY o.scheduled_at_utc LIMIT 200)
 UNION ALL SELECT * FROM ({SEL} WHERE m.deleted_at IS NULL AND o.state NOT IN ('SCHEDULED','ARMED','FIRING') AND o.scheduled_at_utc >= ? ORDER BY o.scheduled_at_utc DESC LIMIT 50)""", (now-DAY,))
t('observeBetween(history 30d, 10k)', f"{SEL} WHERE m.deleted_at IS NULL AND o.scheduled_at_utc >= ? AND o.scheduled_at_utc < ? ORDER BY o.scheduled_at_utc DESC LIMIT 10000", (now-31*DAY, now))
t('acknowledgedWithoutStart (x1 mission)', """SELECT COUNT(*) FROM occurrences o WHERE o.mission_id=? AND o.scheduled_at_utc<?
 AND EXISTS (SELECT 1 FROM events e WHERE e.occurrence_id=o.id AND e.type='STATE_CHANGED' AND e.payload_json LIKE '%"command":"ACKNOWLEDGE"%')
 AND o.scheduled_at_utc > COALESCE((SELECT MAX(s.scheduled_at_utc) FROM occurrences s JOIN events e ON e.occurrence_id=s.id
 WHERE s.mission_id=? AND s.scheduled_at_utc<? AND e.type='STATE_CHANGED' AND (e.payload_json LIKE '%"command":"REPORT_STARTED"%' OR e.payload_json LIKE '%"command":"REPORT_WORKING"%' OR e.payload_json LIKE '%"command":"REPORT_DONE"%')), -9223372036854775808)""", (mids[0], now, mids[0], now))
t('forMission (x1, used per mission per reconcile)', "SELECT * FROM occurrences WHERE mission_id=? ORDER BY scheduled_at_utc", (mids[0],))
s=time.perf_counter()
for mid in mids: db.execute("SELECT * FROM occurrences WHERE mission_id=? ORDER BY scheduled_at_utc", (mid,)).fetchall()
print(f'{(time.perf_counter()-s)*1000:9.2f} ms  forMission for ALL missions (one reconcile)')
t('inStates(SCHEDULED,ARMED)', "SELECT * FROM occurrences WHERE state IN ('SCHEDULED','ARMED') ORDER BY scheduled_at_utc")
t('observeAlarmsRefused', "SELECT COUNT(DISTINCT occurrence_id) FROM events WHERE type='ALARM_CAP' AND at_utc>=?", (now-7*DAY,))
t('deleteSettingsOf (x1 id)', "SELECT * FROM settings WHERE key='command_post_start:'||? OR key LIKE 'accepted_overlap:'||?||':%' OR key LIKE 'accepted_overlap:%:'||?||':%'", ('x','x','x'))
t('events recent 200', "SELECT * FROM events ORDER BY seq DESC LIMIT 200")
t('loose events (prune)', "SELECT e.seq FROM events e WHERE e.at_utc<? AND (e.occurrence_id IS NULL OR NOT EXISTS (SELECT 1 FROM occurrences o WHERE o.id=e.occurrence_id)) LIMIT 500", (now-365*DAY,))
t('conflicts occ_b delete probe', "SELECT * FROM conflicts WHERE occ_b IN ('a','b')")
for q in ['observeAlarmFacts']:
    pass
print('PLAN alarmFacts:', db.execute("""EXPLAIN QUERY PLAN SELECT o.id FROM occurrences o JOIN missions m ON m.id=o.mission_id WHERE (SELECT MIN(e.at_utc) FROM events e WHERE e.occurrence_id=o.id AND e.type='ALARM_FIRED') IS NOT NULL ORDER BY o.scheduled_at_utc DESC LIMIT 50""").fetchall())
