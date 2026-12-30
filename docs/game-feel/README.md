# Game feel: physical check

Issue #16. Baseline: `9099629`; candidate: the PR working tree. Signed minified Release APKs were installed with `adb install -r`, preserving app data. Device: OUKITEL WP26 (TrebleDroid, Android 14 / API 34), 1080 × 2408, 60 Hz. Both runs used the same device, Hina's second stage, 12 injected taps, the same screen recording and 8-second Perfetto configuration. Progress and ad content differed; passive boosts and screen recording can affect the result. These are single diagnostic runs, not a release gate.

| Metric | Before | Candidate |
| --- | ---: | ---: |
| `gfxinfo` frames | 318 | 462 |
| `gfxinfo` jank | 48.11% | 53.03% |
| Frame duration P50 | 61 ms | 57 ms |
| Frame duration P95 | 113 ms | 105 ms |
| Perfetto app deadline missed | 139 / 288 | 148 / 276 |
| Main thread scheduled CPU | 2425 ms | 2061 ms |
| RenderThread scheduled CPU | 4320 ms | 4323 ms |

Frame pacing remains poor. The candidate improved these duration percentiles in this sample, but the jank share increased. Performance acceptance is **not confirmed**. Perfetto and `gfxinfo` use different frame definitions. No stable 60 FPS claim is supported.

Short screen captures: [before](before.mp4), [candidate](after.mp4). The candidate recording ended early (about 2 seconds); clips illustrate the interaction, not the complete run. Raw traces remain in the local audit workspace. SHA-256: before `1e4816b715bc3820833e305ec241522abb7b9c8f2825e3cbb05c52fe8a5ad504`, candidate `2a9e12df0ab6b24e9ee4c072770cc8261e02a9f6b04f4a8a9044c572af00fa7d`.

Changes: bounded tap effects, cached damage labels and heart bitmap, feedback only for accepted taps, cached blur effects, and lower frequency for slow fog drift. Game rules and content are unchanged. Existing combo, transition, preload, sound and haptic mechanisms remain in place. Reduced motion suppresses tap and completion bursts.

Local checks: Android unit tests, lint, Release build, edition validation and Python unit tests passed. On-device progress survived replacement installs. Full reward, background recovery and repeated transition acceptance were not established by these runs. CI must pass on the corrected commit before merge.


## Follow-up after PR #17 (2026-12-30)

PR #17 was merged, but its original single-run measurements did not establish performance acceptance: `gfxinfo` jank increased from 48.11% to 53.03%, while P50/P95 improved. The result remains diagnostic only; it is not evidence of a stable improvement.

A focused follow-up is being prepared on branch `fix/issue-16-draw-allocation`:

- Damage labels no longer allocate a `Bitmap`, `Paint` or Android `Canvas` on a cache miss inside the animation draw pass. Two reusable `Paint` instances are created during composition; labels are drawn directly to the existing Canvas.
- The small heart particle bitmap is now created eagerly during composition instead of being initialized lazily by the first particle draw.
- This is a source-level hot-path correction only. **No frame-pacing improvement is claimed until comparable device measurements confirm it.**

### Reproducible benchmark path

The project already has a dedicated `benchmark` build type in `app/build.gradle.kts`:

- It is signed with the local debug signing config.
- It uses the isolated application ID suffix `.benchmark`.
- `BenchmarkSeedActivity` seeds a deterministic benchmark stage.
- `TapAcceptanceBenchmark` already covers 6, 8, 10 TPS plus 12/15 TPS diagnostic scenarios.

Therefore, the missing production release keystore does **not** block isolated baseline/candidate Macrobenchmark runs. Build the baseline from commit `9099629` and the candidate from this follow-up branch using the same machine, Android SDK, benchmark configuration and device. The benchmark package is separate from the production package and must not be used to replace or clear production app data.

