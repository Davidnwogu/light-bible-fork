package com.lightbible.reader.data

import java.io.File
import java.io.IOException
import java.time.Instant
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class MarkStoreTest {
    private val john316 = VerseRef("JHN", 3, 16)
    private var time = Instant.parse("2026-12-19T06:00:00.123Z")

    @Test
    fun markSurvivesReopeningAndKeepsTheTimeItWasAdded() = withDirectory { directory ->
        val store = MarkStore(directory) { time }
        store.update(john316)
        time = time.plusSeconds(3600)
        store.update(john316) { it.copy(note = "  For everyone ", tags = listOf("love", "love")) }
        val expected = VerseMark("JHN", 3, 16, listOf("love"), "For everyone", "2026-12-19T06:00:00Z")
        assertEquals(mapOf(john316 to expected), store.marks.value)

        val reopened = MarkStore(directory) { time }
        assertTrue(reopened.load())
        assertEquals(mapOf(john316 to expected), reopened.marks.value)
        assertFalse("translation" in markFile(directory).readText())
    }

    @Test
    fun changeBeforeLoadingKeepsEarlierMarks() = withDirectory { directory ->
        MarkStore(directory) { time }.update(john316)
        val reopened = MarkStore(directory) { time }
        reopened.update(VerseRef("GEN", 1, 1))
        assertEquals(setOf(john316, VerseRef("GEN", 1, 1)), reopened.marks.value.keys)
    }

    @Test
    fun changeCannotMoveAMarkToAnotherVerseOrTime() = withDirectory { directory ->
        val store = MarkStore(directory) { time }
        store.update(john316) { it.copy(book = "GEN", verse = 1, addedAt = "never") }
        assertEquals(VerseMark("JHN", 3, 16, addedAt = "2026-12-19T06:00:00Z"), store.marks.value.getValue(john316))
    }

    @Test
    fun removedMarkStaysRemoved() = withDirectory { directory ->
        val store = MarkStore(directory) { time }
        store.update(john316)
        store.remove(john316)
        assertTrue(MarkStore(directory).also { it.load() }.marks.value.isEmpty())
    }

    @Test
    fun simultaneousChangesAreAllKept() = withDirectory { directory ->
        val store = MarkStore(directory) { time }
        (1..40).map { verse -> launch(Dispatchers.IO) { store.update(VerseRef("PSA", 119, verse)) } }.joinAll()
        assertEquals((1..40).toSet(), MarkStore(directory).also { it.load() }.marks.value.keys.map { it.verse }.toSet())
    }

    @Test
    fun unreadableFileIsKeptAsideNotOverwritten() = withDirectory { directory ->
        for (damaged in listOf("{\"version\":1,\"marks\":[{\"bo", "{\"version\":2,\"marks\":[]}")) {
            markFile(directory).writeText(damaged)
            time = time.plusSeconds(1)
            val store = MarkStore(directory) { time }
            assertFalse(store.load())
            store.update(john316)
            val kept = directory.listFiles()!!.filter { "unreadable" in it.name }
            assertTrue(kept.any { it.readText() == damaged })
            assertEquals(setOf(john316), MarkStore(directory).also { it.load() }.marks.value.keys)
        }
    }

    @Test
    fun fileThatCannotBeReadBlocksChanges() = withDirectory { directory ->
        // A directory in the file's place fails to read without being malformed.
        File(markFile(directory), "keep").apply { parentFile!!.mkdirs(); writeText("x") }
        val store = MarkStore(directory) { time }
        assertFailsWith<IOException> { store.load() }
        assertFailsWith<IOException> { store.update(john316) }
        assertTrue(store.marks.value.isEmpty())
        assertTrue(File(markFile(directory), "keep").exists())
    }

    @Test
    fun failedWriteLeavesMarksUnchanged() = withDirectory { directory ->
        val store = MarkStore(directory) { time }
        store.update(john316)
        assertTrue(directory.setWritable(false))
        try {
            assertFailsWith<IOException> { store.remove(john316) }
        } finally {
            directory.setWritable(true)
        }
        assertEquals(setOf(john316), store.marks.value.keys)
        assertEquals(setOf(john316), MarkStore(directory).also { it.load() }.marks.value.keys)
    }

    @Test
    fun tagsAreCleanedSplitAndDeduplicated() {
        assertEquals(listOf("faith", "the new birth", "hope"), parseTags(" #Faith, the  New birth,, faith ,#hope, # "))
        assertEquals(emptyList(), parseTags("  "))
    }

    private fun markFile(directory: File) = File(directory, "verse-marks-v1.json")

    private fun withDirectory(block: suspend kotlinx.coroutines.CoroutineScope.(File) -> Unit) {
        val directory = createTempDirectory("marks-test-").toFile()
        try {
            runBlocking { block(directory) }
        } finally {
            directory.deleteRecursively()
        }
    }
}
