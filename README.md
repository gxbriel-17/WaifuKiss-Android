# Waifu Kiss Android

Technical source for the Android application. The application module is `app`, with benchmark sources in `macrobenchmark`. The edition catalog contains stable character IDs, art paths and stage goals.

## Environment and build

Use JDK 17, Android SDK 35 and Gradle 8.13. Install Gradle locally or restore the Gradle wrapper JAR from a trusted Gradle distribution. Run `gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` after restoring local resources.

## Local resources

The catalog is in `editions/hentai-clicker-desu/assets/catalog.json`. Supply the matching `assets/webp` and `assets/music` directories locally. Restore original app resource binaries under `app/src` including fonts, icons and `res/raw` sound effects. Restore `gradle/wrapper/gradle-wrapper.jar` if using the wrapper. These files are excluded from Git. Release signing requires a local `signing/signing.properties` and its referenced keystore. Never commit credentials.

## Development

Use feature branches and pull requests into `main`. Preserve existing character IDs, stage order and catalog indices. Saves use `progress_v1` preferences keyed by character ID and an encrypted file backed by Android Keystore. Pending unlocks also store a catalog index. Preserve these formats and test upgrades before changing them.

Run `python tools/validate_editions.py` with local resources. Compare against the reference with `python tools/content_manifest.py --assets editions/hentai-clicker-desu/assets --reference docs/content-reference/waifu-kiss-1.0.0.json --preserve-existing`.
