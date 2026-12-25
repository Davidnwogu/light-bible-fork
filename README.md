# Light Bible Fork

A personal fork of [natemollica-nm/light-bible](https://github.com/natemollica-nm/light-bible),
a distraction-free Bible reader for the Light Phone III, built in Kotlin/Compose with the
official [Light SDK](https://github.com/lightphone/light-sdk).

The fork aims for more reading space, quicker navigation, and highlights, tags and notes that
apply to every translation. See the
[phase 1 spec](docs/superpowers/specs/2026-12-19-phase-1-reader-and-highlights.md).
It installs as **Bible Fork** (`com.davidnwogu.biblefork`), next to the original.

**Status: for personal sideloading.** It isn't submitted to Light, and the original author
doesn't support it. For the version in Light's Tool Library, use the original.

## Features

- King James Version (KJV) and American Standard Version (ASV) from the
  [HelloAO Bible API](https://bible.helloao.org).
- NIV 2011, NLT, and NKJV through the hosted API.Bible service, with no key entry
  required on the phone. These editions are online-only and never cached.
- Passage, translation and menu in the top bar, previous/next arrows at the bottom; swipes also
  change chapter.
- Tap the passage for Old and New Testament dropdowns over the reader, then chapter and verse grids.
- Highlights, tags and notes: tap a verse. They are stored on the phone by book, chapter and
  verse, so they show in every translation. Menu → Highlights lists them and filters by tag.
  Notes have an editor that scrolls, with copy, paste, clear and bullet lists.
- Saved reading position, three text sizes, black/white background.
- Cache-first KJV/ASV reading and resumable, cancellable full-translation downloads.
- Optional ESV using the reader's own Crossway API key; ESV is online-only and
  never cached or offered for download.
- Light SDK navigation/back bar, keyboard, typography, and LightOS haptics.
- No ads, analytics, account registration, push notifications, or background jobs.

KJV is the default. Previously selected editions outside KJV, ASV, ESV, NIV,
NLT, and NKJV switch to KJV, keeping the book and chapter where available. Downloads of
retired editions are hidden, not deleted. Reader/settings/download labels use
standard abbreviations; provider IDs stay unchanged in requests and storage.

CSB, NASB, NRSV/NRSVue, MSG, and NIrV are not available through
the current integrations. Adding them requires a licensed content provider;
they are not shown as selectable editions or substituted with another text.
ESV continues to use the reader's phone-side key under
[Crossway's terms](https://api.esv.org/). Do not embed a shared key in the APK
or repository.

The [hosted service](scripts/hosted-bible/README.md) keeps the API.Bible key
server-side and enforces shared reading limits. Its public endpoint is
`https://light-bible-api.nathanmollica.workers.dev`; it is not a web reader.
Deployment does not establish publisher approval for Light Tool Library
distribution: confirm the API.Bible native-only analytics exemption applies
to that store before submission.

## Native development

The application lives entirely in `tool/`. Its identity, version, permissions, and
LightOS server are declared in `tool/lighttool.toml`: `com.davidnwogu.biblefork`, server
`com.lightos`. The Kotlin package is still `com.lightbible.reader`, to keep upstream
changes easy to merge.
The SDK generates the Android manifest; do not add a custom one.

Light Dashboard also requires the repository-root `gradle.properties` during
build preflight. Keep its `sdkGroup` and `sdkVersion` aligned with the SDK pinned
in `scripts/light-gradle.sh`; the ignored `.light-sdk/gradle.properties` used by
local builds does not replace this published submission file.

**This fork can't be built from this repo alone.** The note editor is a module from a private repo,
`light-text-editor`, which must be in `~/workspace/light-text-editor` (or `LIGHT_TEXT_EDITOR_DIR`). The
GitHub workflows that build the tool fail without it.

Prerequisites: Git, Java 17, and Android SDK platform 36/build-tools 36.0.0.
The existing `.mise.toml` installs the toolchain; `make deps` automates setup on
Linux orbs and accepts Android SDK licenses non-interactively.

```bash
make deps     # Install/cache tools and native debug build
make test     # Native unit tests, Android lint, SDK policy checks
make build    # Unsigned release APK (not an approved distribution)
make run      # Install debug APK on an attached Android device
```

`scripts/light-gradle.sh` fetches the official SDK into ignored `.light-sdk/`,
pinned to [SDK commit f42dc89](https://github.com/lightphone/light-sdk/commit/f42dc89cbe4bfcf8661b3bea8538708b7b311f74)
(SDK 0.4.7). It overlays this repository's `tool/` into the SDK workspace without
modifying upstream policy, lint, or SDK source, and adds the note editor to the build. The SDK's own Gradle wrapper and
version catalog supply build dependencies. To use Android Studio, run the script
once and open `.light-sdk/` as the project. Update the pinned revision deliberately
when Light publishes a new SDK, and rerun tests and lint before submitting.

Outputs:

- Debug: `tool/build/outputs/apk/debug/tool-debug.apk` (Light SDK development key).
- Release: `tool/build/outputs/apk/release/tool-release-unsigned.apk`.
- Tests: `tool/build/reports/tests/testDebugUnitTest/`.
- Lint: `tool/build/reports/lint-results-debug.html`.

The CI workflow tests/lints/builds the native tool. The tag/manual build workflow
produces an **unsigned artifact only**, not a GitHub release or approved APK.

### Amp orbs

`.agents/setup` installs the pinned toolchains, Android SDK packages, official
Light SDK, and caches a native debug build and its Gradle dependencies. Repeated
runs reuse those caches. It also retains the frozen Bun dependencies for the old
Expo reference. Login shells in this repository receive the mise environment;
`.agents/resume` performs no installations or authentication.

No Expo token, signing secret, database, or API key is needed to build or test.
Native Android UI verification requires a connected device or a non-orb machine
with Light's emulator; Linux orbs cannot run an Android emulator. A browser
preview of the old Expo app is **not** verification of the native tool.

### Local builds and sideloading

`tool/gradlew-sdk` does the same from a shared clone of the SDK (`~/workspace/light-sdk`,
or set `LIGHT_SDK_DIR`), using its own worktree at the pinned tag:

```bash
tool/gradlew-sdk :tool:testDebugUnitTest :tool:lintDebug :tool:assembleDebug
```

To install on a phone with developer mode on, start the Tool Manager, upload the SDK's
`docs/sideloading/light_debug_signing_key.txt` under Developer Keys, save the Tool Manager
key with `tool/scripts/save-device-key.sh`, then use the address the phone shows:

```bash
JAVA_TOOL_OPTIONS=-Djava.net.preferIPv4Stack=true tool/gradlew-sdk :tool:uploadTool -Pdevice.url=http://lightphone-XXXX.local:54448 -Pdevice.token="$(cat ~/.config/light-phone/device-token.txt)"
```

Raise `versionCode` in `tool/lighttool.toml` for each install over an earlier one.

### Device checklist

Tick items off on the phone. The ticked ones were confirmed on the LP3 with 0.2.0, 2026-12-25.

- [ ] Installs next to the original Bible tool, which still opens
- [ ] Reader bars: passage, translation, menu and the bottom arrows are easy to tap; long book names fit
- [ ] Book → chapter → verse lands on the verse
- [x] Highlight, note and tags save, and show after closing and reopening
- [x] A long note keeps the line being typed in sight, and dragging scrolls
- [x] Note: ✕ with unsaved text asks first; ⋯ copies, pastes, clears and undoes; "- " starts a bullet
- [ ] A highlight shows in KJV and in an online translation
- [ ] Scrolling doesn't open verses by accident
- [ ] White background, and all three text sizes
- [x] Highlights survive installing a newer build

## Tool Library submission

This fork isn't submitted. These are the original project's notes.

Follow Light's [submission instructions](https://github.com/lightphone/light-sdk#submitting-your-tool)
and [Tool Guidelines](https://github.com/lightphone/light-sdk/blob/main/TOOL_GUIDELINES.md).

1. Run `make test` and `make build`, and verify on a Light Phone III running a
   compatible LightOS release. Check back navigation, keyboard/filtering, swipes,
   English-only selection, both backgrounds, all text sizes, offline restart, download interruption,
   removal, NIV/NLT/NKJV online reading and copyright, and optional ESV with your own key.
   Capture genuine device screenshots.
2. Review third-party Bible text licenses and Crossway's API terms. Source-code
   licensing does not grant redistribution rights to every Bible translation.
3. Ensure this repository and the intended commit are public. In the Light
   Dashboard: **Settings → Account → Developer Account → Manage Custom Tools →
   Submit New Tool**. Use this repository and the package from `lighttool.toml`.
4. Add at least one real screenshot and a description. Submit the Git ref for
   Light to build and sign. Increment `versionCode` for subsequent submissions.
5. Resolve build/review feedback. A successful build is still **pending approval**;
   only Light can add the tool to its approved library.

Do not use the old Expo `scripts/release.sh` flow for the native tool. Do not
describe a debug or unsigned APK as Light-approved.

### Moving from the sideloaded Expo app

The package name is retained, but Light's signing certificate will differ from a
locally/EAS-signed app. Android may require uninstalling the old APK before the
Light-signed version can be installed. **Uninstalling removes app data.** Note
your reading position and translation first; re-enter your ESV key and re-download
translations afterward. This version does not migrate Expo AsyncStorage data.

The original `app/`, `components/`, `contexts/`, `utils/`, `android/`, and Expo
configuration remain as a reference. They are not compiled into the Light tool
or extracted by Light's builder. `make legacy-test` / `make legacy-dev` still run
that reference app; the old implementation plan describes that version only.

## Privacy and text rights

HelloAO receives your IP address and the translation/chapter URLs you request.
Offline cached reads do not contact it. ESV requests send the selected passage
and your API key **only** to `api.esv.org` over HTTPS. The key is held in app-private
settings until forgotten; ESV passage text stays in memory only. Settings and
cached translations use app-private storage; Android/SDK backup policies apply.
NIV/NLT/NKJV requests go through the hosted Cloudflare Worker to API.Bible. Neither
the app nor the Worker caches their passage text. Publisher attribution appears
with every chapter. Cloudflare receives the IP address and requested route;
the service stores IP counters for the last active minute and monthly aggregate
counts to enforce quotas, with application logging disabled. The next minute's
first request replaces the prior IP counters. API.Bible receives upstream
requests from the service, not the phone's API key. See the service documentation
for quota limits and their abuse/billing-cycle limitations.
Downloads run while the app is in use and pause when it is backgrounded.
Opening another chapter or loading the translation catalog also pauses a bulk
download so reading is not blocked behind it.

The tool declares Internet access only. The current upstream SDK additionally
merges permissions for its shared components (including camera, vibration,
connectivity, and WorkManager). Bible does not request camera access or schedule
background work. These upstream manifests are left unmodified so local builds
match Light's builder; review the final APK permissions during submission.

This project is not affiliated with Light, HelloAO, or Crossway. Bible texts
retain their own licenses and copyright. ESV attribution is displayed with each
ESV chapter. Source code is licensed under [MIT](LICENSE).
