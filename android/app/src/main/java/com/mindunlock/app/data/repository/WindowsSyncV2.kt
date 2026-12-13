package com.mindunlock.app.data.repository

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.mindunlock.app.RoadmapCatalog
import com.mindunlock.app.data.local.ChapterEntity
import com.mindunlock.app.data.local.ContentItemEntity

internal data class WindowsManifest(val chapters: List<ManifestChapter>, val media: JsonArray)
internal data class DownloadedChapter(val chapter: ChapterEntity, val items: List<ContentItemEntity>)

/** The server hashes raw metadata_json and a different item order. The v2 hash is a revision token. */
internal object WindowsSyncV2 {
    private val hashPattern = Regex("[0-9a-f]{64}")
    private const val CHANGED = "نسخهٔ فصل تغییر کرده است. فهرست را دوباره دریافت کنید."

    fun manifest(root: JsonObject, catalog: Map<String, Int>): WindowsManifest {
        require(root.flag("ok") && root.requiredText("format") == "network-learning-sync-v2") {
            "نسخهٔ فهرست همگام‌سازی ویندوز معتبر نیست."
        }
        val chapters = root.array("chapters")
        require(chapters.size() == catalog.size) { CHANGED }
        val seen = hashSetOf<String>()
        val rows = chapters.map { element ->
            require(element.isJsonObject) { "ساختار ردیف فصل معتبر نیست." }
            val obj = element.asJsonObject
            val id = obj.requiredText("id")
            val count = obj.integer("item_count")
            val hash = obj.requiredText("content_hash")
            require(obj.requiredText("topic_id") == RoadmapCatalog.TOPIC && seen.add(id) &&
                count > 0 && catalog[id] == count && hashPattern.matches(hash)) { CHANGED }
            ManifestChapter(id, obj.requiredText("title"), obj.integer("order_num"),
                obj.optionalText("group_name"), obj.optionalText("description").orEmpty(), count, hash)
        }
        return WindowsManifest(rows, root.array("media_files"))
    }

    fun chapter(manifest: ManifestChapter, response: JsonObject): DownloadedChapter {
        require(response.flag("ok") && response.requiredText("format") == "network-learning-sync-chapter-v2") {
            "نسخهٔ پاسخ فصل ویندوز معتبر نیست."
        }
        val detail = requireNotNull(response.get("chapter")?.takeIf { it.isJsonObject }?.asJsonObject) { CHANGED }
        val items = response.array("items")
        require(items.size() == manifest.itemCount && items.size() > 0 &&
            detail.requiredText("id") == manifest.id && detail.requiredText("topic_id") == RoadmapCatalog.TOPIC &&
            detail.requiredText("title") == manifest.title && detail.integer("order_num") == manifest.orderIndex &&
            detail.optionalText("group_name") == manifest.groupName &&
            detail.optionalText("description").orEmpty() == manifest.description.orEmpty()) { CHANGED }
        for (header in listOf(response, detail)) {
            if (header.has("content_hash")) require(header.requiredText("content_hash") == manifest.contentHash) { CHANGED }
        }
        val chapter = ChapterEntity(manifest.id, manifest.title, manifest.orderIndex, manifest.groupName,
            manifest.description, items.size(), manifest.contentHash, detail.toString())
        val seen = hashSetOf<String>()
        val mapped = items.mapIndexed { index, value ->
            require(value.isJsonObject) { "رکورد ناقص در فصل." }
            val obj = value.asJsonObject
            require(obj.requiredText("chapter_id") == manifest.id && obj.requiredText("source_status") == "verified") {
                "مطلب تأییدنشده یا متعلق به فصل دیگری دریافت شد."
            }
            val uid = obj.requiredText("source_uid")
            require(uid.length <= 2048 && !uid.any { it.isISOControl() } && seen.add(uid)) {
                "شناسهٔ مطلب نامعتبر یا تکراری است."
            }
            val metadata = obj.get("metadata")?.takeUnless { it.isJsonNull }?.let {
                require(it.isJsonObject) { "فرادادهٔ مطلب معتبر نیست." }
                it.asJsonObject
            }
            val options = obj.get("options") ?: metadata?.get("options")
            val answer = obj.get("answer") ?: metadata?.get("answer")
            ContentItemEntity(
                uid = uid, chapterId = manifest.id, type = obj.requiredText("kind"),
                title = obj.requiredText("title"), summary = obj.optionalText("summary"),
                content = obj.optionalText("content").orEmpty(),
                orderIndex = if (obj.has("order_num")) obj.integer("order_num") else index,
                optionsJson = options?.takeIf { it.isJsonArray }?.toString(),
                answer = answer?.takeIf { it.isJsonPrimitive }?.asString,
                explanation = obj.optionalText("explanation") ?: metadata?.optionalText("explanation"),
                metadataJson = metadata?.toString(), sourceStatus = "verified", rawJson = obj.toString()
            )
        }
        return DownloadedChapter(chapter, mapped)
    }
}
