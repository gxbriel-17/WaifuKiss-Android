# Tap and artwork performance

## Rendering investigation

Perfetto traces from the physical 60 Hz phone showed substantial time in
RenderThread and main-thread postAndWait. In one 8 TPS trace after the earlier
optimizations, RenderThread used 19.18 s of CPU and main used 8.66 s. The
corresponding source baseline trace reported 18.23 s and 8.20 s. These are
whole-trace CPU totals. They do not identify a particular shader as the cause.
FrameTimeline classified most frames in the sampled trace as buffer stuffing,
often together with an app deadline miss.

The artwork layer recreated its BlurEffect as animated progress changed,
even during the first 55% when the blur radius is constant. The layer now reads
a derived blur fraction and reuses the initial effect. The existing smooth
radius curve is unchanged. This removes redundant layer updates while the
fraction remains constant. The effect still changes during the sharpening
phase.

## Focused physical check

One 80-tap run per build at approximately 8 TPS, on the same phone with ads
disabled in temporary benchmark builds. The app data was retained between
builds. The starting art progress differed, 0/400 before and 116/400 after.
The latter run crossed 55% near the end. The working tree also contained a
particle rendering change in the after build. That change is excluded from this
PR, so the comparison cannot attribute the improvement to the blur change.
The runs do not establish release acceptance.

| Metric | Before | After |
|---|---:|---:|
| gfxinfo frames rendered | 350 | 515 |
| gfxinfo janky frames | 210 (60.0%) | 117 (22.7%) |
| gfxinfo legacy janky frames | 284 (81.1%) | 508 (98.6%) |
| gfxinfo P50 / P95 / P99 | 93 / 150 / 150 ms | 38 / 109 / 150 ms |
| RenderThread CPU in 13 s trace | 7.05 s | 6.38 s |
| Main thread CPU in 13 s trace | 4.53 s | 4.24 s |

The driver sent 80 taps in each run. Visible progress changed from 0 to 116
and from 116 to 233. This does not independently prove the accepted tap count.
The GPU percentiles reported by this device were implausible and are excluded.
Legacy and current jank definitions differ. No stable 60 FPS claim is made.

The local raw files are blur-before.pftrace, blur-after.pftrace and the matching
gfxinfo text files under .local-audit. They are not included in the source PR.
To inspect CPU time in Perfetto SQL, join sched to thread by utid and process
by upid, filter the benchmark process, and sum sched.dur by thread. Inspect
actual_frame_timeline_slice for jank_type and buffer stuffing.

## Remaining acceptance

The old 10/12/15 TPS test was removed because it polled accessibility during
input and used changes in displayed progress as a proxy for accepted taps.
The focused benchmark performs no accessibility queries during injection.
It checks injection success only. Exact accepted-tap verification and the
agreed 6/8/10 TPS release gate remain unverified.

A physical upgrade test from the locally supplied RuStore 1.0.0 APK
(versionCode 2) to a locally signed versionCode 3 retained 25/200 HP for the
first character. The package and signing certificate matched. The temporary
production installation was removed after the test.

GitHub Actions did not assign a runner. Its check annotation reports failed
account payments or a spending limit. The Kotlin unit-test workflow was
added and passed locally in a clean checkout with disposable resources.
Hosted CI requires the account billing issue to be resolved.
