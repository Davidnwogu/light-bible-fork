package com.lightbible.reader

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.lightbible.reader.data.BibleRepository
import com.lightbible.reader.data.MarkStore
import com.lightbible.reader.data.Passage
import com.lightbible.reader.data.ReadingLocation
import com.lightbible.reader.data.Testament
import com.lightbible.reader.data.Translation
import com.lightbible.reader.data.VerseRef
import com.lightbible.reader.data.isOnlineOnlyTranslation
import com.lightbible.reader.data.nearestVerse
import com.lightbible.reader.data.translationAbbreviation
import com.lightbible.reader.data.withoutBlankLines
import com.thelightphone.sdk.InitialScreen
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.rememberKeyboardOptions
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcon
import com.thelightphone.sdk.ui.LightIconConfiguration
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightScrollView
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextField
import com.thelightphone.sdk.ui.LightTextInputEditor
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

@InitialScreen
class BibleScreen(activity: SealedLightActivity) : LightScreen<Unit, BibleViewModel>(activity) {
    override val viewModelClass = BibleViewModel::class.java
    override fun createViewModel() = BibleViewModel(
        BibleRepository(lightContext.filesDir), lightContext.dataStore, MarkStore(lightContext.filesDir),
    )

    // Kept here because another screen on top removes this one from composition, and its scroll position.
    private var scroll = ReadingLocation("", "", 0) to ScrollState(0)

    private fun scrollFor(location: ReadingLocation): ScrollState {
        if (scroll.first != location) scroll = location to ScrollState(0)
        return scroll.second
    }

    // Also kept here, so that going back from the chapter grid returns to the open dropdown.
    private var pickingBook by mutableStateOf(false)
    private var openTestament by mutableStateOf<Testament?>(null)

    private fun togglePicker() {
        pickingBook = !pickingBook
        openTestament = null
    }

    @Composable
    override fun Content() {
        val state by viewModel.state.collectAsState()
        BibleTheme {
            Column(Modifier.fillMaxSize().background(LightThemeTokens.colors.background)) {
                ReaderBar(
                    book = state.passage?.book?.name ?: bookName(state.location.bookId),
                    chapter = state.location.chapter,
                    version = translationAbbreviation(state.location.translationId),
                    picking = pickingBook,
                    onPassage = ::togglePicker.takeIf { pickingBook || (state.books.isNotEmpty() && !state.loading) },
                    onVersion = { navigateTo({ TranslationsScreen(it, viewModel) }) }.takeIf { state.ready },
                    onMenu = { navigateTo({ SettingsScreen(it, viewModel) }) }.takeIf { state.ready },
                )
                if (pickingBook) {
                    BookPicker(state.books, state.location.bookId, openTestament, onOpen = { openTestament = it }) { book ->
                        navigateTo({ ChaptersScreen(it, viewModel, book, state.location) }) { verse ->
                            pickingBook = false
                            viewModel.goToVerse(verse)
                        }
                    }
                    return@Column
                }
                val swipeThreshold = with(LocalDensity.current) { 56.dp.toPx() }
                Column(Modifier.weight(1f).pointerInput(state.location, state.loading) {
                    var distance = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { distance = 0f },
                        onDragCancel = { distance = 0f },
                        onDragEnd = {
                            if (!state.loading && kotlin.math.abs(distance) > swipeThreshold) {
                                viewModel.adjacentChapter(if (distance < 0) 1 else -1)?.let(viewModel::open)
                            }
                        },
                        onHorizontalDrag = { change, amount -> change.consume(); distance += amount },
                    )
                }) {
                    when {
                        state.loading -> Message("Loading chapter…")
                        state.error != null -> LightScrollView(Modifier.fillMaxSize()) {
                            Message(state.error!!)
                            Action("Retry", enabled = state.ready) { viewModel.open(state.location, state.targetVerse) }
                            Action("Choose translation", enabled = state.ready) {
                                navigateTo({ TranslationsScreen(it, viewModel) })
                            }
                        }
                        else -> state.passage?.let { passage ->
                            key(state.location) {
                                val density = LocalDensity.current
                                val scale = listOf(0.85f, 1f, 1.25f)[state.fontSize]
                                CompositionLocalProvider(
                                    LocalDensity provides Density(density.density, density.fontScale * scale),
                                    LocalLayoutDirection provides if (passage.translation.textDirection == "rtl") LayoutDirection.Rtl else LayoutDirection.Ltr,
                                ) {
                                    PassageText(passage, state.targetVerse, scrollFor(state.location))
                                }
                            }
                        }
                    }
                }
                ChapterBar(
                    onPrevious = viewModel.adjacentChapter(-1)?.takeIf { !state.loading }?.let { { viewModel.open(it) } },
                    onNext = viewModel.adjacentChapter(1)?.takeIf { !state.loading }?.let { { viewModel.open(it) } },
                )
            }
        }
    }

    @Composable
    private fun PassageText(passage: Passage, target: Int?, scrollState: ScrollState) {
        val marks by viewModel.marks.collectAsState()
        val offsets = remember { mutableStateMapOf<Int, Int>() }
        LaunchedEffect(target) {
            if (target == null) return@LaunchedEffect
            val verse = nearestVerse(passage.verses, target)
            val offset = if (verse == null) 0 else snapshotFlow { offsets[verse] }.filterNotNull().first()
            scrollState.scrollTo(offset)
            viewModel.targetReached()
        }
        LightScrollView(Modifier.fillMaxSize(), scrollState = scrollState) {
            passage.verses.forEach { verse ->
                val number = verse.number
                if (number == null && verse.text.isBlank()) {
                    // A line break. As heading text it would take two empty lines.
                    Spacer(Modifier.height(8.dp))
                } else if (number == null) {
                    LightText(verse.text, LightTextVariant.Heading, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp))
                } else {
                    val ref = VerseRef(passage.book.id, passage.number, number)
                    val mark = marks[ref]
                    val text = withoutBlankLines(verse.text)
                    Column(
                        Modifier.fillMaxWidth()
                            .onPlaced { offsets[number] = it.positionInParent().y.roundToInt() }
                            .background(if (mark != null) highlightColor() else Color.Transparent)
                            .lightClickable(onClickLabel = "Highlight, note and tags") {
                                navigateTo({ VerseScreen(it, viewModel, ref, text) })
                            }
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        LightText("$number  $text", LightTextVariant.Copy)
                        if (mark?.hasDetails == true) LightText(mark.summary(), LightTextVariant.Superfine)
                    }
                }
            }
            passage.copyright?.let { Message(it) }
        }
    }
}

