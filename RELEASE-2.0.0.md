# Orpheus Manga 2.0.0

**13 December 2026 · ARM64 · Android 8.0 or newer**

Package `com.kronosera.orpheusmanga`, version code `20000`. This release targets Android 17 (API 37) and uses a new signing certificate. Orpheus Manga is an independent fork of Mihon 0.19.9. The upstream updater and automatic publishing workflows remain disabled.

## Before installing

- On a OnePlus 13, use **OrpheusManga-2.0.0-arm64-v8a.apk**. The APK alone installs the app. The source and signing backup are for development.
- **Keep your 0.2.x installation and data safe.** The tested 0.2.3 package uses the same application ID and a different debug certificate. Android will reject an in-place update. The two codebases have different databases. Orpheus 2.0 cannot import the old 0.2.x database. Uninstalling an existing copy can erase its private data. Preserve original comics, document reading positions and use any export tools available before replacing it. Use a spare device for a first trial if the older copy contains important data.
- For a self-built 1.x fork, check the package and signing certificate. Save a verified backup from Data and storage and keep the comics directory separately. Install only over a matching certificate. A debug build with the .dev suffix may remain alongside the release.
- Choose a storage folder you control. Keep it separate from any other installed reader. Android can ask for access again after a restore.
- No sources or extension repositories are bundled. Use **Home → Local manga** for your files or **Explore → Extensions** to review a trusted extension and its origin. Open **Explore → Sites** to enable and test an installed source. Find a site matches known domains. A pasted address by itself does not install a parser. Only add sources you have permission to use.
- The app blocks cleartext traffic through its Android network security configuration. Extensions that require HTTP or a user-installed certificate may fail. Use trusted HTTPS services. The manifest includes package visibility and install permissions for extension management. Review each installation request. No silent third-party installations were added.

## What changed since 1.5.0

### Reader

Open a chapter, tap the page and open the book icon. Choose a pace from 5 to 60 seconds. Paged reading advances by one page and shows a time estimate based on that pace. Webtoon and continuous reading scroll by screen height, with fractional motion carried between frames. The reader stops on touch, when it loses focus, at a break reminder or at the end of the chapter. It waits while a page loads. Private reading skips pace persistence.

The per-title reading mode and saved pace work alongside the existing tap zones, split spreads, zoom, orientation and display profiles. Full screen, volume keys and optional edge sharpening are quick controls. Sharpening uses a hardware effect on Android 13 or newer. It is off by default. Page files stay unchanged.

### Discovery and sources

Filter installed sites by Arabic, enabled or disabled status, Latest support or repeated domain in the same language. The Arabic search action uses enabled Arabic catalogues and respects the existing pinned filter. Test catalogue runs on request through the selected extension and reports the number of titles and response time, empty response, timeout or failure. Check extension updates in Explore. No server is contacted for the local duplicate check.

### Library, downloads and storage

- Open **Home → Smart shelves** to find titles in progress, untouched titles, caught-up titles, bookmarked chapters, titles with up to five unread chapters remaining and possible duplicates. Search by title, author or genre. Duplicate matching normalizes spelling and punctuation. It cannot determine whether two translations are equivalent. Review a migration manually. No automatic merge or deletion occurs.
- **Downloads** shows per-chapter transfer rates for active network transfers. The remaining time estimate appears after sufficient progress. Large or uneven pages can cause it to change. Previously cached pages do not contribute to network speed.
- **Schedule downloads** pauses the current queue and requests one future start in local time. Picking a time that has passed schedules tomorrow. Wi-Fi only follows the live setting. WorkManager retries a deferred start when the required network is unavailable. Android may delay execution. Resume starts immediately. Cancel schedule keeps the queue.
- Use **Storage and cleanup** for the existing storage dashboard, download directory and cache controls. Failures can be retried from the queue. The new queue checks prevent repeated chapter IDs.

### Reading insights and personalization

**Home menu → Customize Home** controls the updates, popular sources, recent additions and recommendation rows. Recommendations rank unread titles by genre overlap with up to five recent titles. Scoring runs locally and excludes private sources. This version uses no remote AI, accounts or API keys for recommendations.

**More → Statistics** adds a rolling 30-day summary with active days, longest streak, average time per active day, goals reached, comparison between the two most recent seven-day periods and milestones. Active days require at least one minute. Achievement counts use your current goal. Export saves a CSV with dates, durations and goal values. It contains no manga titles, page marks, source names or URLs. The existing opt-out and clear controls apply.

## دليل سريع

- **قبل التثبيت**، إذا كنت تستخدم الإصدار 0.2.3 فاحتفظ ببياناتك أولًا. يختلف توقيع الإصدار الجديد وقاعدة بياناته عن الإصدار القديم، لذلك لا يمكن تثبيته كتحديث مباشر. حذف التطبيق القديم قد يمحو بياناته.
- **المصادر**، افتح «استكشاف» ثم «الإضافات» لإضافة مصدر موثوق. من «المواقع» اختر «العربية» للبحث في المصادر العربية المفعّلة. اختبار الفهرس يرسل طلبًا عبر الإضافة التي تختارها.
- **القراءة التلقائية**، اضغط على الصفحة ثم على رمز الكتاب. حدّد الوقت لكل صفحة أو شاشة، واضغط على زر البدء. المس الصفحة لإيقاف التمرير.
- **التنزيلات**، حدّد وقت البدء وفعّل خيار الواي فاي فقط عند الحاجة. يمكنك إلغاء الجدولة مع الاحتفاظ بالفصول في قائمة الانتظار.
- **الرفوف الذكية والإحصاءات**، افتح قائمة الرئيسية لتخصيص الرفوف. من الإحصاءات يمكنك تصدير ملخّص آخر 30 يومًا.
- **مفتاح التوقيع**، لا تحتاج إلى المفتاح أو كلمة المرور لتثبيت التطبيق. احتفظ بالمفتاح في مكان آمن وبكلمة المرور في مدير كلمات مرور منفصل. لا تنشر أيًّا منهما.

## Signing and maintenance

The certificate SHA-256 fingerprint is `937f5e2f7eac4b6ad7e7cc027d55c5647c93e73cb1b68571d659f9d4f8f6afef`. Future in-place updates require the same signing key, package and a higher version code. The encrypted PKCS#12 keystore has alias `orpheus`. The one-line recovery file contains the password for both the store and the key. Save it in a password manager separate from the keystore. Never commit either file, share this conversation publicly, or include the credentials with an APK. Use private temporary copies for signing. Keep an independent offline backup of the encrypted key.

## Verification and limits

The host ran 109 release unit tests with zero failures or skips and verified SQLDelight debug and release migrations. Tests cover reader timing, source matching, Arabic normalization, scheduling, transfer estimates, smart shelves, reports, reading backup compatibility, repeat restoration and existing theme behavior. Release checks cover APK signature, identity, ABI, native segment alignment, packaged network policy and archive integrity.

No phone or Android emulator was attached. Full installation, upgrade, notification behavior, runtime shader performance, live extensions, device backup and restore, TalkBack, and on-device frame times remain unverified. The build uses Android Gradle Plugin 8.13.2 with compile SDK 37, beyond its recommended API 36. The compiler reported optional AndroidX Window extension classes and a Glance widget stack-trace mapping warning. Verify widgets and device-specific window behavior before distributing publicly.
