# Tap and artwork performance

## Changes

Normal taps no longer schedule secure saves when boost state is unchanged. Deferred writes use immutable JSON snapshots and a single ordered worker. Critical saves wait for the worker, including earlier snapshots. The 500 ms debounce and save format remain unchanged.

Fog texture generation starts on the default worker pool at activity startup. The fog layer leaves composition at 55% reveal and returns for a new stage. Image saturation and blur continue independently. Tilt values are read in the graphics layer and zoom jobs are cancelled on a new tap. Haptics use the updated combo multiplier.

## Measurement status

Physical device measurements, frame overrun, deadline misses, CPU, GPU, allocations, GC and memory are **NOT MEASURED**. The original short emulator benchmark failed during execution and the emulator disconnected. The first 10 TPS run of the new benchmark delivered only 124 inputs in 30 seconds with synchronous injection. A retry with per-second UI inspection delivered 200 inputs. The test now samples every five seconds to reduce inspection overhead. No valid before/after comparison or 60 Hz acceptance result is available. Run the three 30 second scenarios five times on the agreed physical device with identical compilation, cache and thermal conditions. Inspect frame timing and Perfetto traces. The benchmark checks observed progress and input rate, but does not independently count every accepted tap when combo damage varies.

The existing particle drawing and combo engine are unchanged. No visual quality claim has been established by physical inspection. Generate the updated Baseline Profile on the benchmark device before release. Keep raw benchmark JSON and traces with the comparison.

## Emulator smoke measurement

The isolated API 35 x86_64 emulator completed five iterations of normal tapping after the change. Its software rendering and host scheduling make these numbers unsuitable for physical acceptance. Frame duration CPU P50/P90/P95/P99 was 116.3/216.6/286.0/510.9 ms. Frame overrun P50/P90/P95/P99 was 157.9/315.3/428.8/626.0 ms. Median frame count was 284. These are the values reported by FrameTimingMetric. No deadline miss percentage was derived from percentiles.

Raw output and traces are retained locally under `.local-audit/perf-after-emulator-retry3.log` and `.local-audit/perf-after`. The first two attempts exposed input and UI inspection overhead. The final benchmark uses asynchronous injection and samples UI progress every five seconds.

The 12 TPS emulator scenario completed five iterations. CPU frame duration P50/P90/P95/P99 was 115.7/222.6/303.1/502.3 ms, and overrun was 156.2/333.8/419.6/696.2 ms. Median frame count was 240. Raw output is in `.local-audit/perf-fast-stress-emulator.log`. Fast scenario traces were lost when the emulator disconnected.

The 15 TPS stress scenario failed after restarting the emulator because progress changed only once in the observed interval. See `.local-audit/perf-stress-emulator.log`. Stress acceptance remains unverified.
