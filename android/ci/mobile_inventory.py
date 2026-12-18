"""Audit tracked Kotlin, routes, direct dependencies and every Room query. No app data."""
import argparse
import hashlib
import json
from pathlib import Path
import re
from collections import Counter

root = Path(__file__).resolve().parents[2]
src = "android/app/src/main/java/com/mindunlock/app/"
target = root / "docs/mobile-v1/INVENTORY_FA.md"
asset = root / "android/app/src/main/assets/mindunlock-roadmap.txt"


def catalog():
    nodes, stack, seen = [], [], Counter()
    for line, raw in enumerate(asset.read_text(encoding="utf-8-sig").splitlines(), 1):
        if not raw.strip():
            continue
        spaces = len(raw) - len(raw.lstrip(" "))
        depth = spaces // 4
        assert spaces % 4 == 0 and depth <= len(stack)
        stack = stack[:depth]
        parent = stack[-1] if stack else None
        name = raw.strip()
        seen[parent,name] += 1
        data = json.dumps([parent,name,seen[parent,name]], ensure_ascii=False).encode()
        key = "path-" + hashlib.sha256(data).hexdigest()[:24]
        nodes.append(dict(depth=depth,id=key,line=line,parent_id=parent,title=name))
        stack.append(key)
    digest = hashlib.sha256(json.dumps(nodes,sort_keys=True,ensure_ascii=False,separators=(",",":")).encode()).hexdigest()
    assert len(nodes) == len({n["id"] for n in nodes}) == 5110
    assert digest == "8a83855a041711bc46bbe02cd57992d80583a6cce75051cf6ab7f197ff7ba7ee"
    return digest


