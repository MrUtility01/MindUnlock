package com.mindunlock.app.library

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.AtomicFile
import com.google.gson.JsonObject
import com.mindunlock.app.BoundedInput
import com.mindunlock.app.QuickReference
import com.mindunlock.app.RoadmapCatalog
import com.mindunlock.app.data.repository.SyncJson
import com.mindunlock.app.data.repository.array
import com.mindunlock.app.data.repository.integer
import com.mindunlock.app.data.repository.optionalText
import com.mindunlock.app.data.repository.requiredText
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal data class LibrarySnapshot(val key: String, val digest: String, val version: String, val counts: Map<String, Int>)
internal data class LibraryRow(val id: String, val node: String, val kind: String, val title: String, val status: String, val preview: String, val parent: String, val lessons: Int? = null)
internal data class LibraryDetail(val row: LibraryRow, val body: String, val data: JsonObject)
internal const val LIBRARY_ASSET = "private-mobile-library.zip"
internal const val LIBRARY_UID_PREFIX = "library:"
internal val commandPlatforms = linkedMapOf(
    "" to "همه", "cmd" to "Windows CMD", "powershell" to "PowerShell", "linux" to "Linux",
    "issabel" to "Issabel", "fortigate" to "FortiGate", "cisco-switch" to "Cisco Switch",
    "cisco-router" to "Cisco Router", "routeros6" to "RouterOS 6", "routeros7" to "RouterOS 7",
    "sqlserver" to "SQL Server", "mysql" to "MySQL", "sqlite" to "SQLite"
)
internal val libraryKinds = linkedMapOf(
    "node" to "سرفصل", "lesson" to "آموزش", "tip" to "نکته",
    "reference" to "دستور و مرجع", "case" to "عیب‌یابی و تجربه",
    "question" to "خودآزمایی", "scenario" to "سناریوی آزمایشگاه",
    "lab_package" to "بسته آزمایشگاه", "asset" to "پیوست",
    "flashcard" to "فلش‌کارت", "command" to "دستور", "diagram" to "دیاگرام"
)

internal fun libraryHash(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
    .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }

private fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it.toInt() and 255) }
private val hashPattern = Regex("[0-9a-f]{64}")
private val keyPattern = Regex("snapshot-[0-9a-f-]{36}")
private val versions = Regex("[0-9]{1,6}\\.[0-9]{1,6}\\.[0-9]{1,6}")

/**
 * A content-only immutable generation. Never open a SQLite file supplied by an
 * external party, run a script, extract an arbitrary path or replace the user DB.
 * Readers hold a generation token; one preceding generation is retained.
 */
internal class MobileLibraryStore(context: Context, private val root: File = File(context.noBackupFilesDir, "mobile-library-v1")) {
    private val app = context.applicationContext
    private val pointer get() = AtomicFile(File(root, "active"))
    companion object {
        private val installer = Mutex()
        private const val MIB = 1024L * 1024L
        private const val MAX_ARCHIVE = 64L * MIB
        private const val MAX_EXPANDED = 128L * MIB
        private const val MAX_RECORDS = 50_000
        private const val MAX_LINE = 256 * 1024
        private const val MAX_BLOBS = 2048
        private val statuses = setOf("catalog", "reference", "review_required", "verified", "unverified")
    }

    private fun currentKey(): String? {
        val key = try { pointer.readFully().toString(Charsets.UTF_8) } catch (_: FileNotFoundException) { return null }
        require(keyPattern.matches(key))
        return key
    }
    private fun folder(key: String): File {
        require(keyPattern.matches(key))
        return File(root, key)
    }
    private fun readDb(key: String) = SQLiteDatabase.openDatabase(File(folder(key), "library.db").path, null, SQLiteDatabase.OPEN_READONLY)
    private fun snapshotNow(): LibrarySnapshot? {
        val key = currentKey() ?: return null
        return readDb(key).use { db ->
            val meta = db.rawQuery("SELECT digest,version FROM metadata LIMIT 1", null).use { c ->
                check(c.moveToFirst()); c.getString(0) to c.getString(1)
            }
            val counts = linkedMapOf<String, Int>()
            db.rawQuery("SELECT kind,COUNT(*) FROM records GROUP BY kind", null).use { c ->
                while (c.moveToNext()) counts[c.getString(0)] = c.getInt(1)
            }
            LibrarySnapshot(key, meta.first, meta.second, counts)
        }
    }
    suspend fun current(): LibrarySnapshot? = withContext(Dispatchers.IO) { snapshotNow() }
    suspend fun hasBundled(): Boolean = withContext(Dispatchers.IO) {
        app.assets.list("")?.contains(LIBRARY_ASSET) == true
    }
    suspend fun installBundled(): LibrarySnapshot = install { app.assets.open(LIBRARY_ASSET) }

