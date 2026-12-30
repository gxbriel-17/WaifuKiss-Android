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
