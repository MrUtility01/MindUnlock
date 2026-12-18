"""Host check for A05. Never extract, execute or log records from optional local Windows inputs."""
from argparse import ArgumentParser
from collections import Counter
import csv
from datetime import date
import io
import json
from pathlib import Path
import re
import sqlite3
from urllib.parse import urlsplit
from zipfile import ZipFile

from mobile_inventory import root, src
from windows_v2_check import sha

fixture = root / "docs/mobile-v1/fixtures/reference.example.json"
key = re.compile(r"[A-Za-z0-9_-]{1,80}")
control = re.compile(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f-\x9f\u202a-\u202e\u2066-\u2069\u200e\u200f\ufeff]")
risks = {"info", "read", "remote", "change"}
required = {"id", "node_id", "title", "group", "node_title", "risk", "source", "references",
            "commands", "description", "verification", "warning", "review", "case"}
optional = {"overlaps", "lab", "asset"}


def unique(pairs):
    result = dict(pairs)
    assert len(result) == len(pairs)
    return result


def database():
    body = (root / src / "data/local/ReferenceDao.kt").read_text()
    statements = re.findall(r'db.execSQL\(("{1,3})(.*?)\1\)', body, re.S)
    assert len(statements) == 4
    db = sqlite3.connect(":memory:")
    db.execute("PRAGMA temp_store=MEMORY")
    for _, sql in statements:
        db.execute(sql)
    return db


def archive_input(path):
    with ZipFile(path) as archive:
        def read(name):
            item, = [e for e in archive.infolist() if e.filename.endswith("/" + name)]
            assert 0 < item.file_size <= 5 * 1024 * 1024 and not item.flag_bits & 1
            with archive.open(item) as stream:
                raw = stream.read(5 * 1024 * 1024 + 1)
                assert len(raw) == item.file_size
                return raw
        raw = read("static/reference/cards.json")
        csv_bytes = read("config/MindUnlock-Catalog.csv")
    assert sha(csv_bytes) == "c935ac41a53ab5f6cfdcec30a63017e6043a581fd46b497662c2bdba9508d643"
    nodes = {row["node_id"]: row["full_path"] for row in csv.DictReader(io.StringIO(csv_bytes.decode("utf-8-sig")))}
    assert len(nodes) == 5110
    return raw, nodes


