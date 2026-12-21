# VoidRoot 1.0.0

Initial independent VoidRoot release based on OpenManager.

- Retains local file, archive, text, checksum, comparison, APK, and terminal
  workflows.
- Supports explicit libsu root authorization for KernelSU, KernelSU Next,
  Magisk, and APatch.
- Removes remote-storage/server products, vault and media-player products, the
  in-app updater, Shizuku integration, telemetry, and advertising.
- Release artifacts target arm64-v8a and are signed with externally supplied
  release credentials.

Build and test status must be taken from the matching GitHub Actions run. No
device compatibility claim is made without a separate device test.
