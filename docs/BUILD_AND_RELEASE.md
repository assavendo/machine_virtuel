# Build and release

The current Android build is intentionally reproducible.

Tooling pinned for the current build:
- Android Gradle Plugin 9.5.2
- Gradle 9.6
- JDK 17
- Android SDK 36
- Build Tools 36.0.0
- NDK 28.2.13676358
- stable Rust + cargo-ndk

GitHub Actions:
1. checkout;
2. JDK 17;
3. Android SDK/NDK;
4. Rust stable;
5. cargo-ndk native build for arm64-v8a and x86_64;
6. Gradle unit tests;
7. Android lint;
8. debug APK assembly;
9. APK artifact upload.

A production release must use GitHub Actions secrets for signing. Never commit keystores or passwords.

## Artifact manifest and rollback contract

Every debug APK build now emits `release-manifest.json` beside the APK. The manifest records the exact Git commit, workflow run when available, artifact size and SHA-256. Its `publisher_signature.status` is deliberately `not-attached` for ordinary CI artifacts and `required_for_production` is `true`; this prevents an unsigned debug artifact from being mistaken for a production release.

An update publisher must distribute the APK and manifest together, verify the manifest hash before installation, retain the previously installed version, and only promote the new version after installation and launch checks succeed. If promotion fails, the updater must keep the previous version and report recovery rather than deleting user VM data. Production signing, Android package-manager rollback and multi-version device testing still require release credentials and device acceptance.
