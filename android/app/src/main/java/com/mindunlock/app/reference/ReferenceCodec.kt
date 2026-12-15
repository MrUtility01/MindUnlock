package com.mindunlock.app.reference

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.mindunlock.app.BoundedInput
import com.mindunlock.app.QuickReference
import com.mindunlock.app.RoadmapNode
import com.mindunlock.app.data.local.ReferenceEntity
import java.io.InputStream
import java.io.InputStreamReader
import java.net.URI
import java.security.DigestInputStream
import java.security.MessageDigest
import java.time.LocalDate
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal val riskNames = linkedMapOf(
    "info" to "آموزشی", "read" to "مشاهده", "change" to "تغییر تنظیمات", "remote" to "ارتباط راه دور"
)

internal fun sourceVersion(hash: String): String = when (hash) {
    "e453eb78802a992f0dd79c967459362565168aa3eb6d0c59e8ef1d3f7d65056b" -> "ویندوز ۰٫۲۲٫۳۵"
    "5dcae45ef1d86ab284656b279d349207e98ae8307a5475c45ff12f96ffc37046" -> "ویندوز ۰٫۲۲٫۵۲"
    "3955b36e2127c2de255e28bc4a7d40a732aa0532b0346a61ad5d92c877b14f14" -> "ویندوز ۰٫۲۲٫۵۶"
    else -> "نسخهٔ فایل نامشخص"
}

internal fun ByteArray.referenceHex(): String = buildString(size * 2) {
    val digits = "0123456789abcdef"
    for (b in this@referenceHex) {
        append(digits[(b.toInt() ushr 4) and 15])
        append(digits[b.toInt() and 15])
    }
}

/** Only strings, objects and ordered arrays occur in a Windows reference card. */
internal object ReferenceCodec {
    const val MAX_BYTES = 5L * 1024 * 1024
    const val MAX_CARDS = 2000
    private val idPattern = Regex("[A-Za-z0-9_-]{1,80}")
    private val labelPattern = Regex("[A-Za-z0-9][A-Za-z0-9_.-]{0,159}")
    private val fields = setOf("id","title","group","risk","node_id","node_title","review","source",
        "warning","references","verification","description","case","commands","lab","asset","overlaps")
    private val caseFields = setOf("key","title","kind","level","node_id","symptom","environment","cause",
        "diagnosis","solution","verification","prevention","rollback","reference","tags")
    private val kinds = setOf("problem","experience","checklist","concept","command","lab","interview","comparison","decision")
    private val unsafe = Regex("[\\x00-\\x08\\x0b\\x0c\\x0e-\\x1f\\x7f-\\x9f\\u202a-\\u202e\\u2066-\\u2069\\u200e\\u200f\\ufeff]")
    private const val INVALID = "ساختار کارت مرجع با فایل ویندوز سازگار نیست."

    fun catalog(nodes: List<RoadmapNode>): Map<String, String> {
        val result = hashMapOf<String, String>()
        for (node in nodes) {
            val prefix = node.parentId?.let { result.getValue(it) + " / " }.orEmpty()
            result[node.id] = prefix + node.title
        }
        return result
    }

    private fun JsonObject.text(name: String, max: Int, required: Boolean = true): String {
        if (!required && !has(name)) return ""
        val value = get(name)
        require(value != null && value.isJsonPrimitive && value.asJsonPrimitive.isString) { INVALID }
        return value.asString.also {
            require(it.length <= max && (!required || it.isNotBlank())) { INVALID }
        }
    }

    private fun JsonObject.list(name: String, max: Int): JsonArray {
        val value = get(name)
        require(value != null && value.isJsonArray && value.asJsonArray.size() <= max) { INVALID }
        return value.asJsonArray
    }

    private fun value(reader: JsonReader, depth: Int): JsonElement {
        require(depth <= 4) { INVALID }
        return when (reader.peek()) {
            JsonToken.STRING -> {
                val text = reader.nextString()
                require(text.length <= 12000 && !unsafe.containsMatchIn(text) &&
                    (text.none { it.isSurrogate() } || Charsets.UTF_8.newEncoder().canEncode(text))) { INVALID }
                JsonPrimitive(text)
            }
            JsonToken.BEGIN_ARRAY -> JsonArray().apply {
                reader.beginArray()
                while (reader.hasNext()) {
                    require(size() < 32) { INVALID }
                    add(value(reader, depth + 1))
                }
                reader.endArray()
            }
            JsonToken.BEGIN_OBJECT -> {
                reader.beginObject()
                val children = sortedMapOf<String, JsonElement>()
                while (reader.hasNext()) {
                    val key = reader.nextName()
                    require(key.length in 1..40 && children.size < 32 && key !in children) { "کلید نامعتبر یا تکراری در کارت." }
                    children[key] = value(reader, depth + 1)
                }
                reader.endObject()
                JsonObject().apply { children.forEach { (key, item) -> add(key, item) } }
            }
            else -> throw IllegalArgumentException(INVALID)
        }
    }

