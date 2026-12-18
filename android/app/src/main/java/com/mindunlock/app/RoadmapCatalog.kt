package com.mindunlock.app

import android.content.Context
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import java.security.MessageDigest
import com.mindunlock.app.data.repository.array
import com.mindunlock.app.data.repository.integer
import com.mindunlock.app.data.repository.optionalText
import com.mindunlock.app.data.repository.requiredText

internal data class RoadmapNode(val id: String, val parentId: String?, val title: String, val depth: Int, val line: Int) {
    val chapterId get() = "roadmap-" + id
}
internal object RoadmapCatalog {
    const val COUNT = 5110
    const val TOPIC = "t23766e43d59"
    const val HASH = "8a83855a041711bc46bbe02cd57992d80583a6cce75051cf6ab7f197ff7ba7ee"
    private val gson = GsonBuilder().disableHtmlEscaping().serializeNulls().create()
    private fun sha(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 255) }
    fun parse(text: String): List<RoadmapNode> {
        val result = ArrayList<RoadmapNode>(COUNT)
        val stack = ArrayList<RoadmapNode>()
        val occurrences = HashMap<Pair<String?, String>, Int>()
        text.removePrefix("\uFEFF").lineSequence().forEachIndexed { index, raw ->
            if (raw.isBlank()) return@forEachIndexed
            val spaces = raw.takeWhile { it == ' ' }.length
            require(spaces % 4 == 0 && spaces / 4 <= stack.size && !raw.drop(spaces).startsWith('\t')) { "ساختار فهرست نامعتبر است" }
            val depth = spaces / 4
            while (stack.size > depth) stack.removeAt(stack.lastIndex)
            val title = raw.trim()
            val parent = stack.lastOrNull()?.id
            val key = parent to title
            val occurrence = (occurrences[key] ?: 0) + 1
            occurrences[key] = occurrence
            val identity = "[" + gson.toJson(parent) + ", " + gson.toJson(title) + ", " + occurrence + "]"
            val node = RoadmapNode("path-" + sha(identity).take(24), parent, title, depth, index+1)
            stack.add(node); result.add(node)
        }
        require(result.size == COUNT && result.map { it.id }.toSet().size == COUNT) { "تعداد یا شناسه عناوین نامعتبر است" }
        require(canonicalHash(result) == HASH) { "نسخه فهرست با ویندوز منطبق نیست" }
        return result
    }
    fun canonicalHash(nodes: List<RoadmapNode>): String = sha(gson.toJson(nodes.map {
        linkedMapOf<String, Any?>("depth" to it.depth, "id" to it.id, "line" to it.line, "parent_id" to it.parentId, "title" to it.title)
    }))
    fun load(context: Context): List<RoadmapNode> = context.assets.open("mindunlock-roadmap.txt").bufferedReader(Charsets.UTF_8).use { parse(it.readText()) }
    fun requireMatches(local: List<RoadmapNode>, remote: JsonObject): Map<String, Int> {
        require(remote.requiredText("format") == "mindunlock-roadmap-catalog-v1" &&
            remote.requiredText("topic_id") == TOPIC && remote.requiredText("catalog_sha256") == HASH) {
            "نسخهٔ فهرست ویندوز و اندروید یکسان نیست."
        }
        val nodes = remote.array("nodes")
        require(local.size == COUNT && nodes.size() == COUNT) { "تعداد عناوین سرور نامعتبر است." }
        val available = linkedMapOf<String, Int>()
        local.forEachIndexed { i, node ->
            require(nodes[i].isJsonObject) { "ردیف فهرست ویندوز معتبر نیست." }
            val obj = nodes[i].asJsonObject
            val count = obj.integer("item_count")
            require(count >= 0 && obj.has("parent_id") && obj.optionalText("parent_id") == node.parentId &&
                obj.requiredText("id") == node.id && obj.requiredText("title") == node.title &&
                obj.integer("depth") == node.depth && obj.integer("line") == node.line &&
                obj.requiredText("chapter_id") == node.chapterId) { "عدم تطابق شناسه یا ترتیب فهرست در عنوان " + (i+1) }
            if (count > 0) available[node.chapterId] = count
        }
        return available
    }
}
