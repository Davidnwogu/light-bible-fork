package com.lightbible.reader

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.ViewModelStore
import com.lightbible.reader.data.BibleRepository
import com.lightbible.reader.data.MarkStore
import com.lightbible.reader.data.ReadingLocation
import com.lightbible.reader.data.VerseMark
import com.lightbible.reader.data.VerseRef
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout

@OptIn(ExperimentalCoroutinesApi::class)
class BibleViewModelTest {
    @Test
    fun savedUnlistedTranslationSwitchesToKjvAndKeepsReadingPosition() = runBlocking {
        withReader(ReadingLocation("BSB", "REV", 2)) { create ->
            val model = create(::response)
            model.awaitPassage("REV", 2)
            assertEquals(ReadingLocation("eng_kjv", "REV", 2), model.state.value.location)
            assertEquals("eng_kjv", model.state.value.passage?.translation?.id)
            val reopened = create(::response)
            reopened.awaitPassage("REV", 2)
            assertEquals(ReadingLocation("eng_kjv", "REV", 2), reopened.state.value.location)
        }
    }

    @Test
    fun latestChapterSelectionWinsAndSurvivesReopening() = runBlocking {
        withReader { create ->
            val started = CompletableDeferred<Unit>()
            val blocked = CompletableDeferred<Unit>()
            val model = create { url ->
                if (url.endsWith("GEN/2.json")) { started.complete(Unit); blocked.await() }
                response(url)
            }
            model.awaitPassage("GEN", 1)
            model.open(ReadingLocation("eng_kjv", "GEN", 2))
            withTimeout(10_000) { started.await() }
            model.open(ReadingLocation("eng_kjv", "REV", 3))
            model.awaitPassage("REV", 3)
            blocked.complete(Unit)
            assertEquals(ReadingLocation("eng_kjv", "REV", 3), model.state.value.location)
            // A new view model reads the real persisted DataStore, not the old model's state.
            create(::response).awaitPassage("REV", 3)
        }
    }

    @Test
    fun navigationUsesBookChapterBoundsAndStopsAtBothEnds() = runBlocking {
        withReader { create ->
            val model = create(::response)
            model.awaitPassage("GEN", 1)
            assertNull(model.adjacentChapter(-1))
            model.open(ReadingLocation("eng_kjv", "GEN", 2))
            model.awaitPassage("GEN", 2)
            assertEquals(ReadingLocation("eng_kjv", "REV", 2), model.adjacentChapter(1))
            model.open(model.adjacentChapter(1)!!)
            model.awaitPassage("REV", 2)
            assertEquals(ReadingLocation("eng_kjv", "GEN", 2), model.adjacentChapter(-1))
            model.open(ReadingLocation("eng_kjv", "REV", 3))
            model.awaitPassage("REV", 3)
            assertNull(model.adjacentChapter(1))
        }
    }

    @Test
    fun verseTargetWaitsForItsChapterAndClearsOnceReached() = runBlocking {
        withReader { create ->
            val requests = mutableListOf<String>()
            val model = create { url -> synchronized(requests) { requests += url }; response(url) }
            model.awaitPassage("GEN", 1)
            model.openVerse(VerseRef("REV", 3, 20))
            model.awaitPassage("REV", 3)
            assertEquals(20, model.state.value.targetVerse)
            model.targetReached()
            assertNull(model.state.value.targetVerse)
            // The chapter is already open, so only the target changes.
            val before = synchronized(requests) { requests.size }
            model.openVerse(VerseRef("REV", 3, 5))
            assertEquals(5, model.state.value.targetVerse)
            assertEquals("REV", model.state.value.passage?.book?.id)
            assertEquals(before, synchronized(requests) { requests.size })
            // Ordinary navigation drops a target that was never reached.
            model.open(ReadingLocation("eng_kjv", "GEN", 1))
            model.awaitPassage("GEN", 1)
            assertNull(model.state.value.targetVerse)
        }
    }

    @Test
    fun verseTargetIsDroppedWhenItsChapterDoesNotExist() = runBlocking {
        withReader { create ->
            val model = create(::response)
            model.awaitPassage("GEN", 1)
            model.openVerse(VerseRef("REV", 99, 7))
            model.awaitPassage("REV", 3)
            assertNull(model.state.value.targetVerse)
        }
    }

