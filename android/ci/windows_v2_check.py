"""Reproduce the v2 digest ambiguity. Optionally compare local, private Windows archives as data only."""
import argparse
import ast
import hashlib
import json
from pathlib import Path
import zipfile

from mobile_inventory import asset, catalog, root

target = root / "android/app/src/test/resources/windows-v2.json"
routes = {
    "auth_status": "9809bb4573972ba05928beb44d00023b38c6521b4f8377380c5b3f79c3a5dd31",
    "auth_login": "939161e2c156fedc719197a5b073b822d50bba4bc7d48eff054270b9037a515a",
    "sync_roadmap_catalog": "7c303516eeda9e9bd09e1a17f5c60cda781c42468370bb380e1b2ed7c7404d82",
    "sync_manifest": "73d547a129eb64bbf09945916103ae485e97666bc5a65f58dee07a9965746a0e",
    "sync_chapter": "5b28683cfc69d566ffb9b20377de1afa4c6ced236c620767905066e7da732bc9",
}


def sha(data):
    return hashlib.sha256(data).hexdigest()


def inspect_archive(path):
    with zipfile.ZipFile(path) as archive:
        def member(name):
            entry, = [e for e in archive.infolist() if e.filename.endswith("/" + name)]
            assert 0 < entry.file_size <= 16 * 1024 * 1024
            return archive.read(entry)

        source = member("app.py").decode("utf-8-sig")
        lines = source.splitlines()
        seen = {}
        for node in ast.parse(source).body:
            if isinstance(node, ast.FunctionDef) and node.name in routes:
                start = min(t.lineno for t in node.decorator_list)
                assert node.name not in seen
                seen[node.name] = sha("\n".join(lines[start-1:node.end_lineno]).encode())
        assert seen == routes, "Windows route changed. Review contract before updating fingerprints."
        book, extension = [member("config/" + n + ".txt").decode("utf-8-sig").splitlines()
                           for n in ("IT-Book-Contents", "IT-Security-Extension")]
        assert book + extension == asset.read_text(encoding="utf-8-sig").splitlines()
        assert sha(member("config/MindUnlock-Catalog.csv")) == "c935ac41a53ab5f6cfdcec30a63017e6043a581fd46b497662c2bdba9508d643"
        print("WINDOWS_STATIC", sha(path.read_bytes()), "routes", len(seen), "catalog", catalog(),
              "parts", sum(bool(t.strip()) for t in book), sum(bool(t.strip()) for t in extension))


def vectors():
    cid = "roadmap-path-8fa813d954dc18d97e9ee74d"
    header = dict(id=cid, title="فصل نمونه", topic_id="t23766e43d59", topic_title="دانشنامه",
                  order_num=4, group_name=None, description="")
    fields = dict(kind="lesson", title="درس نمونه", summary="", content="![نمونه](/media/a.png)",
                  source_status="verified", created_at="2026-01-01")
    media = b"synthetic-image"
    def variant(raw):
        rows = [dict(fields, source_uid=uid, metadata_json=raw) for uid in ("a", "b")]
        digest = sha(json.dumps({"chapter": dict(header, topic_description=""), "items": rows},
                                sort_keys=True, ensure_ascii=False, separators=(",", ":")).encode())
        response = [dict(fields, id=i, source_uid=r["source_uid"], chapter_id=cid,
                         metadata=json.loads(r["metadata_json"])) for i, r in enumerate(reversed(rows), 1)]
        return digest, response
    digest, response = variant('{"level": 1}')
    alternate, same = variant('{"level":1}')
    assert same == response and digest != alternate
    return dict(alternate_hash=alternate,
                manifest=dict(ok=True, format="network-learning-sync-v2",
                              chapters=[dict(header, item_count=2, content_hash=digest)],
                              media_files=[dict(path="a.png", size=len(media), sha256=sha(media), url="/media/a.png")]),
                response=dict(ok=True, format="network-learning-sync-chapter-v2", chapter=header, items=response))


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--write", action="store_true")
    parser.add_argument("--windows-zip", action="append", type=Path, default=[])
    args = parser.parse_args()
    expected = json.dumps(vectors(), ensure_ascii=False, indent=2) + "\n"
    if args.write:
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(expected, encoding="utf-8")
    assert target.read_text(encoding="utf-8") == expected
    print("SYNTHETIC_V2 distinct revision tokens, identical chapter responses")
    for path in args.windows_zip:
        inspect_archive(path)
