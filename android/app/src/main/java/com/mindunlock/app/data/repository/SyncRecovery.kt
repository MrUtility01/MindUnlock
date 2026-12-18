package com.mindunlock.app.data.repository

import androidx.room.withTransaction
import com.mindunlock.app.RoadmapCatalog
import com.mindunlock.app.data.local.AppDatabase
import com.mindunlock.app.data.local.MediaCacheEntity
import com.mindunlock.app.data.local.PendingChapter
import com.mindunlock.app.data.local.ReaderMedia
import com.mindunlock.app.data.local.StagedObject
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class SavedSelection(val chapters: List<ManifestChapter>, val images: Boolean)

/** Called by the single sync writer. Recovery never walks the media directory. */
internal class SyncRecovery(private val db: AppDatabase, private val root: File) {
    private val dao = db.syncJournal()

    companion object {
        private val hashFormat = Regex("[0-9a-f]{64}")
        private val nonceFormat = Regex("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")

        fun origin(base: String, username: String): String {
            val identity = "${RoadmapCatalog.HASH}\n$base\n$username".toByteArray(Charsets.UTF_8)
            return MessageDigest.getInstance("SHA-256").digest(identity).joinToString("") { "%02x".format(it) }
        }

        fun part(parent: File, nonce: String): File {
            require(nonceFormat.matches(nonce)) { "شناسهٔ فایل موقت معتبر نیست." }
            return File(parent, "sync-v3-$nonce.part")
        }
    }

    suspend fun begin(origin: String, chapters: List<ManifestChapter>, images: Boolean) {
        require(chapters.size in 1..RoadmapCatalog.COUNT && hashFormat.matches(origin))
        db.withTransaction {
            check(dao.count() == 0) { "ابتدا دریافت نیمه‌تمام را ادامه دهید یا از صف کنار بگذارید." }
            for (start in chapters.indices step 40) {
                val rows = chapters.subList(start, minOf(start + 40, chapters.size)).map {
                    PendingChapter(it.id, it.contentHash, it.itemCount, origin, images)
                }
                dao.enqueue(rows)
            }
        }
    }

    suspend fun restore(origin: String, manifest: List<ManifestChapter>): SavedSelection {
        val byId = manifest.associateBy { it.id }
        val selected = hashSetOf<String>()
        var images: Boolean? = null
        var cursor = ""
        val count = dao.count()
        require(count in 1..RoadmapCatalog.COUNT) { "صف دریافت نیمه‌تمامی پیدا نشد." }
        do {
            val page = dao.pendingPage(cursor)
            for (row in page) {
                require(row.origin == origin) { "برای ادامه، به همان سرور با همان حساب وصل شوید." }
                val match = byId[row.chapterId]
                require(match != null && match.contentHash == row.revision && match.itemCount == row.itemCount) {
                    "فصل‌های در انتظار تغییر کرده‌اند. برای انتخاب دوباره، صف قبلی را کنار بگذارید."
                }
                require(images == null || images == row.images) { "تنظیم تصویرهای صف سازگار نیست." }
                images = row.images
                selected.add(row.chapterId)
                cursor = row.chapterId
            }
        } while (page.size == 40)
        val result = manifest.filter { it.id in selected }
        check(result.size == count)
        return SavedSelection(result, checkNotNull(images))
    }

    /** Persist the receipt before creating even a partial object. Existing files are never claimed. */
    suspend fun reserve(entry: MediaCacheEntity): StagedObject {
        require(hashFormat.matches(entry.sha256) && entry.size in 1..40L * 1024 * 1024)
        val file = ReaderMedia.objectFile(root, entry.sha256)
        val parent = requireNotNull(file.parentFile)
        require(file.absolutePath == entry.localPath && safeParent(parent))
        require(Files.notExists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            "یک فایل قبلی با همین نام وجود دارد و اعتبار آن تأیید نشد. فایل حفظ شد."
        }
        val row = StagedObject(entry.sha256, entry.size, UUID.randomUUID().toString())
        require(Files.notExists(part(parent, row.nonce).toPath(), LinkOption.NOFOLLOW_LINKS))
        dao.reserve(row)
        return row
    }

    private fun safeParent(dir: File): Boolean =
        !Files.isSymbolicLink(root.toPath()) && !Files.isSymbolicLink(dir.toPath()) &&
            root.absoluteFile == root.canonicalFile && dir.absoluteFile == dir.canonicalFile

    /** A crash between unlink and receipt removal is harmless on the next pass. */
    suspend fun recover() {
        while (true) {
            val page = dao.stagedPage()
            if (page.isEmpty()) return
            for (row in page) {
                currentCoroutineContext().ensureActive()
                require(hashFormat.matches(row.sha256) && row.size in 1..40L * 1024 * 1024)
                val target = ReaderMedia.objectFile(root, row.sha256)
                val parent = requireNotNull(target.parentFile)
                val temp = part(parent, row.nonce)
                if (safeParent(parent)) {
                    if (Files.isRegularFile(temp.toPath(), LinkOption.NOFOLLOW_LINKS) && temp.length() <= row.size) {
                        Files.deleteIfExists(temp.toPath())
                    }
                    val entry = MediaCacheEntity("recovery.png", target.absolutePath, row.sha256, row.size)
                    if (Files.isRegularFile(target.toPath(), LinkOption.NOFOLLOW_LINKS) &&
                        !dao.referenced(target.absolutePath) && ReaderMedia.verifiedFile(root, entry) != null) {
                        db.withTransaction {
                            if (safeParent(parent) && !dao.referenced(target.absolutePath) &&
                                Files.isRegularFile(target.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                                Files.deleteIfExists(target.toPath())
                            }
                        }
                    }
                }
                dao.release(row.sha256)
            }
        }
    }
}
