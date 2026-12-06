# Android Compose agent guidance

Read the repository's [core guidance](../docs/agent-guides/core.md) and
[architecture](../docs/architecture.md) before changing the Rust boundary. For Android work, also
read [the Android agent skill](docs/agent-skill.md) and [Rust/Android integration](docs/rust-android.md).

## Platform boundary

- `android-compose/` owns the native Android app and Jetpack Compose UI.
- `rust-bridge/` is an independent Cargo workspace and the narrow BoltFFI API for Android. It may
  depend on platform-neutral crates such as `degenview-market-core`; do not add it to the root Cargo
  workspace or pull the desktop `degenview` binary or `eframe` into Android.
- Keep business rules in Rust. Keep Android lifecycle, permissions, navigation, and rendering in
  Kotlin/Compose. Make the FFI surface small, typed, and safe for invalid input.
- Generated Kotlin and native libraries live under `build/boltffi/`. Do not hand edit or commit
  generated output.
- The Pine runtime snapshot lives in `rust-bridge/upstream/`. Its source of truth is the sibling
  desktop repository's `src/pine/` plus the model files listed in
  `docs/pine-upstream.md`. When updating Pine behavior, first update the desktop upstream, then run
  `pwsh tools/update-pine-upstream.ps1` from this directory. Review the vendor diff and
  `UPSTREAM_REVISION`, then adapt only `rust-bridge/src/pine_model.rs` and
  `rust-bridge/src/pine_bridge.rs` for Android. Never edit vendored files by hand; changes there
  will be overwritten on the next sync.
- New Android UI text belongs in `app/src/main/res/values/strings.xml` and translated resource
  directories. Keep all Android translations beside these resources so this subproject can be
  maintained independently.
- Group Kotlin code by feature and adapter: `feature/chart/` owns chart screen, viewport state and
  chart UI; `feature/navigation/` owns app destinations and navigation; `data/<provider>/` owns
  provider transports; `ui/theme/` owns app-wide visual tokens. Keep each composable or state type
  in a file named for its responsibility rather than growing a screen file into a feature module.

## Validation

Use the commands and prerequisites in [Rust/Android integration](docs/rust-android.md). The Android
Variant API packages Rust through BoltFFI before Kotlin compilation and JNI packaging, so `boltffi`,
Rust Android targets, Android SDK and NDK must be installed. Do not claim the whole desktop feature
set works on Android unless each feature has been ported and verified there.
