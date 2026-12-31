# Waifu Kiss 1.1

## Published reference

- Installed package: `com.gxbriel.waifukiss`, version 1.0.0 (2), installer RuStore.
- Pulled the single `base.apk` unchanged to `.local-audit/rustore-1.0.0/`.
- APK SHA-256: `5b64e56bd9a8f1918bd61e474480114dd710c243f9d3e8ae4438322c59c8d6dc`.
- Certificate SHA-256: `c4952e188f59c9a9b6a0efe06bc6ac4336903bb7b10997774e088c30e1c85171`.
- The APK contains 129 characters and 380 distinct art paths. The previous local catalog contained 121 characters and 347 stages. Eight missing characters and 33 missing files were restored directly from the APK, without re-encoding. Shared entries had identical metadata and image bytes.
- The published APK has no music files. Its catalog and art hashes are recorded in `docs/content-reference/waifu-kiss-1.0.0.json`.

## Saves

The published code and current code use `progress_v1` preferences with character ID keys ending in `_done`, `_taps`, `_awaiting_next` and `_milli`. Both use the same encrypted `secure_monetization_v2.dat` format, Android Keystore alias and JSON fields for tickets, mastery, boosts, completed IDs and pending transitions. Pending transitions store the target as a catalog index. The published catalog order, stage order, IDs and goals are therefore preserved exactly. No migration or data clearing was needed.

The published app is not debuggable, so private preferences could not be read with `run-as`. The physical update retained the visible Reika progress of 27/200, including after a restart. Other private save values were checked by code and format comparison, not by reading the user's private files.

## Music

Gradle previously staged only the catalog and selected art; `assets/music` was absent from the published APK. The release now stages the six existing MP3 tracks. Startup also resumes the player when asynchronous initialization finishes after the activity has started. The existing player handles track sequencing, audio focus, volume and lifecycle.

## Verification

- `tools/validate_editions.py`: OK; large image warnings reflect the published source bytes.
- `python -m unittest discover -s tools -p 'test_*.py'`: 14 tests passed.
- `:app:testReleaseUnitTest :app:lintRelease :app:assembleRelease`: passed; lint reported 0 errors and 29 warnings.
- Debug unit tests, lint and assembly also passed. The debug APK contained the same catalog, art and music; it was not installed on the phone.
- All 380 images decoded successfully; no duplicate image hashes.
- Release APK content matched the reference byte for byte, with all six music tracks matching source files.
- Release package: `com.gxbriel.waifukiss`, version 1.1 (3). Certificate matches the installed app. (Note: commit `52b8502` later bumped the default `versionCode` in `app/build.gradle.kts` to `4` for the next `1.1 (4)` build while keeping `versionCode` monotonic.)
- Physical device: `adb install -r` succeeded without uninstalling or clearing data. First install time remained unchanged. Game opened and 27/200 remained after restart. Android reported the app's music player started with music audio attributes. Audibility was not independently recorded.
- Fresh isolated API 35 emulator: install, launch, first story completion, next character selection and restart succeeded; collection showed 1/380.
- APK: `app/build/outputs/apk/release/app-release.apk`.
- APK SHA-256: `2956e6cf7f2d13db0d494e9aca2b557410655d79f03095883b27f212b63bcc05`.

## Future releases

Use `python tools/content_manifest.py --assets editions/hentai-clicker-desu/assets --reference docs/content-reference/waifu-kiss-1.0.0.json --preserve-existing` to check existing IDs, indices and art. Use `--apk PATH --music-from editions/hentai-clicker-desu/assets/music` with the same reference to verify a built APK. Exact comparison without `--preserve-existing` is appropriate for 1.1.

The local Git metadata had no branch refs or commit objects and contained corrupt empty objects; the configured remote returned “Repository not found”. Existing history could not be recovered from that remote. Keep the original working directory and its index intact until the repository is restored. No RuStore publication was performed.

A separate Git snapshot of the release source is stored in `.local-audit/release-git`, branch `waifu-kiss-1.1-snapshot`. It has no parent because the original history was unavailable. Signing credentials, the pulled APK, originals and build outputs are excluded.
