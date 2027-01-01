package dev.yafin.ui

import dev.yafin.data.ItemPage
import dev.yafin.data.LibraryItem
import org.junit.Assert.assertEquals
import org.junit.Test

class BrowseStateTest {
    @Test fun `page offsets count duplicate entries returned by Jellyfin`() {
        val a = LibraryItem(id = "a")
        val b = LibraryItem(id = "b")
        val first = BrowseState().append(ItemPage(listOf(a, b), 6))
        val second = first.append(ItemPage(listOf(b, b), 6))
        assertEquals(listOf(a, b), second.items)
        assertEquals(4, second.nextOffset)
        assertEquals(6, second.total)
        assertEquals(2, second.append(ItemPage(emptyList(), 6)).total)
    }
}
