package com.mindunlock.app.data.repository

import com.google.gson.JsonArray
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mindunlock.app.RoadmapCatalog
import com.mindunlock.app.RoadmapNode
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import okhttp3.*
import okio.*
import org.junit.Assert.*
import org.junit.Test

internal fun windowsFixture(): JsonObject =
    JsonParser.parseString(File("src/test/resources/windows-v2.json").readText()).asJsonObject

internal fun syntheticCatalog(nodes: List<RoadmapNode>, counts: Map<String, Int>) = JsonObject().apply {
    addProperty("format", "mindunlock-roadmap-catalog-v1")
    addProperty("topic_id", RoadmapCatalog.TOPIC)
    addProperty("catalog_sha256", RoadmapCatalog.HASH)
    add("nodes", JsonArray().apply {
        for (node in nodes) add(JsonObject().apply {
            addProperty("id", node.id)
            addProperty("parent_id", node.parentId)
            addProperty("title", node.title)
            addProperty("depth", node.depth)
            addProperty("line", node.line)
            addProperty("chapter_id", node.chapterId)
            addProperty("item_count", counts[node.chapterId] ?: 0)
        })
    })
}

class WindowsSyncV2Test {
    private val fixture = windowsFixture()
    private val root = fixture.getAsJsonObject("manifest")
    private val chapter = fixture.getAsJsonObject("response")
    private val counts = mapOf(chapter.getAsJsonObject("chapter").requiredText("id") to 2)
    private fun manifest() = WindowsSyncV2.manifest(root, counts).chapters.single()

    @Test fun exactCatalogRejectsReorderMissingParentFractionAndWrongDigest() {
        val local = RoadmapCatalog.parse(File("src/main/assets/mindunlock-roadmap.txt").readText())
        val remote = syntheticCatalog(local, counts)
        assertEquals(counts, RoadmapCatalog.requireMatches(local, remote))
        val rows = remote.array("nodes")
        val first = rows[0].asJsonObject
        rows.set(0, rows[1])
        assertThrows(IllegalArgumentException::class.java) { RoadmapCatalog.requireMatches(local, remote) }
        rows.set(0, first)
        first.remove("parent_id")
        assertThrows(IllegalArgumentException::class.java) { RoadmapCatalog.requireMatches(local, remote) }
        first.add("parent_id", JsonNull.INSTANCE)
        first.addProperty("depth", 0.5)
        assertThrows(IllegalArgumentException::class.java) { RoadmapCatalog.requireMatches(local, remote) }
        first.addProperty("depth", 0)
        remote.addProperty("catalog_sha256", "0".repeat(64))
        assertThrows(IllegalArgumentException::class.java) { RoadmapCatalog.requireMatches(local, remote) }
    }

    @Test fun typedEnvelopeAndNoDuplicatesOrUnknownChapters() {
        for (key in listOf("ok", "format", "media_files", "chapters")) {
            val invalid = root.deepCopy().apply { addProperty(key, "true") }
            assertThrows(IllegalArgumentException::class.java) { WindowsSyncV2.manifest(invalid, counts) }
        }
        for (key in listOf("topic_id", "title", "id", "item_count", "order_num", "content_hash")) {
            val invalid = root.deepCopy()
            invalid.array("chapters")[0].asJsonObject.addProperty(key, if (key == "item_count") "2" else "")
            assertThrows(IllegalArgumentException::class.java) { WindowsSyncV2.manifest(invalid, counts) }
        }
        root.array("chapters").apply { add(get(0)) }
        assertThrows(IllegalArgumentException::class.java) { WindowsSyncV2.manifest(root, counts + ("other" to 2)) }
    }

    @Test fun sameWireItemsCanHaveDifferentServerRevisionsAndPreserveDisplayOrder() {
        val expected = manifest()
        val alternate = expected.copy(contentHash = fixture.requiredText("alternate_hash"))
        assertNotEquals(expected.contentHash, alternate.contentHash)
        val data = WindowsSyncV2.chapter(expected, chapter)
        assertEquals(listOf("b", "a"), data.items.map { it.uid })
        assertEquals(data.items, WindowsSyncV2.chapter(alternate, chapter).items)
        chapter.addProperty("content_hash", alternate.contentHash)
        assertThrows(IllegalArgumentException::class.java) { WindowsSyncV2.chapter(expected, chapter) }
    }

    @Test fun unverifiedForeignOrDuplicateItemsCannotReplaceLocalData() {
        val expected = manifest()
        for (key in listOf("ok", "format", "items", "chapter")) {
            val bad = chapter.deepCopy().apply { addProperty(key, "true") }
            assertThrows(IllegalArgumentException::class.java) { WindowsSyncV2.chapter(expected, bad) }
        }
        for ((key, value) in listOf("chapter_id" to "other", "source_status" to "review_required",
            "source_uid" to "a", "source_uid" to " ", "title" to "", "kind" to "")) {
            val bad = chapter.deepCopy()
            bad.array("items")[0].asJsonObject.addProperty(key, value)
            assertThrows(IllegalArgumentException::class.java) { WindowsSyncV2.chapter(expected, bad) }
        }
        chapter.array("items")[0].asJsonObject.remove("source_status")
        assertThrows(IllegalArgumentException::class.java) { WindowsSyncV2.chapter(expected, chapter) }
    }

