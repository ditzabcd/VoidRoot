# VoidRoot feature scope

This is a scope checklist, not a compatibility claim. Android compilation and
device behavior remain unverified until CI and manual device testing complete.

| Area | Intended scope | Evidence status |
| --- | --- | --- |
| Local storage | Browse and manage local/removable storage and user-granted document trees | Source review in progress |
| File tools | File operations, archives, text editing, checksums, comparisons | Retained in source; CI pending |
| APK tools | Inspect and hand selected APKs to Android's installer | CI/device verification pending |
| Terminal | Local system shell; optional explicitly authorized root shell | CI/device verification pending |
| Root managers | KernelSU, KernelSU Next, Magisk, APatch through libsu | Detection and authorization verification pending |
| TermEx | Install a compatible extension from an existing local APK | Handoff review pending |
| Remote services | Remote storage, terminal connections, servers | Out of scope |
| Other removed products | Updater, vault/media playback, telemetry, ads, running-app controls | Out of scope |

Do not use the former OpenManager feature-parity matrix as a VoidRoot feature
or test report.
