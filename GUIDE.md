# Orpheus Manga 2.2.0

**16 December 2026 · ARM64 · Android 8.0 or newer**

Package `com.kronosera.orpheusmanga`, version code `20200`. This release targets Android 17 (API 37) and uses the same signing certificate as 2.0.0. Orpheus Manga is an independent fork of Mihon 0.19.9. Orpheus checks the KRONOSERA/OrpheusReader GitHub repository for updates. Automatic publishing remains disabled.

[Release notes, installation and upgrade advice](RELEASE-2.2.0.md) · [License](LICENSE) · [Mihon credits](MIHON-README.md)

## Finding your library and downloads

| To do this | Open |
| --- | --- |
| Pause or resume transfers | Downloads, the sidebar queue shortcut or a download notification |
| Browse saved chapters | Sidebar → Offline library, or Downloads → ⋮ → Offline library |
| Inspect failed chapters | Downloads → ⋮ → Download tools → Failed |
| Find Smart shelves | Library → Filter → Smart shelves |
| Review a Mihon backup or link a folder | Settings → Data and storage → Import from Mihon |
| Pick a start screen or enable the Local shortcut | Settings → Appearance → Customize Home and sidebar |

When the queue is empty, use the toolbar icons for Download tools and Offline library. For the differences between linked files and imported records, see the [Mihon import guide](RELEASE-2.2.0.md#bring-a-library-from-mihon).

## App updates

Open **More → About → App updates** to check GitHub, switch channels, manage daily checks and read release notes. See the [current upgrade guide](RELEASE-2.2.0.md) and [updater conventions](RELEASE-2.1.0.md). Extension updates remain separate.

## Downloading chapters

Pause the queue before updating. Keep the existing folder, queue and cache. After installation, choose **Resume**. Allow the app to verify saved pages and finish saving the chapter before opening it offline.

In **Settings → Downloads → Download profile**, choose **Balanced** for two chapters per source or **Performance** for three. Use **Data Saver** for one at a time. Each source shares its request limit. If a server requests a cooldown, other sources can continue.

- Pause or resume individual chapters from their menus. The main pause and resume buttons control the queue.
- For HTTP 404, use **Download queue → ⋮ → Retry missing pages**. If the page is still unavailable, try **Open page** from the chapter menu. Checking a page online can use mobile data.
- **Read saved pages** opens an incomplete chapter offline. It marks missing images and leaves reading progress unchanged. Downloading finishes when every image is available.
- **Allow and resume** switches off Wi-Fi only for current and future downloads. To restore the restriction, open **Settings → Downloads**.

## Source compatibility in 2.0.2

The shared network client now lets extensions configure their own compression. API 1.6 sources can load a title and its chapters together. No repository changes are required. See [the source compatibility notes](RELEASE-2.0.2.md).

## Extension repos in 2.0.1

Open **Explore → Extensions → ⋮ → Extension repos → Add**. The Keiyoushi shortcut fills in the link. Review the publisher before confirming. No repo is enabled by default. Existing Keiyoushi JSON links now open the protobuf catalog. The importer supports gzip, GitHub links, extension API 1.6 metadata and direct HTTPS APK URLs. See [2.0.1](RELEASE-2.0.1.md) for the test results and [2.0.0](RELEASE-2.0.0.md) for the preceding release.

## What changed since 1.5.0

### Reader

Open a chapter, tap the page and open the book icon. Choose a pace from 5 to 60 seconds. Paged reading advances by one page and shows a time estimate based on that pace. Webtoon and continuous reading scroll by screen height, with fractional motion carried between frames. The reader stops on touch, when it loses focus, at a break reminder or at the end of the chapter. It waits while a page loads. Private reading skips pace persistence.

The per-title reading mode and saved pace work alongside the existing tap zones, split spreads, zoom, orientation and display profiles. Full screen, volume keys and optional edge sharpening are quick controls. Sharpening uses a hardware effect on Android 13 or newer. It is off by default. Page files stay unchanged.

### Discovery and sources

Filter installed sites by Arabic, enabled or disabled status, Latest support or repeated domain in the same language. The Arabic search action uses enabled Arabic catalogues and respects the existing pinned filter. Test catalogue runs on request through the selected extension and reports the number of titles and response time, empty response, timeout or failure. Check extension updates in Explore. No server is contacted for the local duplicate check.

### Library, downloads and storage

- Open **Library → Filter → Smart shelves** to find titles in progress, untouched titles, caught-up titles, bookmarked chapters, titles with up to five unread chapters remaining and possible duplicates. Search by title, author or genre. Duplicate matching normalizes spelling and punctuation. It cannot determine whether two translations are equivalent. Review a migration manually. No automatic merge or deletion occurs.
- **Downloads → ⋮ → Download tools** shows per-chapter transfer rates for active network transfers. The remaining time estimate appears after sufficient progress. Large or uneven pages can cause it to change. Previously cached pages do not contribute to network speed.
- **Schedule downloads** pauses the current queue and requests one future start in local time. Picking a time that has passed schedules tomorrow. Wi-Fi only follows the live setting. WorkManager retries a deferred start when the required network is unavailable. Android may delay execution. Resume starts immediately. Cancel schedule keeps the queue.
- Use **Storage and cleanup** for the existing storage dashboard, download directory and cache controls. Failures can be retried from the queue. The new queue checks prevent repeated chapter IDs.

### Reading insights and personalization

**Customize Home and sidebar** controls Continue reading, Recently read, New chapters and optional recommendations. Recommendations rank unread titles by genre overlap with up to five recent titles. Scoring runs locally and excludes private sources. This version uses no remote AI, accounts or API keys for recommendations.

**More → Statistics** adds a rolling 30-day summary with active days, longest streak, average time per active day, goals reached, comparison between the two most recent seven-day periods and milestones. Active days require at least one minute. Achievement counts use your current goal. Export saves a CSV with dates, durations and goal values. It contains no manga titles, page marks, source names or URLs. The existing opt-out and clear controls apply.

## Theme studio · 1.5.0

Open **More → Settings → Appearance → Theme studio**. For a first look, turn off pure black, search for Sakura Night and choose a card. Use the star to save it. Choose Animated to compare all six effects. Re-enable pure black whenever you prefer a black canvas.

### Catalog and appearance

- The lazy grid has 26 palettes, each with light and dark variants. Dynamic adds a wallpaper-based option on Android 12 and newer. The Dark and Light filters preview the corresponding variant. Choosing a card under either filter also selects that mode. All preserves the existing mode. Favorites and recently used appear above the unfiltered list.
- A card previews a miniature library. Animated headers follow the same global settings as the app. Android Studio can render both variants through the parameterized `CatalogPreview`. The Dynamic palette requires a supported phone.
- The registry preserves the supplied source swatches. Where no light pair was provided, Orpheus supplies one. Derived Material roles use foreground contrast correction. For example, the Solarized source values stay in the export while the effective text color may change. High Contrast targets 7:1 for tested text pairs. Yin & Yang uses black and white.
- Appearance retains System, Light, Dark, Schedule and AMOLED. Schedule initially uses 07:00 and 19:00 local time, handles overnight intervals and rechecks time on foregrounding. A fresh profile starts in dark AMOLED. The existing preference keys survive the upgrade. Older names map to stable IDs. Monochrome maps to Yin & Yang. An unavailable ID resolves to Default without deleting the stored ID.
- The existing Material 3 Expressive UI, Injekt and SharedPreferences-backed PreferenceStore remain in place. Compose initializes from saved preferences. Android still controls the neutral launch splash. With motion enabled, palette roles blend over 220 ms within a single navigation tree. A real night-mode configuration change can recreate activities. Legacy XML views receive built-in colors on inflation. Runtime custom themes use the default XML style in legacy dialogs.

### Editor and transfer

- Start from any palette, adjust a hex value or RGB sliders, or generate a pair from a seed with MaterialKolor. Edit background, surface, text, primary, secondary and error independently in either mode. Adjust corners, gradient stops, effect, speed and strength. The editor checks text against background and surface at 4.5:1 and displays the corrected preview before saving.
- Save up to 50 custom records. Built-ins remain intact. Export the selected theme as a versioned JSON file or share its JSON as text through Android. To use a hosted theme, import its direct HTTPS URL. Orpheus does not upload private themes to a server. A Dynamic export captures the two resolved palettes.
- Import JSON or Tinted Base16/Base24 YAML from a document, text or a direct HTTPS URL. The Base16 and Base24 tabs accept scheme file names in [tinted-theming/schemes](https://github.com/tinted-theming/schemes). File-name imports use the spec-0.11 branch. The reader checks six-digit RGB palette entries in the standard mapping format. It maps base00, base01, base05, base0D, base0E and base08 to the six swatches in the order above. It generates the opposite mode from the primary seed. This is a format-specific parser with no YAML scripting or external references.
- Review imports before saving. Remote imports use port 443, a 15-second call limit and no redirects. The transfer limit is 64 KiB. Malformed, incomplete, oversized and unknown-version inputs are rejected.

### Motion and reading

| Palette | Effect at Medium |
|---|---|
| Neon Tokyo | Neon Drift rotates a three-stop gradient over 40 seconds and pulses the glow every 3 seconds. |
| Sakura Night | Petal Fall moves up to 18 rotating petals with independent sway. |
| Orpheus Gold | Gold Shimmer sweeps for 6 seconds, rests for 4 and twinkles 12 dust dots. |
| Tidal Wave | Slow Tide draws two opposing sine waves. |
| Midnight Dusk | Starfield twinkles 40 stars with an occasional shooting star. |
| Majorelle Blue | Slow Bloom moves a radial gradient over 30 seconds. |

The Home menu opens a drawer while retaining the existing bottom tabs. Decoration is limited to the library background, library and drawer headers and previews. Particle effects stay in headers. A single Choreographer callback drives visible live effects. Draw scopes observe time, and drawing objects are cached. The global quota is 60 active particles, shared across live surfaces. Off, reduced motion, Battery Saver and low-RAM status select a static fallback. Android animator scale controls the clock. Inactive screens and screen-off events stop playback. Low scales particle count, speed and opacity to 40%, 60% and 60%. High uses 150% of nominal count within the cap and 120% speed.

The reader has no decorative layer. Follow app theme uses the reader background token. Existing black, white, gray and image-based Auto choices retain their meanings. Sepia, night dimming and the existing color filter remain separate from the app palette.

### Adding a palette or effect

1. Add the name to `i18n/src/commonMain/moko-resources/base/strings.xml` and `i18n/src/commonMain/moko-resources/ar/strings.xml`. Register a stable ID in `app/src/main/java/eu/kanade/presentation/theme/ThemeRegistry.kt`. The Nord example shows the order of the five values for light and dark.

```kotlin
entry("nord", MR.strings.omf_pal_nord,
    "ECEFF4 E5E9F0 2E3440 305D75 405675", "2E3440 3B4252 ECEFF4 88C0D0 81A1C1"),
```

2. To add a new animation, extend `EffectType` in `ThemeSpec.kt` without renaming serialized values. Provide default stops in `ThemePalette.kt`, translated labels and an editor choice in `ThemeEditor.kt`, and tuning values in `ThemeMotion.kt`. Implement the drawing branch and particle request in `ThemeArt.kt`. Use the existing clock, cap, foreground protection and fallback. Pass the enum as the final registry argument. Update inventory, motion and contrast tests.
3. Regenerate the XML style mapping through the parity test. When colors change, the test stages updated resources before reporting a mismatch. Inspect the staged files, copy them and run the full suite.

```sh
./gradlew :app:testDebugUnitTest --tests '*ThemeViewParityTest'
cp -R app/build/theme-resources/. app/src/main/
./gradlew :app:testDebugUnitTest :data:verifySqlDelightMigration
```

## Changes in 1.4.0

### Find and open a site

Open **Find a site** on Home or in Explore. Type an address or tap Paste. The picker reads clipboard text only when you tap Paste. Matching uses the normalized domain, including subdomains except a leading www. Paths, query parameters and fragments are discarded. Credentials, non-web schemes and nonstandard ports are rejected.

The picker lists matching installed extensions even when a site or its language is off. Choose Enable site to make it available. The single-site language action also enables the language for other sources as described in its notice. Choose **Popular** or, when available, **Latest** to open the native catalogue. Select a title to read or download chapters through the existing reader.

If there is no installed match, **Find extension** filters the configured extension catalogues by exact domain across languages. Ordinary extension browsing keeps your existing language filters. Finding a match never automatically installs an extension, trusts it, or visits the pasted URL. A compatible extension is still required. No repositories or websites are preloaded.

### Import and export sites

In **Explore → Sites**, tap the import/export icon on the top bar. Use Android’s document picker to select a UTF-8 text file with one address per line, or a JSON list exported by Orpheus. The upper limits are 2,000 entries and 1 MiB. Use only sites you have permission to read.

- Text files can include blank lines and comment lines beginning with #. Duplicate domains are combined. Invalid lines and missing sources are counted. When multiple installed sources share a domain, select the desired languages explicitly. Text imports enable the selected sites and retain their existing pins.
- Orpheus JSON matches by domain, source ID and language together. It restores the enabled state and pin for selected entries. The file is unencrypted and includes hidden sites. It excludes account information, cookies, titles, reading history and chapter links. Sources without usable addresses are skipped and counted during export.
- Check the proposed settings, then tap Apply. Selected entries move to the top of the Sites list in file order. Other sites keep their relative order. Previously hidden languages may be required. During import, other installed sites in these languages remain hidden. Home and search still prioritize pins.
- Cancel leaves settings unchanged. Using Find extension from the preview closes it without applying changes. After installing a trusted extension, reopen the file. If the matched sources change before Apply, Orpheus requires another review.

## Changes in 1.3.0

### Reading sync

In the data settings, open **Reading sync**. Choose a dedicated folder shared by both Android devices. Use the same strong passphrase of 12–256 characters on each device. Orpheus does not store it and cannot recover it. Run sync on the first device, wait for the folder provider to finish transferring files, run sync on the second device, then repeat on the first. Use the same sequence for later changes. This is a manual operation. Orpheus does not provide a server or run a background synchronization service.

- Both libraries must already contain the same chapters. The key is a SHA-256 digest of the exact source ID, manga URL and chapter URL. Changing extensions or migrating to another URL can break matches.
- The furthest page wins. Read flags, chapter bookmarks and saved pages are combined. Deletions and unread resets do not propagate and old marks can reappear. Missing and private sources are skipped. Global incognito mode blocks sync.
- The encrypted data contains chapter keys and progress. It excludes titles, raw URLs, images, account credentials, daily activity and goals. Each filename exposes a random installation identifier and a timestamp. File size is visible to your provider.
- Each changed snapshot uses AES-256-GCM with a fresh 12-byte nonce. PBKDF2-HMAC-SHA256 derives the key with a fresh 16-byte salt and 600,000 iterations. The format marker and filename are authenticated. Keep filenames intact. Only the newest file for each installation is read. Previous files stay in the folder. Keep the folder private and retain a separate backup.
- Limits are 16 installations, 10,000 recognized files, 12 MiB per snapshot, 48 MiB of snapshots read per run, 100,000 progress records and 500,000 saved pages per payload. If an installation is replaced, start a fresh folder after bringing your current devices up to date. A new folder also lets you change the passphrase.

### Backup and privacy

Manual backups and automatic backups have separate opt-ins for saved pages, daily reading totals and the goal. Both default to off. Regular Mihon-format .tachibk backups are **unencrypted**. Use a private location. The restore option appears only when the backup contains Orpheus reading data. Restoring combines page bookmarks, takes the larger duration on each date in the last 365 days, and adopts the incoming goal. Separate sessions on different devices are not added together. Restoring leaves the local activity recording preference alone.

**Hide Home previews** in security settings keeps shortcuts visible while hiding covers, reading suggestions, source names and queue counts. Incognito mode also hides these previews.

## Changes in 1.2.0

### Reading tools

Tap the page to show the toolbar, then tap the open-book icon.

- Enter a page number using Western, Arabic or Persian digits. The reader validates the number against the current chapter and navigates using its existing viewer. The page numbering works the same way in left-to-right, right-to-left and scrolling modes.
- Save multiple pages in the current chapter. Tap a saved page to jump back to it. Reopen the tools on that page to remove it. Chapter bookmarks remain separate. The page list is hidden in private reading and new page bookmarks cannot be created there.
- Set a one-time break reminder for 15, 30 or 60 minutes of active reading. Resume, snooze for five minutes, or turn the reminder off. The timer survives rotation and ends when the reader session closes. It requires no notification permission.

### Reading activity

Open More → Statistics or the Statistics shortcut on Home. Review the last seven days, current streak and daily goal. Choose 10, 20, 30, 45 or 60 minutes. The initial goal is 20 minutes. A local calendar day counts toward the streak after one active minute. An unfinished day leaves yesterday’s streak intact until midnight.

Orpheus measures elapsed time in the foreground while a loaded page is visible. Time in menus and dialogs, background time, and inactivity beyond two minutes are excluded. The active timer samples about once per second. It writes totals every 15 seconds and when the reader pauses. A forced process termination can lose the pending interval. The original lifetime reading-time counter uses its own history records and can differ from active time.

Daily activity starts with version 1.2.0. Private sessions may run reminders locally but never contribute to the chart. Only duration totals by local date are stored for this chart. Older dates are pruned on the first recorded interval each day, keeping a 365-day window. Recording can be switched off or daily totals cleared in Statistics. Clearing all reading history also clears daily totals. These actions keep page bookmarks and the daily goal. Page numbers are stored separately under hashed source and chapter identifiers. These data stay local by default.

## Changes in 1.1.0

- Open **Explore → Manage sites**. Search installed web sources by domain, name or language code. Each row shows its extension icon. Tap an enabled row to open its native catalogue. Use the switch to change visibility, or the pin to prioritize a source. Turning on a hidden language requires confirmation because the language setting also affects other sources.
- Clear the search field and hold a drag handle to reorder sources. Screen reader users can choose Move up or Move down. Home and search prioritize pins, then use the saved order. Explore keeps its language groups and applies the order within each group. Search still prioritizes results over empty matches.
- The **Download tools** screen groups chapters by status. The Completed list shows the last 50 chapters saved in this session. Clearing this list leaves your files in place.
- **Downloads → ⋮ → Download tools → Failed → Export anonymous error log** opens the Android document picker. The report contains the app version, queue positions, failure codes and page counts. It omits titles, links, exception messages and authentication information. Failure codes survive restarts. Page counts may be unavailable after restart.
- Restoring a queue waits for source initialization. A temporarily missing extension keeps its stored queue records so they can be recovered on a later launch. Clearing the entire queue removes saved records.
- The source list uses existing Mihon preferences and a new ordered list of source IDs. This version adds no website scrapers, bundled extensions or background extension installation.

## Foundation

- A separate application ID, `com.kronosera.orpheusmanga`, with a `.dev` suffix for debug builds. Keep the internal namespace and extension contracts. Choose a separate storage folder when testing alongside Mihon. The earlier Orpheus 0.2.x database is not imported automatically.
- A crimson Scarecrow reading an open book, AMOLED defaults, and the Home, Library, Explore, Downloads and More destinations. History and Updates are in the Home toolbar. Updates also appear as the Home badge.
- Continue reading uses the last history entry and Mihon’s next-chapter rules. Genre suggestions use local library data. Open Downloads to manage the queue. Use Appearance settings to customize the sidebar.
- Home and Explore → Sources offer **Find a site**. Paste a domain or a web address. Orpheus drops paths, credentials are rejected, and the normalized domain is compared locally against installed extension sources. Choose the matching language to open the native catalogue. If nothing matches, check source languages or search the configured repositories for the domain. Review and trust extensions yourself.
- No sites or repositories are bundled. A URL alone cannot make an unsupported website work. The picker never loads the pasted page. Use authorized sources only. The upstream browser remains available for explicit actions such as logging in to a supported source.
- English and Arabic resources cover the new interface. Existing user theme, reading and language controls remain available.

## Development

Use the included Gradle 9.4.1 wrapper with JDK 17, Android platform 37 and build tools 36.0.0. The app targets SDK 37 and requires Android 8.0 or newer. A source ZIP works without Git history.

```sh
./gradlew :app:testDebugUnitTest :data:verifySqlDelightMigration
```

The download queue uses [FlexibleAdapter](https://github.com/arkon/FlexibleAdapter/tree/c80135339bcff5f7f8c2c2380329dfc155b26232) at the same commit as the upstream dependency. The library sources are included under `flexible-adapter/` with their Apache 2.0 license. The module uses a modern Gradle configuration and declares its namespace in Gradle.

### Release build and verification

Run from the project root with JDK 17 and ANDROID_HOME configured. The Android build produces unsigned release archives. Use an owner-controlled signing key in a private directory outside the repository. Enter the password at the prompt. On hosts that restrict Java agent attachment, configure the Gradle test worker to preload the Byte Buddy agent resolved by MockK.

```sh
./gradlew :app:testReleaseUnitTest :domain:testReleaseUnitTest :data:verifySqlDelightMigration
./gradlew --max-workers=2 --no-parallel --no-daemon :app:assembleRelease
"$ANDROID_HOME/build-tools/36.0.0/apksigner" sign --ks "$ORPHEUS_KEYSTORE" --ks-key-alias orpheus --out OrpheusManga-2.2.0-arm64-v8a.apk app/build/outputs/apk/release/app-arm64-v8a-release-unsigned.apk
python3 tools/verify_release.py OrpheusManga-2.2.0-arm64-v8a.apk
```

The verification script expects the public 2.0.0 certificate. For an independently signed fork use its own certificate fingerprint with `--certificate`. The script reads the packaged manifest and network config, checks the signed artifact, and verifies the alignment of every native ARM64 library. It needs Python 3 and Android build tools 36.0.0.

## Verification and limits

The [2.2.0 JVM test report](docs/tests-2.2.0.tsv) covers the app and domain suites, including downloader and updater tests. The optional package test uses the installed Android build tools to inspect a saved APK. The APK checks cover the signature, package, version, ABI, native alignment, network configuration and English and Arabic download and update messages.

To exercise the updater, save GitHub’s `releases/latest` response in `latest.json`, the `releases?per_page=50` response in `releases.json` and the matching APK next to them. For a fixed 2.2.0 test after a later release, use the 2.2.0 tag response and its matching catalog snapshot.

```sh
export ORPHEUS_METADATA="$PWD/latest.json"
export ORPHEUS_CATALOG="$PWD/releases.json"
export ORPHEUS_APK="$PWD/OrpheusManga-2.2.0-arm64-v8a.apk"
./gradlew -I tools/update-test.gradle :app:testReleaseUnitTest --tests '*PublishedUpdateTest'
```

The JVM results do not cover every Android storage provider or live extension. Verify installation, offline reading, widgets, notifications and accessibility on target devices.

## Device checks before distribution

- Test automatic page turns and scrolling at different speeds and refresh rates. Touch the page, press a volume key, background the app, rotate and test the end of a chapter with seamless preloading enabled.
- Compare sharpness on and off on Android 13 or newer. Check that the switch is absent on older versions. Turn on sepia and dimming independently.
- Try the Arabic catalogue filter with no matching sites, one language disabled and a working authorized source. Check failure, empty, timeout and retry paths.
- Schedule a paused queue, turn Wi-Fi off and on, check the scheduled retry, and verify that canceling a schedule leaves queued chapters intact. Retry twice to check duplicate handling.
- Look for possible duplicates across translations. Try opening a match and canceling migration. Check Home customization and local recommendations with privacy controls enabled.
- Export the 30-day summary and inspect its header and 30 dated rows. Clear the reading journal only in a disposable profile. Confirm the old report disappears.

1. Choose Arabic, check RTL navigation, type scaling, dark and light modes. Repeat in English.
2. Import a local title, read several pages, restart and resume. Verify the history entry and unread count.
3. Use a trusted, authorized test source. Paste a series URL with query parameters and verify the native catalogue opens for the selected language. Verify unknown domains show the repository option and install nothing.
4. Queue two chapters, pause and resume, then verify downloaded chapters in airplane mode. Verify that private reading leaves no new history.
5. Pin and reorder two sources. Restart, disable one, and check Home, Explore and global search. Test a hidden language with both Cancel and Enable.
6. Interrupt a download in a disposable test profile, restart and inspect Failed. Export a report. Check that it excludes titles and URLs, then resume and verify the chapter offline.
7. Restore a test Mihon backup into a disposable profile and verify categories, progress, and downloads separately.
8. Jump to page 12 with ١٢ in a chapter of at least 12 pages. Bookmark the page, close and reopen the chapter and jump back. Try an out-of-range value. Repeat in webtoon and paged modes.
9. Start a break reminder, rotate, background the reader and return. Check that time away does not advance the reminder. Confirm snooze and resume actions.
10. Check that normal reading adds time, private reading leaves the chart unchanged and clearing daily activity preserves the page marks and selected goal.
11. Enable Hide Home previews. Verify Home keeps its shortcuts after restart. Disable it and repeat in incognito mode.
12. In a disposable profile, export a regular backup with reading data enabled. Restore it twice. Check the merged page marks, daily totals, goal and local recording opt-out. Verify an older backup hides the reading option. Check automatic backups separately with the switch both off and on.
13. In two test installations with a shared document folder and matching chapters, save different pages and run sync on A, B and A again. Check the furthest page and both bookmarks. Verify private sources stay unchanged. Repeat with an incorrect password and a corrupt test copy. Confirm the reader reports an error and leaves local progress intact.
14. With an installed test extension disabled, paste its address in Find a site. Enable it and check Popular and Latest, including a source without latest support. Verify that an exact extension lookup can find a language hidden from normal browsing.
15. Use a test list with repeated addresses, bad credentials, two language variants and an unknown site. Check preview counts. Cancel and verify no changes. Retry, select one language and check order, pins and visibility after restart.
16. Export a JSON list, change order and switches, then reimport selected entries. Remove an extension between preview and Apply and verify that the review is rejected. Repeat in Arabic and test TalkBack and large text.

### Theme device checks

1. On a disposable profile, choose a named palette and a mode opposite to the phone setting in 1.4.0. Upgrade with the same application ID and signing key. Check the selection, AMOLED state and first app frame after force-stop and relaunch. Repeat after restoring an older preferences backup.
2. Switch palettes and AMOLED from Appearance. Check that the current screen stays in place. Confirm the pure black override affects dark backgrounds only. Verify manual reader black, white and gray modes still take precedence.
3. Set the next schedule boundary one minute ahead, wait through it, then test crossing a boundary while the app is in the background. Try inverted and identical times and a time-zone change. Check System mode with both device themes.
4. Test Dynamic on Android 12 or newer with two wallpapers. On an older device check that the picker omits Dynamic and that a restored Dynamic selection uses Default.
5. Repeat onboarding and Appearance in Arabic with RTL layout, large text, 12-hour and 24-hour time formats and TalkBack. Check that times remain readable and the invalid-time warning is announced.

6. Open Theme studio, filter by each mode, search in English and Arabic, star a palette and select three more. Check favorites, recently used and the active palette after process death.
7. Make a custom theme with deliberately unreadable colors. Check the warning, fix the colors and export JSON. Re-import through Files, pasted text and Android sharing. Cancel review once and check that nothing changed. Test a direct hosted file, both Tinted families and an invalid name.
8. Compare all six animated previews at each intensity and open the Home drawer and library. Test Battery Saver, animation scales 0, 0.5 and 2, a low-RAM emulator, screen-off and backgrounding. Check fallback gradients, resume timing and text over the brightest frames.
9. Use Android Studio System Trace and allocation recording after warmup on the target phone. Compare the same scroll with effects on and off. Inspect UI and render thread times for 60 seconds with multiple previews at High. Check the approximate 2 ms incremental draw target, dropped frames and sustained allocations.
10. Try Follow app theme, Auto and manual backgrounds in paged and webtoon reading. Toggle sepia, night dimming and the independent filter. Verify the bars, rotate and reopen a chapter. Check that no animation draws on a page.

### Attribution

Copyright © 2015 Javier Tomás  
Copyright © 2024 Mihon Open Source Project

This fork retains the Apache License 2.0. See [LICENSE](LICENSE) and [the FlexibleAdapter license](flexible-adapter/LICENSE).
