package com.mindunlock.app.data.repository

import com.mindunlock.app.data.local.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

internal data class SavedPreview(val uid: String, val title: String?, val type: String?, val summary: String?, val available: Boolean)
internal data class SavedPage(val total: Int, val entries: List<SavedPreview>, val hasNext: Boolean)
internal data class LabPreview(val uid: String, val title: String?, val type: String?, val summary: String?, val done: Boolean, val attempts: Int)
internal data class ProjectPreview(val id: Long, val title: String, val details: String, val completed: Boolean)
internal data class LabPage(val total: Int, val completed: Int, val projectCount: Int, val items: List<LabPreview>,
                            val projects: List<ProjectPreview>, val moreItems: Boolean, val moreProjects: Boolean)

@OptIn(ExperimentalCoroutinesApi::class)
internal class StudyPagesRepository(db: AppDatabase, user: UserDatabase) {
    private val reader = StudyReadDao(db, user)

    fun saved(query: String, page: Int): Flow<SavedPage> = reader.changes("bookmarks").mapLatest {
        val term = query.trim().take(160)
        reader.read {
            val total = rows("SELECT count(*) FROM learner.bookmarks") { getInt(0) }.single()
            val list = rows(BOOKMARKS, term, term, term, term, term, offset(page)) {
                SavedPreview(getString(0), getString(1), getString(2), getString(3), !isNull(4))
            }
            SavedPage(total, list.take(30), list.size > 30)
        }
    }

    fun labs(query: String, type: String, page: Int, projectPage: Int): Flow<LabPage> =
        reader.changes("study_tasks", "progress").mapLatest {
            val term = query.trim().take(160)
            reader.read {
                val totals = rows(LAB_TOTALS) { Triple(getInt(0), getInt(1), getInt(2)) }.single()
                val items = rows(LABS, type, type, type, type, term, term, term, term, term, offset(page)) {
                    LabPreview(getString(0),getString(1),getString(2),getString(3),getInt(4) == 1,getInt(5))
                }
                val projects = rows(PROJECTS, (projectPage.coerceAtLeast(0) * 5L).toString()) {
                    ProjectPreview(getLong(0), getString(1), getString(2), getInt(3) == 1)
                }
                LabPage(totals.first, totals.second, totals.third, items.take(30), projects.take(5), items.size > 30, projects.size > 5)
            }
        }

    private fun offset(page: Int) = (page.coerceAtLeast(0) * 30L).toString()

    private companion object {
        const val BOOKMARKS = """
            SELECT b.itemUid, substr(i.title,1,240), i.type, substr(i.summary,1,400), i.uid
            FROM learner.bookmarks b LEFT JOIN catalog.content_items i
            ON b.itemUid=i.uid AND b.chapterId=i.chapterId
            WHERE ?='' OR instr(lower(i.title),lower(?)) OR instr(lower(i.summary),lower(?))
              OR instr(lower(i.content),lower(?)) OR instr(lower(b.chapterId),lower(?))
            ORDER BY b.createdAt DESC, b.itemUid DESC LIMIT 31 OFFSET ?
        """
        const val LAB_TOTALS = """
            SELECT count(*),count(CASE WHEN p.completed=1 THEN 1 END),
              (SELECT count(*) FROM learner.study_tasks WHERE taskType='project')
            FROM catalog.content_items i LEFT JOIN learner.progress p ON p.itemUid=i.uid AND p.chapterId=i.chapterId
            WHERE i.sourceStatus='verified' AND lower(i.type) IN ('lab','experiment','command','example','exercise','practice','project','troubleshooting','checklist')
        """
        const val LABS = """
            SELECT i.uid, substr(i.title,1,240), i.type, substr(i.summary,1,400), p.completed, p.attempts
            FROM catalog.content_items i LEFT JOIN learner.progress p ON p.itemUid=i.uid AND p.chapterId=i.chapterId
            WHERE i.sourceStatus='verified' AND lower(i.type) IN ('lab','experiment','command','example','exercise','practice','project','troubleshooting','checklist')
              AND (?='' OR lower(i.type)=? OR (?='exercise' AND lower(i.type)='practice') OR (?='lab' AND lower(i.type)='experiment'))
              AND (?='' OR instr(lower(i.title),lower(?)) OR instr(lower(i.summary),lower(?))
                  OR instr(lower(i.content),lower(?)) OR instr(lower(i.chapterId),lower(?)))
            ORDER BY i.chapterId,i.orderIndex,i.uid LIMIT 31 OFFSET ?
        """
        const val PROJECTS = """
            SELECT id,substr(title,1,200),substr(details,1,400),completed FROM learner.study_tasks
            WHERE taskType='project' ORDER BY completed,dueAt IS NULL,dueAt,createdAt DESC,id DESC LIMIT 6 OFFSET ?
        """
    }
}
