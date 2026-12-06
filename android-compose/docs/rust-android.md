# Rust and Android integration

Android uses a native Kotlin/Jetpack Compose shell. Shared market behavior stays in Rust. The
`degenview-android` crate under `rust-bridge/` exposes the small Kotlin-facing API with
BoltFFI and depends on `degenview-market-core`; it deliberately does not depend on the desktop app.
`rust-bridge/` has its own Cargo workspace and lockfile, outside the root workspace. This keeps
Android tooling and dependencies local to the Android project while allowing reuse of the existing
market-core crate as a path dependency.

## Build flow

The Gradle `packageRustAndroid` task runs `boltffi pack android` from `rust-bridge/`. The Android
Variant API registers its Kotlin and JNI output directories as generated sources, which wires the
task before compilation and native-library packaging. BoltFFI produces generated Kotlin sources and
one native library per configured Android ABI under `build/boltffi/`.
The generated output is ignored and must not be edited or committed.

Prerequisites:

- Rust toolchain and Android targets for the ABIs configured by BoltFFI.
- BoltFFI CLI matching the pinned Rust crate version in `rust-bridge/Cargo.toml`.
- Android Studio or Android SDK, including the NDK.
- `android-compose/local.properties` pointing to the local Android SDK (kept out of version control).

From the repository root, check the Rust bridge on the host:

```sh
cargo check --manifest-path android-compose/rust-bridge/Cargo.toml
```

Build the Android debug app from `android-compose/`:

```sh
./gradlew :app:assembleDebug
```

On Windows use `gradlew.bat :app:assembleDebug`. The Gradle build invokes BoltFFI, which builds the
configured Android ABIs and refreshes the generated bindings before Kotlin compilation.

## Current scope

The chart screen loads BTCUSDT spot candles from the existing Binance market provider and consumes
Binance aggregate trades over an Android OkHttp WebSocket. Kotlin owns connection lifecycle and
reconnection; each trade payload crosses BoltFFI so Rust validates it and updates the current OHLCV
candle. The chart loads an initial 160 candles, then prefetches older history and pages backward in
1,000 candle batches as the viewport approaches the oldest held candle. Shared market-core rules set
the 99,000 candle capacity, retry delay, page merge and deduplication behavior. Empty pages mark
provider history as exhausted. The Android picker currently offers `1m`,
`5m`, `15m`, `1h`, `4h` and `1d`; calendar-month live aggregation is not exposed. The other bottom
navigation destinations are presentation placeholders, not desktop feature implementations.

The history policy follows `market::history::OlderHistory`: prefetch once after the first load,
request another page near the oldest visible bars, stop on an empty page or at the shared capacity,
and wait 15 seconds after a failed request before retrying. Rust `market::history::prepend` owns
page ordering and duplicate removal, so older pages cannot move or duplicate the current live tail.

The Compose implementation is grouped by responsibility: `feature/chart/ChartScreen.kt` coordinates
screen state, `feature/chart/model/` owns viewport state, `feature/chart/ui/` contains the chart
canvas and controls, `feature/navigation/` owns app destinations, and `data/binance/` adapts history
and WebSocket data to the Rust bridge. Keep the chart's live price annotation sourced from the newest
candle; horizontal viewport navigation changes which candles are visible, not the quoted price.

Pine indicators run in the vendored upstream Pine compiler/runtime through
`rust-bridge/src/pine_bridge.rs`. The chart's Indicators control accepts Pine v6 source, reads scalar
input defaults, allows those values to be edited, and runs the indicator over the current candle
history. Plot, hline, bgcolor, barcolor, fill, shape/character/arrow markers, and overlay line/box
drawings are drawn in Compose. The
Android Pine source snapshot and its refresh procedure are documented in [Pine upstream](pine-upstream.md). Android
currently supplies no imported Pine libraries; its local `request.security()` provider serves the chart symbol at the
active timeframe and aggregates higher integer-multiple timeframes through one week from chart
candles. Lower-timeframe, longer/calendar timeframe and other-symbol requests remain unavailable.
Script runs use the newest 10,000 candles. Only scalar inputs can be edited in the dialog; source is
compiled and evaluated by the upstream engine.

Persistence, watchlists, the full desktop chart toolset, and the rest of the desktop workflows still
need Android-facing services and Compose screens before they are available on Android. Add each
capability against existing Rust domain logic and document its Android-specific behavior.

Do not expose the desktop `eframe` app through BoltFFI. Platform UI, Android permissions, lifecycle,
secure storage, and background scheduling belong to Android adapters; pure market rules belong to
the Rust core.
