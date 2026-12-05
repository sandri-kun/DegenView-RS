# Agent skill: DegenView Android Compose

Use this guide when adding or changing Android behavior in `android-compose/`.

## Start with the boundary

1. Read `AGENTS.md`, the repo core guidance, architecture, and Rust/Android
   integration guide.
2. Identify whether the change is Android presentation/lifecycle work or shared domain behavior.
   Put the former in Kotlin/Compose and the latter in a platform-neutral Rust crate. Keep Android
   application code and tooling inside `android-compose/`; keep the root Cargo workspace untouched.
3. If Kotlin needs Rust behavior, expose a narrow API in `rust-bridge/` using BoltFFI and
   package it through the Gradle Variant API task. Do not add handwritten JNI entry points.

## Rust API rules

- Export only values/functions BoltFFI can represent cleanly. Keep Android-specific UI state out of
  shared domain types.
- Validate numeric inputs and define behavior for zero, non-finite, empty, and out-of-range values.
- Avoid blocking network, disk, or long-running computation on Compose's main thread. Expose
  asynchronous Rust operations or call synchronous work from an appropriate coroutine dispatcher.
- Prefer existing market and chart core APIs through path dependencies; do not duplicate their rules
  in Kotlin.
- For live market feeds, keep socket lifecycle and reconnect handling in the Android adapter, but
  pass market payloads through a typed BoltFFI function for validation and aggregation. Process
  ordered ticks without conflating them so candle volume, highs and lows remain accurate.
- Keep secrets in the platform secure store. Never pass or log credentials through the bridge.

## Compose rules

- Use state hoisted into lifecycle-aware owners and collect asynchronous state with lifecycle-aware
  Compose APIs. Do not start persistent work from a composable body.
- Provide loading, empty, error, and populated states for data-backed screens.
- Use Android string resources for all visible text and keep translations in sync with repository
  catalogs. Do not hardcode strings in composables.
- Keep controls neutral and surfaces flat, consistent with `docs/agent-guides/ui-style.md`; color
  should communicate data or state.
- Check narrow phone layouts, larger screens, dark and light themes, and accessibility semantics.

## Android source layout

- Keep entry and activity wiring in the app package; put feature code under `feature/<feature>/`.
- For charts, keep screen orchestration in `ChartScreen`, viewport values in `model/`, and painter,
  gesture, header and timeframe composables in `ui/` files named by responsibility.
- Keep venue-specific networking in `data/<provider>/`; do not let provider socket code draw UI.
- Put reusable destinations and bottom navigation in `feature/navigation/`. Keep app-wide theme
  tokens in `ui/theme/`, and chart-specific paint colors beside chart UI.
- When moving a composable, update imports and its callers. Do not retain a monolithic compatibility
  screen or duplicate viewport state during the move.

## Generated artifacts and verification

`boltffi pack android` owns `build/boltffi/kotlin` and `build/boltffi/jniLibs`. Never edit those files
by hand. Run `gradlew :app:assembleDebug` from `android-compose/` to build the app; the Variant API
wires packaging before generated sources are compiled. From the repository root,
`cargo check --manifest-path android-compose/rust-bridge/Cargo.toml` gives host compiler feedback,
but does not verify Android ABI packaging.

Describe exactly which build or device checks were run. A successful Rust host check is not evidence
that an Android APK launches or that all DegenView desktop features are supported.
