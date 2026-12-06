# Updating the Android Pine runtime

Android embeds a source snapshot of the desktop Pine engine in
`rust-bridge/upstream/`. The snapshot is kept inside this subproject so updating the Android
checkout does not require edits to desktop source files or Cargo workspace membership. The runtime
files are copied verbatim from upstream; Android-specific model shims and the Kotlin-facing API live
outside the snapshot in `rust-bridge/src/pine_model.rs` and `pine_bridge.rs`.

## Refresh from the desktop checkout

After updating the desktop repository to the desired upstream revision, run this from
`android-compose/`:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools/update-pine-upstream.ps1
```

If the upstream checkout is elsewhere, pass its path:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools/update-pine-upstream.ps1 -UpstreamRoot D:\path\to\DegenView-RS
```

The script replaces only `rust-bridge/upstream/` and writes the source Git revision to
`rust-bridge/upstream/UPSTREAM_REVISION`. Review that revision and the full vendor diff. Resolve
behavior or API changes in the Android adapters, not in vendored source, then run the host Rust
check and Android package build. Commit the snapshot, adapters, generated lockfile changes and this
revision marker together.

The sync script reapplies one explicit portability patch after copying: the debugger's reserved
call-site range stays `1 << 40` on 64-bit targets and uses `1 << 28` on 32-bit targets. If the
upstream constant changes, the script stops so an agent can review the new implementation instead
of silently dropping the Android patch.

## Snapshot contents

- `src/pine/` — compiler, interpreter, indicators/builtins, inputs, runtime, outputs, strategy,
  debugger and profiler code.
- `src/model/chart/kind.rs` and `src/model/chart/synthetic/` — chart-kind values and the ticker
  construction helpers referenced by Pine.
- `src/model/forecast/volume_profile.rs` — shared footprint/profile calculations.

The Android model shim intentionally supplies Android-neutral defaults and a small alert message
adapter. It does not import desktop UI, storage, networking or application coordination. Keep
bridge calls off Compose's main thread. The Compose chart draws plot, horizontal-line, `bgcolor()`
and `barcolor()` outputs, `plotshape()`, `plotchar()` and `plotarrow()` markers, `fill()` areas,
overlay `linefill()` areas, and overlay `line.new()`/`box.new()` drawings. Labels, tables,
and drawing objects inside an indicator pane are not connected to the Android chart yet.
The local `request.security()` provider serves the chart's symbol at its current timeframe and
aggregates integer multiples from chart candles through one week. Lower-timeframe, longer/calendar
timeframe, other-symbol and imported-library data are not available yet. Runs use the most recent
10,000 chart candles. Unsupported feeds retain the engine's normal Pine diagnostics/`na` behavior.