/** A null action shows the control dimmed and inactive. */
@Composable
private fun ReaderBar(
    book: String,
    chapter: Int,
    version: String,
    picking: Boolean,
    onPassage: (() -> Unit)?,
    onVersion: (() -> Unit)?,
    onMenu: (() -> Unit)?,
) {
    val height = 3f.gridUnitsAsDp()
    Row(Modifier.fillMaxWidth().height(height).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            // Only the book name gives way when space is short.
            Row(
                Modifier.weight(1f, fill = false).height(height).barAction(onPassage, if (picking) "Close book list" else "Choose book, chapter and verse"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LightText(book, LightTextVariant.Fine, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                LightText(" $chapter ", LightTextVariant.Fine, maxLines = 1)
                LightIcon(if (picking) LightIcons.UP else LightIcons.DOWN, size = 1f, contentDescription = null)
            }
            LightText(" · ", LightTextVariant.Fine, maxLines = 1)
            Box(Modifier.height(height).barAction(onVersion, "Choose translation"), contentAlignment = Alignment.Center) {
                LightText(version, LightTextVariant.Fine, maxLines = 1)
            }
        }
        BarIcon(LightIcons.ELLIPSES, "Menu", onMenu)
    }
}

/** Laid out like the SDK's LightBottomBar, which doesn't dim icons and makes only the icon itself tappable. */
@Composable
private fun ChapterBar(onPrevious: (() -> Unit)?, onNext: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 1f.gridUnitsAsDp()), horizontalArrangement = Arrangement.SpaceBetween) {
        BarIcon(LightIcons.BACK, "Previous chapter", onPrevious, units = 4f)
        BarIcon(LightIcons.ARROW_RIGHT, "Next chapter", onNext, units = 4f)
    }
}

@Composable
private fun BarIcon(icon: LightIconConfiguration, description: String, onClick: (() -> Unit)?, units: Float = 3f) {
    Box(
        Modifier.size(units.gridUnitsAsDp()).alpha(if (onClick == null) 0.35f else 1f).barAction(onClick, description),
        contentAlignment = Alignment.Center,
    ) {
        LightIcon(icon, size = 1.75f, contentDescription = description)
    }
}