    /** Validate every byte, path, count and relationship before the pointer changes. */
    suspend fun install(open: () -> InputStream): LibrarySnapshot = withContext(Dispatchers.IO) {
        installer.withLock {
            check(root.mkdirs() || root.isDirectory)
            // This process owns the installer mutex. Only our private staging directories are removed.
            root.listFiles()?.filter { it.isDirectory && it.name.startsWith(".stage-") }?.forEach { it.deleteRecursively() }
            val old = snapshotNow()
            val suffix = UUID.randomUUID().toString()
            val staging = File(root, ".stage-" + suffix)
            check(staging.mkdir())
            val archive = File(staging, "source.zip")
            var activated = false
            var committedFolder: File? = null
            try {
                val ctx = currentCoroutineContext()
                val digest = MessageDigest.getInstance("SHA-256")
                open().use { source ->
                    DigestInputStream(BoundedInput(source, ctx, MAX_ARCHIVE, "بسته بیش از حد بزرگ است."), digest).use { input ->
                        archive.outputStream().use { output -> input.copyTo(output, 64 * 1024) }
                    }
                }
                val archiveHash = digest.hex()
                if (old != null && old.digest == archiveHash) return@withLock old
                val catalog = RoadmapCatalog.load(app).associateBy { it.id }
                val dbFile = File(staging, "library.db")
                val validated = ZipFile(archive).use { zip ->
                    val entries = linkedSetOf<String>()
                    val iterator = zip.entries()
                    while (iterator.hasMoreElements()) {
                        ctx.ensureActive()
                        val e = iterator.nextElement()
                        require(!e.isDirectory && entries.add(e.name) && entries.size <= MAX_BLOBS + 2)
                        require(e.name == "manifest.json" || e.name == "records.jsonl" ||
                            (e.name.startsWith("blobs/") && hashPattern.matches(e.name.removePrefix("blobs/"))))
                    }
                    val manifestEntry = requireNotNull(zip.getEntry("manifest.json"))
                    val manifest = SyncJson.read(zip.getInputStream(manifestEntry), 1024L * 1024L)
                    require(manifest.requiredText("format") == "mindunlock-mobile-library-v1")
                    require(manifest.requiredText("catalog_sha256") == RoadmapCatalog.HASH)
                    val version = manifest.requiredText("windows_version")
                    require(versions.matches(version))
                    val expectedCount = manifest.integer("record_count")
                    require(expectedCount in RoadmapCatalog.COUNT..MAX_RECORDS)
                    val recordsBytes = manifest.integer("records_bytes").toLong()
                    require(recordsBytes in 1..64L * MIB)
                    val recordsHash = manifest.requiredText("records_sha256")
                    require(hashPattern.matches(recordsHash))
                    val counts = linkedMapOf<String, Int>()
                    val countsJson = requireNotNull(manifest.getAsJsonObject("counts"))
                    for ((kind, _) in countsJson.entrySet()) {
                        require(kind in libraryKinds)
                        counts[kind] = countsJson.integer(kind).also { require(it in 1..MAX_RECORDS) }
                    }
                    require(counts.values.sum() == expectedCount && counts["node"] == RoadmapCatalog.COUNT)
                    val blobs = linkedMapOf<String, Int>()
                    for (element in manifest.array("blobs")) {
                        val item = element.asJsonObject
                        val hash = item.requiredText("sha256")
                        val size = item.integer("bytes")
                        require(hashPattern.matches(hash) && size.toLong() in 0..32L * MIB)
                        require(blobs.put(hash, size) == null && blobs.size <= MAX_BLOBS)
                    }
                    require(recordsBytes + blobs.values.sumOf { it.toLong() } <= MAX_EXPANDED)
                    require(entries == (setOf("manifest.json", "records.jsonl") + blobs.keys.map { "blobs/" + it }))
                    for ((hash, size) in blobs) {
                        val entry = requireNotNull(zip.getEntry("blobs/" + hash))
                        require(entry.size == size.toLong())
                        val sha = MessageDigest.getInstance("SHA-256")
                        val bounded = BoundedInput(zip.getInputStream(entry), ctx, size.toLong(), "حجم پیوست نامعتبر است.")
                        DigestInputStream(bounded, sha).use { stream ->
                            val buffer = ByteArray(64 * 1024)
                            while (stream.read(buffer) != -1) ctx.ensureActive()
                        }
                        require(bounded.consumed == size.toLong() && sha.hex() == hash)
                    }
                    val actualCounts = linkedMapOf<String, Int>()
                    val seenNodes = hashSetOf<String>()
                    val usedBlobs = hashSetOf<String>()
                    val e = requireNotNull(zip.getEntry("records.jsonl"))
                    require(e.size == recordsBytes)
                    val recordsDigest = MessageDigest.getInstance("SHA-256")
                    val bounded = BoundedInput(zip.getInputStream(e), ctx, recordsBytes, "حجم رکوردها نامعتبر است.")
                    SQLiteDatabase.openOrCreateDatabase(dbFile, null).use { db ->
                        db.execSQL("CREATE TABLE metadata(digest TEXT NOT NULL,version TEXT NOT NULL)")
                        db.execSQL("CREATE TABLE records(id TEXT PRIMARY KEY NOT NULL,node TEXT NOT NULL,kind TEXT NOT NULL,title TEXT NOT NULL,status TEXT NOT NULL,body TEXT NOT NULL,data TEXT NOT NULL,parent TEXT NOT NULL,search TEXT NOT NULL,link TEXT NOT NULL)")
                        db.execSQL("CREATE TABLE record_nodes(record_id TEXT NOT NULL,node TEXT NOT NULL,PRIMARY KEY(record_id,node))")
                        db.execSQL("CREATE INDEX record_nodes_by_node ON record_nodes(node,record_id)")
                        db.execSQL("CREATE INDEX records_parent_kind ON records(parent,kind)")
                        db.execSQL("CREATE INDEX records_kind ON records(kind)")
                        db.beginTransaction()
                        try {
                            db.execSQL("INSERT INTO metadata VALUES(?,?)", arrayOf(archiveHash, version))
                            db.compileStatement("INSERT INTO records VALUES(?,?,?,?,?,?,?,?,?,?)").use { insert ->
                                db.compileStatement("INSERT OR IGNORE INTO record_nodes VALUES(?,?)").use { relation ->
                                    BufferedInputStream(DigestInputStream(bounded, recordsDigest), 64 * 1024).use { input ->
                                        var number = 0
                                        while (true) {
                                            val line = readLine(input) ?: break
                                            ctx.ensureActive()
                                            require(++number <= expectedCount)
                                            val row = SyncJson.read(line.inputStream(), MAX_LINE.toLong())
                                            val id = row.requiredText("id")
                                            val node = requireNotNull(row.optionalText("node"))
                                            val kind = row.requiredText("kind")
                                            val title = row.requiredText("title")
                                            val status = row.requiredText("status")
                                            val body = requireNotNull(row.optionalText("body"))
                                            val parent = requireNotNull(row.optionalText("parent"))
                                            val data = requireNotNull(row.getAsJsonObject("data"))
                                            require(id.length <= 300 && id.none { it.isISOControl() } &&
                                                title.length <= 1000 && kind in libraryKinds && status in statuses)
                                            require(node.isEmpty() || node in catalog)
                                            if (kind == "node") {
                                                val known = requireNotNull(catalog[node])
                                                require(id == "node:" + node && title == known.title &&
                                                    parent == known.parentId.orEmpty() && data.integer("depth") == known.depth &&
                                                    status == "catalog" && seenNodes.add(node))
                                            } else {
                                                require(parent.isEmpty() && status != "catalog")
                                                require(node.isNotEmpty() || kind in setOf("scenario","asset","lab_package"))
                                            }
                                            val link = if (kind == "tip") data.requiredText("lesson_id") else ""
                                            if (kind == "question") validateQuestion(data)
                                            if (kind == "scenario") {
                                                val questions = data.array("questions")
                                                require(questions.size() in 1..30)
                                                questions.forEach { validateQuestion(it.asJsonObject) }
                                            }
                                            if (kind == "reference") {
                                                require(data.requiredText("risk") in setOf("read","info","change","remote"))
                                                val commands = data.array("commands")
                                                require(commands.size() <= 100)
                                                commands.forEach {
                                                    val c = it.asJsonObject
                                                    require(c.requiredText("shell").length <= 1000 && c.requiredText("text").length <= MAX_LINE)
                                                }
                                            }
                                            if (kind in setOf("asset","lab_package")) {
                                                val hash = data.requiredText("sha256")
                                                val name = data.requiredText("name")
                                                require(blobs[hash] == data.integer("bytes") && name.length <= 200 &&
                                                    name !in setOf(".", "..") && name.none { it == '/' || it == '\\' || it.isISOControl() })
                                                usedBlobs.add(hash)
                                            }
                                            val dataText = data.toString()
                                            val search = QuickReference.normalize(title + " " + body + " " + dataText +
                                                " " + (catalog[node]?.title ?: ""))
                                            listOf(id,node,kind,title,status,body,dataText,parent,search,link).forEachIndexed { index, text ->
                                                insert.bindString(index + 1, text)
                                            }
                                            insert.executeInsert()
                                            fun associate(n: String) {
                                                require(n in catalog)
                                                relation.bindString(1,id); relation.bindString(2,n); relation.executeInsert()
                                            }
                                            if (kind != "node" && node.isNotEmpty()) associate(node)
                                            if (kind == "lab_package") {
                                                val nodes = data.array("nodes")
                                                require(nodes.size() <= RoadmapCatalog.COUNT)
                                                nodes.forEach { require(it.isJsonPrimitive && it.asJsonPrimitive.isString); associate(it.asString) }
                                            }
                                            actualCounts[kind] = (actualCounts[kind] ?: 0) + 1
                                        }
                                        require(number == expectedCount)
                                    }
                                }
                            }
                            require(bounded.consumed == recordsBytes && recordsDigest.hex() == recordsHash)
                            require(seenNodes.size == RoadmapCatalog.COUNT && counts == actualCounts && usedBlobs == blobs.keys)
                            db.rawQuery("SELECT count(*) FROM records t LEFT JOIN records l ON t.link=l.id AND l.kind='lesson' AND l.node=t.node WHERE t.kind='tip' AND l.id IS NULL", null).use { c ->
                                check(c.moveToFirst() && c.getInt(0) == 0)
                            }
                            ctx.ensureActive()
                            db.setTransactionSuccessful()
                        } finally { db.endTransaction() }
                        db.rawQuery("PRAGMA integrity_check", null).use { c -> check(c.moveToFirst() && c.getString(0) == "ok") }
                    }
                    LibrarySnapshot("snapshot-" + suffix, archiveHash, version, counts)
                }
                ctx.ensureActive()
                val destination = folder(validated.key)
                check(staging.renameTo(destination))
                committedFolder = destination
                val stream = pointer.startWrite()
                try {
                    stream.write(validated.key.toByteArray(Charsets.UTF_8))
                    pointer.finishWrite(stream)
                } catch (e: Exception) {
                    pointer.failWrite(stream)
                    throw e
                }
                activated = true
                // Keep the previous generation for readers and recovery; older, private caches are disposable.
                root.listFiles()?.filter {
                    it.isDirectory && keyPattern.matches(it.name) && it.name != validated.key && it.name != old?.key
                }?.forEach { it.deleteRecursively() }
                validated
            } finally {
                staging.deleteRecursively()
                if (!activated) committedFolder?.deleteRecursively()
            }
        }
    }

