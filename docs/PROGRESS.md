# VoidRoot development status

VoidRoot is an independent GPL-3.0 Android project based on OpenManager. This
file tracks the current branch only; historical OpenManager release notes are
not evidence that VoidRoot has passed build or device testing.

## Source work in progress

- Product id: `com.ditz.voidroot`; displayed name: VoidRoot; version `1.0.0`.
- Local file/archive/editor/APK/checksum/comparison tools and local terminal are
  retained in scope.
- Optional root access uses libsu and must be explicitly authorized by the
  user's root manager (KernelSU, KernelSU Next, Magisk, or APatch).
- Shizuku, network-storage/server features, updater, vault/media playback,
  telemetry, ads, and unrelated running-app controls are being removed.
- Release signing requires external CI secrets; no release key belongs in the
  repository.

## Verification status

- Local static checker: passes (`python3 tools/check_voidroot.py`).
- Android XML syntax: 1,018 files parsed successfully with Python's XML parser.
- `git diff --check`: passes.
- Gradle tests, Android compilation, APK inspection, release signing, and device
  installation: **not run / not verified**. They must run in GitHub Actions or
  through a manually approved device test, never in the local checkout.
- The inherited OpenManager website has been removed, and old Fastlane history
  was replaced with versionCode 1 VoidRoot notes for the supported locales.

## Next work

1. Finish the source and resource audit, including local TermEx APK handoff.
2. Review manifest permissions, merged dependencies, provider declarations,
   release signing, and all staged/untracked changes.
3. Run CI-only tests/build and inspect the APK before any publication.
4. Configure signing secrets before creating the first `v*` release tag.
