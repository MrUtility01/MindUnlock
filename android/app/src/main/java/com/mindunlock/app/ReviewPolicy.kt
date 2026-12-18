package com.mindunlock.app

import com.google.gson.JsonParser
import com.mindunlock.app.data.local.ContentItemEntity
import java.util.Locale

/** Derived locally at import, never accepted from a remote record. */
object ReviewPolicy {
    const val NONE = 0
    const val CARD = 1
    const val QUESTION = 2
    private val kinds = setOf("question", "quiz", "exam", "exercise", "practice")

    fun classify(item: ContentItemEntity) =
        classify(item.type, item.sourceStatus, item.optionsJson, item.metadataJson)

    fun classify(type: String?, status: String, optionsJson: String?, metadataJson: String?): Int {
        if (status != "verified") return NONE
        val kind = type?.lowercase(Locale.ROOT) ?: return NONE
        if (kind == "flashcard") return CARD
        if (kind !in kinds || metadataJson == null || metadataJson.length > 131072 ||
            (optionsJson?.length ?: 0) > 65536) return NONE
        return try {
            val meta = JsonParser.parseString(metadataJson).asJsonObject
            val key = meta.get("correct_index")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }
                ?.asString?.toIntOrNull() ?: return NONE
            val array = (optionsJson?.let { JsonParser.parseString(it) } ?: meta.get("options"))
                ?.takeIf { it.isJsonArray }?.asJsonArray ?: return NONE
            if (array.size() !in 2..6 || key !in 0 until array.size()) return NONE
            val seen = HashSet<String>()
            for (option in array) {
                if (!option.isJsonPrimitive || !option.asJsonPrimitive.isString) return NONE
                val value = option.asString.trim()
                if (value.isEmpty() || !seen.add(value)) return NONE
            }
            QUESTION
        } catch (_: RuntimeException) {
            NONE
        }
    }
}
