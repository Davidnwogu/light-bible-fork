# Phase 1: reader space, quicker navigation, highlights

Date: 2026-12-19. Fork of [natemollica-nm/light-bible](https://github.com/natemollica-nm/light-bible)
at `ce2f445`, for personal use on a Light Phone III.

## Goal

Keep upstream's reading, translations, downloads and hosted service. Add more reading space,
quicker navigation, and highlights, tags and notes that stay on the phone and apply to every
translation. Publishing, a website and a mind map are out of scope.

## SDK facts relied on (checked at v0.4.7)

- The manifest, namespace and application id come from `tool/lighttool.toml`.
- `LightTopBar` takes one left and one right button, so the reader draws its own bar from
  `LightIcon`, `LightText` and `lightClickable`.
- `LightTextInputEditor` renamed `initialCaps` to `autoCapitalize`.
- Leaving a screen removes it from composition, so `rememberScrollState` loses its position.
- kotlinx-serialization is on the dependency allow-list. No new dependency is needed.

## Design

### Identity

`com.davidnwogu.biblefork`, label "Bible Fork", version 0.1.0 (1). The Kotlin package stays
`com.lightbible.reader`, so upstream changes still merge.

### Reader

Top bar: `John 3 · KJV` on the left, menu icon on the right. Then the text, then previous and next
arrows in a bottom bar. (The arrows were first built into the top bar; moved at the owner's request.)

- Tapping the book and chapter opens book selection. Tapping the version opens translations.
- The arrows are dimmed and inactive while loading or at either end of the Bible. The SDK's
  `LightBottomBar` (v0.4.7) doesn't dim icons, so the reader draws this bar itself.
- A long book name is shortened; the chapter and version always stay visible.
- Line breaks in the source text are a small gap, not two empty heading lines.
- The separate book row is gone. Swiping between chapters stays.
- Opening another screen and coming back keeps the scroll position.

### Navigation

Books → chapter grid → verse grid → reader at that verse.

- Books: Old and New Testament dropdowns over the reader, below its top bar, not a separate
  screen. Tapping the passage opens and closes them. Both start closed, so either is one tap with
  no scrolling, and opening one closes the other. The bottom bar is hidden meanwhile.
- Chapter and verse grids: six columns, whole cell tappable, current chapter underlined,
  highlighted verses shaded.
- Picking a chapter starts loading it, because verse numbers come from the chapter itself. Going
  back from the verse grid leaves that chapter open. This avoids fetching online translations twice.
- Verse 1 means the top of the chapter, including its heading.
- If a translation omits the chosen verse, the reader goes to the nearest earlier one.

### Highlights, tags and notes

Tapping a verse opens its page: highlight on or off, note, tags.

One record per verse: `book`, `chapter`, `verse`, `tags`, `note`, `addedAt` (UTC, ISO 8601). The
translation isn't stored. A record means the verse is highlighted, so adding a tag or note
highlights it. `addedAt` is set once and kept when the note or tags change.

- Reader: a highlighted verse has a grey background, and its tags and a "note" marker in a small
  line below.
- Removing a highlight that has a note or tags asks first, since they go with it.
- Tags are trimmed, lower-cased, stripped of a leading `#` and de-duplicated. Tags used before
  are offered again.
- Menu → Highlights lists all records, newest first, and filters by tag. Tapping one opens it in
  the reader.

Storage is `filesDir/verse-marks-v1.json`, written to a temporary file and renamed. It is apart
from the translation cache, so removing a download never touches it.

## Failure cases

| Case | Behaviour |
|---|---|
| File can't be parsed | Renamed to `verse-marks-v1.unreadable-<time>.json`, never overwritten; start empty and say so |
| File can't be read or moved aside | Refuse changes, so existing data can't be replaced |
| Write fails | Keep the previous state and say the change wasn't saved |
| Two quick changes | Serialised, so neither is lost |
| Verse numbering differs between translations | The number is followed; a record for an omitted verse still appears in Highlights |

## Testing

JVM tests for storage, grouping, verse targeting and the view model, with fake responses and no
network. Screens are checked on the emulator.
