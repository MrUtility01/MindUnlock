package com.mindunlock.app.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.mindunlock.app.DownloadAuditLog
import com.mindunlock.app.RoadmapCatalog
import com.mindunlock.app.data.local.AppDatabase
import com.mindunlock.app.data.local.ChapterEntity
import com.mindunlock.app.data.local.ContentItemEntity
import com.mindunlock.app.data.local.MediaCacheEntity
import com.mindunlock.app.data.local.ReaderMedia
import com.mindunlock.app.data.local.ServerConfigEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Response
import java.io.IOException
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Read-only Windows-to-Android content synchronizer. Learner progress remains local. */
data class ManifestChapter(
    val id: String,
    val title: String,
    val orderIndex: Int,
    val groupName: String?,
    val description: String?,
    val itemCount: Int,
    val contentHash: String
)

internal class SessionCookieJar : CookieJar {
    private fun origin(url: okhttp3.HttpUrl) = "${url.scheme}://${url.host}:${url.port}"
    private val byHost = ConcurrentHashMap<String, List<Cookie>>()
    @Synchronized override fun saveFromResponse(url: okhttp3.HttpUrl, cookies: List<Cookie>) {
        val now = System.currentTimeMillis()
        val merged = byHost[origin(url)].orEmpty().filter { it.expiresAt > now }.toMutableList()
        cookies.forEach { incoming ->
            merged.removeAll { it.name == incoming.name && it.domain == incoming.domain && it.path == incoming.path }
            if (incoming.expiresAt > now) merged += incoming
        }
        if (merged.isEmpty()) byHost.remove(origin(url)) else byHost[origin(url)] = merged
    }
    override fun loadForRequest(url: okhttp3.HttpUrl): List<Cookie> =
        byHost[origin(url)].orEmpty().filter { it.matches(url) && it.expiresAt > System.currentTimeMillis() }
}

private class SessionExpired : IllegalStateException("نشست ویندوز معتبر نیست. دوباره وارد شوید و فهرست را بگیرید.")

private data class Preview(val base: String, val username: String, val catalog: Map<String, Int>)

