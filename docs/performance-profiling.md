# Targeted performance profiling

This document describes the existing, opt-in profiling path for Waifu Kiss. The benchmark variant is release-equivalent and non-debuggable. It uses the existing Macrobenchmark, Perfetto and Android Studio Profiler tooling. It does not add a profiler SDK to production.

## Build variants and trace policy

`BENCHMARK_TRACE` is `false` in the regular Release variant and `true` in the isolated `.benchmark` variant. The `android.os.Trace` slices below are emitted only when that generated flag is true. The trace helper is inline, and the gallery/artwork draw modifiers are not installed in Release. No gameplay decisions, save scheduling or animation timing depend on tracing.

`BENCHMARK_JANK_STATS` controls the existing JankStats collection. It defaults to enabled for Release and can be toggled for the benchmark variant with `-PbenchmarkJankStats=true|false`. JankStats `isJank` is its own heuristic and must be reported separately from Macrobenchmark frame deadline misses.

## Trace slices

| Slice | Scope |
| --- | --- |
| `WaifuTapAccepted` | Full accepted `GameStore.tap()` processing |
| `WaifuTapChanged` | State commit and any immediate stage-boundary save work |
| `ComboEngine.registerTap` | Combo registration calculation |
| `BoostManager.processTap` | Boost and tap-power calculation |
| `GameStore.progressUpdate` | Stage progress calculation |
| `GameStore.progressCommit` | In-memory progress map and dirty-set update |
| `SavePipeline.enqueue` | Snapshot enqueue call |
| `SavePipeline.writeSnapshot` | Synchronous snapshot write call |
| `SavePipeline.diskWrite` | Encrypted file write, including atomic replacement |
| `FogReveal.draw` | AGSL or fallback fog Canvas draw |
| `FogReveal.update` | Timed fog drift-state update |
| `Artwork.draw` | Artwork subtree draw pass |
| `Particles.draw` | Particle and damage-label Canvas draw pass |
| `LiquidCombo.waveDraw` | Liquid Combo Canvas draw pass |
| `LiquidCombo.animation` | Liquid Combo pulse-frame calculation |
| `Gallery.draw` | Gallery grid draw pass |

`WaifuTapAccepted` slice count is the accepted-tap count. The Macrobenchmark's `tapDriver` status reports injected events and achieved driver rate separately. The two counts must never be treated as equivalent.
`TraceSectionMetric.Mode.Count` reports zero when a selected section is absent from a captured trace. This lets a scenario report a missing or unused operation without inventing a count.

## Macrobenchmark scenarios

The existing scenarios remain in `macrobenchmark/.../GalleryBenchmarks.kt`:

| Scenario | Duration / repetitions |
| --- | --- |
| Cold startup | 5 iterations |
| Gallery fling | 7 iterations, no-AOT and baseline-profile compilation modes |
| 4 TPS | 5 seconds, 3 iterations |
| 6 TPS | 5 seconds, 3 iterations |
| 8 TPS | 5 seconds, 3 iterations |
| 10 TPS | 5 seconds, 3 iterations |
| 12 TPS diagnostic | 1 second, 1 iteration |
| 15 TPS diagnostic | 1 second, 1 iteration |

Tap and gallery scenarios collect `FrameTimingMetric` plus `TraceSectionMetric` sum and count for their selected slices. Keep startup and gallery setup outside the measured action. Run one instrumentation session at a time on the phone. Record device model, Android version, refresh rate, build SHA, compilation mode, scenario, enabled JankStats setting, thermal state and raw output location.

From the repository root, build and run with:

```powershell
./gradlew :app:assembleBenchmark :macrobenchmark:assembleBenchmark
./gradlew :macrobenchmark:connectedBenchmarkAndroidTest -PbenchmarkJankStats=true
./gradlew :macrobenchmark:connectedBenchmarkAndroidTest -PbenchmarkJankStats=false
```

The benchmark application id is isolated from user data and is derived from the selected edition's game id with `.benchmark` appended. The benchmark seeds its own 400 HP stage and clears only that benchmark package. Never install a Debug build on the primary phone or clear the production package.

