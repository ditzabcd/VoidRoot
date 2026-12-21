# VoidRoot known issues and verification gaps

No Android build or device test has completed for this branch yet. Therefore,
there is no verified claim that the current source is free of compile errors or
runtime defects.

## Open verification gaps

- Compile and run unit tests in GitHub Actions only.
- Verify APK package id, permissions, arm64 native libraries, signing, and
  checksums in CI.
- Test local storage operations, APK installation, and explicit root access on
  a supported Android device after CI passes.
- A signed release still needs externally configured GitHub signing secrets.

Please report reproducible issues with the VoidRoot version, Android version,
steps, expected result, and relevant non-sensitive logs.
