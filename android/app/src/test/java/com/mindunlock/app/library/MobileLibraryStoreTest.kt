package com.mindunlock.app.library

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.mindunlock.app.RoadmapCatalog
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import com.mindunlock.app.data.local.NoteEntity
import com.mindunlock.app.data.local.UserDatabase
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class MobileLibraryStoreTest {
    @get:Rule val temp = TemporaryFolder()
    private val context get() = RuntimeEnvironment.getApplication()
    private val gson = Gson()
    private val attachment = "synthetic attachment; do not execute".toByteArray()

    private fun fixture(wrongHash: Boolean = false, extraPath: Boolean = false, brokenLink: Boolean = false, version: String = "0.22.69", shelf: Boolean = false): ByteArray {
        val catalog = RoadmapCatalog.load(context)
        val rows = mutableListOf<Map<String,Any>>()
        fun add(id: String,kind: String,title: String,node: String,status: String,body: String,data: Map<String,Any> = emptyMap(),parent: String = "") {
            rows += mapOf("id" to id,"node" to node,"kind" to kind,"title" to title,"status" to status,"body" to body,"data" to data,"parent" to parent)
        }
        catalog.forEach { n -> add("node:" + n.id,"node",n.title,n.id,"catalog",n.title,mapOf("depth" to n.depth),n.parentId.orEmpty()) }
        val node = catalog.first().id
        add("cmd:1","command","نمونه یک",node,"review_required","آزمایش",mapOf("platform" to "cmd"))
        add("cmd:2","command","نمونه دو",node,"review_required","آزمایش",mapOf("platform" to "linux"))
        add("cmd:3","command","نمونه قدیمی",node,"review_required","آزمایش")
        add("lesson:fixture","lesson","بررسی شبکه",node,"review_required","متن آزمایشی DNS")
        add("tip:fixture","tip","نکته",node,"reference","نکته آزمایشی",mapOf("lesson_id" to if (brokenLink) "missing" else "lesson:fixture"))
        val question = mapOf("question" to "کدام پاسخ آزمایشی است؟","options" to listOf("یک","دو"),"correct_index" to 0,"explanation" to "پاسخ آموزشی")
        add("question:fixture","question","سؤال",node,"review_required","",question)
        add("scenario:scenarios069:fixture","scenario","سناریو",node,"review_required","",mapOf("questions" to listOf(question)))
        add("card:fixture","reference","دستور",node,"reference","",mapOf("risk" to "read","commands" to listOf(mapOf("shell" to "test","text" to "synthetic command"))))
        if (shelf) {
            val cardData = mapOf("risk" to "read", "commands" to emptyList<String>(), "case" to mapOf("symptom" to "تمرین"))
            add("card:linked","reference","سناریو",node,"reference","",cardData)
            repeat(34) { i ->
                add("card:field$i","reference","تمرین شبکه $i",node,"reference","DNS $i",cardData)
            }
        }
        val digest = libraryHash(attachment)
        add("asset:fixture","asset","پیوست","","reference","",mapOf("name" to "fixture.txt","sha256" to digest,"bytes" to attachment.size))
        val bytes = rows.joinToString("\n",postfix="\n") { gson.toJson(it) }.toByteArray()
        val manifest = mapOf("format" to "mindunlock-mobile-library-v1","windows_version" to version,"catalog_sha256" to RoadmapCatalog.HASH,
            "records_bytes" to bytes.size,"records_sha256" to if(wrongHash) "0".repeat(64) else libraryHash(bytes),
            "record_count" to rows.size,"counts" to rows.groupingBy { it.getValue("kind") }.eachCount(),
            "blobs" to listOf(mapOf("sha256" to digest,"bytes" to attachment.size)))
        return ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                fun write(name: String,contents: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(contents); zip.closeEntry() }
                write("manifest.json",gson.toJson(manifest).toByteArray())
                write("records.jsonl",bytes)
                write("blobs/" + digest,attachment)
                if(extraPath) write("../unsafe.txt",attachment)
            }
        }.toByteArray()
    }
    @Test fun installationSearchExportAndRepeatedPackageAreBounded() = runBlocking {
        val store = MobileLibraryStore(context,File(temp.root,"library"))
        assertNull(store.current())
        val bytes = fixture()
        val first = store.install { bytes.inputStream() }
        assertEquals(5110,first.counts["node"])
        assertEquals(1,first.counts["lesson"])
        assertEquals(first,store.current())
        assertEquals(first,store.install { bytes.inputStream() })
        val found = store.page(first,"DNS","","lesson",0)
        assertEquals("lesson:fixture",found.single().id)
        assertEquals("review_required",store.detail(first,"question:fixture")?.row?.status)
        val node = RoadmapCatalog.load(context).first().id
        assertTrue(store.page(first,"",node,"tip",0).any { it.id=="tip:fixture" })
        val out = ByteArrayOutputStream()
        store.exportAsset(first,"asset:fixture") { out }
        assertArrayEquals(attachment,out.toByteArray())
    }
    @Test fun invalidPackageNeverChangesActiveGeneration() = runBlocking {
        val store = MobileLibraryStore(context,File(temp.root,"library"))
        val first = store.install { fixture().inputStream() }
        for (invalid in listOf(fixture(wrongHash=true),fixture(extraPath=true),fixture(brokenLink=true))) {
            assertTrue(runCatching { store.install { invalid.inputStream() } }.isFailure)
            assertEquals(first,store.current())
            assertEquals("lesson:fixture",store.page(first,"DNS","","lesson",0).single().id)
        }
        val second = store.install { fixture(version="0.22.70").inputStream() }
        assertEquals("0.22.70",second.version)
        assertEquals(second,store.current())
        assertNotNull(store.detail(first,"lesson:fixture"))
    }

    @Test fun downloadsAndPracticeAreNotReadingCompletions() {
        for (kind in listOf("node","question","scenario","asset","lab_package","flashcard","unknown"))
            assertFalse(kind, libraryCanMarkRead(kind))
        for (kind in listOf("lesson","case","tip","reference","command","diagram"))
            assertTrue(kind, libraryCanMarkRead(kind))
    }

    @Test fun personalSearchIsLiteralBoundedAndOrdered() = runBlocking {
        val db = UserDatabase.open(context, "library-personal.db")
        try {
            val dao = db.noteDao()
            for (i in 1..11) dao.upsert(NoteEntity(title="DNS $i", body="#شبكه %_ " + "x".repeat(300), updatedAt=i.toLong()))
            val page = dao.personalPage("#شبکه",0).first()
            assertEquals(6,page.size)
            assertEquals("DNS 11",page.first().title)
            assertEquals(220,page.first().preview.length)
            assertEquals(page.last().id,dao.personalPage("dns",5).first().first().id)
            assertEquals(1,dao.personalPage("%_",10).first().size)
            assertTrue(dao.personalPage("x%",0).first().isEmpty())
            assertTrue(dao.personalPage("  ",0).first().isEmpty())
        } finally { db.close(); context.deleteDatabase("library-personal.db") }
    }

    @Test fun readPageExcludesUnrelatedProgress() = runBlocking {
        val db = UserDatabase.open(context,"library-page.db")
        try {
            val dao = db.progressDao()
            dao.markRead("library:lesson:a","roadmap-1",10L)
            dao.markRead("lesson:a","roadmap-1",20L)
            val page = dao.observeReadPage(listOf("library:lesson:a","library:lesson:b")).first()
            assertEquals("library:lesson:a",page.single().itemUid)
            assertTrue(page.single().completed)
        } finally { db.close(); context.deleteDatabase("library-page.db") }
    }
    @Test fun commandFilterRespectsPlatformTextScopeAndLegacyRows() = runBlocking {
        val store = MobileLibraryStore(context,File(temp.root,"commands"))
        val snap = store.install { fixture().inputStream() }
        val node = RoadmapCatalog.load(context).first().id
        assertEquals(3,store.page(snap,"","","command",0).size)
        assertEquals("cmd:1",store.page(snap,"يك",node,"command",0,"cmd").single().id)
        assertEquals("cmd:2",store.page(snap,"","","command",0,"linux").single().id)
        assertTrue(store.page(snap,"یک","","command",0,"linux").isEmpty())
        assertTrue(store.page(snap,"","absent","command",0,"cmd").isEmpty())
        assertTrue(runCatching { store.page(snap,"","","command",0,"invalid") }.isFailure)
        assertTrue(runCatching { store.page(snap,"","","tip",0,"cmd") }.isFailure)
    }

    @Test fun recentScenariosMatchOnlyTheActiveWindowsBuild() = runBlocking {
        val store = MobileLibraryStore(context,File(temp.root,"recent"))
        val snap = store.install { fixture().inputStream() }
        assertEquals(1,store.scenarios(snap,"","","recent",0).size)
        val later = store.install { fixture(version="0.22.70").inputStream() }
        assertTrue(store.scenarios(later,"","","recent",0).isEmpty())
        assertEquals(1,store.scenarios(later,"","","practice",0).size)
    }

    @Test fun scenarioShelfLinksExercisesAndPagesDistinctCases() = runBlocking {
        val store = MobileLibraryStore(context,File(temp.root,"shelf"))
        val snap = store.install { fixture(shelf=true).inputStream() }
        val node = RoadmapCatalog.load(context).first().id
        val only = store.scenarios(snap,"",node,"practice",0).single()
        assertEquals("scenario:scenarios069:fixture",only.id)
        assertEquals("card:linked",store.scenarioReference(snap,only)?.row?.id)
        assertEquals(31,store.scenarios(snap,"شبكه DNS",node,"field",0).size)
        val rest = store.scenarios(snap,"",node,"all",30)
        assertEquals(5,rest.size)
        assertEquals("scenario:scenarios069:fixture",rest.last().id)
        assertTrue(store.scenarios(snap,"%_",node,"all",0).isEmpty())
        assertTrue(store.scenarios(snap,"","absent","all",0).isEmpty())
        assertTrue(runCatching { store.scenarios(snap,"","","bad",0) }.isFailure)
        assertTrue(runCatching { store.scenarios(snap,"","","all",-1) }.isFailure)
        val db = UserDatabase.open(context,"scenario-bookmarks.db")
        try {
            val dao = db.bookmarkDao()
            dao.addIfAbsent(com.mindunlock.app.data.local.BookmarkEntity("library:scenario:scenarios069:fixture","roadmap-$node",1L))
            dao.addIfAbsent(com.mindunlock.app.data.local.BookmarkEntity("library:card:field1","roadmap-wrong",2L))
            assertEquals(only.id,store.scenarios(snap,"","","marked",0,dao).single().id)
            dao.delete("library:scenario:scenarios069:fixture")
            assertTrue(store.scenarios(snap,"","","marked",0,dao).isEmpty())
        } finally { db.close() }
    }
}