    @Test fun boundedStrictJsonRejectsTrailingDuplicateInvalidUtf8DeepAndTruncatedInput() = runBlocking {
        val good = """{"name":"نمونه"}""".toByteArray()
        assertEquals("نمونه", SyncJson.read(good.inputStream(), good.size.toLong()).requiredText("name"))
        assertTrue(runCatching { SyncJson.read(good.inputStream(), good.size - 1L) }.isFailure)
        for (invalid in listOf("""{"a":0,"a":1}""", """{"x":{"a":1,"\u0061":2}}""",
            "[]", "{x:1}", "{}{}", """{"k":NaN}""", "{", "{\"a\":" + "[".repeat(34) + "]".repeat(34) + "}")) {
            assertTrue(runCatching { SyncJson.read(invalid.byteInputStream()) }.isFailure)
        }
        good[10] = 0xff.toByte()
        assertTrue(runCatching { SyncJson.read(good.inputStream()) }.isFailure)
    }

    @Test fun cancellationInterruptsBlockedReadAndClosesBodyForJsonAndImage() = runBlocking {
        for (json in listOf(true, false)) {
            val blocked = CountDownLatch(1)
            val closed = AtomicBoolean(false)
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                val source = object : Source {
                    var first = true
                    override fun read(sink: Buffer, byteCount: Long): Long {
                        if (first) { first = false; sink.writeUtf8("{"); return 1L }
                        blocked.countDown()
                        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
                        while (!chain.call().isCanceled() && System.nanoTime() < until) Thread.sleep(5)
                        throw IOException("synthetic read")
                    }
                    override fun timeout() = Timeout.NONE
                    override fun close() { closed.set(true) }
                }.buffer()
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(object : ResponseBody() {
                        override fun contentType(): MediaType? = null
                        override fun contentLength() = -1L
                        override fun source(): BufferedSource = source
                    }).build()
            }.build()
            val call = client.newCall(Request.Builder().url("https://example.invalid").build())
            val task = launch(Dispatchers.IO) {
                call.readCancellable { response ->
                    val input = response.body!!.byteStream()
                    if (json) SyncJson.read(input) else while (input.read() >= 0) currentCoroutineContext().ensureActive()
                    Unit
                }
            }
            assertTrue(blocked.await(5, TimeUnit.SECONDS))
            withTimeout(3000) { task.cancelAndJoin() }
            assertTrue(call.isCanceled())
            assertTrue(closed.get())
        }
    }

    @Test fun streamsOneHundredThousandMediaRowsAndRetainsOnlyRequestedPaths() = runBlocking {
        val temp = File.createTempFile("windows-media-", ".json")
        val hash = "3".repeat(64)
        try {
            temp.bufferedWriter().use { out ->
                out.write("""{"media_files":[""")
                repeat(100_000) { i ->
                    if (i > 0) out.write(",")
                    out.write("""{"path":"img/$i.png","size":69,"sha256":"$hash","url":"/media/img/$i.png"}""")
                }
                out.write("""],"ok":true}""")
            }
            assertTrue(temp.length() > SyncJson.MAX_BYTES)
            val requested = setOf("img/1.png", "img/99999.png")
            val result = SyncJson.read(temp.inputStream(), SyncJson.MAX_MANIFEST_BYTES, requested)
            assertTrue(result.flag("ok"))
            val files = result.array("media_files")
            assertEquals(2, files.size())
            assertEquals(requested, files.map { it.asJsonObject.requiredText("path") }.toSet())
            assertTrue(files.none { it.asJsonObject.has("url") })
            assertEquals(2, SyncImages.plan(temp.parentFile!!, requested, files).size)
        } finally { temp.delete() }
    }

    @Test fun filteringNeverHidesDuplicateKeysOrOversizedMediaRows() = runBlocking {
        val valid = root.array("media_files")[0]
        for (row in listOf("""{"path":"a","path":"b"}""", """{"path":"${"a".repeat(80_000)}"}""",
            "null", "$valid,$valid")) {
            val text = """{"media_files":[$row]}"""
            assertTrue(runCatching { SyncJson.read(text.byteInputStream(), SyncJson.MAX_MANIFEST_BYTES, setOf("a.png")) }.isFailure)
        }
        val onlyText = SyncJson.read(root.toString().byteInputStream(), SyncJson.MAX_MANIFEST_BYTES, emptySet())
        assertEquals(0, onlyText.array("media_files").size())
        assertEquals(1, WindowsSyncV2.manifest(onlyText, counts).chapters.size)
    }
}
