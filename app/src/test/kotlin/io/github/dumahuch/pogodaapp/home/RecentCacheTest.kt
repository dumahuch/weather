package io.github.dumahuch.pogodaapp.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class RecentCacheTest {

    @Test
    fun sameKeyIsComputedOnce() {
        val cache = RecentCache<String, Any>(4)
        var calls = 0
        val first = cache.getOrPut("a") { calls++; Any() }
        val second = cache.getOrPut("a") { calls++; Any() }
        assertSame(first, second)
        assertEquals(1, calls)
    }

    @Test
    fun leastRecentlyUsedIsDroppedOverLimit() {
        val cache = RecentCache<Int, String>(2)
        cache.getOrPut(1) { "one" }
        cache.getOrPut(2) { "two" }
        cache.getOrPut(1) { "again" } // 1 свежее, чем 2
        cache.getOrPut(3) { "three" } // выбрасывается 2
        assertEquals(2, cache.size)
        assertEquals("one", cache.getOrPut(1) { "new" })
        assertEquals("new two", cache.getOrPut(2) { "new two" })
    }
}
