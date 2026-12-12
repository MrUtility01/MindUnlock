package com.mindunlock.app

import org.junit.Assert.*
import org.junit.Test

class MobileIconsTest {
    @Test fun navigationVectorsAreDistinctAndCached() {
        val icons = with(MobileIcons) { listOf(Book,Bookmark,Notes,Download,CloudDownload,MoreHoriz) }
        assertEquals(6, icons.map { it.name }.toSet().size)
        assertTrue(icons.all { it.root.size > 0 && it.viewportWidth == 24f && it.viewportHeight == 24f })
        assertSame(icons.first(),MobileIcons.Book)
    }
}