For a JankStats overhead comparison, use the same phone, app state, scenario, compilation mode and thermal conditions. Alternate enabled and disabled runs, use at least five repetitions per configuration for a reportable comparison, and retain all raw runs. These short existing tap scenarios are diagnostic runs and do not by themselves satisfy that comparison threshold.

## Reading results

- Use `FrameTimingMetric` frame duration and `frameOverrunMs` as separate values. On supported Android versions, `frameOverrunMs` is lateness relative to the display deadline. Do not convert its percentiles into an exact jank percentage.
- `TraceSectionMetric` Sum shows cumulative time in the named slice. Count shows captured slice count. Review both. A frequent slice is not automatically a bottleneck.
- Compare section time with Main Thread, RenderThread, GPU and FrameTimeline evidence in Perfetto. Trace slices can nest, so sums for a parent and its child sections overlap and must not be added together.
- Compare JankStats `isJank` counts separately. It uses a heuristic and is not the same definition as a missed frame deadline.
- Report missing physical results as `NOT MEASURED`. A benchmark build or emulator run is not evidence of physical-device smoothness.

## CPU Profiler workflow

1. Connect the physical device and select the non-debuggable benchmark variant.
2. Open Android Studio Profiler, select the Waifu Kiss benchmark process and choose CPU.
3. Record a fixed scenario after warm-up, such as the 8 TPS benchmark or a repeatable gallery fling. Do not screen-record during the primary capture.
4. Inspect Call Chart and Flame Chart to find methods with high self time or cumulative time. Inspect the call tree to separate tap calculations, Compose work and save work.
5. Correlate candidate methods with the named trace slices and frame deadlines in Perfetto. Record the build SHA and repeat the same capture before making an optimization claim.

## Memory Profiler workflow

1. Select the benchmark process in Android Studio Profiler and start an Allocation recording.
2. Run the same tap scenario, including particle bursts, then stop the recording.
3. Inspect allocation count and bytes by class and stack. Look for repeated temporary objects on the tap and draw stacks, including Bitmap, Paint, Path and Compose-related objects.
4. Inspect GC events and retained objects after repeated stage/character transitions. Take heap dumps only at consistent points in the scenario.
5. Distinguish allocation rate from live/retained heap size. Many short-lived small objects do not establish a memory leak. Confirm retention with a heap path to GC roots.

## Current acceptance status

| Check | Status |
| --- | --- |
| Trace-section and metric implementation | Build-verified, physical capture pending |
| Benchmark build and Release build | PASS |
| Debug unit tests and lint | PASS |
| Edition validator | PASS with existing image-size warnings |
| Benchmark-variant unit suite | 4 `Monetization2Test` failures; Debug suite passes |
| Physical timing, CPU, allocation and GC evidence | PARTIAL: one 6 TPS trace file, no completed Macrobenchmark metrics |
| JankStats enabled/disabled overhead comparison | NOT MEASURED |

### Exploratory 6 TPS trace

| Measure | Single captured iteration |
| --- | --- |
| Driver events | 30 sent at 6.00 TPS |
| Accepted taps | 30 `WaifuTapAccepted` slices |
| FrameTimeline rows in tap interval | 178 |
| FrameTimeline duration P50 / P95 | 59.33 ms / 118.11 ms |
| App deadline-missed rows | 80 / 178 (44.94%) |
| Main Thread, RenderThread and GC comparison | Not captured as a completed baseline/candidate pair |
| Allocation timeline | Not captured |

This is a diagnostic trace from one incomplete run. The frame values were queried from `actual_frame_timeline_slice` within the accepted-tap window, and they do not establish a repeatable performance result or identify the cause. The run emitted `/sdcard/Android/media/dev.gxbriel.lite.macrobenchmark/targeted-profile-6tps-off/TapAcceptanceBenchmark_sustained_iter000_2026-12-30-09-38-06.perfetto-trace`, then instrumentation reported `System has crashed`. The device reconnected with a fresh boot uptime and `ro.boot.bootreason=reboot`. The cause is undetermined. Do not repeat device measurements until the device is stable and this trace has been reviewed.

Do not identify a bottleneck or claim an improvement until raw physical traces support it. This profiling work alone does not authorize an optimization, PR merge or Issue #16 closure.
