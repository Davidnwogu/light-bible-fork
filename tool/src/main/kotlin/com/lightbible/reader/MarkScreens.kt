package com.lightbible.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.davidnwogu.texteditor.LongFormEditor
import com.davidnwogu.texteditor.LongFormEditorState
import com.lightbible.reader.data.ESV_BOOKS
import com.lightbible.reader.data.VerseMark
import com.lightbible.reader.data.VerseRef
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.textentry.LightTextEditResult
import com.thelightphone.sdk.ui.LightIcon
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightScrollView
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.lightClickable

internal fun bookName(id: String): String = ESV_BOOKS.find { it.id == id }?.name ?: id
internal fun VerseRef.title(): String = "${bookName(book)} $chapter:$verse"
internal fun VerseMark.summary(): String =
    (tags.map { "#$it" } + listOfNotNull("note".takeIf { note.isNotBlank() })).joinToString("  ")

/** One verse: highlight it, write a note, choose tags. */
internal class VerseScreen(
    activity: SealedLightActivity,
    model: BibleViewModel,
    private val ref: VerseRef,
    private val text: String,
) : BibleChild<Unit>(activity, model) {
    private var confirming by mutableStateOf(false)

    @Composable
    override fun Content() {
        val state by model.state.collectAsState()
        val marks by model.marks.collectAsState()
        val mark = marks[ref]
        Page(ref.title(), onBack = { goBack() }) {
            LightScrollView(Modifier.weight(1f)) {
                state.markMessage?.let { Message(it) }
                LightText(text, LightTextVariant.Paragraph, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                when {
                    mark == null -> Action("Highlight") { model.highlight(ref) }
                    confirming -> {
                        Message("This also deletes the verse's note and tags.")
                        Action("Remove highlight, note and tags") { model.removeMark(ref); confirming = false }
                        Action("Keep") { confirming = false }
                    }
                    else -> Action("Remove highlight") {
                        if (mark.hasDetails) confirming = true else model.removeMark(ref)
                    }
                }
                Action(if (mark?.note.isNullOrBlank()) "Add note" else "Edit note") {
                    navigateTo({ NoteScreen(it, model, ref, saved = mark?.note.orEmpty()) })
                }
                mark?.note?.takeIf { it.isNotBlank() }?.let { Message(it) }
                Action("Tags") { navigateTo({ TagsScreen(it, model, ref) }) }
                mark?.tags?.takeIf { it.isNotEmpty() }?.let { tags -> Message(tags.joinToString("  ") { "#$it" }) }
                mark?.let { Message("Added ${it.addedAt.substringBefore('T')}") }
            }
        }
    }
}

/**
 * Whether closing the editor would lose text. [cleared] is what CLEAR removed, if nothing was typed
 * since: that tap may have been a mistake. Spaces around a note aren't saved, so they don't count.
 */
internal fun hasUnsavedNote(saved: String, typed: String, cleared: String? = null): Boolean {
    val atStake = typed.ifBlank { cleared.orEmpty() }.trim()
    return atStake.isNotEmpty() && atStake != saved.trim()
}

/** A verse's note in the shared editor. Closing it with unsaved text asks first. */
private class NoteScreen(
    private val activity: SealedLightActivity,
    model: BibleViewModel,
    private val ref: VerseRef,
    private val saved: String,
) : BibleChild<Unit>(activity, model) {
    private val editor = LongFormEditorState(saved)
    private var confirming by mutableStateOf(false)
    private var closed = false

    // Once only: a double tap would also close the verse behind this screen.
    private fun close(save: Boolean = false) {
        if (closed) return
        closed = true
        if (save) model.setNote(ref, editor.text.text.toString())
        goBack()
    }

    @Composable
    override fun Content() {
        if (confirming) Page("Discard changes?", onBack = { confirming = false }) {
            Message("What you typed isn't saved.")
            Action("Discard") { close() }
            Action("Keep writing") { confirming = false }
        } else BibleTheme {
            LongFormEditor(
                title = "Note",
                state = editor,
                vibrator = activity.vibrator,
                onSubmit = { close(save = true) },
                onClose = {
                    if (hasUnsavedNote(saved, editor.text.text.toString(), editor.clearedText)) confirming = true else close()
                },
            )
        }
    }
}

private class TagsScreen(activity: SealedLightActivity, model: BibleViewModel, private val ref: VerseRef) : BibleChild<Unit>(activity, model) {
    // A tag switched off here stays listed until the screen closes, so it can be switched back on.
    private var listed by mutableStateOf(emptySet<String>())

    @Composable
    override fun Content() {
        val state by model.state.collectAsState()
        val marks by model.marks.collectAsState()
        val known = marks.values.flatMap { it.tags }.toSet()
        LaunchedEffect(known) { listed = listed + known }
        Page("Tags", onBack = { goBack() }) {
            state.markMessage?.let { Message(it) }
            Action("New tag") {
                editText("New tag", "", singleLine = true, autoCapitalize = false, submitLabel = "ADD") {
                    if (it is LightTextEditResult.Submitted) model.addTags(ref, it.text)
                }
            }
            LazyColumn(Modifier.weight(1f)) {
                items((listed + known).sorted(), key = { it }) { tag ->
                    val selected = tag in marks[ref]?.tags.orEmpty()
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .lightClickable(role = Role.Checkbox) { model.toggleTag(ref, tag) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        LightText("#$tag", LightTextVariant.Copy, Modifier.weight(1f))
                        LightIcon(
                            if (selected) LightIcons.SELECT_ON else LightIcons.SELECT_OFF,
                            contentDescription = if (selected) "Selected" else "Not selected",
                        )
                    }
                }
            }
        }
    }
}

/** Every highlighted verse, newest first. Returns the one to open. */
internal class MarksScreen(activity: SealedLightActivity, model: BibleViewModel) : BibleChild<VerseRef>(activity, model) {
    private var tag by mutableStateOf<String?>(null)

    @Composable
    override fun Content() {
        val state by model.state.collectAsState()
        val marks by model.marks.collectAsState()
        Page("Highlights", onBack = { goBack() }) {
            state.markMessage?.let { Message(it) }
            val tags = marks.values.flatMap { it.tags }.distinct().sorted()
            if (tags.isNotEmpty()) Action(tag?.let { "Tag: #$it" } ?: "All tags") {
                navigateTo({ TagFilterScreen(it, model, tags) }) { chosen -> tag = chosen.ifEmpty { null } }
            }
            val shown = marks.values.filter { tag == null || tag in it.tags }.sortedByDescending { it.addedAt }
            LazyColumn(Modifier.weight(1f)) {
                if (shown.isEmpty()) item { Message("No highlights yet. Tap a verse while reading to add one.") }
                items(shown, key = { it.ref.toString() }) { mark ->
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .lightClickable(role = Role.Button) { goBack(mark.ref) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        LightText(mark.ref.title(), LightTextVariant.Copy)
                        if (mark.note.isNotBlank()) LightText(mark.note, LightTextVariant.Detail, maxLines = 2)
                        val details = (listOf(mark.addedAt.substringBefore('T')) + mark.tags.map { "#$it" }).joinToString("  ")
                        LightText(details, LightTextVariant.Superfine, lighten = true)
                    }
                }
            }
        }
    }
}

/** Returns the chosen tag, or an empty string for all. */
private class TagFilterScreen(activity: SealedLightActivity, model: BibleViewModel, private val tags: List<String>) : BibleChild<String>(activity, model) {
    @Composable
    override fun Content() = Page("Filter by tag", onBack = { goBack() }) {
        LazyColumn(Modifier.weight(1f)) {
            item { Action("All tags") { goBack("") } }
            items(tags) { Action("#$it") { goBack(it) } }
        }
    }
}
