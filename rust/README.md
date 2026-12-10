# FuwaStream Rust core

Pure logic (no I/O) in Rust, called from Kotlin through [UniFFI](https://mozilla.github.io/uniffi-rs/) (proc-macro style, Kotlin bindings over JNA).
Every function keeps a Kotlin implementation: the app and all JVM unit tests work with no native library.

```
rust/
  rust-toolchain.toml   pinned toolchain + the three Android targets
  fuwa-core/            the crate (cdylib "libfuwa_core.so")
  uniffi-bindgen/       small bin that generates the Kotlin bindings
```

Kotlin side: `data/core/CoreBridge.kt` (interface + Kotlin implementation), `data/core/NativeCore.kt` (lazy load, `available`),
`src/rust/kotlin/.../RustCore.kt` (the only file that touches the generated `uniffi.*` classes; compiled only when Rust is built).

## Build

Needs rustup (reads `rust-toolchain.toml`), `cargo install cargo-ndk --locked`, and `ANDROID_NDK_HOME` pointing at NDK **r28 or newer**
(older NDKs need `RUSTFLAGS=-Clink-arg=-Wl,-z,max-page-size=16384` for 16 KB page alignment).

- `gradle assembleDebug` runs `buildRustCore`: cargo-ndk for arm64-v8a, armeabi-v7a and x86_64 into `app/build/rustJniLibs`, then
  the bindings into `app/build/generated/uniffi/kotlin` (generated from a host debug build, never committed).
- `-PskipRust=true` or `FDROID_BUILD=true` skips all of it and builds the Kotlin fallback (no JNA, no `.so`). **F-Droid builds use the Kotlin fallback.**
- `cd rust && cargo test` runs the Rust tests; `cargo build --release -p fuwa-core` builds the host library. When
  `rust/target/release/libfuwa_core.so` exists, JVM unit tests load it (`jna.library.path`) and the host-library tests run; otherwise they are skipped.

## Shared cases

`fuwa-core/tests/meta_cases.json` and `tests/backup_cases/*.json` hold the expected values (derived from the Kotlin semantics); the Otakudesu parsers use the golden pages in `app/src/test/resources/otakudesu`. `cargo test` and the JVM
tests (`MetaCasesTest`, `BackupCasesTest`) run the same files; `MetaParityTest`, `BackupParityTest` and `OtakudesuParityTest` also run the Rust bridge and CI fails if they were skipped.

## Add a function

1. Write it in `fuwa-core/src/` and mark it `#[uniffi::export]` (records: `#[derive(uniffi::Record)]`).
2. Add a method to `CoreBridge`, implement it in `KotlinCore` (reference behaviour) and in `RustCore` (calls the generated function; snake_case becomes camelCase).
3. Call it only through `NativeCore.bridge`. Add a Rust test and a JVM test that checks both implementations agree.

R8 keep rules for JNA, `uniffi.**` and `RustCore` are in `app/proguard-rules.pro`.
