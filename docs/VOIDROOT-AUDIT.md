# VoidRoot architecture audit

Status: repository discovery completed from upstream OpenManager commit
`62b5a4d0fe9f3cb203b3c26b5be7df8f0d784186` (`Release v3.6.15`).

## Confirmed repository facts

- The Android module contains 1,057 Java/Kotlin source files and 1,077 resource
  files.
- The application currently includes two Rust native subsystems, a tracked
  signing keystore, Shizuku API/provider integration, libsu integration, four
  network storage protocols, FTP/WebDAV servers, a vault, media playback,
  update downloads, app management, and several foreground services.
- The current application id is `com.y.om`; the visible product name and
  documentation identify the app as OpenManager.
- The current manifest requests network, usage access, install/delete package,
  notification, wake lock, boot completed, foreground service, and broad
  storage permissions.
- `signing.gradle` contains fallback credentials for the tracked
  `keystore/openmanager.jks`. This is unsuitable for an independent public
  repository and must not be carried into VoidRoot.
- Shizuku appears in Gradle dependencies, the manifest provider, root status
  models, settings, running-apps code, APK installation paths, and privileged
  command dispatch.
- Startup initializes libsu, network clients, background caches, update
  cleanup, notifications, and warm-up work. This is more work than a manual
  root file manager needs at process start.

## Product boundary for VoidRoot

VoidRoot is a local-first Android file manager and toolkit. Ordinary local file
operations and the local system shell remain usable without root. Its supported
product surface is:

1. Local filesystem browsing and file operations, including root paths only
   after the user explicitly grants root access.
2. APK metadata and inspection, archive handling, HEX viewing/editing, text
   editing, checksums, and file comparison.
3. An interactive local terminal, with an optional root session requested by an
   explicit user action.
4. Detection and display of KernelSU, KernelSU Next, Magisk, and APatch when
   their `su` implementation is available.
5. Safety prompts and command guards for destructive or privileged operations.
6. AMOLED black presentation with no telemetry, ads, update service, or
   unattended background work.

The following upstream surfaces are outside the boundary and will be removed:

- Shizuku and its alternate privileged execution path.
- FTP, SFTP, SMB, WebDAV, and remote terminal storage.
- FTP and WebDAV servers, quick settings tile, and network access.
- Vault and media playback/import services.
- Automatic update checks/downloads and update receivers.
- Boot receivers, app background-control refresh, and unrelated foreground
  services.
- Firebase, telemetry-like providers, and unrelated website/release workflows.

## Root authorization invariant

Normal app startup must not invoke `su`, open a root shell, or ask for root.
Root access is requested only from an explicit user action that needs it. Once
authorized, the root session is reused for that operation and is closed or
invalidated on failure. File browsing must show a clear locked/unavailable
state when root is required but not authorized.

## Compatibility and evidence limits

- KernelSU, KernelSU Next, Magisk, and APatch are detection targets, not a
  claim that every vendor build exposes identical APIs.
- APK inspection and archive support will remain only where the resulting
  dependency graph and Android packaging can be verified by CI.
- Device behavior, root-manager detection, and privileged file operations are
  not yet verified. CI build/test and real-device evidence are still pending.
- The inherited OpenManager website and historical Fastlane changelog entries
  were removed; current store notes use VoidRoot versionCode 1 metadata.
