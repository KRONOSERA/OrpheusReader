"""Verify the signed Orpheus Manga 2.2.0 ARM64 package. No signing secrets needed."""
import argparse
import hashlib
import os
from pathlib import Path
import re
import struct
import subprocess
import zipfile

EXPECTED = "937f5e2f7eac4b6ad7e7cc027d55c5647c93e73cb1b68571d659f9d4f8f6afef"

def require(condition, message):
    if not condition:
        raise SystemExit("Verification failed: " + message)

def check_library(image, name):
    require(image[:6] == b"\x7fELF\x02\x01" and struct.unpack_from("<H", image, 18)[0] == 183, name)
    offset = struct.unpack_from("<Q", image, 32)[0]
    size, count = struct.unpack_from("<HH", image, 54)
    loads = 0
    for i in range(count):
        kind, flags, pos, address, physical, disk, memory, alignment = struct.unpack_from(
            "<IIQQQQQQ", image, offset + size * i
        )
        if kind == 1:
            loads += 1
            require(alignment >= 16384 and (pos - address) % 16384 == 0, name + " ELF alignment")
    require(loads > 0, name + " has no loadable segments")

def dex_classes(image):
    """Read class definitions, excluding references to classes provided by extensions."""
    require(image[:4] == b"dex\n", "unexpected DEX format")
    def number(offset):
        return struct.unpack_from("<I", image, offset)[0]
    strings, types = number(60), number(68)
    for i in range(number(96)):
        class_id = number(number(100) + 32 * i)
        string_id = number(types + class_id * 4)
        offset = number(strings + string_id * 4)
        while image[offset] & 128:
            offset += 1
        offset += 1
        yield image[offset:image.index(b"\0", offset)].decode("ascii", "replace")