def validate(card, nodes):
    def text(value, limit, minimum=1):
        assert isinstance(value, str) and len(value.strip()) >= minimum
        assert len(value.encode("utf-16-le")) // 2 <= limit and not control.search(value)
    assert required <= card.keys() <= required | optional
    node = card["node_id"]
    assert key.fullmatch(card["id"]) and card["risk"] in risks
    assert card["node_title"] in (nodes[node], nodes[node].rsplit(" / ", 1)[-1])
    assert date.fromisoformat(card["review"]).isoformat() == card["review"]
    for field in ("description", "verification", "warning", "source", "node_title", "title", "group"):
        text(card[field], {"node_title": 1500, "title": 250, "group": 120}.get(field, 4000))
    assert isinstance(card["commands"], list) and len(card["commands"]) <= 16
    assert card["commands"] or card["risk"] == "info"
    for cmd in card["commands"]:
        assert cmd.keys() == {"text", "shell"}
        text(cmd["text"], 8000)
        text(cmd["shell"], 160)
    assert isinstance(card["references"], list) and len(card["references"]) <= 16
    for url in card["references"]:
        text(url, 2048)
        parts = urlsplit(url)
        assert url.startswith("https://") and parts.hostname and parts.username is None and not re.search(r"\s", url)
    for name in ("lab", "asset"):
        if name in card:
            assert re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_.-]{0,159}", card[name]) and ".." not in card[name]
    if "overlaps" in card:
        assert isinstance(card["overlaps"], list) and len(card["overlaps"]) <= 32
        assert all(key.fullmatch(x) for x in card["overlaps"])
    case = card["case"]
    assert key.fullmatch(case["key"]) and case["node_id"] == node
    assert case["kind"] in "problem experience checklist concept command lab interview comparison decision".split()
    assert case["level"] in ("basic", "intermediate", "advanced")
    limits = dict(title=250, symptom=6000, environment=2000, cause=6000, diagnosis=12000,
                  solution=12000, verification=8000, prevention=8000, rollback=8000, reference=3000, tags=500)
    mandatory = {"title", "symptom", "diagnosis", "solution", "verification"}
    assert mandatory <= case.keys() <= limits.keys() | {"node_id", "key", "kind", "level"}
    for field in limits.keys() & case.keys():
        text(case[field], limits[field], (3 if field == "title" else 5) if field in mandatory else 0)
    payload = json.dumps(card, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
    assert len(payload.encode()) <= 64 * 1024
    return payload


def apply(db, cards, nodes, source):
    added = unchanged = 0
    seen, keys = set(), set()
    with db:
        for card in cards:
            payload = validate(card, nodes)
            uid, case = "win:" + card["id"], "win:" + card["case"]["key"]
            assert uid not in seen and case not in keys
            seen.add(uid)
            keys.add(case)
            digest = sha(payload.encode())
            known = db.execute("SELECT id,caseKey,digest FROM reference_cards WHERE id=? OR caseKey=? LIMIT 2",
                               (uid, case)).fetchall()
            if known:
                if known != [(uid, case, digest)]:
                    raise ValueError("conflict")
                unchanged += 1
                continue
            db.execute("INSERT INTO reference_cards VALUES(?,?,?,?,?,?,?,?,?,?,?)",
                       (uid, case, card["node_id"], card["title"], card["group"], card["risk"],
                        card["review"], "", digest, source, payload))
            added += 1
    return added, unchanged


def check(db, raw, nodes):
    source = sha(raw)
    cards = json.loads(raw.decode("utf-8-sig"), object_pairs_hook=unique)
    assert isinstance(cards, list) and 1 <= len(cards) <= 2000
    added, unchanged = apply(db, cards, nodes, source)
    assert apply(db, cards, nodes, source) == (0, len(cards))
    total, = db.execute("SELECT count(*) FROM reference_cards").fetchone()
    row = cards[0]
    new = dict(row, id="reserved-host-fixture", case=dict(row["case"], key="reserved-host-case"))
    try:
        apply(db, [new, dict(row, title="changed synthetic title")], nodes, source)
        raise AssertionError("unrejected conflict")
    except ValueError as exc:
        assert str(exc) == "conflict"
    assert db.execute("SELECT count(*) FROM reference_cards").fetchone() == (total,)
    assert db.execute("PRAGMA integrity_check").fetchone() == ("ok",)
    assert not db.execute("PRAGMA foreign_key_check").fetchall()
    sql = "SELECT id,nodeId,title,category,risk,reviewed FROM reference_cards WHERE id > ? AND risk = ? ORDER BY id LIMIT 31"
    plan = [r[3] for r in db.execute("EXPLAIN QUERY PLAN " + sql, ("", "read"))]
    assert any("index_reference_cards_risk_id" in row for row in plan)
    assert len(db.execute(sql, ("", "read")).fetchall()) <= 31
    return dict(cards=len(cards), sha256=source, topics=len({c["node_id"] for c in cards}),
                categories=len({c["group"] for c in cards}), risks=Counter(c["risk"] for c in cards),
                commands=sum(len(c["commands"]) for c in cards), without_commands=sum(not c["commands"] for c in cards),
                added=added, identical=unchanged, reimport_added=0, total=total, conflict_rollback=True, plan=plan)


if __name__ == "__main__":
    parser = ArgumentParser()
    parser.add_argument("--windows-zip", action="append", type=Path, default=[])
    args = parser.parse_args()
    item, = json.loads(fixture.read_text())
    nodes = {item["node_id"]: item["node_title"]}
    result = {"scope": "host Python validation and in-memory SQLite using Room migration SQL, no Android execution",
              "sqlite": sqlite3.sqlite_version, "synthetic": check(database(), fixture.read_bytes(), nodes)}
    if args.windows_zip:
        db = database()
        result["windows"] = [check(db, *archive_input(path)) for path in args.windows_zip]
        db.close()
    print(json.dumps(result, indent=2, sort_keys=True))
