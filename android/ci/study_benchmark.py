"""Reproducible host SQLite comparison. No Android memory or frame-time claims."""
import argparse
import json
import math
import platform
import re
import sqlite3
import statistics
import tempfile
import time
from fts_check import install
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "app/src/main/java/com/mindunlock/app/data/local"
TEST = ROOT / "app/src/test/java/com/mindunlock/app/data/local"
NOW = 1_800_000_000_000
DAY = 86400_000
START = NOW - NOW % DAY
# Verbatim high-cardinality reads from 6e0164b. Only these reads are timed for the baseline.
BASELINE = [
    "SELECT * FROM chapters ORDER BY orderIndex ASC, title COLLATE NOCASE ASC",
    "SELECT uid, chapterId, type, title, orderIndex, optionsJson, sourceStatus, metadataJson FROM content_items WHERE sourceStatus = 'verified' ORDER BY chapterId, orderIndex, title COLLATE NOCASE",
    "SELECT COUNT(*) FROM content_items",
    "SELECT COUNT(*) FROM content_items WHERE lower(type) = 'flashcard'",
    "SELECT * FROM progress ORDER BY updatedAt DESC",
    "SELECT * FROM learning_sessions ORDER BY startedAt DESC",
    "SELECT * FROM learning_session_feedback ORDER BY updatedAt DESC",
    "SELECT * FROM study_tasks ORDER BY completed ASC, COALESCE(dueAt, 9223372036854775807) ASC, createdAt DESC",
    "SELECT * FROM mind_dump ORDER BY updatedAt DESC",
    "SELECT * FROM later_topics ORDER BY CASE status WHEN 'active' THEN 0 WHEN 'parked' THEN 1 ELSE 2 END, priority ASC, COALESCE(revisitAt, 9223372036854775807) ASC, updatedAt DESC"
]


def initialize(content, user):
    fixture = (TEST / "DashboardRepositoryTest.kt").read_text()
    for sql in re.findall(r'db.execSQL\("(CREATE [^"]+)"\)', fixture):
        content.execute(sql)
    user_fixture = (TEST / "UserDatabaseMindDumpMigrationTest.kt").read_text()
    for sql in re.findall(r'legacy.execSQL\("([^"]+)"\)', user_fixture):
        user.execute(sql)
    src = (MAIN / "UserDatabase.kt").read_text()
    migrations = re.findall(r'val MIGRATION_(\d+)_(\d+).*?override fun migrate.*?\{(.*?)\n            \}', src, re.S)
    assert [(int(a), int(b)) for a, b, _ in migrations] == [(n, n+1) for n in range(1, 15)]
    for a, b, block in migrations:
        statements = re.findall(r'db.execSQL\("([^"]+)"\)', block)
        assert statements
        for sql in statements:
            user.execute(sql)
        assert user.execute("PRAGMA foreign_key_check").fetchall() == []
    assert user.execute("SELECT id,body FROM notes").fetchone() == (7, "محتوای حفظ‌شده")
    assert user.execute("SELECT correct,wrong,lastOpenedAt FROM progress").fetchone() == (1, 1, None)
    user.commit()


