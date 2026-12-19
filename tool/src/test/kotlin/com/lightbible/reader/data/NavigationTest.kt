package com.lightbible.reader.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NavigationTest {
    @Test
    fun booksSplitIntoBothTestamentsInOrder() {
        val (old, new) = booksByTestament(ESV_BOOKS)
        assertEquals(Testament.OLD, old.first)
        assertEquals(39, old.second.size)
        assertEquals("MAL", old.second.last().id)
        assertEquals(Testament.NEW, new.first)
        assertEquals(27, new.second.size)
        assertEquals("MAT", new.second.first().id)
        assertEquals(ESV_BOOKS, old.second + new.second)
    }

    @Test
    fun testamentWithoutBooksIsLeftOut() {
        assertEquals(listOf(Testament.NEW), booksByTestament(listOf(Book("JHN", "John"))).map { it.first })
    }

    @Test
    fun verseTargetFallsBackToTheNearestEarlierVerse() {
        val verses = listOf(Verse(null, "Heading"), Verse(1, "a"), Verse(2, "b"), Verse(4, "d"))
        assertEquals(2, nearestVerse(verses, 2))
        assertEquals(2, nearestVerse(verses, 3)) // Omitted by this translation.
        assertEquals(4, nearestVerse(verses, 99))
    }

    @Test
    fun verseOneAndMissingVersesMeanTheTopOfTheChapter() {
        assertNull(nearestVerse(listOf(Verse(null, "Heading"), Verse(1, "a"), Verse(2, "b")), 1))
        assertNull(nearestVerse(listOf(Verse(1, "a"), Verse(5, "e")), 3))
        assertNull(nearestVerse(emptyList(), 3))
    }

    @Test
    fun poetryKeepsItsLinesWithoutBlankOnesBetween() {
        assertEquals("Make haste,\nAnd be thou\nUpon the mountains", withoutBlankLines("Make haste,\n\nAnd be thou\n \n\nUpon the mountains"))
        assertEquals("One line", withoutBlankLines("One line"))
    }
}
