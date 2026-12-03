package com.quickkahoot.app.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuestionCacheTest {

    @Test
    fun normalizeKey_collapsesWhitespaceAndCase() {
        val k1 = QuestionCache.normalizeKey("  What is the   capital of France? \n Paris  London ")
        val k2 = QuestionCache.normalizeKey("what is the capital of france? paris london")
        assertEquals(k1, k2)
    }

    @Test
    fun putAndGet_returnsCachedAnswerRegardlessOfSpacing() {
        val cache = QuestionCache()
        cache.put("What is 2 + 2?\n3\n4\n5", "4")
        assertEquals("4", cache.get("what is 2 + 2?   3  4 5"))
        assertNull(cache.get("Unknown question"))
    }
}
