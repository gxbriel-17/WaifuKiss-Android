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

## Follow-up investigation

Moved creation of the damage-label bitmap, Android Paint and Android Canvas to the tap callback. Each burst carries its already-rendered label. The heart bitmap is now built when the composable is remembered, before its first particle draw. The small bounded label cache is accessed only on tap. JankStats tracking is enabled only in debug builds, so Release frames no longer run its listener.

The isolated Macrobenchmark variant can select static fog (`fogDriftMs=0`), the prior 12.5 Hz drift (`fogDriftMs=80`) or 60 Hz drift (`fogDriftMs=16`). Its seed activity resets only the separate `.benchmark` app and seeds the same 400 HP stage. It does not clear the production game.

Three baseline runs completed at 6 and 10 TPS. The first candidate static-fog comparison produced a median CPU frame time of 70.0 ms at 6 TPS and 64.9 ms at 10 TPS, versus baseline 60.4 ms and 71.3 ms. This mixed result does not establish a jank win. A repeat capture stalled before its third iteration completed. Results from that incomplete run were discarded. Three valid candidate repeats and the 60 Hz comparison remain outstanding. No fog mode is selected on the strength of these incomplete measurements.

The bitmap/cache/JankStats source changes compile locally and pass Android unit tests, lint and Release packaging. Repeated physical stage/hero transitions, background recovery and rewarded-ad delivery were not re-run in this follow-up.

Short screen captures: [before](before.mp4), [candidate](after.mp4). The candidate recording ended early (about 2 seconds); clips illustrate the interaction, not the complete run. Raw traces remain in the local audit workspace. SHA-256: before `1e4816b715bc3820833e305ec241522abb7b9c8f2825e3cbb05c52fe8a5ad504`, candidate `2a9e12df0ab6b24e9ee4c072770cc8261e02a9f6b04f4a8a9044c572af00fa7d`.

Changes: bounded tap effects, cached damage labels and heart bitmap, feedback only for accepted taps, cached blur effects, and lower frequency for slow fog drift. Game rules and content are unchanged. Existing combo, transition, preload, sound and haptic mechanisms remain in place. Reduced motion suppresses tap and completion bursts.

Local checks: Android unit tests, lint, Release build, edition validation and Python unit tests passed. On-device progress survived replacement installs. Full reward, background recovery and repeated transition acceptance were not established by these runs. CI must pass on the corrected commit before merge.