    // Keep v1 snapshots readable. An exercise supersedes its matching field card only
    // inside this shelf. Neither record (nor any associated personal state) is removed.
    suspend fun scenarios(
        snapshot: LibrarySnapshot, query: String, node: String, filter: String, offset: Int,
        bookmarks: com.mindunlock.app.data.local.BookmarkDao? = null
    ): List<LibraryRow> = withContext(Dispatchers.IO) {
        require(offset in 0..MAX_RECORDS && filter in setOf("all","practice","field","marked","recent"))
        val terms = QuickReference.normalize(query.take(160)).split(' ').filter(String::isNotBlank).take(12)
        val field = """(kind='reference' AND instr(data,'"case":{')>0 AND
            (node,title) NOT IN (SELECT node,title FROM records WHERE kind='scenario'))"""
        val where = arrayListOf(when(filter) {
            "recent", "practice" -> "kind='scenario'"
            "field" -> field
            else -> "(kind='scenario' OR $field)"
        })
        val args = arrayListOf<String>()
        if (filter == "recent") {
            val build = snapshot.version.substringAfterLast('.').toIntOrNull() ?: return@withContext emptyList()
            where += "id GLOB ?"
            args += "scenario:scenarios" + build.toString().padStart(3,'0') + ":*"
        }
        if (node.isNotEmpty()) { where += "node=?"; args += node }
        for (term in terms) { where += "instr(search,?)>0"; args += term }
        val select = "SELECT id,node,kind,title,status,substr(body,1,160),parent FROM records WHERE " +
            where.joinToString(" AND ")
        readDb(snapshot.key).use { db ->
            if (filter != "marked") {
                db.rawQuery("$select ORDER BY rowid DESC LIMIT 31 OFFSET ?", (args + offset.toString()).toTypedArray()).use { c ->
                    buildList<LibraryRow> { while (c.moveToNext()) add(c.scenarioRow()) }
                }
            } else {
                val dao = requireNotNull(bookmarks)
                val page = mutableListOf<LibraryRow>()
                var skip = offset
                var start = 0
                while (page.size < 31) {
                    val batch = dao.libraryBookmarkPage(start)
                    if (batch.isEmpty()) break
                    val ids = batch.map { it.itemUid.removePrefix(LIBRARY_UID_PREFIX) }
                    val sql = select + " AND id IN (" + ids.joinToString(",") { "?" } + ") LIMIT 100"
                    val found = db.rawQuery(sql, (args + ids).toTypedArray()).use { c ->
                        buildMap<String,LibraryRow> { while (c.moveToNext()) put(c.getString(0), c.scenarioRow()) }
                    }
                    for ((i, id) in ids.withIndex()) {
                        val row = found[id] ?: continue
                        if (batch[i].chapterId != "roadmap-" + row.node) continue
                        if (skip > 0) skip-- else page.add(row)
                        if (page.size == 31) break
                    }
                    if (batch.size < 100) break
                    start += batch.size
                }
                page
            }
        }
    }

