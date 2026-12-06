package com.mindunlock.app
import org.junit.Test
import org.junit.Assert.*
import java.io.File

class RoadmapCatalogTest {
    @Test fun exactWindowsCatalog() {
        val text = File("src/main/assets/mindunlock-roadmap.txt").readText()
        val nodes = RoadmapCatalog.parse(text)
        assertEquals(5110, nodes.size)
        assertEquals("path-8fa813d954dc18d97e9ee74d", nodes[3].id)
        assertEquals(RoadmapCatalog.HASH, RoadmapCatalog.canonicalHash(nodes))
        assertTrue(nodes.all { n -> n.parentId == null || nodes.any { it.id == n.parentId && it.depth == n.depth-1 } })
    }
    @Test(expected=IllegalArgumentException::class) fun rejectIncompleteCatalog() {
        RoadmapCatalog.parse("مبانی رایانش")
    }
}
