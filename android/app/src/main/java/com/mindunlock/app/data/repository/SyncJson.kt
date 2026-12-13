package com.mindunlock.app.data.repository

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.FilterInputStream
import java.io.InputStream
import java.io.InputStreamReader
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** One bounded tree, without an extra full ByteArray or a permissive JSON parse. */
internal object SyncJson {
    const val MAX_BYTES = 8L * 1024 * 1024
    const val MAX_MANIFEST_BYTES = 32L * 1024 * 1024
    private const val INVALID = "ساختار پاسخ ویندوز معتبر نیست."

    suspend fun read(
        input: InputStream, limit: Long = MAX_BYTES, mediaPaths: Set<String>? = null
    ): JsonObject {
        require(limit in 1..MAX_MANIFEST_BYTES)
        val context = currentCoroutineContext()
        val bounded = object : FilterInputStream(input) {
            var consumed = 0L
            var ceiling = minOf(limit, MAX_BYTES)
            override fun read(buffer: ByteArray, off: Int, len: Int): Int {
                context.ensureActive()
                val n = super.read(buffer, off, minOf(len.toLong(), ceiling + 1 - consumed).toInt())
                if (n > 0) consumed += n
                require(consumed <= ceiling) { "حجم پاسخ ویندوز بیش از حد مجاز است." }
                return n
            }
            override fun read(): Int {
                val one = ByteArray(1)
                return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 255
            }
        }
        // The decoder reports malformed UTF-8 rather than inserting replacement characters.
        return JsonReader(InputStreamReader(bounded, Charsets.UTF_8.newDecoder())).use { reader ->
            reader.setStrictness(Strictness.STRICT)
            var remaining = 240_000
            fun readValue(depth: Int): JsonElement {
                require(depth <= 32 && --remaining >= 0) { "ساختار پاسخ ویندوز بیش از حد پیچیده است." }
                if (remaining % 256 == 0) context.ensureActive()
                return when (reader.peek()) {
                    JsonToken.BEGIN_OBJECT -> JsonObject().apply {
                        reader.beginObject()
                        while (reader.hasNext()) {
                            val key = reader.nextName()
                            require(key.length <= 1024 && !has(key)) { "کلید نامعتبر یا تکراری در پاسخ ویندوز." }
                            if (depth == 0 && key == "media_files" && mediaPaths != null) {
                                // Only this array may use the additional wire budget. Never keep
                                // unrequested rows, URLs or arbitrary extension fields.
                                require(reader.peek() == JsonToken.BEGIN_ARRAY) { INVALID }
                                val kept = JsonArray()
                                val seen = hashSetOf<String>()
                                val start = bounded.consumed
                                val outerBudget = remaining
                                var count = 0
                                reader.beginArray()
                                while (true) {
                                    bounded.ceiling = minOf(limit, bounded.consumed + 32 * 1024)
                                    if (!reader.hasNext()) break
                                    if (++count % 128 == 0) context.ensureActive()
                                    require(count <= 120_000) { "تعداد رسانه‌های فهرست بیش از حد مجاز است." }
                                    remaining = 32
                                    val row = readValue(2)
                                    require(row.isJsonObject) { INVALID }
                                    val obj = row.asJsonObject
                                    val path = obj.requiredText("path")
                                    if (path in mediaPaths) {
                                        require(seen.add(path)) { "مسیر تصویر تکراری است." }
                                        val sha = obj.requiredText("sha256")
                                        require(sha.length == 64) { INVALID }
                                        kept.add(JsonObject().apply {
                                            addProperty("path", path)
                                            addProperty("size", obj.integer("size"))
                                            addProperty("sha256", sha)
                                        })
                                    }
                                }
                                reader.endArray()
                                remaining = outerBudget
                                bounded.ceiling = minOf(limit, MAX_BYTES + bounded.consumed - start)
                                add(key, kept)
                            } else add(key, readValue(depth + 1))
                        }
                        reader.endObject()
                    }
                    JsonToken.BEGIN_ARRAY -> JsonArray().apply {
                        reader.beginArray()
                        while (reader.hasNext()) add(readValue(depth + 1))
                        reader.endArray()
                    }
                    JsonToken.STRING -> JsonPrimitive(reader.nextString())
                    JsonToken.NUMBER -> {
                        val raw = reader.nextString()
                        require(raw.length <= 128) { INVALID }
                        JsonPrimitive(raw.toBigDecimal())
                    }
                    JsonToken.BOOLEAN -> JsonPrimitive(reader.nextBoolean())
                    JsonToken.NULL -> { reader.nextNull(); JsonNull.INSTANCE }
                    else -> throw IllegalArgumentException(INVALID)
                }
            }
            val result = readValue(0)
            require(result.isJsonObject && reader.peek() == JsonToken.END_DOCUMENT) { INVALID }
            result.asJsonObject
        }
    }
}

internal fun JsonObject.flag(key: String): Boolean {
    val value = get(key)
    require(value != null && value.isJsonPrimitive && value.asJsonPrimitive.isBoolean) { "وضعیت پاسخ ویندوز نامعتبر است." }
    return value.asBoolean
}

internal fun JsonObject.optionalText(key: String): String? {
    val value = get(key) ?: return null
    if (value.isJsonNull) return null
    require(value.isJsonPrimitive && value.asJsonPrimitive.isString) { "نوع فیلد متنی ویندوز معتبر نیست." }
    return value.asString
}

internal fun JsonObject.requiredText(key: String): String =
    requireNotNull(optionalText(key)?.takeIf { it.isNotBlank() }) { "فیلد ضروری متن در پاسخ ویندوز وجود ندارد." }

internal fun JsonObject.integer(key: String): Int {
    val value = get(key)
    require(value != null && value.isJsonPrimitive && value.asJsonPrimitive.isNumber) { "عدد معتبر در پاسخ ویندوز وجود ندارد." }
    return requireNotNull(value.asString.toIntOrNull()) { "عدد صحیح در پاسخ ویندوز معتبر نیست." }
}

internal fun JsonObject.array(key: String): JsonArray =
    requireNotNull(get(key)?.takeIf { it.isJsonArray }?.asJsonArray) { "فهرست لازم در پاسخ ویندوز وجود ندارد." }
