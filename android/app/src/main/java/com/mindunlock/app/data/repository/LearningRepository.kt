package com.mindunlock.app.data.repository

import com.mindunlock.app.data.local.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.delay

internal data class LearningChapter(val id: String, val title: String, val groupName: String?,
                                    val itemCount: Int, val done: Int)
internal data class LearningList(val chapters: List<LearningChapter>, val more: Boolean)
internal data class PersonalTopic(val title: String, val details: String, val status: String, val sourceMindDumpId: Long)
internal data class LearningOverview(
    val chapterCount: Int, val verified: Int, val completed: Int, val selected: ChapterPreview?,
    val next: ChapterPreview?, val sessions: List<SessionPreview>, val topics: List<PersonalTopic>, val topicCount: Int
)

@OptIn(ExperimentalCoroutinesApi::class)
internal class LearningRepository(db: AppDatabase, private val user: UserDatabase) {
    private val reader = StudyReadDao(db,user)

    fun overview(selection: String) = reader.changes("progress","learning_sessions","later_topics","mind_dump").mapLatest {
        val history = user.dashboardDao().completed(System.currentTimeMillis())
        reader.read {
            val (chapters, total, completed) = rows(StudySql.TOTALS) { Triple(getInt(0),getInt(1),getInt(2)) }.single()
            val selected = rows(SELECTED, selection) { ChapterPreview(getString(0),getString(1),getString(2)) }.singleOrNull()
            val next = rows(NEXT) { ChapterPreview(getString(0),getString(1),getString(2)) }.singleOrNull()
            val count = rows(TOPIC_COUNT) { getInt(0) }.single()
            val topics = rows(TOPICS) { PersonalTopic(getString(0),getString(1),getString(2),getLong(3)) }
            LearningOverview(chapters,total,completed,selected,next,history,topics,count)
        }
    }

    fun list(term: String, page: Int) = reader.changes("progress").mapLatest {
        if (term.isNotBlank()) delay(200)
        val query = term.trim().take(160)
        reader.read {
            val list = rows(LIST, query, query, query, (page.coerceAtLeast(0)*30L).toString()) {
                LearningChapter(getString(0),getString(1),getString(2),getInt(3),getInt(4))
            }
            LearningList(list.take(30),list.size > 30)
        }
    }

    private companion object {
        const val SELECTED = """
            SELECT id,substr(title,1,220),substr(groupName,1,120) FROM catalog.chapters WHERE id=? LIMIT 1
        """
        const val NEXT = """
            SELECT c.id,substr(c.title,1,220),substr(c.groupName,1,120) FROM catalog.chapters c
            WHERE EXISTS (SELECT 1 FROM catalog.content_items i
                LEFT JOIN learner.progress p ON p.chapterId=i.chapterId AND p.itemUid=i.uid
                WHERE i.chapterId=c.id AND i.sourceStatus='verified' AND coalesce(p.completed,0)=0)
            ORDER BY c.orderIndex,c.title COLLATE NOCASE,c.id LIMIT 1
        """
        const val LIST = """
            SELECT c.id,substr(c.title,1,220),substr(c.groupName,1,120),
              (SELECT count(*) FROM catalog.content_items i WHERE i.chapterId=c.id AND i.sourceStatus='verified'),
              (SELECT count(*) FROM catalog.content_items i JOIN learner.progress p
               ON p.chapterId=i.chapterId AND p.itemUid=i.uid
               WHERE i.chapterId=c.id AND i.sourceStatus='verified' AND p.completed=1)
            FROM (SELECT id,title,groupName,orderIndex FROM catalog.chapters
              WHERE ?='' OR instr(lower(title),lower(?)) OR instr(lower(groupName),lower(?))
              ORDER BY orderIndex,title COLLATE NOCASE,id LIMIT 31 OFFSET ?) c
            ORDER BY c.orderIndex,c.title COLLATE NOCASE,c.id LIMIT 31
        """
        const val TOPIC_COUNT = """
            SELECT count(DISTINCT l.sourceMindDumpId) FROM learner.later_topics l
            JOIN learner.mind_dump m ON m.id=l.sourceMindDumpId
            WHERE m.category='learning' AND m.status='later' AND l.status!='done'
        """
        const val TOPICS = """
            SELECT substr(l.title,1,220),substr(l.details,1,320),l.status,l.sourceMindDumpId
            FROM learner.later_topics l JOIN learner.mind_dump m ON m.id=l.sourceMindDumpId
            WHERE m.category='learning' AND m.status='later' AND l.status!='done'
              AND l.id IN (SELECT coalesce(max(CASE WHEN status='active' THEN id END),
                    max(CASE WHEN status='parked' THEN id END), max(id))
                  FROM learner.later_topics WHERE status!='done' GROUP BY sourceMindDumpId)
            ORDER BY CASE l.status WHEN 'active' THEN 0 WHEN 'parked' THEN 1 ELSE 2 END,
                l.priority,l.revisitAt IS NULL,l.revisitAt,l.updatedAt DESC,l.id DESC LIMIT 5
        """
    }
}