    @Test
    fun markMadeInOneTranslationShowsInAnotherAndOutlivesReopeningAndDownloads() = runBlocking {
        withReader { create ->
            val ref = VerseRef("GEN", 1, 1)
            val model = create(::response)
            model.awaitPassage("GEN", 1)
            model.addTags(ref, "#Creation, beginnings")
            model.setNote(ref, "In the beginning")
            model.awaitMark { it[ref]?.note == "In the beginning" }
            model.open(ReadingLocation("eng_asv", "GEN", 1))
            withTimeout(10_000) { model.state.first { !it.loading && it.passage?.translation?.id == "eng_asv" } }
            assertEquals(listOf("creation", "beginnings"), model.marks.value[ref]?.tags)
            model.removeDownload("eng_asv")
            withTimeout(10_000) { model.state.first { it.downloadMessage?.startsWith("Removed") == true } }

            val reopened = create(::response)
            reopened.awaitMark { it[ref]?.tags == listOf("creation", "beginnings") }
            reopened.toggleTag(ref, "creation")
            reopened.awaitMark { it[ref]?.tags == listOf("beginnings") }
            reopened.removeMark(ref)
            reopened.awaitMark { it.isEmpty() }
        }
    }

    @Test
    fun emptyNoteOrTagDoesNotHighlightAVerse() = runBlocking {
        withReader { create ->
            val model = create(::response)
            model.awaitPassage("GEN", 1)
            model.setNote(VerseRef("GEN", 1, 1), "  ")
            model.addTags(VerseRef("GEN", 1, 2), " # ")
            model.highlight(VerseRef("GEN", 1, 3))
            model.awaitMark { it.isNotEmpty() }
            assertEquals(setOf(VerseRef("GEN", 1, 3)), model.marks.value.keys)
        }
    }

    @Test
    fun unreadableHighlightsAreReportedAndReadingStillWorks() = runBlocking {
        withReader(savedMarks = "not json") { create ->
            val model = create(::response)
            model.awaitPassage("GEN", 1)
            withTimeout(10_000) { model.state.first { it.markMessage != null } }
            assertTrue(model.marks.value.isEmpty())
        }
    }

    private suspend fun BibleViewModel.awaitMark(condition: (Map<VerseRef, VerseMark>) -> Boolean) {
        withTimeout(10_000) { marks.first(condition) }
    }

    private suspend fun BibleViewModel.awaitPassage(book: String, chapter: Int) {
        withTimeout(10_000) {
            state.first { !it.loading && it.passage?.book?.id == book && it.passage.number == chapter }
        }
    }

    private suspend fun withReader(
        initialLocation: ReadingLocation? = null,
        savedMarks: String? = null,
        block: suspend (create: (suspend (String) -> String) -> BibleViewModel) -> Unit,
    ) {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val directory = createTempDirectory("bible-reader-test-").toFile()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val preferences = PreferenceDataStoreFactory.create(scope = scope) { File(directory, "reader.preferences_pb") }
        val models = ViewModelStore()
        try {
            savedMarks?.let { File(directory, "verse-marks-v1.json").writeText(it) }
            initialLocation?.let { location ->
                preferences.edit {
                    it[stringPreferencesKey("translation")] = location.translationId
                    it[stringPreferencesKey("book")] = location.bookId
                    it[intPreferencesKey("chapter")] = location.chapter
                }
            }
            block { fetch ->
                models.clear()
                BibleViewModel(BibleRepository(directory) { url, _ -> fetch(url) }, preferences, MarkStore(directory)).also {
                    models.put("reader", it)
                }
            }
        } finally {
            models.clear()
            scope.coroutineContext.job.cancelAndJoin()
            Dispatchers.resetMain()
            directory.deleteRecursively()
        }
    }

    private fun response(url: String): String {
        val id = url.removePrefix("https://bible.helloao.org/api/").substringBefore('/')
        val translation = """{"id":"$id","name":"$id","language":"eng"}"""
        val genesis = """{"id":"GEN","name":"Genesis","firstChapterNumber":1,"lastChapterNumber":2}"""
        val revelation = """{"id":"REV","name":"Revelation","firstChapterNumber":2,"lastChapterNumber":3}"""
        if (url.endsWith("books.json")) return """{"translation":$translation,"books":[$genesis,$revelation]}"""
        val book = if ("/GEN/" in url) genesis else revelation
        val chapter = url.substringAfterLast('/').substringBefore('.').toInt()
        return """{"translation":$translation,"book":$book,"chapter":{"number":$chapter,"content":[{"type":"verse","number":1,"content":["Reading $chapter"]}]}}"""
    }
}
