# VoidRoot decision ledger

## D-008: No local builds or downloads (22 December 2026)

- **User requirement:** Internet allowance is only 100 MB. Never build or
  download dependencies, toolchains, packages, or artifacts on the local host.
  All builds, downloads, tests requiring build tooling, and APK verification
  must run in GitHub Actions/CI.
- **Incident:** A local Gradle invocation attempted to download Gradle 9.6.0.
  The user interrupted it. No build/test success is claimed; the amount already
  downloaded is unknown. A subsequent process-list check found no Gradle process.
- **Allowed locally:** Offline source inspection, edits, and static checks with
  tools already installed. Do not launch Gradle locally even to inspect tasks.

## D-007: Retain local storage management and offline TermEx installation

- **VERIFIED:** The storage list edits, hides, and reorders local device/SAF
  entries. Network choices are isolated in `AddStorageDialogFragment` and have
  already been removed. Restore the existing list implementation rather than
  removing local storage settings.
- **VERIFIED:** The TermEx installer still imports the deleted updater and
  downloads executable APK/bootstrap payloads. Remove that download flow;
  retain user-selected local APK installation and installed local shell support.
- **Tradeoff:** Users supply a trusted extension APK themselves. Opening the
  system installer is not evidence that installation completed successfully.
- **UNKNOWN:** Android compilation and runtime behavior remain pending CI/device
  verification; source checks alone are not sufficient for publication.

## D-001: Use the upstream source as a GPL-3.0 starting point

- **Decision:** Fork the source into a new public repository while retaining
  GPL-3.0 terms, copyright notices, and required attribution.
- **Evidence:** Upstream repository is GPL-3.0 and the current tree contains
  author notices in source files and `LICENSE`.
- **Tradeoff:** Some inherited package names and implementation structure may
  remain during the first migration stages; product identity, package id,
  documentation, and behavior are changed independently.

## D-002: Root only; no Shizuku fallback

- **Decision:** Keep libsu as the root transport and remove Shizuku APIs,
  providers, UI, and fallback dispatch.
- **Evidence:** Shizuku is a complete alternate execution path in root,
  settings, app manager, and manifest. It conflicts with the requested root
  only scope and explicit authorization rule.
- **Tradeoff:** Android/data access through wireless debugging is no longer a
  feature. Users need real superuser access for privileged operations.

## D-003: Keep the local toolkit and remove service products

- **Decision:** Preserve local file management, APK/archive/HEX/text/checksum/
  comparison tools, and terminal. Remove remote storage, servers, vault, media,
  update, and background-control products.
- **Evidence:** These products account for most network, media, crypto, and
  foreground-service dependencies while falling outside the requested scope.
- **Tradeoff:** The resulting APK loses remote and media features in exchange
  for a smaller dependency and permission surface.

## D-004: Never ship signing credentials

- **Decision:** Remove the tracked upstream keystore and hardcoded fallback
  credentials. Release signing is configured only from CI secrets; debug builds
  use the Android debug key.
- **Evidence:** `signing.gradle` currently embeds credentials and references a
  tracked keystore.
- **Tradeoff:** Existing OpenManager-signed installs cannot be upgraded as the
  same application unless the original signing key is supplied outside this
  repository.

## D-005: GitHub Actions is the build authority

- **Decision:** Keep one reviewed Android CI workflow for tests and APK builds,
  plus a tag-triggered release job. Remove emulator profiling, website deploy,
  remote-terminal infrastructure, and unrelated asset workflows.
- **Evidence:** The current workflow set contains product-specific profiling,
  network E2E, and website jobs that do not validate VoidRoot's stated scope.
- **Tradeoff:** Device compatibility still requires manual device testing after
  CI; CI cannot prove root-manager behavior on every phone.
