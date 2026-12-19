package com.lightbible.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.lightbible.reader.data.Book
import com.lightbible.reader.data.ReadingLocation
import com.lightbible.reader.data.Testament
import com.lightbible.reader.data.booksByTestament
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.ui.LightIcon
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightScrollView
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable

private const val GRID_COLUMNS = 6

/**
 * The two testaments as dropdowns, shown over the reader below its top bar. At most one is open,
 * so the other stays in view or one scroll away.
 */
@Composable
internal fun ColumnScope.BookPicker(
    books: List<Book>,
    currentBookId: String,
    open: Testament?,
    onOpen: (Testament?) -> Unit,
    onPick: (Book) -> Unit,
) {
    // A new list per testament, so opening one starts at its top.
    key(open) {
        LazyColumn(Modifier.weight(1f)) {
            booksByTestament(books).forEach { (testament, group) ->
                item(key = testament) {
                    SectionHeader(testament.title, testament == open) { onOpen(testament.takeUnless { it == open }) }
                }
                if (testament == open) items(group, key = { it.id }) { book ->
                    Action(book.name, Modifier.padding(start = 16.dp), underline = book.id == currentBookId) { onPick(book) }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, open: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .lightClickable(role = Role.Button, onClickLabel = if (open) "Close" else "Open", onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LightText(title, LightTextVariant.Subheading, Modifier.weight(1f))
        LightIcon(if (open) LightIcons.UP else LightIcons.DOWN, size = 1.5f, contentDescription = null)
    }
}

/** Returns the chosen verse. The chapter itself is already open by then; see [VersesScreen]. */
internal class ChaptersScreen(
    activity: SealedLightActivity,
    model: BibleViewModel,
    private val book: Book,
    private val current: ReadingLocation,
) : BibleChild<Int>(activity, model) {
    @Composable
    override fun Content() = Page(book.name, onBack = { goBack() }) {
        NumberGrid(
            numbers = (book.firstChapterNumber..book.lastChapterNumber).toList(),
            label = "Chapter",
            underlined = current.chapter.takeIf { current.bookId == book.id },
        ) { chapter ->
            // Verse numbers come from the chapter itself, so it is opened now and fetched only once.
            model.openChapter(book.id, chapter)
            navigateTo({ VersesScreen(it, model, book, chapter) }) { verse -> goBack(verse) }
        }
    }
}

private class VersesScreen(
    activity: SealedLightActivity,
    model: BibleViewModel,
    private val book: Book,
    private val chapter: Int,
) : BibleChild<Int>(activity, model) {
    @Composable
    override fun Content() {
        val state by model.state.collectAsState()
        val marks by model.marks.collectAsState()
        Page("${book.name} $chapter", onBack = { goBack() }) {
            val passage = state.passage
            when {
                state.loading -> Message("Loading chapter…")
                state.error != null || passage == null -> {
                    Message(state.error ?: "This chapter isn't available.")
                    Action("Back to reader") { goBack(1) }
                }
                else -> NumberGrid(
                    numbers = passage.verses.mapNotNull { it.number }.distinct(),
                    label = "Verse",
                    shaded = marks.keys.filter { it.book == book.id && it.chapter == chapter }.map { it.verse }.toSet(),
                ) { goBack(it) }
            }
        }
    }
}

@Composable
private fun ColumnScope.NumberGrid(
    numbers: List<Int>,
    label: String,
    underlined: Int? = null,
    shaded: Set<Int> = emptySet(),
    onPick: (Int) -> Unit,
) {
    LightScrollView(Modifier.weight(1f).padding(start = 1f.gridUnitsAsDp())) {
        numbers.chunked(GRID_COLUMNS).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { number ->
                    Box(
                        Modifier.weight(1f).height(3.5f.gridUnitsAsDp()).padding(1.dp)
                            .background(if (number in shaded) highlightColor() else Color.Transparent)
                            .lightClickable(role = Role.Button, onClickLabel = "$label $number") { onPick(number) },
                        contentAlignment = Alignment.Center,
                    ) {
                        LightText("$number", LightTextVariant.Copy, underline = number == underlined)
                    }
                }
                repeat(GRID_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
internal fun highlightColor(): Color = LightThemeTokens.colors.content.copy(alpha = 0.22f)
