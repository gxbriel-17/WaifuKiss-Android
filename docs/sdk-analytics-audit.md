# SDK and analytics audit

| SDK | Before | Selected | Notes |
|---|---|---|---|
| Yandex Mobile Ads | 8.7.0 | 8.8.1 | Official Yandex Maven; 8.8 improves R8 rules. No CTV integration is used. |
| AppMetrica | 8.6.0 | 8.6.0 | Latest documented 8.x. 9.0 requires compileSdk 37 and is outside the Ads dependency range `[8.5.1,9.0.0)`. No 8.7 release is listed. |
| Coil | 2.7.0 | 2.7.0 | Existing image loader retained; no migration needed for this task. |
| RuStore Review | absent | 11.0.0 | Added in the dependent review PR. |

Sources: [Ads changelog](https://github.com/yandexmobile/yandex-ads-sdk-android/blob/master/changelogs/mobileads/CHANGELOG.md), [AppMetrica changelog](https://appmetrica.yandex.ru/docs/en/sdk/android/changelog-android), [RuStore guide](https://www.rustore.ru/help/guides/sdk-reviews-ratings).

AppMetrica initialization uses the Gradle property `appMetricaApiKey`, environment variable `APPMETRICA_API_KEY`, or local.properties. Empty keys disable tracking. The key must be configured for release builds. The existing key was moved to local.properties; console ownership and delivery have not been verified.

Screen transitions emit screen_view and foreground screen_duration. Modal and settings time are separated; full-screen ads and background suspend timing. Gameplay taps and peak combo are aggregated into gameplay_summary on pause or stage completion. Stage, heroine, collection, selection, ticket, mastery, boost, ad and review actions use discrete events. Existing monetization names remain available. Offline buffering and later delivery are handled by the AppMetrica SDK; delivery and deduplication in the console require a live session.