class SyncRepository internal constructor(
    context: Context,
    val database: AppDatabase = AppDatabase.getInstance(context.applicationContext),
    clientOverride: OkHttpClient? = null,
    private val progressDispatcher: CoroutineDispatcher = Dispatchers.Main
) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("mindunlock_connection", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val recovery by lazy { SyncRecovery(database, File(appContext.filesDir, "media")) }
    val pendingSelection by lazy { database.syncJournal().observeSummary() }
    private var preview: Preview? = null
    private val cookieJar = SessionCookieJar()
    private val client = clientOverride ?: OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .proxy(java.net.Proxy.NO_PROXY)
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            if (!request.url.isHttps) {
                val peer = chain.connection()?.socket()?.inetAddress?.hostAddress.orEmpty()
                if (!SyncEndpointPolicy.privateV4(peer)) {
                    throw java.io.IOException("ارسال HTTP خارج از شبکهٔ محلی مجاز نیست.")
                }
            }
            chain.proceed(request)
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        // Do not allow an HTTPS session to be silently downgraded by a redirect.
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    fun savedHost(): String {
        val host = prefs.getString("host", "") ?: ""
        return if (host.isNotBlank() && prefs.getBoolean("https", false)) "https://$host" else if (host.isBlank() || !prefs.contains("https")) host else "http://$host"
    }
    suspend fun downloadLibrary(host: String, port: Int, username: String, password: String): Int = withContext(Dispatchers.IO) {
        lock.withLock {
            val base = SyncEndpointPolicy.baseUrl(host, port)
            ensureAuthenticated(base,username,password,request("$base/api/auth/status"))
            val store = com.mindunlock.app.library.MobileLibraryStore(appContext)
            val call = client.newCall(Request.Builder().url("$base/api/sync/mobile-library").build())
            val file = File.createTempFile("mu-transfer-", ".zip", appContext.cacheDir)
            try {
                call.readCancellable { response ->
                    check(response.code != 404) { "برای دریافت کل بانک، ویندوز را به ۰٫۲۲٫۹۵ ارتقا بده." }
                    checkStatus(response)
                    val body = checkNotNull(response.body)
                    require(body.contentLength() in 1L..67108864L)
                    body.byteStream().use { input ->
                        file.outputStream().use { output ->
                            val buf = ByteArray(65536)
                            var total = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                total += n
                                require(total <= body.contentLength())
                                output.write(buf,0,n)
                            }
                            require(total == body.contentLength())
                        }
                    }
                }
                val installed = store.install { file.inputStream() }
                prefs.edit().putString("host", SyncEndpointPolicy.cleanHost(host)).putBoolean("https",base.startsWith("https://")).putInt("port",port).apply()
                installed.counts.values.sum()
            } finally { file.delete() }
        }
    }

    fun savedPort(): Int = prefs.getInt("port", 82)

    suspend fun diagnoseConnection(
        host: String, port: Int, username: String, password: String
    ): ConnectionDiagnostics = withContext(Dispatchers.IO) {
        lock.withLock {
            var tcp = false
            var http = false
            var authenticated = false
            try {
                val base = SyncEndpointPolicy.baseUrl(host, port)
                Socket().use { it.connect(InetSocketAddress(SyncEndpointPolicy.cleanHost(host), port), 3500) }
                tcp = true
                val status = request("$base/api/auth/status")
                http = true
                ensureAuthenticated(base, username, password, status)
                authenticated = true
                readManifest(base, readCatalog(base))
                ConnectionDiagnostics(true, true, true, true, "ورود و تطبیق فهرست با دانشنامه موفق بود.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (e: Exception) {
                ConnectionDiagnostics(tcp, http, authenticated, false, when {
                    e is javax.net.ssl.SSLException -> "خطای TLS. برای سرور عادی ویندوز در شبکه خصوصی، گزینه HTTP محلی را انتخاب کنید. برای HTTPS گواهی و نام میزبان را بررسی کنید."
                    e is java.net.SocketTimeoutException -> "زمان پاسخ تمام شد. پورت و وضعیت سرور را بررسی کنید."
                    e is IOException -> "پاسخ سرویس معتبر نبود. پورت و نوع اتصال HTTP یا HTTPS را بررسی کنید."
                    else -> e.message ?: "بررسی اتصال ناموفق بود."
                })
            }
        }
    }

    private suspend fun readCatalog(base: String): Map<String, Int> {
        val local = RoadmapCatalog.load(appContext)
        return RoadmapCatalog.requireMatches(local, request("$base/api/sync/roadmap/catalog"))
    }

    private suspend fun readManifest(
        base: String, catalog: Map<String, Int>, mediaPaths: Set<String> = emptySet()
    ) = WindowsSyncV2.manifest(request("$base/api/sync/manifest?roadmap_only=true", mediaPaths = mediaPaths), catalog)

    suspend fun fetchManifest(
        host: String, port: Int, username: String, password: String
    ): List<ManifestChapter> = withContext(Dispatchers.IO) {
        lock.withLock {
            preview = null
            val base = SyncEndpointPolicy.baseUrl(host, port)
            val account = ensureAuthenticated(base, username, password, request("$base/api/auth/status"))
            val catalog = readCatalog(base)
            val result = readManifest(base, catalog)
            val clean = SyncEndpointPolicy.cleanHost(host)
            database.serverConfigDao().upsert(
                ServerConfigEntity(host = clean, port = port, lastConnectedAt = System.currentTimeMillis())
            )
            prefs.edit().putString("host", clean).putBoolean("https", base.startsWith("https://"))
                .putInt("port", port).apply()
            preview = Preview(base, account, catalog)
            result.chapters
        }
    }

    private fun authenticatedAs(status: JsonObject): String? {
        check(status.flag("configured")) { "ابتدا رمز برنامهٔ ویندوز را روی رایانه تنظیم کنید." }
        return if (status.flag("authenticated")) status.requiredText("username") else null
    }

    private suspend fun ensureAuthenticated(
        base: String, username: String, password: String, status: JsonObject
    ): String {
        val name = username.trim()
        val current = authenticatedAs(status)
        if (current != null && current.equals(name, ignoreCase = true)) return current
        if (name.isBlank() || password.isBlank()) throw SessionExpired()
        val payload = JsonObject().apply {
            addProperty("username", name)
            addProperty("password", password)
        }.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val result = request("$base/api/auth/login", payload)
        if (!result.flag("ok") || !result.requiredText("username").equals(name, ignoreCase = true)) throw SessionExpired()
        val confirmed = authenticatedAs(request("$base/api/auth/status"))
        if (confirmed == null || !confirmed.equals(name, ignoreCase = true)) throw SessionExpired()
        return confirmed
    }

    suspend fun recoverInterruptedObjects() = withContext(Dispatchers.IO) {
        lock.withLock { recovery.recover() }
    }

    suspend fun forgetSelection() = withContext(Dispatchers.IO) {
        lock.withLock { database.syncJournal().forget() }
    }

    private suspend fun activeSession(host: String, port: Int): Preview {
        val base = SyncEndpointPolicy.baseUrl(host, port)
        val session = preview?.takeIf { it.base == base } ?: throw SessionExpired()
        if (authenticatedAs(request("$base/api/auth/status")) != session.username) throw SessionExpired()
        return session
    }

    suspend fun resumeSelected(
        host: String, port: Int, manifest: List<ManifestChapter>,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }
    ): SyncResult = withContext(Dispatchers.IO) {
        lock.withLock {
            val session = activeSession(host, port)
            val selection = recovery.restore(SyncRecovery.origin(session.base, session.username), manifest)
            recovery.recover()
            transfer(session, selection.chapters, selection.images, onProgress)
        }
    }

    suspend fun syncSelected(
        host: String,
        port: Int,
        selected: List<ManifestChapter>,
        allMedia: Boolean = false,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }
    ): SyncResult = withContext(Dispatchers.IO) {
        lock.withLock {
            val session = activeSession(host, port)
            require(selected.isNotEmpty() && selected.size <= session.catalog.size &&
                selected.distinctBy { it.id }.size == selected.size &&
                selected.all { session.catalog[it.id] == it.itemCount }) { "انتخاب فصل‌ها معتبر نیست." }
            recovery.recover()
            recovery.begin(SyncRecovery.origin(session.base, session.username), selected, allMedia)
            transfer(session, selected, allMedia, onProgress)
        }
    }

    private suspend fun transfer(
        session: Preview, selected: List<ManifestChapter>, images: Boolean,
        onProgress: (Int, Int, String) -> Unit
    ): SyncResult {
        var downloaded = 0
        var skipped = 0
        val failures = mutableListOf<String>()
        val batch = mutableListOf<Pair<ManifestChapter, DownloadedChapter>>()
        var batchChars = 0
        val unchanged = mutableListOf<ManifestChapter>()

        suspend fun attempt(chapter: ManifestChapter, action: suspend () -> Unit) {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (expired: SessionExpired) {
                throw expired
            } catch (unavailable: IOException) {
                // A disconnected computer must not cause thousands of sequential timeouts.
                throw IOException("ارتباط یا ذخیره‌سازی متوقف شد. می‌توانید دریافت را ادامه دهید.", unavailable)
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (images) recovery.recover()
                val reason = if (e is IllegalArgumentException) e.message else null
                failures += "${chapter.title.take(100)} — ${reason ?: "دریافت یا ذخیرهٔ فصل ناموفق بود."}"
            }
        }

        suspend fun commitBatch() {
            if (batch.isEmpty() && unchanged.isEmpty()) return
            // Recheck the revision after reading, before any Room change. Amortize the
            // full Windows manifest over a small batch, never queue a whole library.
            val references = if (images) batch.associate { (chapter, data) ->
                chapter.id to imageReferences(data.items)
            } else emptyMap()
            val fresh = readManifest(session.base, session.catalog, references.values.flatten().toSet())
            val byId = fresh.chapters.associateBy { it.id }
            require(unchanged.all { byId[it.id] == it } && batch.all { (expected, _) -> byId[expected.id] == expected }) {
                "نسخهٔ فصل در ویندوز تغییر کرد. فهرست را دوباره دریافت کنید."
            }
            for (page in unchanged.chunked(40)) {
                database.withTransaction {
                    for (chapter in page) {
                        check(database.chapterDao().isCurrent(chapter.id, chapter.contentHash, chapter.itemCount)) {
                            "محتوای محلی تغییر کرده است. دریافت را دوباره ادامه دهید."
                        }
                        check(database.syncJournal().finish(chapter.id, chapter.contentHash) == 1)
                    }
                }
                skipped += page.size
            }
            unchanged.clear()
            for ((expected, data) in batch) {
                currentCoroutineContext().ensureActive()
                attempt(expected) {
                    val staged = if (images) downloadReferencedMedia(session.base, references.getValue(expected.id), fresh.media) else emptyList()
                    currentCoroutineContext().ensureActive()
                    database.activateDownloadedChapter(data.chapter, data.items, staged, fromQueue = true)
                    downloaded++
                }
            }
            batch.clear()
            batchChars = 0
        }

        selected.forEachIndexed { index, chapter ->
            currentCoroutineContext().ensureActive()
            withContext(progressDispatcher) { onProgress(index + 1, selected.size, chapter.title) }
            if (!images && database.chapterDao().isCurrent(chapter.id, chapter.contentHash, chapter.itemCount)) {
                unchanged += chapter
            } else {
                attempt(chapter) {
                    val response = request("${session.base}/api/sync/chapter/${encodePathSegment(chapter.id)}")
                    val data = WindowsSyncV2.chapter(chapter, response)
                    batch += chapter to data
                    batchChars += data.items.sumOf { it.rawJson.orEmpty().length } + data.chapter.rawJson.orEmpty().length
                }
                if (batch.size >= 32 || batchChars >= 512 * 1024) commitBatch()
            }
        }
        commitBatch()
        return SyncResult(downloaded, skipped, failures)
    }

    private suspend fun imageReferences(items: List<ContentItemEntity>): Set<String> {
        val references = linkedSetOf<String>()
        for (item in items) {
            currentCoroutineContext().ensureActive()
            references.addAll(ReaderMedia.references(item).take(ReaderMedia.MAX_IMAGES))
            require(references.size <= SyncImages.MAX_REFS) { "تعداد تصاویر فصل بیش از حد مجاز است." }
        }
        return references
    }

    private suspend fun downloadReferencedMedia(
        base: String, references: Set<String>, files: JsonArray
    ): List<MediaCacheEntity> {
        val root = File(appContext.filesDir, "media")
        val planned = SyncImages.plan(root, references, files)
        for (image in planned) {
            currentCoroutineContext().ensureActive()
            if (ReaderMedia.verifiedFile(root, image) != null) continue
            val safePath = image.relativePath.split('/').joinToString("/") { encodePathSegment(it) }
            val request = Request.Builder().url("$base/media/$safePath").get().build()
            client.newCall(request).readCancellable { response ->
                checkStatus(response)
                val body = checkNotNull(response.body)
                require(body.contentLength() == -1L || body.contentLength() == image.size) { "اندازهٔ تصویر هم‌خوانی ندارد." }
                val receipt = recovery.reserve(image)
                body.byteStream().use { SyncImages.stage(root, image, it, receipt) }
            }
        }
        return planned
    }

    private fun checkStatus(response: Response) {
        if (response.code == 401 || response.code == 403) throw SessionExpired()
        check(response.code == 200) { "درخواست به ویندوز ناموفق بود (HTTP ${response.code})." }
    }

    private suspend fun request(
        url: String, body: okhttp3.RequestBody? = null, mediaPaths: Set<String>? = null
    ): JsonObject {
        val target = when {
            "/api/auth/" in url -> "auth"
            "/api/sync/chapter/" in url -> "chapter"
            else -> "catalog"
        }
        try {
            val builder = Request.Builder().url(url).header("Accept", "application/json")
            if (body != null) builder.post(body)
            return client.newCall(builder.build()).readCancellable { response ->
                checkStatus(response)
                val source = checkNotNull(response.body)
                val limit = when {
                    target == "auth" -> 64L * 1024
                    mediaPaths != null -> SyncJson.MAX_MANIFEST_BYTES
                    else -> SyncJson.MAX_BYTES
                }
                require(source.contentLength() <= limit) { "پاسخ ویندوز بیش از حد بزرگ است." }
                SyncJson.read(source.byteStream(), limit, mediaPaths)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            DownloadAuditLog.record(appContext, "SYNC_HTTP", "failure target=$target reason=${error.javaClass.simpleName}")
            if (error is IOException) throw IOException("ارتباط قطع شد یا پاسخ ویندوز معتبر نبود.", error)
            throw error
        }
    }

    private fun encodePathSegment(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}

data class SyncResult(val downloaded: Int, val skipped: Int, val failures: List<String>)

data class ConnectionDiagnostics(
    val tcpReachable: Boolean, val httpReachable: Boolean, val authenticated: Boolean,
    val manifestAvailable: Boolean, val message: String
)


internal suspend fun AppDatabase.activateDownloadedChapter(
    chapter: ChapterEntity, items: List<ContentItemEntity>, images: List<MediaCacheEntity>,
    fromQueue: Boolean = false
) {
    require(items.size == chapter.itemCount && items.all { it.chapterId == chapter.id && it.sourceStatus == "verified" })
    val ids = items.map { it.uid }
    require(ids.all { it.isNotBlank() } && ids.toSet().size == ids.size)
    require(images.size <= SyncImages.MAX_REFS && images.distinctBy { it.relativePath }.size == images.size)
    withTransaction {
        require(contentItemDao().firstCollision(ids,setOf(chapter.id)) == null) {
            "شناسهٔ یک مطلب در فصل دیگری ثبت شده است."
        }
        chapterDao().upsert(chapter)
        contentItemDao().deleteForChapter(chapter.id)
        if (items.isNotEmpty()) contentItemDao().upsertAll(items)
        images.forEach { mediaCacheDao().upsert(it) }
        if (fromQueue) {
            images.map { it.sha256 }.toSet().forEach { syncJournal().release(it) }
            check(syncJournal().finish(chapter.id, requireNotNull(chapter.contentHash)) == 1)
        }
        currentCoroutineContext().ensureActive()
    }
}
