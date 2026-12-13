# Orpheus Manga 2.0.2

ARM64 · Android 8.0 or later · version code 20002

> **Known issue** Some chapter downloads can stall near completion. Resuming may restart the transfer from zero.

## Install and check

Install the signed update directly over Orpheus Manga 2.0.1. Keep the app installed and retain its data. If Android reports a signature conflict, stop and check the installed build before taking any action that could delete your library.

1. Reopen **Explore → Sources** and select an existing source. Verify that the Popular screen opens without the IgnoreGzipInterceptor message.
2. Check Latest and Search. Open a title, wait for the chapters and refresh once.
3. Open a chapter you have permission to read. Verify the pages load, then try a download and an offline reopen.
4. If a different error appears, capture its exact text and source name. Changes to a site's availability or an extension's parser can cause other failures.

## Changes

The 2.0.1 network client added two compression handlers rejected by API 1.6 extensions. This version removes them from the shared builder. OkHttp handles ordinary gzip requests and extensions can now configure compression on their own clients. The app ships OkHttp 5.4.0 and its Brotli and Zstandard libraries. The Android cleartext policy, user agent, cookie handling, repo trust settings and signature checks remain in place.

Opening or refreshing a manga through a 1.6 extension now requests details and chapters in a single call when both are needed. The app passes existing chapters to that call. Background work and screen requests for the same title are serialized. The lock is released after completion, failure or cancellation. Other titles can load independently. Legacy sources and local files retain their separate APIs.

## Release checks

All 121 release unit tests passed with zero failures or skips. Both SQLDelight migration checks passed. The saved extension catalog still produced 1,732 packages in the regression test.

The new tests construct the app's network helper with Android services mocked, exercise gzip and Brotli on a loopback server, and check that extensions can select Zstandard. They also exercise requests for the same manga and different manga, including cancellation. The APK verification script checks the network classes in the compiled DEX files, the native Zstandard library, the signing certificate and the 16 KiB alignment of the ARM64 libraries. The previous APK fails the new network check on its old gzip handler.

The build and offline tests do not establish that every remote site works. Live MangaSwat browsing, the Android update prompt, reading and downloads still require device testing.

The project includes installation and verification commands in GUIDE.md. Review the changes from 2.0.1 in docs/changes-2.0.2.diff. No signing secrets or third-party extension packages are included.
