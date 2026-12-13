# Orpheus Manga 2.0.1

13 December 2026 · ARM64 · version code 20001 · Android 8.0 and later

## Update and add a repository

Install the signed APK over the official Orpheus Manga 2.0.0 build. The package name and certificate stay the same. If Android reports a signature conflict, keep your existing installation and back up your data before investigating.

1. Open **Explore → Extensions → ⋮ → Extension repos → Add**.
2. Choose **Use Keiyoushi** to fill the URL from the screenshot, or paste an HTTPS extension index ending in `index.pb` or `index.min.json`.
3. Review the URL and choose **Add** only if you trust the publisher. Adding a repository trusts its extension signing key. Third-party extensions can access app data. Mihon provides no official repository. No repository is added automatically.
4. Return to **Extensions**. In **⋮ → Filter**, enable Arabic to see Arabic results. Search by name and review each extension before installing it. Use authorized sources only.
5. For a previously saved Keiyoushi link, tap refresh on **Extension repos**. Orpheus recognizes the old JSON directory and requests the protobuf catalog. A second entry is unnecessary.

## What changed

- The catalog reader accepts compressed and uncompressed protobuf, embedded lists and HTTPS list references. It checks the fingerprint saved for the repository. Keiyoushi also has a pinned certificate fingerprint matching its published metadata. A key change will require independent verification and a code update for this shortcut.
- GitHub raw, blob and raw.githubusercontent.com links resolve to one repository. The copy action returns the compatible index URL. Previously stored JSON repository directories stay valid. New protobuf repositories use the full index URL as their key. The existing backup flow preserves both.
- Both mihon://extension-store and tachiyomi://add-repo links open a confirmation. Opening a link alone does not approve it. The Add dialog and messages include English and Arabic.
- Orpheus recognizes extension API 1.6 metadata alongside the earlier 1.4 and 1.5 versions. It uses the catalog APK and icon URLs, respects language and content filters, and checks the downloaded package name, version and certificate before passing it to the installer.
- The source API bridges combined manga updates to the existing separate details and chapters calls. Source-specific memo fields are in memory. They are not retained by the legacy database. Extensions depending on persistent memo data or additional APIs can require further changes.

## Verification

All 118 release unit tests passed, including nine catalog tests. Both SQLDelight migration checks passed. A recorded HTTPS response from the Keiyoushi index was replayed through the same HTTP response, decoding and mapping code. The app mapped 1,732 extensions, including 62 tagged Arabic. The catalog changes over time. Those counts are specific to this snapshot. Filters affect the visible list.

No third-party extension code was executed. Device installation, the Android installer flow and live chapter access remain unverified. The source archive contains the full project and the changes relative to 2.0.0 in `docs/changes-2.0.1.diff`. See the README for build, signing and verification commands. The signing key stays outside the project.

To repeat the optional catalog replay, set `ORPHEUS_REPO_FIXTURE` to the absolute path of a saved Keiyoushi index.pb file before running `./gradlew :app:testReleaseUnitTest --rerun-tasks`. The other tests use synthetic inputs. A newer index can change the catalog replay results.

## References

- [Mihon extension FAQ](https://mihon.app/docs/faq/browse/extensions)
- [Mihon v0.20.1 source API](https://github.com/mihonapp/mihon/tree/v0.20.1/source-api) and [store format](https://github.com/mihonapp/mihon/blob/v0.20.1/data/src/main/java/mihon/data/extension/model/NetworkExtensionStore.kt) under the Apache License 2.0
- [Keiyoushi repository metadata](https://raw.githubusercontent.com/keiyoushi/extensions/repo/repo.json)