    private fun checked(obj: JsonObject, catalog: Map<String, String>): ReferenceEntity {
        require(fields.containsAll(obj.keySet())) { INVALID }
        val id = obj.text("id", 80)
        val node = obj.text("node_id", 40)
        val full = requireNotNull(catalog[node]) { "سرفصل کارت در دانشنامه پیدا نشد." }
        val title = obj.text("title", 250)
        val group = obj.text("group", 120)
        val risk = obj.text("risk", 12)
        val date = obj.text("review", 10)
        require(idPattern.matches(id) && risk in riskNames && date.length == 10 &&
            runCatching { LocalDate.parse(date) }.isSuccess) { INVALID }
        require(obj.text("node_title", 1500) in setOf(full, full.substringAfterLast(" / "))) {
            "نام و شناسهٔ سرفصل یکسان نیستند."
        }
        for (name in listOf("description","verification","source","warning")) obj.text(name, 4000)
        val commands = obj.list("commands", 16)
        require(commands.size() > 0 || risk == "info") { "دستور کارت مشخص نشده است." }
        commands.forEach {
            require(it.isJsonObject && it.asJsonObject.keySet() == setOf("shell","text")) { INVALID }
            it.asJsonObject.text("shell", 160)
            it.asJsonObject.text("text", 8000)
        }
        obj.list("references", 16).forEach {
            require(it.isJsonPrimitive && it.asString.length <= 2048) { INVALID }
            val uri = runCatching { URI(it.asString) }.getOrNull()
            require(uri != null && uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null) {
                "نشانی مرجع معتبر نیست."
            }
        }
        for (key in listOf("lab", "asset")) if (obj.has(key)) {
            val label = obj.text(key, 160)
            require(labelPattern.matches(label) && ".." !in label) { "نام پیوست معتبر نیست." }
        }
        if (obj.has("overlaps")) obj.list("overlaps", 32).forEach {
            require(it.isJsonPrimitive && idPattern.matches(it.asString)) { INVALID }
        }
        val record = requireNotNull(obj.get("case")?.takeIf { it.isJsonObject }?.asJsonObject) { INVALID }
        val caseKey = record.text("key", 80)
        require(caseFields.containsAll(record.keySet()) && idPattern.matches(caseKey) &&
            record.text("node_id", 40) == node && record.text("kind", 32) in kinds &&
            record.text("level", 20) in setOf("basic","intermediate","advanced")) { INVALID }
        require(record.text("title", 250).trim().length >= 3) { INVALID }
        require(record.text("symptom", 6000).trim().length >= 5) { INVALID }
        require(record.text("diagnosis", 12000).trim().length >= 5) { INVALID }
        require(record.text("solution", 12000).trim().length >= 5) { INVALID }
        require(record.text("verification", 8000).trim().length >= 5) { INVALID }
        for (key in listOf("environment","cause","prevention","rollback","reference","tags")) {
            record.text(key, when (key) {
                "environment" -> 2000
                "reference" -> 3000
                "tags" -> 500
                "prevention","rollback" -> 8000
                else -> 6000
            }, required = false)
        }
        val payload = obj.toString()
        val bytes = payload.toByteArray()
        require(bytes.size <= 64 * 1024) { "یک کارت بیش از ۶۴ کیبی‌بایت است." }
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).referenceHex()
        val searchable = buildString {
            append(full).append(' ')
            for (key in listOf("title","group","description","verification","warning","source")) {
                append(obj[key].asString).append(' ')
            }
            for (cmd in commands) {
                append(cmd.asJsonObject["shell"].asString).append(' ')
                append(cmd.asJsonObject["text"].asString).append(' ')
            }
            record.entrySet().forEach { append(it.value.asString).append(' ') }
        }
        return ReferenceEntity("win:$id", "win:$caseKey", node, title, group, risk, date,
            QuickReference.normalize(searchable), digest, "", payload)
    }

    suspend fun scan(input: InputStream, catalog: Map<String, String>, accept: suspend (ReferenceEntity) -> Unit): String {
        val context = currentCoroutineContext()
        val digest = MessageDigest.getInstance("SHA-256")
        val limited = BoundedInput(input, context, MAX_BYTES, "فایل یا کارت از سقف حجم مجاز بزرگ‌تر است.")
        val ids = hashSetOf<String>()
        val cases = hashSetOf<String>()
        JsonReader(InputStreamReader(DigestInputStream(limited, digest), Charsets.UTF_8.newDecoder())).use { reader ->
            reader.setStrictness(Strictness.STRICT)
            require(reader.peek() == JsonToken.BEGIN_ARRAY) { "فایل cards.json را از پوشهٔ مرجع ویندوز انتخاب کنید." }
            reader.beginArray()
            while (true) {
                context.ensureActive()
                limited.ceiling = minOf(MAX_BYTES, limited.consumed + 80 * 1024)
                if (!reader.hasNext()) break
                require(ids.size < MAX_CARDS && reader.peek() == JsonToken.BEGIN_OBJECT) { INVALID }
                val card = checked(value(reader, 0).asJsonObject, catalog)
                require(ids.add(card.id) && cases.add(card.caseKey)) { "شناسهٔ تکراری کارت یا تجربه." }
                accept(card)
            }
            reader.endArray()
            require(ids.isNotEmpty() && reader.peek() == JsonToken.END_DOCUMENT) { INVALID }
        }
        return digest.digest().referenceHex()
    }
}
