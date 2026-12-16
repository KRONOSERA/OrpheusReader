# Orpheus Manga 2.1.0

16 December 2026 · ARM64 · Android 8.0+ · Version code 20100

## Updating from 2.0.8

Back up the library and pause active downloads. Open **OrpheusManga-2.1.0-arm64-v8a.apk** and choose **Update** over the signed 2.0.8 installation. Keep the same download folder, queue and app data. If Android reports a signing conflict, keep the installed app and check the original package and certificate.

This first update is manual because 2.0.8 shipped with its update checker disabled. Android normally blocks installing a lower version code over a newer one. Returning to the Stable channel waits for a later stable version.

## App updates

Go to **More → About → App updates**. Opening the screen from About checks GitHub, unless a downloaded package is ready. **Check again** performs a fresh check. If GitHub still lists 2.0.8 as the latest release, 2.1.0 should show **You’re up to date**.

- **Stable** is the default. **Beta** includes beta and release-candidate builds as well as stable releases. You can switch back at any time.
- The automatic check runs on a roughly daily schedule with a network connection. Android controls the exact timing. Turn **Check automatically** off for manual checks only.
- New releases show their version, size and notes. Tap **Download** when you want the APK. Mobile data may be used. You can cancel a transfer from the screen or notification.
- Once verified, tap **Install** to open the Android installer. If Android asks for permission, grant it for Orpheus Manga, return to the app and tap **Install** again. The installer asks for approval.
- If notifications are disabled, the update screen still shows progress and the installation action. A failed checksum or signer check prevents installation.

### التحديث من الإصدار 2.0.8

احتفظ بنسخة احتياطية من مكتبتك وأوقف التنزيلات مؤقتًا. افتح ملف APK واختر «تحديث» مع الاحتفاظ بالتطبيق وبياناته ومجلد التنزيل. هذا التحديث الأول يدوي.

انتقل إلى «المزيد ← حول التطبيق ← تحديثات التطبيق». القناة المستقرة هي الخيار الافتراضي، ويمكنك اختيار القناة التجريبية. يمكنك إيقاف التحقّق التلقائي أو البحث عن تحديث يدويًا. لا يبدأ تنزيل ملف APK إلا عند الضغط على «تنزيل». بعد التحقّق من الملف والتوقيع، اضغط على «تثبيت» وأكّد العملية في أندرويد.

## Publishing compatible releases

Use [KRONOSERA/OrpheusReader](https://github.com/KRONOSERA/OrpheusReader) and the existing Orpheus signing key. The Android package remains `com.kronosera.orpheusmanga`. Each release needs a strictly increasing Android version code, including builds between a beta and its final stable release.

| Release type | Example GitHub tag | Android version name | GitHub prerelease |
| --- | --- | --- | --- |
| Stable | v2.1.1 | 2.1.1 | Off |
| Beta | v2.2.0-beta.1 | 2.2.0-beta.1 | On |
| Release candidate | v2.2.0-rc.1 | 2.2.0-rc.1 | On |

The ARM64 asset must use the exact form `OrpheusManga-<versionName>-arm64-v8a.apk`. Include one matching entry in `SHA256SUMS.txt`. The updater prefers the GitHub asset SHA-256 digest and reads the checksum file only when the digest is absent. The APK limit is 160 MiB. Publish complete releases with notes. GitHub drafts stay hidden. Stable checks GitHub’s latest stable release and Beta additionally considers the first 50 published entries, ordered locally by version.

The app validates the package ID, Android version requirements, ARM64 libraries, version name, increasing version code and signing certificate. It compares the certificate with the installed package and the pinned Orpheus fingerprint. Files are written in private cache storage, checked after saving, and checked again before opening the system installer. The checker sends requests to GitHub without library data. The code does not contain the signing key.

## Verification

See [the test report](docs/tests-2.1.0.tsv) and [the build guide](GUIDE.md#release-build-and-verification). The optional package test reads a local GitHub release JSON fixture, streams the matching APK through the updater and inspects the saved bytes with Android build tools. It supports the 2.0.8 and 2.1.0 fixtures.

```sh
export ORPHEUS_METADATA="$PWD/release.json"
export ORPHEUS_APK="$PWD/OrpheusManga-2.0.8-arm64-v8a.apk"
./gradlew -I tools/update-test.gradle :app:testReleaseUnitTest --tests '*PublishedUpdateTest'
```

The offline test uses real APK files. Android’s on-device package manager, notification delivery, WorkManager timing and the installation prompt still need a phone or emulator.

The optimized build completed with the existing Android Gradle Plugin warning about compile SDK 37, optional AndroidX Window classes, a Glance stack trace mapping warning and two delicate coroutine API warnings in the notification receiver. Check widgets and window resizing on the target phone.

### On-device checklist

1. Update in place, open a saved chapter in airplane mode and confirm that the library and queued chapters remain intact.
2. Check for updates offline and confirm a localized error. Go online and retry. Confirm that 2.0.8 is never offered over 2.1.0.
3. Enable Beta, disable automatic checks, close the app, reopen and verify both settings. Restore Stable if preferred.
4. Check English and Arabic screens with large text. With notifications off, verify the shortcut to Android notification settings.
5. With a future higher signed release, test cancellation, a completed download, rejecting the Android confirmation and then installing from the verified copy.
