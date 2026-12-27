# Tap and artwork performance

## Changes

Normal taps no longer schedule secure saves when boost state is unchanged. Deferred writes use immutable JSON snapshots and a single ordered worker. Critical saves wait for the worker, including earlier snapshots. The 500 ms debounce and save format remain unchanged.

Fog texture generation starts on the default worker pool at activity startup. The fog layer leaves composition at 55% reveal and returns for a new stage. Image saturation and blur continue independently. Tilt values are read in the graphics layer and zoom jobs are cancelled on a new tap. Haptics use the updated combo multiplier.

## Measurement status

Physical device measurements, frame overrun, deadline misses, CPU, GPU, allocations, GC and memory are **NOT MEASURED**. The original short emulator benchmark failed during execution and the emulator disconnected. The first 10 TPS run of the new benchmark delivered only 124 inputs in 30 seconds with synchronous injection. A retry with per-second UI inspection delivered 200 inputs. The test now samples every five seconds to reduce inspection overhead. No valid before/after comparison or 60 Hz acceptance result is available. Run the three 30 second scenarios five times on the agreed physical device with identical compilation, cache and thermal conditions. Inspect frame timing and Perfetto traces. The benchmark checks observed progress and input rate, but does not independently count every accepted tap when combo damage varies.

The existing particle drawing and combo engine are unchanged. No visual quality claim has been established by physical inspection. Generate the updated Baseline Profile on the benchmark device before release. Keep raw benchmark JSON and traces with the comparison.
