package com.mindunlock.app.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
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
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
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
    val contentHash: String?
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

class SyncRepository(context: Context) {
    private val appContext = context.applicationContext
    val database: AppDatabase = AppDatabase.getInstance(appContext)
    private val prefs = appContext.getSharedPreferences("mindunlock_connection", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val cookieJar = SessionCookieJar()
    private val client = OkHttpClient.Builder()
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
        return if (host.isNotBlank() && prefs.getBoolean("https", false)) "https://$host" else host
    }
    fun savedPort(): Int = prefs.getInt("port", 82)

    /** Runs explicit network, HTTP service, authentication and manifest checks. */
    suspend fun diagnoseConnection(
        host: String, port: Int, username: String, password: String
    ): ConnectionDiagnostics = withContext(Dispatchers.IO) {
        val base = try { baseUrl(host, port) } catch (e: IllegalArgumentException) {
            return@withContext ConnectionDiagnostics(false,false,false,false,e.message ?: "نشانی نامعتبر است.")
        }
        val clean = cleanHost(host)
        if (clean.isBlank()) return@withContext ConnectionDiagnostics(false, false, false, false, "آدرس IP یا نام میزبان وارد نشده است.")
        if (port !in 1..65535) return@withContext ConnectionDiagnostics(false, false, false, false, "شماره پورت معتبر نیست؛ بازه مجاز ۱ تا ۶۵۵۳۵ است.")
        val tcp = try {
            Socket().use { socket -> socket.connect(InetSocketAddress(clean, port), 3500) }
            true
        } catch (_: Exception) { false }
        if (!tcp) return@withContext ConnectionDiagnostics(false, false, false, false, "اتصال TCP برقرار نشد. IP، پورت، روشن بودن برنامه ویندوز، شبکه مشترک و Firewall را بررسی کن.")
        val http = try {
            val req = Request.Builder().url("$base/api/auth/status").get().build()
            client.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Exception) { false }
        if (!http) return@withContext ConnectionDiagnostics(true, false, false, false, "پورت باز است اما پاسخ HTTP معتبر از API دریافت نشد؛ احتمالاً سرویس وب روی این پورت اجرا نیست یا مسیر شبکه/پروکسی مشکل دارد.")
        val auth = try {
            ensureAuthenticated(base,username,password)
            true
        } catch (e: Exception) {
            return@withContext ConnectionDiagnostics(true, true, false, false, e.message ?: "احراز هویت ناموفق بود.")
        }
        val manifestOk = try {
            getJson("$base/api/sync/manifest").asJsonObject.has("chapters")
        } catch (_: Exception) { false }
        ConnectionDiagnostics(true, true, auth, manifestOk, if (manifestOk) "همه آزمون‌ها موفق بود؛ API و ورود و فهرست محتوا در دسترس‌اند." else "ورود انجام شد اما دریافت فهرست محتوا ناموفق بود؛ مجوز دسترسی یا نسخه API ویندوز را بررسی کن.")
    }

    suspend fun fetchManifest(
        host: String,
        port: Int,
        username: String,
        password: String
    ): List<ManifestChapter> = withContext(Dispatchers.IO) {
        val base = baseUrl(host, port)
        ensureAuthenticated(base, username, password)
        val localCatalog = RoadmapCatalog.load(appContext)
        val remoteCatalog = getJson("$base/api/sync/roadmap/catalog").asJsonObject
        RoadmapCatalog.requireMatches(localCatalog, remoteCatalog)
        val root = getJson("$base/api/sync/manifest?roadmap_only=true").asJsonObject
        require(string(root,"format") == "network-learning-sync-v2" && root.get("ok")?.asBoolean == true) {
            "نسخهٔ فهرست همگام‌سازی ویندوز معتبر نیست."
        }
        val chapters = requireNotNull(root.getAsJsonArray("chapters")) { "فهرست فصل‌ها ناقص است." }
        val validChapterIds = localCatalog.map { it.chapterId }.toHashSet()
        require(chapters.size() <= validChapterIds.size) { "تعداد فصل‌ها با دانشنامه سازگار نیست." }
        val result = chapters.map { element ->
            require(element.isJsonObject) { "ساختار ردیف فصل معتبر نیست." }
            val obj = element.asJsonObject
            val id = requireNotNull(string(obj, "id")) { "شناسهٔ فصل در فهرست وجود ندارد." }
            require(id in validChapterIds) { "فصل خارج از دانشنامه اصلی دریافت شد." }
            ManifestChapter(
                id = id,
                title = string(obj, "title") ?: id,
                orderIndex = int(obj, "order_num", int(obj, "order", 0)),
                groupName = string(obj, "group_name") ?: string(obj, "group"),
                description = string(obj, "description"),
                itemCount = int(obj, "item_count", 0),
                contentHash = string(obj, "content_hash")
            )
        }
        require(result.map { it.id }.distinct().size == result.size) { "شناسهٔ فصل تکراری است." }
        database.serverConfigDao().upsert(
            ServerConfigEntity(host = cleanHost(host), port = port, lastConnectedAt = System.currentTimeMillis())
        )
        prefs.edit().putString("host", cleanHost(host))
            .putBoolean("https", baseUrl(host, port).startsWith("https://"))
            .putInt("port", port).apply()
        result
    }

