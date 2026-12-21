# VoidRoot

VoidRoot is an independent GPL-3.0 Android file manager and local toolkit based
on OpenManager. It keeps local file and archive management, text editing,
checksum and comparison tools, APK operations, and a local terminal.

## Scope

- Local storage, removable volumes, and user-selected document-tree locations.
- File, archive, text, checksum, comparison, and APK tools.
- Local shell and optional root shell through libsu. Root access is requested
  explicitly from the installed root manager; supported managers include
  KernelSU, KernelSU Next, Magisk, and APatch.
- Optional TermEx-compatible shell extension installation from an APK already
  present on the device. VoidRoot does not download or build extension APKs.
- AMOLED-black appearance and an arm64-v8a release target.

VoidRoot does not include remote storage or terminal connections, servers,
vault/media-player products, an in-app updater, telemetry, or ad services.
Privileged operations require actual root authorization; ordinary local file
operations do not.

## Build and verification

Builds, tests that require Gradle, dependency/toolchain downloads, and APK
verification are run only in GitHub Actions. The local checkout is not a build
environment. Release APKs require externally supplied signing secrets; no
release key is stored in this repository.

The Android CI workflow runs unit tests, assembles the release APK, checks the
arm64 package contents, and publishes signed releases for approved version tags.
See [`docs/IMPLEMENTATION-PLAN.md`](docs/IMPLEMENTATION-PLAN.md) and
[`docs/VOIDROOT-AUDIT.md`](docs/VOIDROOT-AUDIT.md) for scope and verification
status. A CI build is not evidence of device compatibility; installation and
root-manager behavior still require manual device testing.

## License and attribution

VoidRoot is distributed under GPL-3.0. It is an independent project based on
OpenManager; see [`LICENSE`](LICENSE) for the license and the retained source
copyright notices for attribution.