def seed(c, u, n):
    def item(j):
        uid, chapter = f"u{j:07}", f"c{j % 5110:04}"
        kind = ("lesson", "command", "lab", "flashcard", "question", "tip", "troubleshooting")[j % 7]
        body = "تنظیمات شبکه و کابل را بررسی کن. Ethernet adapter DNS " * (400 if j % 500 == 0 else 2)
        if j % 17 == 0:
            body += f" ![شکل](/media/img/{j}.webp)"
        if j % 173 == 0:
            body += " میکروتیک mikrotik"
        meta = '{"correct_index":1}' if kind == "question" else '{"source":"synthetic"}'
        return (uid, chapter, kind, f"تمرین شبکه {j}", "خلاصه", body, j//5110,
                '["A","B"]' if kind == "question" else None, None, None, meta,
                "draft" if j % 13 == 0 else "verified", "{}")
    c.executemany("INSERT INTO chapters VALUES(?,?,?,NULL,NULL,1,NULL,NULL,0)",
                  ((f"c{j:04}", f"موضوع {j}", j) for j in range(5110)))
    c.executemany("INSERT INTO content_items VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)", map(item, range(n)))
    c.executemany("INSERT INTO media_cache VALUES(?,?,?,100,0)",
                  ((f"img/{j}.webp", f"/synthetic/img/{j}.webp", "0"*64) for j in range(0,n,17)))
    u.executemany("INSERT INTO progress VALUES(?,?,?,NULL,1,1,0,NULL,3,1,?,?,?)",
                  ((f"u{j:07}", f"c{j % 5110:04}", j%2, NOW+(j%5-2)*1000, NOW-j, NOW-j) for j in range(0,n,3)))
    u.executemany("INSERT INTO learning_sessions VALUES(?,NULL,'آموزش','manual',?,?,12,NULL,NULL)",
                  ((j, NOW-j*50000, NOW-j*50000+12000) for j in range(1,10001)))
    u.executemany("INSERT INTO learning_session_feedback VALUES(?,3,4,5,NULL,NULL,'متن',?)",
                  ((j, NOW-j) for j in range(2,10001,2)))
    u.executemany("INSERT INTO study_tasks(title,details,taskType,dueAt,completed,createdAt) VALUES('روزانه','آزمایشی','task',?,0,?)",
                  ((NOW+(j-3000)*60000, NOW-j) for j in range(5000)))
    u.executemany("INSERT INTO mind_dump VALUES(?,'متن','thought','inbox',1,1,NULL)", ((j,) for j in range(5000)))
    u.executemany("INSERT INTO later_topics VALUES(?,'درس','متن',1,NULL,'active',NULL,0,1)", ((j,) for j in range(2000)))
    c.commit()
    u.commit()


def measure(fn, repetitions):
    count = fn()
    elapsed = []
    for _ in range(repetitions):
        start = time.perf_counter_ns()
        assert count == fn()
        elapsed.append((time.perf_counter_ns() - start) / 1e6)
    return dict(rows=count, p50_ms=round(statistics.median(elapsed), 2),
                p95_ms=round(sorted(elapsed)[math.ceil(.95 * repetitions)-1], 2))


