package com.mindunlock.app.data.local

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class NotePreview(val id: Long, val title: String, val body: String, val chapterId: String?, val sourceMindDumpId: Long?, val updatedAt: Long)
data class InboxCounts(val active: Int, val archived: Int)
data class PlannerCounts(val total: Int, val overdue: Int)

data class GraphCounts(val nodes: Int, val matching: Int, val edges: Int)
data class GraphRelation(val id: Long, val sourceNodeId: Long, val targetNodeId: Long, val relationType: String, val otherTitle: String)

@Dao
interface PersonalPagesDao {
    @Query("SELECT count(*) FROM notes")
    fun noteCount(): Flow<Int>

    @Query("""
        SELECT id,substr(title,1,200) AS title,substr(body,1,400) AS body,chapterId,sourceMindDumpId,updatedAt FROM notes
        WHERE :q='' OR instr(lower(title),lower(:q)) OR instr(lower(body),lower(:q))
        ORDER BY updatedAt DESC,id DESC LIMIT 11 OFFSET :offset
    """)
    fun notes(q: String, offset: Int): Flow<List<NotePreview>>

    @Query("""
        UPDATE notes SET title=:title, body=:body, updatedAt=:now WHERE id=:id AND updatedAt=:expected
    """)
    suspend fun editNote(id: Long, title: String, body: String, now: Long, expected: Long): Int

    @Query("SELECT count(*) FROM notes")
    suspend fun exportCount(): Int

    @Query("""
        SELECT * FROM notes WHERE :stamp IS NULL OR updatedAt<:stamp OR (updatedAt=:stamp AND id<:id)
        ORDER BY updatedAt DESC,id DESC LIMIT 10
    """)
    suspend fun exportNotes(stamp: Long?, id: Long): List<NoteEntity>

    @Query("""
        SELECT count(CASE WHEN status='inbox' THEN 1 END) AS active,
               count(CASE WHEN status='archived' THEN 1 END) AS archived FROM mind_dump
    """)
    fun inboxCounts(): Flow<InboxCounts>

    @Query("""
        SELECT * FROM mind_dump WHERE status=:status AND
        (:q='' OR instr(lower(content),lower(:q)) OR instr(lower(category),lower(:q)))
        ORDER BY updatedAt DESC,id DESC LIMIT 11 OFFSET :offset
    """)
    fun inbox(status: String, q: String, offset: Int): Flow<List<MindDumpEntity>>

    @Query("""
        SELECT * FROM later_topics WHERE (:status='all' OR status=:status) AND (:priority=0 OR priority=:priority)
        AND (:q='' OR instr(lower(title),lower(:q)) OR instr(lower(details),lower(:q)))
        ORDER BY CASE status WHEN 'active' THEN 0 WHEN 'parked' THEN 1 ELSE 2 END,
          priority,revisitAt IS NULL,revisitAt,updatedAt DESC,id DESC LIMIT 11 OFFSET :offset
    """)
    fun topics(status: String, priority: Int, q: String, offset: Int): Flow<List<LaterTopicEntity>>

    @Query("""
        SELECT * FROM journal_entries WHERE :q='' OR instr(lower(title),lower(:q))
          OR instr(lower(body),lower(:q)) OR instr(lower(tags),lower(:q))
        ORDER BY updatedAt DESC,id DESC LIMIT 11 OFFSET :offset
    """)
    fun journal(q: String, offset: Int): Flow<List<JournalEntryEntity>>

    @Query("SELECT count(*) AS total, count(CASE WHEN completed=0 AND dueAt<:now THEN 1 END) AS overdue FROM study_tasks")
    fun plannerCounts(now: Long): Flow<PlannerCounts>

    @Query("SELECT * FROM study_tasks WHERE completed=0 ORDER BY dueAt IS NULL,dueAt,createdAt,id LIMIT 3")
    fun focus(): Flow<List<StudyTaskEntity>>

    @Query("""
        SELECT * FROM study_tasks WHERE (:start IS NULL OR (dueAt>=:start AND dueAt<:end))
          AND (:filter='all' OR (:filter='pending' AND completed=0) OR (:filter='completed' AND completed=1))
          AND (:q='' OR instr(lower(title),lower(:q)) OR instr(lower(details),lower(:q)))
        ORDER BY CASE WHEN :start IS NULL THEN completed END,dueAt IS NULL,dueAt,
          CASE WHEN :start IS NULL THEN createdAt END DESC,createdAt,id LIMIT 11 OFFSET :offset
    """)
    fun tasks(filter: String, q: String, start: Long?, end: Long?, offset: Int): Flow<List<StudyTaskEntity>>

    @Query("""
        SELECT count(*) AS nodes, count(CASE WHEN :q='' OR instr(lower(title),lower(:q))
          OR instr(lower(description),lower(:q)) OR instr(lower(nodeType),lower(:q)) THEN 1 END) AS matching,
          (SELECT count(*) FROM mind_map_edges) AS edges FROM mind_map_nodes
    """)
    fun graphCounts(q: String): Flow<GraphCounts>

    @Query("""
        SELECT * FROM mind_map_nodes WHERE :q='' OR instr(lower(title),lower(:q))
          OR instr(lower(description),lower(:q)) OR instr(lower(nodeType),lower(:q))
          ORDER BY updatedAt DESC, id DESC LIMIT 16 OFFSET :offset
    """)
    fun graphNodes(q: String, offset: Int): Flow<List<MindMapNodeEntity>>

    @Query("""
        SELECT * FROM mind_map_edges WHERE sourceNodeId IN (:ids) AND targetNodeId IN (:ids)
          ORDER BY createdAt DESC, id DESC LIMIT 49 OFFSET :offset
    """)
    fun graphEdges(ids: List<Long>, offset: Int): Flow<List<MindMapEdgeEntity>>

    @Query("""
        SELECT e.id, e.sourceNodeId, e.targetNodeId, e.relationType, substr(n.title,1,200) AS otherTitle
          FROM mind_map_edges e JOIN mind_map_nodes n
            ON n.id=CASE WHEN e.sourceNodeId=:id THEN e.targetNodeId ELSE e.sourceNodeId END
          WHERE e.sourceNodeId=:id OR e.targetNodeId=:id ORDER BY e.createdAt DESC, e.id DESC
          LIMIT 11 OFFSET :offset
    """)
    fun relations(id: Long, offset: Int): Flow<List<GraphRelation>>

    @Query("""
        SELECT id,substr(title,1,200) AS title FROM mind_map_nodes
          WHERE :q='' OR instr(lower(title),lower(:q)) OR CAST(id AS TEXT)=:q
          ORDER BY updatedAt DESC,id DESC LIMIT 11 OFFSET :offset
    """)
    fun nodeChoices(q: String, offset: Int): Flow<List<MindMapSourceItem>>

    @Query("SELECT id,substr(title,1,200) AS title FROM mind_map_nodes WHERE id=:a OR id=:b LIMIT 2")
    fun endpoints(a: Long, b: Long): Flow<List<MindMapSourceItem>>

    @Query("""
        UPDATE mind_map_nodes SET title=:title, description=:description, nodeType=:kind, updatedAt=:now
          WHERE id=:id AND updatedAt=:expected
    """)
    suspend fun editNode(id: Long, title: String, description: String, kind: String, now: Long, expected: Long): Int
}
