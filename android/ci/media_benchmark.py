"""Host-only stress of the v2->v3 index on individual, synthetic PNG files, never learner files."""
import argparse
import hashlib
import json
from pathlib import Path
import platform
import re
import sqlite3
import struct
import tempfile
import time
import zlib

from study_benchmark import MAIN, TEST, measure


def png(index):
    def chunk(key, data):
        return struct.pack(">I", len(data)) + key + data + struct.pack(">I", zlib.crc32(key + data))
    header = chunk(b"IHDR", struct.pack(">IIBBBBB", 1, 1, 8, 2, 0, 0, 0))
    return (b"\x89PNG\r\n\x1a\n" + header +
            chunk(b"IDAT", zlib.compress(index.to_bytes(4, "big"))) + chunk(b"IEND", b""))


def migrate(db):
    journal = (MAIN / "SyncJournalDao.kt").read_text()
    statements = re.findall(r'db.execSQL\(("{1,3})(CREATE .*?)\1\)', journal, re.S)
    assert len(statements) == 3
    with db:
        for _, sql in statements:
            db.execute(sql)
        db.execute("PRAGMA user_version=3")


def run(directory, count, repeat):
    objects = directory / "objects"
    objects.mkdir()
    db = sqlite3.connect(directory / "media.db")
    fixture = (TEST / "DashboardRepositoryTest.kt").read_text()
    sql, = re.findall(r'db.execSQL\("(CREATE TABLE media_cache [^"]+)"\)', fixture)
    db.execute(sql)
    db.execute("PRAGMA user_version=2")
    wire = 2
    total_bytes = 0
    start = time.perf_counter()
    with db:
        for i in range(count):
            data = png(i)
            digest = hashlib.sha256(data).hexdigest()
            with (objects / digest).open("xb") as file:
                file.write(data)
            relative = f"img/{i}.png"
            total_bytes += len(data)
            wire += (i != 0) + len(json.dumps(dict(path=relative, size=len(data), sha256=digest, url="/media/" + relative),
                                              separators=(",", ":")))
            db.execute("INSERT INTO media_cache VALUES(?,?,?,?,0)", (relative, "objects/" + digest, digest, len(data)))
    seed = time.perf_counter() - start
    journal = (MAIN / "SyncJournalDao.kt").read_text()
    query, = re.findall(r'@Query\("(SELECT EXISTS[^"]+)"\)\s+suspend fun referenced', journal)
    missing = {"path": "objects/" + "f" * 64}
    def query_plan():
        return [r[3] for r in db.execute("EXPLAIN QUERY PLAN " + query, missing)]
    def absent():
        return db.execute(query, missing).fetchone()[0]
    before_plan = query_plan()
    before = measure(absent, repeat)
    original_size = (directory / "media.db").stat().st_size
    start = time.perf_counter()
    migrate(db)
    migration = time.perf_counter() - start
    migrated_size = (directory / "media.db").stat().st_size
    db.close()
    db = sqlite3.connect(directory / "media.db")
    after = measure(absent, repeat)
    after_plan = query_plan()
    assert before["rows"] == after["rows"] == 0
    assert any("index_media_cache_localPath" in row for row in after_plan)
    assert db.execute("PRAGMA user_version").fetchone() == (3,)
    assert db.execute("PRAGMA integrity_check").fetchone() == ("ok",)
    assert not db.execute("PRAGMA foreign_key_check").fetchall()
    checked = 0
    start = time.perf_counter()
    for path, digest, size in db.execute("SELECT localPath,sha256,size FROM media_cache"):
        data = (directory / path).read_bytes()
        assert len(data) == size and hashlib.sha256(data).hexdigest() == digest
        if checked % 200 == 0:
            assert db.execute(query, {"path": path}).fetchone() == (1,)
        checked += 1
    assert checked == count
    verify = time.perf_counter() - start
    db.close()
    return dict(platform=platform.machine(), python=platform.python_version(), sqlite=sqlite3.sqlite_version,
                files=count, format="synthetic 1x1 RGB PNG", total_bytes=total_bytes, sha256_verified=checked,
                media_array_bytes=wire, seed_s=round(seed, 3), verify_s=round(verify, 3),
                migration_s=round(migration, 3), added_db_bytes=migrated_size-original_size, repetitions=repeat,
                absent_before=before, absent_after=after, plan_before=before_plan, plan_after=after_plan)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--files", type=int, default=100000)
    parser.add_argument("--repeat", type=int, default=40)
    args = parser.parse_args()
    assert 1 <= args.files <= 100000 and 2 <= args.repeat <= 100
    with tempfile.TemporaryDirectory() as temp:
        print(json.dumps(run(Path(temp), args.files, args.repeat), indent=2))