def check_network_classes(package):
    classes = set()
    for path in package.namelist():
        if re.fullmatch(r"classes[0-9]*\.dex", path):
            classes.update(dex_classes(package.read(path)))
    prefix = "Leu/kanade/tachiyomi/network/interceptor/"
    require(prefix + "IgnoreGzipInterceptor;" not in classes, "obsolete gzip handler present")
    for name in ("CloudflareInterceptor", "UncaughtExceptionInterceptor", "UserAgentInterceptor"):
        require(prefix + name + ";" in classes, "extension client missing " + name)
    for name in ("CompressionInterceptor", "Gzip", "brotli/Brotli", "zstd/Zstd"):
        require("Lokhttp3/" + name + ";" in classes, "missing compression API " + name)
    require("lib/arm64-v8a/libzstd-kmp.so" in package.namelist(), "missing Zstandard library")
    print("Verified extension networking classes and compression runtime")

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("apk", type=Path)
    parser.add_argument("--tools", type=Path, default=Path(os.environ.get("ANDROID_HOME", ".")) / "build-tools/36.0.0")
    parser.add_argument("--certificate", default=EXPECTED, help="Expected SHA-256 fingerprint, for owner-signed forks")
    args = parser.parse_args()
    apk = str(args.apk.resolve())

    def run(tool, *argv):
        return subprocess.check_output([str(args.tools / tool), *argv], text=True)

    verification = run("apksigner", "verify", "--verbose", "--print-certs", apk)
    digest = args.certificate.lower().replace(":", "")
    require("Signer #1 certificate SHA-256 digest: " + digest in verification, "wrong signer")
    require("Number of signers: 1" in verification and "Verified using v2 scheme (APK Signature Scheme v2): true" in verification, "signature")
    run("zipalign", "-c", "-P", "16", "4", apk)
    info = run("aapt2", "dump", "badging", apk)
    for fragment in (
        "name='com.kronosera.orpheusmanga' versionCode='20200' versionName='2.2.0'",
        "minSdkVersion:'26'", "targetSdkVersion:'37'", "native-code: 'arm64-v8a'",
        "application-label:'Orpheus Manga'", "application-label-ar:'Orpheus Manga'",
        "launchable-activity: name='eu.kanade.tachiyomi.ui.main.MainActivity'",
    ):
        require(fragment in info, fragment)
    require("android.permission.REQUEST_INSTALL_PACKAGES" in info, "update installation permission")
    require("application-debuggable" not in info, "debug build")
    manifest = run("aapt2", "dump", "xmltree", apk, "--file", "AndroidManifest.xml")
    require(re.search(r"supportsRtl\(.*?\)=true", manifest), "RTL support")
    require(re.search(r"allowBackup\(.*?\)=false", manifest), "system backup")
    resources = run("aapt2", "dump", "resources", apk)
    strings = Path(__file__).resolve().parents[1] / "i18n/src/commonMain/moko-resources/base/strings.xml"
    required = re.findall(r'<string name="((?:or[78]|up|om22)_[a-z_]+)"', strings.read_text()) if strings.exists() else [
        "or7_mode", "or7_limits", "or7_wait", "or7_legacy", "or7_done", "or7_developer", "or7_credits"
    ]
    require(len([k for k in required if k.startswith("up_")]) >= 34, "missing updater strings")
    require(len([k for k in required if k.startswith("om22_")]) >= 40, "missing shelf and import translations")
    for key in (
        *required,
        "om_mobile_title", "om_mobile_body", "om_mobile_resume",
        "om_copy_failed", "om_download_conflict", "download_notifier_text_only_wifi",
    ):
        match = re.search(
            rf"resource 0x[0-9a-f]+ (?:\S+:)?string/{key}\n(.*?)(?=\n    resource |\Z)",
            resources, re.DOTALL,
        )
        require(match is not None, "missing download message " + key)
        translations = match.group(1)
        require('() "' in translations and '(ar) "' in translations, "missing translation " + key)
        if key == "download_notifier_text_only_wifi":
            require("Downloads are set to Wi-Fi only" in translations, "obsolete Wi-Fi warning")
    print("Verified English and Arabic download messages")
    entry = re.search(r"resource (0x[0-9a-f]+) (?:\S+:)?xml/network_security_config[^\n]*\n\s+.*?\(file\) ([^\s]+)", resources)
    require(entry is not None and "@" + entry.group(1) in manifest, "network config reference")
    config = run("aapt2", "dump", "xmltree", apk, "--file", entry.group(2))
    require("cleartextTrafficPermitted=false" in config and "cleartextTrafficPermitted=true" not in config, "cleartext")
    with zipfile.ZipFile(apk) as package:
        require(package.testzip() is None and "classes.dex" in package.namelist(), "archive integrity")
        check_network_classes(package)
        profiles = {
            b"https://www.facebook.com/Cronos.661",
            b"https://www.instagram.com/cronos_661",
            b"https://github.com/KRONOSERA",
            b"CRONOS",
            b"https://api.github.com/repos/KRONOSERA/OrpheusReader/releases/latest",
            b"com.kronosera.orpheusmanga.SHOW_APP_UPDATES",
            b"AppUpdateCheckJob",
            b"AppUpdateDownloadJob",
            EXPECTED.encode(),

        }
        for name in package.namelist():
            if re.fullmatch(r"classes[0-9]*\.dex", name):
                image = package.read(name)
                profiles = {value for value in profiles if value not in image}
        require(not profiles, "missing profiles or update contract")
        print("Verified updater endpoints, pinned certificate, CRONOS profile links and", len(required), "localized 2.2.0 strings")
        libs = sorted(path for path in package.namelist() if path.endswith(".so"))
        require(any(lib.endswith("libimagedecoder.so") for lib in libs), "missing image decoder")
        for lib in libs:
            require(lib.startswith("lib/arm64-v8a/"), "unexpected ABI")
            check_library(package.read(lib), lib)
        for name in package.namelist():
            require(not name.lower().endswith((".p12", ".jks", ".keystore", ".key")), "private file")
    print(info.splitlines()[0])
    print("Verified signer SHA-256", digest)
    print("Verified 16 KiB alignment for", len(libs), "ARM64 native libraries")
    print("APK SHA-256", hashlib.sha256(args.apk.read_bytes()).hexdigest())

if __name__ == "__main__":
    main()