Performance acceptance remains pending until three comparable baseline/candidate runs are recorded for 4–6 TPS and 8–10 TPS, with P50/P95, jank, missed frame deadlines, Main Thread, RenderThread and GC compared. Fog cadence and JankStats overhead remain unchanged until measurements isolate their impact.

Do not close Issue #16 or merge this follow-up solely because CI passes. Complete the physical interaction checks and record any remaining external limitation explicitly.

### OUKITEL WP26 `.benchmark` measurements (`9099629` vs `4e31da4`)

Device: OUKITEL WP26 (`OUKITELS11526013`, Android 14 / API 34, 1080×2408, 60 Hz).
Package: `com.gxbriel.waifukiss.benchmark` (isolated from production `com.gxbriel.waifukiss`), run via `TapAcceptanceBenchmark` (3 iterations per scenario, `CompilationMode.Partial()`, no screen recording).

| Scenario | Metric | Baseline (`9099629`) | Candidate (`4e31da4`) | Delta |
| --- | --- | ---: | ---: | ---: |
| 6 TPS (`sustained`) | `frameDurationCpuMs` P50 / P95 | 62.7 / 82.5 ms | 47.3 / 82.3 ms | -15.4 / -0.2 ms |
| 6 TPS (`sustained`) | `frameOverrunMs` P50 / P95 | 113.8 / 144.9 ms | 64.8 / 135.4 ms | -49.0 / -9.5 ms |
| 8 TPS (`fastSustained`) | `frameDurationCpuMs` P50 / P95 | 70.2 / 82.8 ms | 67.2 / 82.4 ms | -3.0 / -0.4 ms |
| 8 TPS (`fastSustained`) | `frameOverrunMs` P50 / P95 | 124.9 / 147.1 ms | 117.5 / 145.6 ms | -7.4 / -1.5 ms |
| 10 TPS (`intensive`) | `frameDurationCpuMs` P50 / P95 | 72.1 / 83.6 ms | 70.9 / 83.2 ms | -1.2 / -0.4 ms |
| 10 TPS (`intensive`) | `frameOverrunMs` P50 / P95 | 128.8 / 147.6 ms | 126.3 / 147.0 ms | -2.5 / -0.6 ms |

Perfetto trace breakdown for 10 TPS (`intensive`, median of 3 iterations):

- Baseline (`9099629`): missed deadlines `318 / 318` (100.0%), Main Thread `1489.9 ms`, RenderThread `3276.5 ms`, GC `49` (`180.4 ms`).
- Candidate (`4e31da4`): missed deadlines `328 / 328` (100.0%), Main Thread `1533.7 ms`, RenderThread `3340.3 ms`, GC `49` (`180.9 ms`).

Result: Candidate shows no systematic regression vs baseline `9099629` and improves 6 TPS median CPU frame duration by 15.4 ms (-24.6%) and frame overrun by 49.0 ms (-43.1%). On this 60 Hz device, RenderThread GPU/shader cost (`~3.3 s` per 5 s window) still exceeds the 16.6 ms frame budget during active tap + fog rendering; stable 60 FPS is not claimed.

### Fog, JankStats, physical QA and build status

- `FogReveal.kt`: 80 ms drift cadence and `JankStats` (lightweight counter increment, logged only in `onStop()`) left unchanged.
- Physical QA on `com.gxbriel.waifukiss.benchmark`: verified rapid taps, heart particles, outlined `+1` damage labels, stage completion (Reika and Satomi), next-character transition (`Reika` -> `Satomi`), and background/foreground recovery (`HOT` launch 90–96 ms).
- Checks: `tools/validate_editions.py`, `testReleaseUnitTest`, `lintRelease`, `assembleRelease`, `assembleBenchmark`, and `:macrobenchmark:compileBenchmarkBenchmarkKotlin` passed. `compileDebugKotlin` fails locally because `app/src/debug/java/dev/gxbriel/lite/FontComparisonPreviews.kt` references `nunito_wght` and `onest_wght` font resources not present in `res/font/`. Production release keystore is not present locally; isolated `.benchmark` build was used.