def compare(directory, n, repetitions):
    files = [str(directory / name) for name in ("catalog.db", "learner.db")]
    c, u = map(sqlite3.connect, files)
    initialize(c, u)
    seed(c, u, n)
    db = sqlite3.connect(":memory:")
    db.execute("PRAGMA query_only=ON")
    db.execute("ATTACH DATABASE ? AS catalog", (files[0],))
    db.execute("ATTACH DATABASE ? AS learner", (files[1],))
    assert db.execute("PRAGMA query_only").fetchone() == (1,)
    try:
        db.execute("UPDATE learner.notes SET body='bad'")
        raise AssertionError("query_only write accepted")
    except sqlite3.OperationalError as error:
        assert "readonly" in str(error)
        db.rollback()
    # Stream baseline results to avoid retaining huge lists in Python.
    def baseline():
        return sum(1 for sql in BASELINE for _ in db.execute(sql))
    old = measure(baseline, repetitions)
    migration = (MAIN / "ContentMigration.kt").read_text()
    with c:
        for sql in re.findall(r'db.execSQL\("((?:ALTER|CREATE INDEX|UPDATE)[^"]+)"\)', migration):
            c.execute(sql)
        # All generated question keys are valid. Kotlin classification is exercised separately by Room tests.
        c.execute("UPDATE content_items SET reviewKind=2 WHERE type='question' AND sourceStatus='verified'")
    src = (MAIN / "DashboardDao.kt").read_text()
    cross = dict(re.findall(r'const val (\w+) = """(.*?)"""', src, re.S))
    personal = dict((name, sql) for sql, name in re.findall(r'@Query\("""(.*?)"""\)\s+suspend fun (\w+)', src, re.S))
    args = dict(now=NOW, start=START, end=START+DAY, id=1)
    bindings = {"TOTALS": (), "DUE": (str(NOW), str(NOW)), "LAST_READ": (),
                "CHAPTER": ("c0003",""), "CHAPTER_PROGRESS": ("c0003",)}
    assert len(personal) == 7
    def results():
        return {key: db.execute(cross[key], bind).fetchall() for key, bind in bindings.items()} | {
            key: db.execute(sql, args).fetchall() for key, sql in personal.items()}
    snapshot = results()
    assert snapshot["TOTALS"] == [(5110, sum(j%13 != 0 for j in range(n)),
                                    sum(j%13 != 0 and j%2 for j in range(0,n,3)))]
    assert snapshot["DUE"][0][2] == sum(j%13 != 0 and j%7 in (3,4) and (j%3 or j%5<=2) != 0 for j in range(n))
    assert snapshot["LAST_READ"][0][0] == "u0000003"
    assert len(snapshot["tasks"]) == 3 and len(snapshot["completed"]) == 5
    def after():
        return sum(map(len, results().values()))
    new = measure(after, repetitions)
    plans = {k: [r[3] for r in db.execute("EXPLAIN QUERY PLAN "+cross[k], bind)] for k,bind in bindings.items()}
    assert any("index_content_items_reviewKind" in s for s in plans["DUE"])
    assert any("index_content_items_sourceStatus" in s for s in plans["CHAPTER_PROGRESS"])
    assert all(x.execute("PRAGMA integrity_check").fetchone() == ("ok",) for x in (c,u))
    before_index = Path(files[0]).stat().st_size
    index_start = time.perf_counter()
    with c:
        install(c)
    index_seconds = round(time.perf_counter()-index_start, 3)
    index_bytes = Path(files[0]).stat().st_size - before_index
    match_sql = """SELECT i.uid, i.chapterId, i.type, substr(i.title,1,240), substr(i.summary,1,400),
        i.orderIndex, i.sourceStatus, substr(c.title,1,180)
        FROM mu_search_v1 CROSS JOIN mu_keys k ON k.doc=mu_search_v1.docid
        CROSS JOIN content_items i ON i.uid=k.uid LEFT JOIN chapters c ON c.id=i.chapterId
        WHERE mu_search_v1 MATCH ? AND i.sourceStatus='verified'
        ORDER BY i.chapterId ASC,i.orderIndex ASC,i.uid ASC LIMIT 31"""
    def search(term):
        return len(c.execute(match_sql,(term,)).fetchall())
    rare = measure(lambda: search('"میکرو*"'), repetitions)
    frequent = measure(lambda: search('"شبکه*"'), repetitions)
    assert 0 < rare["rows"] <= 31 and frequent["rows"] == 31
    plans["SEARCH"] = [r[3] for r in c.execute("EXPLAIN QUERY PLAN "+match_sql, ('"میکرو*"',))]
    assert any("VIRTUAL TABLE INDEX" in s for s in plans["SEARCH"])
    c.execute("INSERT INTO mu_search_v1(mu_search_v1) VALUES('integrity-check')")
    c.commit()
    result = dict(platform=platform.machine(), python=platform.python_version(), sqlite=sqlite3.sqlite_version,
                  repetitions=repetitions, content=n, media_entries=(n+16)//17,
                  baseline=old, dashboard=new, plans=plans, index_s=index_seconds, added_index_bytes=index_bytes, rare=rare, frequent=frequent)
    for connection in (db, c, u):
        connection.close()
    return result


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--rows", type=int, default=100000)
    parser.add_argument("--repeat", type=int, default=20)
    options = parser.parse_args()
    with tempfile.TemporaryDirectory() as temp:
        print(json.dumps(compare(Path(temp), options.rows, options.repeat), indent=2))
