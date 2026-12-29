# Voice reactions

Source: user-provided Assets/Стоны. Original files remain untouched.

Packaged in res/raw as voice_{original,up15,down15,up25}_{3..17}.wav.
60 stereo 44.1 kHz 16-bit PCM files, approximately 6.94 MB total.
Durations 0.42–0.76 s. Sample peaks below 4712/32768, no clipped samples.
Some files contain substantial trailing quiet. Pitch variants are supplied files,
played at 1.0x. Subjective listening and device acceptance remain pending.

A separate single-stream SoundPool preloads asynchronously. Unready samples
are skipped. The scheduler counts accepted hits, chooses 35–55 hits per
opportunity and enforces a 3 s minimum interval. Group weights are 55/20/15/10
for original/up15/down15/up25. Playback is 0.45 volume. No pending voice
commands are queued. Gameplay pause, sound settings and Activity pause stop
the voice stream.