private fun Modifier.barAction(onClick: (() -> Unit)?, label: String): Modifier =
    lightClickable(enabled = onClick != null, onClickLabel = label, role = Role.Button) { onClick?.invoke() }

// Child screens borrow the root reader's model; only the root owns its lifetime.
internal abstract class BibleChild<R>(activity: SealedLightActivity, protected val model: BibleViewModel) : SimpleLightScreen<R>(activity) {
    override fun onAppPause() { model.onAppPause() }
}

private class TranslationsScreen(activity: SealedLightActivity, model: BibleViewModel) : BibleChild<Unit>(activity, model) {
    private var query by mutableStateOf("")

    override fun willShow() { if (model.state.value.translations.isEmpty()) model.loadTranslations() }

    @Composable
    override fun Content() {
        val state by model.state.collectAsState()
        Page("Translation", onBack = { goBack() }) {
            LightTextField("English translations", query, "Name or abbreviation", onClick = {
                navigateTo({ TextScreen(it, model, "Find translation", query) }) { query = it }
            }, modifier = Modifier.padding(horizontal = 16.dp))
            if (state.loadingTranslations) Message("Loading translations…")
            state.catalogError?.let {
                Message(it)
                Action("Retry") { model.loadTranslations() }
            }
            val available = (state.translations +
                Translation(id = "ESV", name = "English Standard Version (API key required)")).distinctBy { it.id }
            val filtered = available.filter { "${it.id} ${it.name} ${it.englishName} ${it.languageName}".contains(query, ignoreCase = true) }
            LazyColumn(Modifier.weight(1f)) {
                if (filtered.isEmpty() && !state.loadingTranslations) item { Message("No matching translations.") }
                items(filtered, key = { it.id }) { translation ->
                    val availability = when {
                        isOnlineOnlyTranslation(translation.id) -> " · online"
                        translation.id in state.downloaded -> " · offline"
                        else -> ""
                    }
                    Action("${translation.name} (${translationAbbreviation(translation.id)})$availability") {
                        model.open(state.location.copy(translationId = translation.id))
                        goBack()
                    }
                }
            }
        }
    }
}

private class SettingsScreen(activity: SealedLightActivity, model: BibleViewModel) : BibleChild<Unit>(activity, model) {
    @Composable
    override fun Content() {
        val state by model.state.collectAsState()
        Page("Menu", onBack = { goBack() }) {
            LightScrollView(Modifier.weight(1f)) {
                Action("Highlights") {
                    navigateTo({ MarksScreen(it, model) }) { ref -> model.openVerse(ref); goBack() }
                }
                Action("Translation: ${translationAbbreviation(state.location.translationId)}") { navigateTo({ TranslationsScreen(it, model) }) }
                Message("Reading text size")
                listOf("Small", "Medium", "Large").forEachIndexed { index, label ->
                    Action(if (index == state.fontSize) "$label ✓" else label) { model.setFontSize(index) }
                }
                Action(if (state.lightBackground) "Background: white" else "Background: black") { model.toggleBackground() }
                Action("Offline downloads") { navigateTo({ DownloadsScreen(it, model) }) }
                Action(if (state.esvConfigured) "Replace ESV API key" else "Set ESV API key") {
                    navigateTo({ TextScreen(it, model, "ESV API key", "") }) { model.setEsvKey(it) }
                }
                if (state.esvConfigured) Action("Forget ESV API key") { model.setEsvKey("") }
                Message("ESV requires your own Crossway API key and an internet connection. ESV passages are never downloaded or cached.")
                Action("Privacy and about") { navigateTo({ AboutScreen(it, model) }) }
                state.downloadMessage?.let { Message(it) }
            }
        }
    }
}

