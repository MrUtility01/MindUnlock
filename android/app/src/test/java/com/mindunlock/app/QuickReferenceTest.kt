package com.mindunlock.app
import org.junit.Assert.*
import org.junit.Test
class QuickReferenceTest {
    @Test fun uniqueAndComplete() {
        assertEquals(18, QuickReference.cards.size)
        assertEquals(18, QuickReference.cards.map { it.id }.toSet().size)
        assertTrue(QuickReference.cards.all { it.command.isNotBlank() && it.verification.isNotBlank() && it.caution.isNotBlank() && it.source.startsWith("https://") })
    }
    @Test fun searchNormalizesAndFilters() {
        assertTrue(QuickReference.search("IPCONFIG", "").any { it.id == "ipconfig" })
        assertTrue(QuickReference.search("ويندوز", "ویندوز").isNotEmpty())
        assertTrue(QuickReference.search("SMB", "لینوکس").isEmpty())
        assertTrue(QuickReference.search("no-such-command-xyz", "").isEmpty())
        assertTrue(QuickReference.search("   ", "").size == 18)
    }
}
