"""Execute the app's index DDL and maintenance triggers against SQLite."""
import re
import sqlite3
from pathlib import Path

source = (Path(__file__).resolve().parents[1] / "app/src/main/java/com/mindunlock/app/data/local/ContentSearch.kt").read_text()
ddl = dict(re.findall(r'const val (\w+) = """(.*?)"""', source, re.S))


def install(db):
    for name in ("KEYS", "VIEW", "INDEX", "SEED"):
        db.execute(ddl[name])
    last = db.execute("SELECT coalesce(max(doc),0) FROM mu_keys").fetchone()[0]
    for after in range(0, last, 256):
        db.execute(ddl["BATCH"], (after,after+256))
    for name in ("REPLACE", "INSERT", "DELETE", "BEFORE_UPDATE", "AFTER_UPDATE"):
        db.execute(ddl[name])


def check():
    db = sqlite3.connect(":memory:")
    db.execute("CREATE TABLE content_items(uid TEXT PRIMARY KEY,title TEXT, summary TEXT,content TEXT,chapterId TEXT)")
    db.execute("INSERT INTO content_items VALUES ('a','ميكروتيك','مسیریابی','شبکه','c')")
    with db:
        install(db)
    def hits(q):
        return db.execute("SELECT k.uid FROM mu_search_v1 CROSS JOIN mu_keys k ON k.doc=mu_search_v1.docid WHERE mu_search_v1 MATCH ?", (q,)).fetchall()
    assert hits('"میکرو*" "شبک*"') == [('a',)]
    db.execute("INSERT OR REPLACE INTO content_items VALUES ('a','VLAN','tag','اترنت','c')")
    assert hits('"میکرو*"') == []
    db.execute("UPDATE content_items SET content='داده‌ها' WHERE uid='a'")
    assert hits('"داده*" "ها*"') == [('a',)]
    db.commit()
    db.execute("DELETE FROM content_items WHERE uid='a'")
    assert not hits('"vlan*"')
    db.rollback()
    assert hits('"vlan*"') == [('a',)]
    db.execute("VACUUM")
    db.execute("INSERT INTO mu_search_v1(mu_search_v1) VALUES('integrity-check')")
    db.execute("DELETE FROM content_items WHERE uid='a'")
    db.execute("INSERT INTO content_items VALUES ('b','مایکروسافت',NULL,'امنیت','c')")
    assert hits('"امن*"') == [('b',)] and hits('"vlan*"') == []
    db.close()
    print("FTS4: normalization, prefix, replace, update, delete, rollback, VACUUM and integrity OK")


if __name__ == "__main__":
    check()
