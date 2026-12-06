package com.mindunlock.app

import android.content.Context
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import java.security.MessageDigest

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
    fun requireMatches(local: List<RoadmapNode>, remote: JsonObject) {
        require(remote.get("format")?.asString == "mindunlock-roadmap-catalog-v1" && remote.get("topic_id")?.asString == TOPIC &&
            remote.get("catalog_sha256")?.asString == HASH) { "نسخه فهرست ویندوز و اندروید یکسان نیست." }
        val nodes = remote.getAsJsonArray("nodes") ?: error("فهرست سرور ناقص است.")
        require(nodes.size() == local.size) { "تعداد عناوین سرور نامعتبر است." }
        local.forEachIndexed { i, node ->
            val obj = nodes[i].asJsonObject
            val parent = obj.get("parent_id")?.takeUnless { it.isJsonNull }?.asString
            require(obj.get("id").asString == node.id && parent == node.parentId && obj.get("title").asString == node.title &&
                obj.get("depth").asInt == node.depth && obj.get("line").asInt == node.line && obj.get("chapter_id").asString == node.chapterId) { "عدم تطابق شناسه یا ترتیب فهرست در عنوان " + (i+1) }
        }
    }
}