private class DownloadsScreen(activity: SealedLightActivity, model: BibleViewModel) : BibleChild<Unit>(activity, model) {
    @Composable
    override fun Content() {
        val state by model.state.collectAsState()
        var removing by remember { mutableStateOf<String?>(null) }
        Page("Offline reading", onBack = { goBack() }) {
            LightScrollView(Modifier.weight(1f)) {
                Message("Download the selected translation over Wi-Fi. Leaving the app, loading the translation list, or opening another chapter pauses the download. Retry resumes saved chapters.")
                if (state.downloading != null) {
                    Message("${translationAbbreviation(state.downloading!!)}: ${state.progress.first} / ${state.progress.second} chapters")
                    Action("Pause download") { model.cancelDownload() }
                } else if (isOnlineOnlyTranslation(state.location.translationId)) {
                    Message("${translationAbbreviation(state.location.translationId)} is online-only. Select KJV or ASV to download.")
                } else {
                    Action("Download ${translationAbbreviation(state.location.translationId)}") { model.download() }
                }
                state.downloadMessage?.let { Message(it) }
                Message("Downloaded translations")
                if (state.downloaded.isEmpty()) Message("No complete downloads yet. KJV and ASV chapters you have read are also cached automatically. Other translations are never cached.")
                state.downloaded.forEach { id ->
                    val abbreviation = translationAbbreviation(id)
                    Action("Read $abbreviation") { model.open(state.location.copy(translationId = id)); goBack() }
                    if (removing == id) {
                        Message("Remove all cached $abbreviation chapters from this device?")
                        Action("Confirm removal", enabled = state.downloading == null) { model.removeDownload(id); removing = null }
                        Action("Keep download") { removing = null }
                    } else {
                        Action("Remove $abbreviation", enabled = state.downloading == null) { removing = id }
                    }
                }
            }
        }
    }
}

private class TextScreen(activity: SealedLightActivity, model: BibleViewModel, private val title: String, private val initialValue: String) : BibleChild<String>(activity, model) {
    @Composable
    override fun Content() = BibleTheme {
        LightTextInputEditor(
            title = title,
            state = rememberTextFieldState(initialValue),
            onSubmit = { goBack(it.toString()) },
            onBack = { goBack() },
            keyboardOptionsFlow = rememberKeyboardOptions(),
            singleLine = true,
            autoCapitalize = false,
            submitLabel = "SAVE",
        )
    }
}

private class AboutScreen(activity: SealedLightActivity, model: BibleViewModel) : BibleChild<Unit>(activity, model) {
    @Composable
    override fun Content() = Page("About Bible Fork", onBack = { goBack() }) {
        LightScrollView(Modifier.weight(1f)) {
            Message("Bible Fork 0.1.0 · Open source · No ads or analytics")
            Message("A personal fork of light-bible by natemollica-nm, used under the MIT License. The original author's project doesn't support this version.")
            Message("Highlights, tags and notes stay in app-private storage on this phone and are never sent anywhere. They are kept when you remove a download, and deleted if you uninstall the tool.")
            Message("KJV and ASV book lists and uncached chapters are requested over HTTPS from bible.helloao.org. The provider receives your IP address and requested translation and chapter. Downloaded chapters are read locally.")
            Message("NIV, NLT, and NKJV are provided online through API.Bible via light-bible-api.nathanmollica.workers.dev. No API key is needed on your phone for these translations. Passages are not cached or available for download.")
            Message("Cloudflare receives your IP address and requested chapter. The service retains IP counters for its last active minute, replaced on the next minute's first request, and monthly request totals to enforce shared reading limits. API.Bible receives the service's requests. No application request logs are kept.")
            Message("If you enable ESV, your API key and passage requests go only to api.esv.org over HTTPS. The key is saved in this app's private settings until you forget it. ESV passages remain in memory only.")
            Message("Reading position, text size, and downloads stay in app-private storage. Device backup behavior is controlled by Android and the Light SDK. Haptics follow your LightOS preference.")
            Message("Bible texts retain their respective copyright and license terms. NIV, NLT, and NKJV use is subject to API.Bible and publisher terms; ESV use is subject to Crossway's API terms. This tool is not affiliated with these publishers or HelloAO.")
            Message("Built with the Light SDK. SDK compatibility is not Light approval; only Light can approve and sign a Tool Library release.")
        }
    }
}

@Composable
internal fun BibleTheme(content: @Composable () -> Unit) {
    val colors by LightThemeController.colors.collectAsState()
    LightTheme(colors = colors, content = content)
}

@Composable
internal fun Page(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) = BibleTheme {
    Column(Modifier.fillMaxSize().background(LightThemeTokens.colors.background)) {
        LightTopBar(
            leftButton = LightBarButton.LightIcon(LightIcons.BACK, contentDescription = "Back", onClick = onBack),
            center = LightTopBarCenter.Text(title),
        )
        content()
    }
}

@Composable
internal fun Message(text: String) = LightText(text, LightTextVariant.Detail, Modifier.padding(16.dp))

@Composable
internal fun Action(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, underline: Boolean = false, onClick: () -> Unit) {
    LightText(
        text = text, variant = LightTextVariant.Copy, lighten = !enabled, underline = underline,
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp)
            .lightClickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
    )
}
