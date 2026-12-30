# Voice reactions

Two logical categories share one `VoiceSchedule` and one single-stream `SoundPool`:

1. **Short Reactions (`SHORT`, 75% weight):**
   - Packaged in `res/raw` as `voice_short_{ah,mmm,oh}_<n>.wav` (14 stereo 44.1 kHz 16-bit PCM files).
   - Normalized to match the active RMS (~1279) and peak cap (<= 4711) of the existing moans without clipping.
   - Durations range from 841 ms to 2014 ms.

2. **Moans (`MOAN`, 25% weight):**
   - Existing 60 files `voice_{original,up15,down15,up25}_{3..17}.wav` (0.42–0.76 s).
   - Preserves the 55/20/15/10 pitch-group weights within the Moans category.

## Scheduling & Audio Behavior
- Counts accepted gameplay hits only: triggers every 35–55 hits with a 3 s minimum interval between starts.
- Excludes the last 3 played clips within the chosen category (when enough variants exist) and falls back to the other category if the chosen one has no ready samples.
- Channel busy guard uses each clip's actual duration plus a 200 ms margin (`durationMs + 200 ms`), preventing overlap or premature cutoff of longer clips.
- Controlled by the single **«Голосовые реакции»** setting; stops immediately on gameplay pause, sound off, or `onStop`.
