# Orpheus Manga 2.2.0

16 December 2026 · Stable · ARM64 · Android 8.0 or later · Version code 20200

## Update in place

1. Back up your library under **More → Settings → Data and storage**. Keep a separate copy of the downloads folder. Library backups do not include page images.
2. Pause transfers. On 2.1.0 or 2.2.0 Beta 1, open **More → About → App updates → Check again**. On a signed Orpheus 2.0.x installation, download [the ARM64 release](https://github.com/KRONOSERA/OrpheusReader/releases/tag/v2.2.0) manually.
3. Choose **Update** in Android. Keep the existing download directory, then resume the queue. If Android reports a signing conflict, keep the installed app and check its origin. The old 0.2.3 build has a different signature.
4. Check **About** for 2.2.0. Both Stable and Beta channels can receive this build. Users who want only stable releases can choose Stable.

## What changed

- **Downloads.** Tap a download notification, the navigation bar, or the sidebar. All three lead to the classic queue. During a transfer, open the three-dot menu for Offline library or Download tools. When the queue is empty those actions appear as icons. The parallel transfer policy, retries, and storage verification are unchanged.
- **Library.** Enable dark mode and pure black. Open Library from both entry points and scroll. The background and toolbar should stay black even with an animated theme. Open Library → Filter → Smart shelves to narrow by reading status, query and source.
- **Home.** Continue reading, Recently read and New chapters are enabled by default. Recommendations are optional. Open the sidebar and choose Customize Home and sidebar, or use Settings → Appearance. Drag a handle, turn items on or off, reset a section, or select Home, Library or Explore for the next cold start. Find a site, Manage sites and Extensions remain in Explore.
- **Offline library.** Open it from the sidebar or queue. Search by title, sort by title, chapter count or storage, and tap a title to expand it. **Read offline** opens the most recently read unfinished chapter, then falls back to a partially read, unread or first saved chapter. While reading from this shelf the reader only navigates between matched local chapters. The app keeps normal reading progress unless incognito mode is active. It skips automatic tracking, download-ahead and automatic deletion in this session.
- **Privacy.** Check that hiding Home previews or enabling incognito hides the queue badge and personal recommendations. The sidebar editor stays reachable even after every optional shortcut is hidden.

## Bring a library from Mihon

1. Create a Mihon backup that includes the library, categories, chapter details and history. Keep the existing downloads where they are.
2. Open Import from Mihon during setup, in Data and storage, or at the top of Offline library. Pick a .tachibk file, the Mihon folder or its downloads subfolder, or both. To let Orpheus look for the most recent .tachibk, select the main folder and enable discovery. Only that folder and its autobackup subfolder are searched.
3. Choose Review import. Inspect the new titles, skipped titles, categories and matched chapters. Go back or change the selection to cancel. Verify the selected folder is accessible and review any incomplete results before confirming.
4. Confirm the import or link. The importer skips existing source and URL pairs. It keeps bookmarks, reading progress and history for newly imported titles. It leaves existing title records, settings, accounts, extensions and repositories alone. If an import stops, repeat the preview. Completed titles remain in the database.
5. Open Offline library, switch on airplane mode and test a chapter. Unlinking a folder removes the association. It leaves the original files and imported metadata in place.

## Scope and limitations

The shelf lists published CBZ files and directories of images that match chapter records in Orpheus. It is independent of the recent download history. A folder by itself requires matching records. For a fresh installation include a backup. Ambiguous legacy filenames, failed or unfinished copies with receipts, and unknown titles are omitted. A matching filename and nonzero size cannot establish that a third-party archive has every page. A missing source or renamed title can prevent matching.

The importer links one external tree at a time. Files stay in that tree. Do not delete it. A separate device needs its own Android folder permission. Use Offline library for these linked chapters. Standard source screens may still require the source extension. Cover art is read from the local cache, with an initial when unavailable. Large folders or some cloud storage providers can take time to enumerate. Backup input is limited to 64 MiB after decompression.

## التحديث والقراءة بلا إنترنت

1. احفظ نسخة احتياطية من المكتبة ونسخة منفصلة من مجلد التنزيلات، ثم أوقف التنزيلات مؤقتًا.
2. من الإصدار 2.1.0 أو النسخة التجريبية الأولى، افتح **المزيد ← حول التطبيق ← تحديثات التطبيق**. اختر **تحديث** دون إلغاء تثبيت التطبيق أو تغيير المجلد.
3. افتح **التنزيلات** ثم قائمة **⋮**. اختر **مكتبة بلا إنترنت** لقراءة الفصول المحفوظة، أو **أدوات التنزيل** لمتابعة التنزيلات الفاشلة. عند فراغ قائمة الانتظار ستظهر الأيقونتان في الأعلى.
4. في المكتبة اضغط على أيقونة التصفية واختر **رفوف ذكية**. لترتيب اختصاراتك وتغيير شاشة البدء، افتح **تخصيص الرئيسية والقائمة الجانبية** من إعدادات المظهر.

## استيراد مكتبة ميهون

- افتح **الإعدادات ← البيانات والتخزين ← استيراد من ميهون** أو اختر الاستيراد من **مكتبة بلا إنترنت**.
- حدد نسخة `.tachibk` ومجلد التنزيلات، ثم اختر **مراجعة الاستيراد**. إذا كانت الأعمال موجودة مسبقًا في المكتبة، يمكنك ربط المجلد وحده.
- راجع الأعمال الجديدة والمتخطّاة والفصول المطابقة قبل التأكيد. تبقى الملفات في مكانها. احتفظ بالمجلد وجرّب فتح فصل في وضع الطيران.
- يمكن ربط مجلد خارجي واحد في كل مرة. عند قطع الربط تبقى الملفات الأصلية وبيانات المكتبة المستوردة محفوظة.

## Verification

See the [build guide](GUIDE.md#release-build-and-verification), [regression test results](docs/tests-2.2.0.tsv), [package verification](docs/verified-2.2.0.txt) and [APK checksum](docs/SHA256SUMS-2.2.0.txt).
