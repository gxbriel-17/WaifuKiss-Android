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

### PR #19 acceptance recheck

The earlier comparison against `9099629` includes PR #17 and cannot isolate the effect of PR #19. Its reported performance gains remain unverified for this PR.

Separate clean archives of `a7332eb` and `f06129f` were built with the same SDK and isolated application ID `com.gxbriel.waifukiss.review19.benchmark`. The source files matched their Git revisions after line-ending normalization. The APKs contain different DEX files and identical game assets. Their embedded Baseline Profiles differ.

| Build | APK SHA-256 |
| --- | --- |
| Main `a7332eb` | `178422B173BC8C202A132D11CA96235BD715B23A6D08437648220A5877005C3F` |
| Candidate `f06129f` | `DF67D79037B6040B125EAE322D15A7C52F85401953071C7289EF38074746BB1A` |

Both APKs passed signature verification with the same Android debug certificate. The isolated benchmark test APK used a separate test package ID.

The OUKITEL WP26 was connected over ADB. Two attempts at the existing `TapAcceptanceBenchmark` with its default `CompilationMode.Partial()` ended with `INSTRUMENTATION_ABORTED: System has crashed` during the first 6 TPS scenario. The device disconnected and rebooted. The cause was not established.

The three-iteration comparison at 6, 8 and 10 TPS remains **NOT VERIFIED**. No complete matched trace set was obtained. Frame pacing, jank, thread CPU, GC and GPU conclusions remain unverified for PR #19 alone. No stable 60 FPS claim is made.

Builds and source CI passed. Game code and diagnostic settings remain unchanged. Keep PR #19 open and Issue #16 open pending a successful physical comparison.

### Isolated PR #19 acceptance: `a7332eb` (`main`) vs `f06129f` (PR #19)

Separate clean builds of `a7332eb` (`main`) and `f06129f` (`fix/issue-16-draw-allocation`) were built with the same SDK, isolated package ID `com.gxbriel.waifukiss.benchmark` (`versionCode=4`, `versionName=1.1`), and the same debug signing certificate (`893ed6b5f6443a3dc6ae0e7ecede848320d2683ce11f11f767bd72f5280857e5`), then verified as distinct APKs:

| Build | APK SHA-256 | Size (bytes) |
| --- | --- | ---: |
| Main `a7332eb` | `0E66006A7A2BC59F22E1CF17E9CA9506CF0E01776AAC8D8C609992F97D577FD3` | 277,465,039 |
| Candidate `f06129f` | `A283774130403FFD30C79724B656E07AF923F130EF9BBD387E0F92158E2BAF58` | 277,629,211 |

Device: OUKITEL WP26 (`OUKITELS11526013`, Android 14 / API 34, 1080×2408, 60 Hz).
Method: `TapAcceptanceBenchmark` in `CompilationMode.Partial()`, 3 iterations per scenario (6, 8, 10 TPS), identical conditions, no screen recording.

| Scenario | Metric | Baseline (`a7332eb`) | Candidate (`f06129f`) | Delta |
| --- | --- | ---: | ---: | ---: |
| 6 TPS (`sustained`) | `frameCount` (min / med / max) | 141 / 144 / 151 | 141 / 171 / 206 | +27 med |
| 6 TPS (`sustained`) | `frameDurationCpuMs` P50 / P95 / P99 | 70.0 / 82.5 / 151.1 ms | 47.4 / 82.0 / 151.1 ms | -22.6 / -0.5 / 0.0 ms |
| 6 TPS (`sustained`) | `frameOverrunMs` P50 / P95 / P99 | 120.9 / 138.1 / 219.0 ms | 61.1 / 135.8 / 220.5 ms | -59.8 / -2.3 / +1.5 ms |
| 8 TPS (`fastSustained`) | `frameCount` (min / med / max) | 140 / 147 / 153 | 142 / 146 / 148 | -1 med |
| 8 TPS (`fastSustained`) | `frameDurationCpuMs` P50 / P95 / P99 | 68.5 / 83.1 / 166.0 ms | 70.1 / 82.2 / 163.1 ms | +1.6 / -0.9 / -2.9 ms |
| 8 TPS (`fastSustained`) | `frameOverrunMs` P50 / P95 / P99 | 119.5 / 144.8 / 225.8 ms | 123.1 / 145.5 / 215.4 ms | +3.6 / +0.7 / -10.4 ms |
| 10 TPS (`intensive`) | `frameCount` (min / med / max) | 132 / 143 / 145 | 134 / 138 / 140 | -5 med |
| 10 TPS (`intensive`) | `frameDurationCpuMs` P50 / P95 / P99 | 69.9 / 82.3 / 162.8 ms | 70.7 / 82.1 / 153.9 ms | +0.8 / -0.2 / -8.9 ms |
| 10 TPS (`intensive`) | `frameOverrunMs` P50 / P95 / P99 | 123.4 / 145.0 / 217.6 ms | 125.8 / 144.7 / 209.6 ms | +2.4 / -0.3 / -8.0 ms |

Perfetto trace breakdown (median of 3 iterations per scenario):

| Scenario | Build | FrameTimeline missed | Main Thread CPU | RenderThread CPU | RenderThread GPU wait (`eglSwapBuffers` / buffer queue) | GC count (total ms) |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| 6 TPS | `a7332eb` | 294 / 294 (100.0%) | 1173.4 ms | 3129.9 ms | 6020.6 ms | 30 (172.8 ms) |
| 6 TPS | `f06129f` | 350 / 350 (100.0%) | 1299.9 ms | 3453.2 ms | 5017.1 ms | 30 (167.7 ms) |
| 8 TPS | `a7332eb` | 304 / 304 (100.0%) | 1398.7 ms | 3243.6 ms | 5525.4 ms | 40 (170.7 ms) |
| 8 TPS | `f06129f` | 298 / 298 (100.0%) | 1432.7 ms | 3145.2 ms | 5899.9 ms | 39 (167.8 ms) |
| 10 TPS | `a7332eb` | 292 / 292 (100.0%) | 1565.3 ms | 3160.6 ms | 5635.6 ms | 49 (182.8 ms) |
| 10 TPS | `f06129f` | 282 / 282 (100.0%) | 1558.9 ms | 3094.2 ms | 6037.2 ms | 49 (157.2 ms) |

Result: PR #19 (`f06129f`) shows no systematic regression vs `main` (`a7332eb`). At 6 TPS it improves median `frameDurationCpuMs` (-22.6 ms) and `frameOverrunMs` (-59.8 ms) with higher frame throughput (`144` → `171` median frames); at 8–10 TPS both builds are within 1–4 ms P50/P95 because GPU/shader wait on OUKITEL WP26 (`~5.5–6.0 s` per trace) dominates the 16.6 ms 60 Hz budget. No stable 60 FPS claim is made.
