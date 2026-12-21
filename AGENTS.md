# VoidRoot working rules

- Never build locally or download files, dependencies, SDKs, NDKs, Gradle,
  packages, or CI artifacts locally. The user's internet allowance is 100 MB.
- Run builds, build-dependent tests, dependency downloads, and APK verification
  in GitHub Actions/CI only. Do not invoke the local Gradle wrapper.
- Local work is restricted to offline source inspection, editing, and static
  checks using already installed tools.
- Preserve unrelated work. Do not publish or install unverified artifacts.
