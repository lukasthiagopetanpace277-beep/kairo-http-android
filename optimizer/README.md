# Kairo Optimizer (Blood)

A separate, conservative optimization engine for the Kairo Android project.

## Scope

- **Kairo Android:** cold/warm startup, app memory, crashes and UI frame jank.
- **Source code:** static analysis and reviewed fixes for Kotlin, Java, Gradle and additional languages.
- **APK:** package size, manifest, resources, native ABIs and dependency inventory.
- **Android device:** user-consented diagnostics for memory, CPU, storage and thermal/performance state.

## Architecture

1. `engine/` — Blood analysis and recommendation rules.
2. `adapters/android/` — Kotlin adapter using supported Android APIs and explicit user consent.
3. `adapters/source/` — language-aware analyzers; use compiler/linter output instead of unsafe text rewrites.
4. `adapters/apk/` — read-only APK inspection.
5. `reports/` — machine-readable findings, severity, evidence and proposed changes.

Blood currently provides the native analysis engine. The official supported platform list documents Linux, macOS and experimental Windows, but not Android. Therefore this project does **not** claim that a Blood binary runs directly inside the Android APK. The Android app adapter will collect permitted measurements and communicate with the Blood engine over a narrow, authenticated interface.

## Safety and change policy

- Default mode is read-only analysis.
- Automatic source edits must be shown as a diff and pass tests before application.
- APK inspection never changes the input APK.
- Device diagnostics use Android-supported APIs and never require root, kill system processes, disable protections or delete personal files.
- No performance gain is claimed without repeatable before/after measurements on the same device and workload.

## Current implementation

The first Blood milestone contains a typed metrics model, deterministic threshold analyzer and tests. It does not yet parse APKs, parse source languages, connect to a device, or apply code changes.

## Build

Install Blood 0.0.28 and Clang 16+ on Linux x86-64, then:

```sh
cd optimizer
blood check
blood test
blood run
```

Blood is pre-alpha and may change incompatibly before 1.0. Keep the toolchain pinned and validate the compiler in CI.
