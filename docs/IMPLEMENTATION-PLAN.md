# VoidRoot implementation plan

## Phase 1: identity and trust boundary

1. Change the application id, visible labels, package metadata, and product
   documentation to VoidRoot.
2. Remove the tracked upstream keystore and fallback signing credentials.
3. Make release signing secret-only and leave unsigned/debug fallback behavior
   explicit in CI.

## Phase 2: explicit root runtime

1. Remove Shizuku source, dependencies, provider, settings, and execution
   branches.
2. Reduce root detection to KernelSU, KernelSU Next, Magisk, APatch, and a
   generic `su` fallback.
3. Make root acquisition explicit and remove eager startup probing that can
   request or initialize privileged access.
4. Keep destructive command confirmation and root command auditing while
   preserving ordinary local file and non-root shell operations.

## Phase 3: local product surface

1. Remove remote storage, servers, vault/media, automatic update, app
   background-control, and unrelated background services.
2. Keep local file browsing, file jobs needed by foreground user actions, APK
   inspection, archives, HEX/text editors, checksums, comparisons, and terminal.
3. Reduce manifest permissions and providers to the local file manager surface.
4. Apply an AMOLED black default theme without adding a background process.

## Phase 4: build and documentation

1. Replace upstream README, privacy, security, changelog, and contribution
   guidance with VoidRoot documentation.
2. Consolidate GitHub Actions into CI and release workflows with no signing
   material in the tree.
3. Run static source scans and GitHub Actions build/test jobs.
4. Inspect produced APK contents, manifest permissions, dependency metadata,
   and checksums before publishing a release.

## Acceptance evidence

- No Shizuku symbols, provider, dependency, or user-facing strings remain.
- No tracked signing key or hardcoded signing credential remains.
- Manifest has no boot receiver, update/media/network server, or remote storage
  component.
- Root is not requested during process startup.
- CI reports build and test results; no unsupported device compatibility claim is
  made without device evidence.
