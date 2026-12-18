package com.mindunlock.app
import org.junit.Assert.*
import org.junit.Test
class QuickReferenceTest {
    @Test fun uniqueAndComplete() {
        assertEquals(48, QuickReference.cards.size)
        assertEquals(48, QuickReference.cards.map { it.id }.toSet().size)
        assertTrue(QuickReference.cards.all { it.command.isNotBlank() && it.verification.isNotBlank() && it.caution.isNotBlank() && it.source.startsWith("https://") })
    }
    @Test fun searchNormalizesAndFilters() {
        assertTrue(QuickReference.search("IPCONFIG", "").any { it.id == "ipconfig" })
        assertTrue(QuickReference.search("ويندوز", "ویندوز").isNotEmpty())
        assertTrue(QuickReference.search("SMB", "لینوکس").isEmpty())
        assertTrue(QuickReference.search("no-such-command-xyz", "").isEmpty())
        assertTrue(QuickReference.search("   ", "").size == 48)
    }
    @Test fun dailyAndSavedAndComparison() {
        assertEquals(QuickReference.daily(-1), QuickReference.daily(47))
        assertEquals(48, QuickReference.groups.values.sum())
        assertEquals(listOf("ipconfig"), QuickReference.search("", "", setOf("ipconfig")).map { it.id })
        assertTrue(QuickReference.search("", "", emptySet()).isEmpty())
        assertEquals(4, QuickReference.comparison(QuickReference.cards.take(6).map { it.id }).size)
        assertEquals(1, QuickReference.comparison(listOf("ipconfig", "ipconfig", "unknown")).size)
        assertTrue(QuickReference.search("tcp flags", "Wireshark").isNotEmpty())
    }
}
