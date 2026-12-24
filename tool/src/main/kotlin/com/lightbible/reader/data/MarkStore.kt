package com.lightbible.reader.data

import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A verse in any translation. */
data class VerseRef(val book: String, val chapter: Int, val verse: Int)

/** A highlighted verse with its tags and note. Never names a translation, so it shows in all of them. */
@Serializable
data class VerseMark(
    val book: String,
    val chapter: Int,
    val verse: Int,
    val tags: List<String> = emptyList(),
    val note: String = "",
    /** UTC, ISO 8601. Set when the verse is first highlighted and never changed. */
    val addedAt: String,
) {
    val ref get() = VerseRef(book, chapter, verse)
    val hasDetails get() = tags.isNotEmpty() || note.isNotBlank()
}

@Serializable
private data class MarkFile(val version: Int = 1, val marks: List<VerseMark> = emptyList())

/** Splits on commas, so "Faith, #hope" gives two tags. */
internal fun parseTags(text: String): List<String> = text.split(',')
    .map { it.trim().trimStart('#').trim().lowercase().replace(Regex("\\s+"), " ") }
    .filter { it.isNotEmpty() }
    .distinct()

/**
 * Highlights, tags and notes in one app-private file, apart from the translation cache.
 * Changes are serialised, and [marks] only changes once the file has been written.
 */
class MarkStore(filesDir: File, private val now: () -> Instant = Instant::now) {
    private val file = File(filesDir, "verse-marks-v1.json")
    private val mutex = Mutex()
    private val mutableMarks = MutableStateFlow<Map<VerseRef, VerseMark>>(emptyMap())
    private var loaded = false

    val marks = mutableMarks.asStateFlow()

    /**
     * Returns false if the saved file was unreadable. It is then kept under another name and the
     * store starts empty. Throws if it can't be read or kept, and changes stay blocked until a
     * later call succeeds, so saved marks are never overwritten.
     */
    suspend fun load(): Boolean = exclusive { loadLocked() }

    /** Highlights [ref] if it isn't yet, then applies [change] to its tags or note. */
    suspend fun update(ref: VerseRef, change: (VerseMark) -> VerseMark = { it }) = exclusive {
        if (!loaded) loadLocked()
        val current = mutableMarks.value
        val existing = current[ref]
            ?: VerseMark(ref.book, ref.chapter, ref.verse, addedAt = now().truncatedTo(ChronoUnit.SECONDS).toString())
        val changed = change(existing)
        save(current + (ref to existing.copy(tags = changed.tags.distinct(), note = changed.note.trim())))
    }

    suspend fun remove(ref: VerseRef) = exclusive {
        if (!loaded) loadLocked()
        if (ref in mutableMarks.value) save(mutableMarks.value - ref)
    }

    private fun loadLocked(): Boolean {
        if (loaded) return true
        if (!file.exists()) {
            loaded = true
            return true
        }
        val text = file.readText()
        val saved = try {
            json.decodeFromString<MarkFile>(text).also { require(it.version == 1) { "Unknown version" } }
        } catch (_: IllegalArgumentException) { // Includes SerializationException.
            val kept = File(file.parentFile, "verse-marks-v1.unreadable-${now().toEpochMilli()}.json")
            if (kept.exists() || !file.renameTo(kept)) throw IOException("Cannot keep unreadable highlights")
            loaded = true
            return false
        }
        mutableMarks.value = saved.marks.associateBy { it.ref }
        loaded = true
        return true
    }

    private fun save(marks: Map<VerseRef, VerseMark>) {
        atomicWrite(file, json.encodeToString(MarkFile.serializer(), MarkFile(marks = marks.values.sortedBy { it.addedAt })))
        mutableMarks.value = marks
    }

    // A change that has started is finished even if the screen that asked for it closes.
    private suspend fun <T> exclusive(block: () -> T): T = withContext(Dispatchers.IO + NonCancellable) {
        mutex.withLock { block() }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }
    }
}
