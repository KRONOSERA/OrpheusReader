# Orpheus Manga 2.0.8

**Stable · Android 8.0 or newer · ARM64 · 25.4 MiB**

Download **OrpheusManga-2.0.8-arm64-v8a.apk** from Assets. Back up your library, pause the queue and choose **Update** over your signed Orpheus Manga 2.0.x installation. Keep your download folder, queue and cache. The old 0.2.3 build uses a different signature and database.

## What changed since 2.0.2

- **Download in parallel.** Choose a profile in **Settings → Downloads → Download profile**. Performance allows three active chapters per source and up to six in total. Balanced is the default.
- **Resume interrupted chapters.** Saved pages are verified and reused when available. New transfers remember their temporary folder across chapter and scanlator renames.
- **Keep other sources moving.** When a source returns HTTP 429, new requests to that source wait for its cooldown. Other sources can continue.
- **Recover missing images.** Reading a chapter online keeps its queue entry in place. The downloader can reuse matching images that the reader has cached.
- **Control individual downloads.** Pause, resume or prioritize one chapter. The queue now distinguishes storage failures, network errors and Wi-Fi restrictions.

## If a chapter stops with HTTP 404

1. Choose **Download queue → ⋮ → Retry missing pages**. Individually paused chapters stay paused.
2. If a gap remains, use **Open page** in the chapter menu to check that page online. If the image loads, return and retry.
3. Use **Read saved pages** to view an incomplete chapter offline. Gaps are marked and your reading progress stays unchanged. A chapter remains incomplete if an image is unavailable both online and in the cache.

## التحديث واستئناف التنزيلات

حمّل ملف APK لمعالجات ARM64 على أندرويد 8 أو أحدث. احتفظ بنسخة احتياطية من مكتبتك، وأوقف التنزيلات مؤقتًا ثم اختر «تحديث» دون حذف التطبيق أو تغيير مجلد التنزيل. إذا ظهر الخطأ 404، افتح قائمة انتظار التنزيلات واختر «إعادة محاولة تنزيل الصفحات المفقودة». يمكنك فتح الصفحة المفقودة عبر الإنترنت أو اختيار «قراءة الصفحات المحفوظة» دون تغيير موضع القراءة.

## Verification

[205 JVM tests passed across 31 suites](https://github.com/KRONOSERA/OrpheusReader/blob/v2.0.8/docs/tests-2.0.8.tsv), including 90 downloader tests. The published APK uses the Orpheus 2.0.0 signing certificate. Compare its SHA-256 with **SHA256SUMS.txt**.

`ecdd476f80340465c77cf5a9e50cc1c49c945579bf6d0de96c3153cfa1df3b04`