def inventory():
    files = sorted(p for p in (root/src).rglob("*.kt"))
    sources = {p.relative_to(root/src).as_posix():p.read_text() for p in files}
    tests = list((root/"android/app/src/test").rglob("*.kt"))
    main = sources["MainActivity.kt"]
    routes = {}
    for raw, screen in re.findall(r'^\s*("[\w]+"(?:, "[\w]+")*|else) -> (\w+Screen)\(',main,re.M):
        routes.setdefault(screen,set()).update(re.findall(r'"(\w+)"',raw) or ["more"])
    screens = {name:path for path,body in sources.items() for name in re.findall(r'\bfun ([A-Z]\w+Screen)\(',body)}
    assert routes.keys() <= screens.keys(), routes.keys()-screens.keys()
    dao_rows, unlimited, writes = [], [], []
    for path, body in sources.items():
        for match in re.finditer(r'@Dao\s+interface (\w+)\s*\{(.*?)^\}',body,re.M|re.S):
            dao, cls = match.groups()
            queries = list(re.finditer(r'@Query\(("""[\s\S]*?"""|"[^"\n]*")\)\s+(?:suspend )?fun (\w+)\([^\n]*',cls))
            assert len(queries) == cls.count("@Query("), (path,dao)
            methods = set(re.findall(r'\bfun (\w+)\(',cls))
            for q in queries:
                quoted, name = q.groups()
                sql = " ".join(quoted.strip('"').split())
                if not sql.upper().startswith("SELECT"):
                    continue
                methods.discard(name)
                table = re.search(r'\bFROM\s+(\w+)',sql,re.I)
                table = table[1] if table else "—"
                limit = re.search(r'\bLIMIT\s+(\d+|:\w+)(?:\s+OFFSET\s+(?::\w+|\d+))?\s*$',sql,re.I)
                if "List<" not in q[0].rsplit(")",1)[-1]:
                    bound = "تکی یا تجمیع"
                elif limit:
                    bound = limit[1] if limit[1].isdigit() else "پارامتر"
                else:
                    bound = "بدون حد SQL"
                    unlimited.append(dao+"."+name)
                dao_rows.append((dao,name,table,bound,"Flow" if "Flow<" in q[0] else "suspend"))
            if "observeSearchPage" in methods:
                methods.remove("observeSearchPage")
                dao_rows.append((dao,"observeSearchPage","content_items","۳۱، RawQuery","Flow"))
            if "referencePage" in methods:
                methods.remove("referencePage")
                assert "ORDER BY id LIMIT 31" in sources["reference/ReferenceStore.kt"]
                assert "WHERE id IN (:ids) LIMIT 50" in sources["data/local/ReferenceDao.kt"]
                assert "chunked(50)" in sources["reference/ReferenceLearning.kt"]
                dao_rows.append((dao, "referencePage", "reference_cards", "۳۱، RawQuery", "suspend"))
            writes.append((dao,", ".join(sorted(methods)) or "—"))
    digest = catalog()
    lines = ["# موجودی کد و مسیرهای خواندن اندروید", "",
             "این گزارش از سورس با فرمان `python3 -B android/ci/mobile_inventory.py --write` ساخته می‌شود. تحلیل متنی است. محل فراخوانی غیرمستقیم، هزینهٔ اجرای SQL و مصرف رم نیاز به آزمون جدا دارند.",
             "",f"تعداد فایل‌های Kotlin در برنامه {len(files)} و در آزمون {len(tests)} است. {len(routes)} صفحهٔ متصل به ناوبری، {len(writes)} رابط DAO و {len(dao_rows)} متد خواندن Room دیده شد. {len(unlimited)} متد فهرستی حد عددی SQL ندارند. این تعداد خواندن‌های پشتیبان و همگام‌سازی را هم شامل می‌شود.",
             "",f"فهرست ثابت با ۵۱۱۰ شناسهٔ یکتا بازسازی شد. هش ترتیب و والدها `{digest}` است.",
             "", "## مسیرها و صفحه‌ها", "", "| صفحه | مسیرها | فایل |", "|---|---|---|"]
    for screen, path in sorted(screens.items()):
        keys = ", ".join(sorted(routes.get(screen,[]))) or "بدون مسیر مستقیم"
        lines.append(f"| {screen} | {keys} | {path} |")
    lines += ["", "## خواندن‌های Room", "", "ستون جدول، اولین FROM است. پرس‌وجوهای چندجدولی در فایل مرجع درج شده‌اند. عدد نشان‌دهندهٔ حداکثر ردیف خروجی است. پارامتر را فراخواننده می‌فرستد.",
              "", "| رابط | متد | جدول | سقف | شیوه |", "|---|---|---|---|---|"]
    for row in sorted(dao_rows):
        lines.append("| "+" | ".join(row)+" |")
    lines += ["", "## سایر متدها، نوشتن و تراکنش‌ها", "", "| رابط | متدها |","|---|---|"]
    for dao, methods in sorted(writes):
        lines.append(f"| {dao} | {methods} |")
    lines += ["", "## خواندن‌های مشترک دو پایگاه", "",
              "StudyReadDao در هر بار اجرا از اتصال جدا و کوتاه‌عمر استفاده می‌کند. مسیرهای فایل با پارامتر متصل می‌شوند. query_only و محدودیت حداکثر ۵۰ ردیف برقرار است. جدول زیر ثابت‌های SQL از جمله زیرپرس‌وجوها را بررسی می‌کند. شمارش‌های تکی درون‌خطی و SQL پویا در آزمون‌های میزبان و Room پوشش جدا دارند.",
              "", "| فایل | نام | سقف صریح |","|---|---|---|"]
    for path, body in sorted(sources.items()):
        for name, sql in re.findall(r'const val (\w+) = """(.*?)"""',body,re.S):
            if not sql.strip().startswith("SELECT ") or not ("catalog." in sql or "learner." in sql or path.endswith("ProgressRepository.kt")):
                continue
            bounds = re.findall(r'LIMIT\s+(\d+)',sql)
            assert all(int(x) <= 50 for x in bounds)
            lines.append(f"| {path} | {name} | {bounds[-1] if bounds else 'تجمیع یا زیرپرس‌وجو'} |")
    lines += ["", "## نقاط بررسی دستی در کد فعال و مسیرهای پشتیبان", "",
              "این جدول تطبیق ایستا با مشاهدهٔ فهرست بدون سقف، خواندن کامل، یا فراخوانی با ورودی فهرستی است. متدهای بی‌مصرف هم در جدول DAO ثبت شده‌اند.",
              "", "| فایل | تابع | فراخوانی |", "|---|---|---|"]
    for path, body in sorted(sources.items()):
        owner = "—"
        for line in body.splitlines():
            if m := re.search(r'\bfun (\w+)\(',line):
                owner = m[1]
            for call in re.findall(r'(\w+Dao\(\)\.(?:observeAll|observeEdges|observeNodes|observeByItem|getAll\w*|getForChapter|getByUids|searchMindMapSources))\(',line):
                lines.append(f"| {path} | {owner} | {call} |")
    lines += ["", "## اندازهٔ فایل‌ها و وابستگی‌های مستقیم", "",
              "| فایل Kotlin برنامه | بایت | خط |","|---|---:|---:|"]
    for path, body in sorted(sources.items(),key=lambda x:-len(x[1].encode())):
        lines.append(f"| {path} | {len(body.encode())} | {len(body.splitlines())} |")
    lines += ["", "نسخهٔ افزونه‌ها از Gradle ریشه و وابستگی‌های مستقیم از ماژول app استخراج می‌شوند. فهرست کامل بسته‌های ترانزیتی در این بخش محاسبه نمی‌شود.", ""]
    for name in ("android/build.gradle.kts","android/app/build.gradle.kts"):
        for line in (root/name).read_text().splitlines():
            if re.match(r'\s*(?:id\(.*version|val composeBom|(?:implementation|ksp|androidTestImplementation|debugImplementation|testImplementation)\()',line):
                lines.append(f"- `{line.strip()}`")
    lines += ["","## کنترل خودکار", ""]
    for file in sorted((root/".github/workflows").glob("*.y*ml")):
        lines.append("- `"+file.name+"`")
        # Preserve the independent course conversion job exactly as on the original main.
        if file.name == "build-growth-path.yml":
            assert hashlib.sha256(file.read_bytes()).hexdigest() == "6378f4a2c00af63fe4091cfe5ef86c7bc64c32f1a283e6fc7c3663b5e57e5c5e"
            continue
        workflow = file.read_text()
        assert "contents: write" not in workflow and "contents: read" in workflow
    assert not any("fallbackToDestructiveMigration" in body for body in sources.values())
    assert "RECORD_AUDIO" not in (root/"android/app/src/main/AndroidManifest.xml").read_text()
    assert 'getString("theme", "light")' in main and 'LayoutDirection.Rtl' in main
    for name in ["ui/DashboardScreen.kt", "ui/ContentBrowser.kt", "LearningEngineScreen.kt", "ui/RoadmapCatalogScreen.kt",
                 "MindDumpScreen.kt", "JournalScreen.kt", "LaterTopicsScreen.kt", "MindMapScreen.kt"]:
        assert ".observeAll(" not in sources[name] and "collectAsState(" not in sources[name], name
    for name in ("ReaderScreen","FlashcardsScreen","QuizScreen","ProgressScreen","BookmarksScreen","LabsScreen","PlannerScreen","NotesScreen","LabScenarioReaderPanel"):
        fn = sources["ui/StudyScreens.kt"].split("fun "+name+"(",1)[1].split("\n@Composable",1)[0]
        assert all(term not in fn for term in (".observeAll(", ".observeByTypes(", ".observeByItem(", ".getAll(", "collectAsState(")),name
    for name in ("UserDataBackupManager.kt", "data/remote/GitHubContentSyncRepository.kt"):
        assert not any(term in sources[name] for term in (".getAll(", ".getForChapter(", ".getAllNodes(", ".getAllEdges(")),name
    assert "material-icons-extended" not in (root/"android/app/build.gradle.kts").read_text()
    assert "HttpLoggingInterceptor" not in sources["data/remote/SyncApi.kt"]
    for path, body in sources.items():
        assert not re.search(r"\.(observeAll|observeByItem|getAll|getAllNodes|getAllEdges)\(", body), path
    sync = sources["data/repository/SyncRepository.kt"]
    assert ".bytes()" not in sync and ".followRedirects(false)" in sync
    assert "LIMIT 31" in sources["data/local/ContentSearch.kt"]
    assert "PRAGMA query_only=ON" in sources["data/local/StudyReadDao.kt"]
    return "\n".join(lines)+"\n"


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--write",action="store_true")
    parser.add_argument("--check",action="store_true")
    options = parser.parse_args()
    output = inventory()
    if options.write:
        target.write_text(output)
    if options.check:
        assert target.read_text() == output, "Regenerate INVENTORY_FA.md with --write"
    print(output.splitlines()[4])
    print("Verified catalog hash, selectors, data isolation guards, theme and CI permissions")