    suspend fun syncSelected(
        host: String,
        port: Int,
        selected: List<ManifestChapter>,
        allMedia: Boolean = false,
        onProgress: (Int, Int, String) -> Unit = { _, _, _ -> }
    ): SyncResult = withContext(Dispatchers.IO) {
        val base = baseUrl(host, port)
        var downloaded = 0
        var skipped = 0
        val failures = mutableListOf<String>()
        val mediaManifest = if (allMedia) {
            getJson("$base/api/sync/manifest?roadmap_only=true").asJsonObject.getAsJsonArray("media_files") ?: JsonArray()
        } else null
        selected.forEachIndexed { index, chapter ->
            currentCoroutineContext().ensureActive()
            withContext(Dispatchers.Main) { onProgress(index + 1, selected.size, chapter.title) }
            try {
                val existing = database.chapterDao().get(chapter.id)
                if (!allMedia && existing != null && !chapter.contentHash.isNullOrBlank() &&
                    existing.contentHash == chapter.contentHash) {
                    skipped++
                } else {
                    val json = getJson("$base/api/sync/chapter/${encodePathSegment(chapter.id)}").asJsonObject
                    persistChapter(chapter, json, base, mediaManifest)
                    downloaded++
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failures += "${chapter.title}: ${error.message ?: "خطای نامشخص"}"
            }
        }
        prefs.edit().putString("host", cleanHost(host))
            .putBoolean("https", baseUrl(host, port).startsWith("https://"))
            .putInt("port", port).apply()
        SyncResult(downloaded, skipped, failures)
    }

    private suspend fun ensureAuthenticated(base: String, username: String, password: String) {
        val status = getJson("$base/api/auth/status").asJsonObject
        val configured = status.get("configured")?.asBoolean == true
        val authenticated = status.get("authenticated")?.asBoolean ?: false
        if (!configured) {
            throw IllegalStateException("هنوز رمز برنامهٔ ویندوز تنظیم نشده است. تنظیم اولیه باید یک‌بار از خود رایانهٔ ویندوز انجام شود.")
        }
        if (!authenticated) {
            if (username.isBlank() || password.isBlank()) {
                throw IllegalStateException("ورود لازم است؛ نام کاربری و رمز برنامهٔ ویندوز را وارد کن.")
            }
            val body = JSONObject().put("username", username).put("password", password)
                .toString().toRequestBody("application/json; charset=utf-8".toMediaType())
            postJson("$base/api/auth/login", body)
            val confirmed = getJson("$base/api/auth/status").asJsonObject
            require(confirmed.get("authenticated")?.asBoolean == true) { "ورود به ویندوز تأیید نشد." }
        }
    }

    private suspend fun persistChapter(manifest: ManifestChapter, response: JsonObject, base: String, media: JsonArray?) {
        require(string(response,"format") == "network-learning-sync-chapter-v2" && response.get("ok")?.asBoolean == true) {
            "نسخهٔ پاسخ فصل ویندوز معتبر نیست."
        }
        val detail = response.getAsJsonObject("chapter") ?: JsonObject()
        val items = requireNotNull(response.getAsJsonArray("items")) { "بخش مطالب فصل دریافت نشد." }
        val chapterId = string(detail, "id") ?: throw IllegalArgumentException("شناسه فصل در پاسخ وجود ندارد.")
        require(chapterId == manifest.id) { "شناسه فصل با فهرست همگام‌سازی منطبق نیست." }
        require(items.size() == manifest.itemCount) { "تعداد مطالب تغییر کرده است؛ فهرست را دوباره دریافت کن." }
        val chapter = ChapterEntity(
            id = chapterId,
            title = string(detail, "title") ?: manifest.title,
            orderIndex = int(detail, "order_num", int(detail, "order", manifest.orderIndex)),
            groupName = string(detail, "group_name") ?: string(detail, "group") ?: manifest.groupName,
            description = string(detail, "description") ?: manifest.description,
            itemCount = items.size(),
            contentHash = manifest.contentHash,
            rawJson = gson.toJson(detail),
            syncedAt = System.currentTimeMillis()
        )
        val mappedItems = items.mapIndexedNotNull { index, value ->
            if (!value.isJsonObject) return@mapIndexedNotNull null
            val obj = value.asJsonObject
            val title = string(obj, "title") ?: return@mapIndexedNotNull null
            val sourceUid = string(obj, "source_uid") ?: string(obj, "uid") ?: string(obj, "id")
            val uid = sourceUid?.takeIf { it.isNotBlank() }
                ?: throw IllegalArgumentException("شناسه پایدار مطلب وجود ندارد.")
            val metadata = obj.get("metadata")?.takeIf { it.isJsonObject }?.asJsonObject
            val options = obj.get("options") ?: metadata?.get("options")
            ContentItemEntity(
                uid = uid,
                chapterId = chapterId,
                type = string(obj, "kind") ?: string(obj, "type") ?: "lesson",
                title = title,
                summary = string(obj, "summary"),
                content = string(obj, "content") ?: "",
                orderIndex = int(obj, "order_num", int(obj, "order", index)),
                optionsJson = options?.takeIf { it.isJsonArray }?.toString(),
                answer = string(obj, "answer") ?: string(metadata, "answer"),
                explanation = string(obj, "explanation") ?: string(metadata, "explanation"),
                metadataJson = metadata?.toString(),
                sourceStatus = string(obj, "source_status") ?: "verified",
                rawJson = obj.toString()
            )
        }
        require(mappedItems.all { it.sourceStatus == "verified" }) { "محتوای تأییدنشده در پاسخ وجود دارد." }
        require(mappedItems.size == items.size()) { "پاسخ فصل دارای رکورد ناقص است." }
        require(mappedItems.map { it.uid }.toSet().size == mappedItems.size) { "شناسه تکراری در فصل؛ همگام‌سازی متوقف شد." }
        val staged = if (media == null) emptyList() else downloadReferencedMedia(base, mappedItems, media)
        currentCoroutineContext().ensureActive()
        database.activateDownloadedChapter(chapter,mappedItems,staged)
    }

    private suspend fun downloadReferencedMedia(
        base: String, items: List<ContentItemEntity>, files: JsonArray
    ): List<MediaCacheEntity> {
        val root = File(appContext.filesDir, "media")
        val references = linkedSetOf<String>()
        for (item in items) {
            currentCoroutineContext().ensureActive()
            references.addAll(ReaderMedia.references(item).take(ReaderMedia.MAX_IMAGES))
            require(references.size <= SyncImages.MAX_REFS) { "تعداد تصاویر فصل بیش از حد مجاز است." }
        }
        val planned = SyncImages.plan(root, references, files)
        for (image in planned) {
            currentCoroutineContext().ensureActive()
            if (ReaderMedia.verifiedFile(root,image) != null) continue
            // The Windows v2 contract fixes this route. Never follow a manifest-provided host or redirect.
            val safePath = image.relativePath.split('/').joinToString("/") { encodePathSegment(it) }
            val request = Request.Builder().url("$base/media/$safePath").get().build()
            client.newCall(request).execute().use { response ->
                check(response.isSuccessful) { "دریافت تصویر ناموفق بود (HTTP ${response.code})." }
                val body = checkNotNull(response.body)
                require(body.contentLength() == -1L || body.contentLength() == image.size) { "اندازهٔ تصویر هم‌خوانی ندارد." }
                body.byteStream().use { SyncImages.stage(root,image,it) }
            }
        }
        return planned
    }

    private fun baseUrl(host: String, port: Int): String =
        SyncEndpointPolicy.baseUrl(host, port)

    private fun cleanHost(host: String): String =
        SyncEndpointPolicy.cleanHost(host)

    private fun getJson(url: String): JsonElement = request(url, null)

    private fun postJson(url: String, body: okhttp3.RequestBody): JsonElement = request(url, body)

    private fun request(url: String, body: okhttp3.RequestBody?): JsonElement {
        val method = if (body == null) "GET" else "POST"
        val target = when {
            "/api/auth/" in url -> "auth"
            "/api/sync/chapter/" in url -> "chapter"
            else -> "catalog"
        }
        DownloadAuditLog.record(appContext, "SYNC_HTTP", "attempt method=$method target=$target")
        var failureLogged = false
        try {
            val builder = Request.Builder().url(url).header("Accept", "application/json")
            if (body == null) builder.get() else builder.post(body)
            client.newCall(builder.build()).execute().use { response ->
                val text = response.body?.source()?.let { source ->
                    val buffer = okio.Buffer()
                    while (true) {
                        val count = source.read(buffer, 8192L)
                        if (count < 0L) break
                        require(buffer.size <= 8L * 1024L * 1024L) { "پاسخ بیش از حد بزرگ است؛ محتوا باید صفحه‌بندی شود." }
                    }
                    buffer.readUtf8()
                }.orEmpty()
                if (!response.isSuccessful) {
                    DownloadAuditLog.record(appContext, "SYNC_HTTP", "failure method=$method target=$target http=${response.code}")
                    failureLogged = true
                    val message = "درخواست به ویندوز ناموفق بود (HTTP ${response.code})."
                    if (response.code == 401) throw IllegalStateException("نشست ورود منقضی شده یا اطلاعات ورود معتبر نیست؛ دوباره همگام‌سازی را با رمز ویندوز انجام بده.")
                    throw IllegalStateException(message)
                }
                DownloadAuditLog.record(
                    appContext, "SYNC_HTTP",
                    "success method=$method target=$target http=${response.code} bytes=${text.toByteArray(Charsets.UTF_8).size}"
                )
                return if (text.isBlank()) JsonObject() else JsonParser.parseString(text)
            }
        } catch (error: Exception) {
            if (!failureLogged) {
                DownloadAuditLog.record(
                    appContext, "SYNC_HTTP",
                    "failure method=$method target=$target reason=${error.javaClass.simpleName}"
                )
            }
            throw error
        }
    }

    private fun encodePathSegment(value: String): String = java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    private fun string(obj: JsonObject?, key: String): String? {
        val v = obj?.get(key) ?: return null
        return if (v.isJsonNull || v.isJsonObject || v.isJsonArray) null else runCatching { v.asString }.getOrNull()
    }
    private fun int(obj: JsonObject?, key: String, default: Int): Int =
        runCatching { obj?.get(key)?.asInt ?: default }.getOrDefault(default)
    private fun long(obj: JsonObject?, key: String, default: Long): Long =
        runCatching { obj?.get(key)?.asLong ?: default }.getOrDefault(default)

    private fun string(obj: JsonElement?, key: String): String? =
        if (obj != null && obj.isJsonObject) string(obj.asJsonObject, key) else null
}

data class SyncResult(val downloaded: Int, val skipped: Int, val failures: List<String>)

data class ConnectionDiagnostics(
    val tcpReachable: Boolean, val httpReachable: Boolean, val authenticated: Boolean,
    val manifestAvailable: Boolean, val message: String
)


internal suspend fun AppDatabase.activateDownloadedChapter(
    chapter: ChapterEntity, items: List<ContentItemEntity>, images: List<MediaCacheEntity>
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
        currentCoroutineContext().ensureActive()
    }
}
