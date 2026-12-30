# Voice reactions

Four logical categories share one `VoiceSchedule` and one single-stream `SoundPool`:

| Category | Weight | Source |
|---|---|---|
| `AH` (Ах) | 30% | `voice_short_ah_{1,6,11,12}.wav` |
| `OH` (Ох) | 26.25% | `voice_short_oh_{2,3,4,5,7,13,14}.wav` |
| `MMM` (Ммм) | 18.75% | `voice_short_mmm_{8,9,10}.wav` |
| `MOAN` (Стоны) | 25% | 60 files `voice_{original,up15,down15,up25}_{3..17}.wav` (55/20/15/10 pitch-group weights) |

## Loudness & Settings
- All 74 WAV files (60 moans + 14 short reactions) are normalized to a uniform active RMS (~1500) with peak headroom <= 8675/32767 (no clipping).
- Single **«Голосовые реакции»** toggle and single **«Громкость голоса»** slider (0–100%, **50%** default), persisted in `SharedPreferences`.

## Scheduling & Audio Behavior
- Triggers every 35–55 accepted gameplay hits with a 3 s minimum interval between starts.
- Excludes up to the last 3 played clips per category and falls back across categories if a category has no ready samples.
- Busy channel guard uses actual clip duration + 200 ms margin (`durationMs + 200 ms`), preventing overlap or cutoff.
