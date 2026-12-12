package com.santiago43rus.rupoop

import com.santiago43rus.rupoop.data.SearchSource
import com.santiago43rus.rupoop.network.OkSearchEngine
import com.santiago43rus.rupoop.network.VkSearchEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SearchEngineTest {
    @Test
    fun testSearchSourcesEnum() {
        assertEquals(4, SearchSource.entries.size)
        assertEquals("Все", SearchSource.ALL.displayName)
        assertEquals("Rutube", SearchSource.RUTUBE.displayName)
        assertEquals("ВКонтакте", SearchSource.VK.displayName)
        assertEquals("Одноклассники", SearchSource.OK.displayName)
    }

    @Test
    fun testEmptyQueryHandling() = runBlocking {
        assertTrue(VkSearchEngine.search("").isEmpty())
        assertTrue(OkSearchEngine.search("").isEmpty())
    }

    @Test
    fun testOkSearchRejectsWhitespaceQuery() = runBlocking {
        assertTrue(OkSearchEngine.search("   ").isEmpty())
    }




}
