package com.lightbible.reader.data

private val NEW_TESTAMENT = setOf(
    "MAT", "MRK", "LUK", "JHN", "ACT", "ROM", "1CO", "2CO", "GAL", "EPH", "PHP", "COL", "1TH", "2TH",
    "1TI", "2TI", "TIT", "PHM", "HEB", "JAS", "1PE", "2PE", "1JN", "2JN", "3JN", "JUD", "REV",
)

enum class Testament(val title: String) {
    OLD("Old Testament"),
    NEW("New Testament"),
}

internal fun testamentOf(bookId: String): Testament = if (bookId in NEW_TESTAMENT) Testament.NEW else Testament.OLD

/** Testaments in reading order, leaving out any the translation has no books for. */
internal fun booksByTestament(books: List<Book>): List<Pair<Testament, List<Book>>> =
    Testament.entries.map { testament -> testament to books.filter { testamentOf(it.id) == testament } }
        .filter { (_, group) -> group.isNotEmpty() }

/**
 * Where to scroll for [wanted]: that verse, or the nearest earlier one when the translation omits
 * it. Null means the top of the chapter, which is also where verse 1 (and any heading) starts.
 */
internal fun nearestVerse(verses: List<Verse>, wanted: Int): Int? =
    if (wanted <= 1) null else verses.mapNotNull { it.number }.filter { it <= wanted }.maxOrNull()?.takeIf { it > 1 }

private val blankLines = Regex("\\s*\\n\\s*")

/** Some translations put an empty line after every line of poetry, which wastes the small screen. */
internal fun withoutBlankLines(text: String): String = text.replace(blankLines, "\n")