    private fun android.database.Cursor.scenarioRow() =
        LibraryRow(getString(0),getString(1),getString(2),getString(3),getString(4),getString(5),getString(6))

    suspend fun scenarioReference(snapshot: LibrarySnapshot, row: LibraryRow): LibraryDetail? = withContext(Dispatchers.IO) {
        require(row.kind == "scenario")
        val id = readDb(snapshot.key).use { db ->
            db.rawQuery("SELECT id FROM records WHERE kind='reference' AND node=? AND title=? LIMIT 2",
                arrayOf(row.node,row.title)).use { c -> if (c.count == 1 && c.moveToFirst()) c.getString(0) else null }
        }
        id?.let { detail(snapshot,it) }
    }

    suspend fun page(snapshot: LibrarySnapshot, query: String, node: String, kind: String, offset: Int, platform: String = ""): List<LibraryRow> =
        withContext(Dispatchers.IO) {
            require(kind.isEmpty() || kind in libraryKinds)
            require(offset in 0..MAX_RECORDS)
            val terms = QuickReference.normalize(query.take(160)).split(' ').filter { it.isNotBlank() }.take(12)
            val where = arrayListOf<String>()
            val args = arrayListOf<String>()
            if (kind.isNotEmpty()) { where += "kind=?"; args += kind }
            require(platform.isEmpty() || (kind == "command" && platform in commandPlatforms))
            if (platform.isNotEmpty()) {
                // Older v1 records may have no platform. Keep them in the unfiltered view.
                where += "instr(data,?)>0"
                args += "\"platform\":\"$platform\""
            }
            if (node.isNotEmpty()) {
                where += "((kind='node' AND parent=?) OR (kind<>'node' AND id IN (SELECT record_id FROM record_nodes WHERE node=?)))"
                args += node; args += node
            } else if (terms.isEmpty() && kind.isEmpty()) where += "kind='node' AND parent=''"
            for (term in terms) { where += "instr(search,?)>0"; args += term }
            val sql = "SELECT id,node,kind,title,status,substr(body,1,160),parent,CASE WHEN kind='node' THEN (SELECT count(*) FROM record_nodes rn JOIN records l ON l.id=rn.record_id WHERE rn.node=records.node AND l.kind='lesson') ELSE NULL END FROM records" +
                (if (where.isEmpty()) "" else " WHERE " + where.joinToString(" AND ")) +
                " ORDER BY CASE WHEN kind='node' THEN 0 ELSE 1 END,rowid LIMIT 31 OFFSET ?"
            args += offset.toString()
            readDb(snapshot.key).use { db ->
                db.rawQuery(sql, args.toTypedArray()).use { c ->
                    buildList { while (c.moveToNext()) add(LibraryRow(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5),c.getString(6),if(c.isNull(7)) null else c.getInt(7))) }
                }
            }
        }
    suspend fun examIds(snapshot: LibrarySnapshot, node: String, wireless: Boolean, limit: Int): List<String> = withContext(Dispatchers.IO) {
        val scope = if (wireless) " AND id LIKE 'wireless:question:%'" else if (node.isNotEmpty()) " AND node=?" else ""
        val args = if (!wireless && node.isNotEmpty()) arrayOf(node) else emptyArray<String>()
        readDb(snapshot.key).use { db ->
            db.rawQuery("SELECT id FROM records WHERE kind='question' AND status='verified'" + scope + " ORDER BY random() LIMIT " + limit.coerceIn(1,100),args).use { c ->
                buildList<String> { while(c.moveToNext()) add(c.getString(0)) }
            }
        }
    }

    suspend fun detail(snapshot: LibrarySnapshot, id: String): LibraryDetail? = withContext(Dispatchers.IO) {
        readDb(snapshot.key).use { db ->
            db.rawQuery("SELECT id,node,kind,title,status,substr(body,1,160),parent,body,data FROM records WHERE id=?", arrayOf(id)).use { c ->
                if (!c.moveToFirst()) null else {
                    val row = LibraryRow(c.getString(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5),c.getString(6))
                    LibraryDetail(row,c.getString(7),SyncJson.read(c.getString(8).byteInputStream(),MAX_LINE.toLong()))
                }
            }
        }
    }
    suspend fun exportAsset(snapshot: LibrarySnapshot, id: String, open: () -> OutputStream) = withContext(Dispatchers.IO) {
        val detail = requireNotNull(detail(snapshot,id))
        require(detail.row.kind in setOf("asset","lab_package"))
        val hash = detail.data.requiredText("sha256")
        require(hashPattern.matches(hash))
        val size = detail.data.integer("bytes").toLong()
        val ctx = currentCoroutineContext()
        // Check before opening the user's destination; do not write corrupt content.
        ZipFile(File(folder(snapshot.key),"source.zip")).use { zip ->
            val entry = requireNotNull(zip.getEntry("blobs/" + hash))
            val digest = MessageDigest.getInstance("SHA-256")
            val bounded = BoundedInput(zip.getInputStream(entry),ctx,size,"پیوست نامعتبر است.")
            DigestInputStream(bounded,digest).use { stream ->
                val buffer = ByteArray(64 * 1024)
                while (stream.read(buffer) != -1) ctx.ensureActive()
            }
            require(bounded.consumed == size && digest.hex() == hash)
            ctx.ensureActive()
            BoundedInput(zip.getInputStream(entry),ctx,size,"پیوست نامعتبر است.").use { input ->
                open().use { output -> input.copyTo(output,64*1024) }
            }
        }
    }

    private fun readLine(input: InputStream): ByteArray? {
        val bytes = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) { require(bytes.size() == 0); return null }
            if (b == 10) { require(bytes.size() > 0); return bytes.toByteArray() }
            require(bytes.size() < MAX_LINE)
            bytes.write(b)
        }
    }
}
internal fun validateQuestion(data: JsonObject) {
    val question = data.requiredText("question")
    val options = data.array("options")
    require(question.length <= 10000 && options.size() in 2..12)
    val texts = options.map { require(it.isJsonPrimitive && it.asJsonPrimitive.isString); it.asString }
    require(texts.all { it.isNotBlank() && it.length <= 10000 } && texts.distinct().size == texts.size)
    require(data.integer("correct_index") in texts.indices && data.requiredText("explanation").length <= 50000)
}
