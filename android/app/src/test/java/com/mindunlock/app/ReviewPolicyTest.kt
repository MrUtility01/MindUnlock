package com.mindunlock.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ReviewPolicyTest {
    @Test fun onlyVerifiedBoundedUnambiguousQuestionsQualify() {
        val options = """["الف","ب"]"""
        assertEquals(1, ReviewPolicy.classify("FLASHCARD", "verified", null, null))
        assertEquals(0, ReviewPolicy.classify("flashcard", "draft", null, null))
        assertEquals(2, ReviewPolicy.classify("quiz", "verified", options, """{"correct_index":0}"""))
        assertEquals(2, ReviewPolicy.classify("exam", "verified", null, """{"options":["A","B"],"correct_index":1}"""))
        for (index in listOf("-1", "2", "0.5", "\"0\"", "null", "true")) {
            assertEquals(0, ReviewPolicy.classify("question", "verified", options, """{"correct_index":$index}"""))
        }
        for (bad in listOf("[]","{}", "[null,1]", """["x"," x"]""", """["", "x"]""", "invalid")) {
            assertEquals(0, ReviewPolicy.classify("quiz", "verified", bad, """{"correct_index":0}"""))
        }
    }
}
