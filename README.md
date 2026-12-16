<div align="center">

<img src="docs/banner.png" width="100%" alt="OrpheusReader by KRONOSERA • Manga, manhwa and webtoons for Android">

**Orpheus Manga** is an Android reader for local comics, manga and webtoons.

[![Latest release](https://img.shields.io/github/v/release/KRONOSERA/OrpheusReader?style=flat-square&color=f11f4e&labelColor=251d24)](https://github.com/KRONOSERA/OrpheusReader/releases)
[![APK downloads](https://img.shields.io/github/downloads/KRONOSERA/OrpheusReader/total?filter=*.apk&label=APK%20downloads&style=flat-square&color=f11f4e&labelColor=251d24)](https://github.com/KRONOSERA/OrpheusReader/releases)
[![Stars](https://img.shields.io/github/stars/KRONOSERA/OrpheusReader?style=flat-square&color=ffb3c4&labelColor=251d24)](https://github.com/KRONOSERA/OrpheusReader/stargazers)
[![Forks](https://img.shields.io/github/forks/KRONOSERA/OrpheusReader?style=flat-square&color=ffb3c4&labelColor=251d24)](https://github.com/KRONOSERA/OrpheusReader/forks)
[![Last commit](https://img.shields.io/github/last-commit/KRONOSERA/OrpheusReader?style=flat-square&color=ffb3c4&labelColor=251d24)](https://github.com/KRONOSERA/OrpheusReader/commits/main)
[![Open issues](https://img.shields.io/github/issues/KRONOSERA/OrpheusReader?style=flat-square&color=ffb3c4&labelColor=251d24)](https://github.com/KRONOSERA/OrpheusReader/issues)

### [Get the latest APK](https://github.com/KRONOSERA/OrpheusReader/releases/latest)　·　[Try 26 themes](https://kronosera.github.io/OrpheusReader/#themes)　·　[Reader guide](GUIDE.md)

Android 8.0+　 /　 ARM64　 /　 Kotlin & Jetpack Compose　 /　 [Apache 2.0](LICENSE)

</div>

## Reading with Orpheus

| Feature | What you can do |
| --- | --- |
| Smart shelves | Resume a series, find bookmarked chapters or see titles with five or fewer unread chapters. |
| Reader | Switch between pages and continuous scrolling. Set a pace of 5–60 seconds and touch the screen to pause. |
| Theme studio | Preview 26 palettes in light and dark mode, use AMOLED black, or create and share a custom palette. |
| Reading statistics | Check active days, streaks and goals over 30 days. Export a CSV without book titles or source URLs. |
| Downloads | Run chapters in parallel, schedule the queue and retry missing images while keeping saved pages. |
| App updates | Choose Stable or Beta and review signed updates under More → About → App updates. |
| Arabic support | Use the right-to-left interface, search enabled Arabic catalogues and jump to a page with Arabic digits. |

## Install

1. Open [the latest stable release](https://github.com/KRONOSERA/OrpheusReader/releases/latest) and download the **arm64-v8a.apk** asset for your phone.
2. Open the APK. Android lists the app as **Orpheus Manga**. Select a dedicated storage folder.
3. Open **Home → Local manga** for your own comics. For online reading, review a trusted publisher under **Explore → Extensions → ⋮ → Extension repos**. No extension repository is enabled by default.

> [!IMPORTANT]
> Back up your library before upgrading. Pause active downloads and choose **Update** over your signed 2.0.x installation. Keep your queue, cache and download folder. The old 0.2.3 build has a different signature and database. Uninstalling it can erase reading data.

> [!TIP]
> For an HTTP 404, use **Download queue → ⋮ → Retry missing pages**. You can also open the missing page online or preview saved pages offline. [Report a download problem](https://github.com/KRONOSERA/OrpheusReader/issues/new/choose) with the app version, Android version and steps to reproduce.

## دليل سريع

حمّل ملف APK لمعالجات ARM64 من [صفحة الإصدارات](https://github.com/KRONOSERA/OrpheusReader/releases). ستجد التطبيق باسم **Orpheus Manga**. احتفظ بنسخة احتياطية قبل التحديث، خصوصًا إذا كنت تستخدم الإصدار 0.2.3.

- لقراءة ملفاتك، اختر مجلدًا خاصًا بالتطبيق ثم افتح «الرئيسية ← المانغا المحلية».
- لتخصيص الألوان، افتح «المزيد ← الإعدادات ← المظهر».
- لمراجعة وقت القراءة والأهداف، افتح «المزيد ← الإحصاءات».
- إذا ظهر الخطأ 404، افتح قائمة انتظار التنزيلات واختر «إعادة محاولة تنزيل الصفحات المفقودة». يمكنك أيضًا قراءة الصفحات المحفوظة دون اتصال.

- للتحقّق من وجود تحديثات، افتح «المزيد ← حول التطبيق ← تحديثات التطبيق» واختر القناة المستقرة أو التجريبية.

## Release history

| Version | Highlights |
| --- | --- |
| [2.1.0](RELEASE-2.1.0.md) | Checks for releases on GitHub, displays notes and verifies updates before installation. |
| [2.0.8](RELEASE-2.0.8.md) | Adds parallel downloads, verified resume, missing image recovery and offline previews of incomplete chapters. |
| [2.0.2](RELEASE-2.0.2.md) | Fixes the compression conflict when opening compatible sources and combines requests for details and chapters. |
| [2.0.1](RELEASE-2.0.1.md) | Adds repository shortcuts and support for newer extension catalogues. |
| [2.0.0](RELEASE-2.0.0.md) | Introduces smart shelves, automatic reading, scheduled downloads and monthly reports. |

<details>
<summary>Build, verify and contribute</summary>

The [guide](GUIDE.md) includes Gradle build commands and instructions for checking APKs. The [2.1.0 test report](docs/tests-2.1.0.tsv) covers the app, the domain layer and APK verification. Live site behavior depends on the extension and device.

The package is `com.kronosera.orpheusmanga`. Verify the release file against its SHA256SUMS.txt asset. The signing certificate SHA-256 fingerprint is

`937f5e2f7eac4b6ad7e7cc027d55c5647c93e73cb1b68571d659f9d4f8f6afef`

See [Contributing](CONTRIBUTING.md) for bug reports and pull requests.

</details>

## Credits

OrpheusReader is KRONOSERA’s independent fork of [Mihon 0.19.9](https://github.com/mihonapp/mihon). Thanks to the Mihon and Tachiyomi contributors. The original [Mihon README](MIHON-README.md), [Apache 2.0 license](LICENSE) and [FlexibleAdapter license](flexible-adapter/LICENSE) are included. The website uses [Barlow Condensed](docs/barlow-condensed-OFL.txt) and [Space Grotesk](docs/space-grotesk-OFL.txt).
