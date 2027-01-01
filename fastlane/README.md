# fastlane

Store metadata and release automation for Google Play and App Store Connect. Credentials live in GitHub
Actions secrets (or your shell for a local run) and are never committed.

Identifiers are read from the project, not repeated here: the Android package from `app.basePackage`
(`gradle.properties`), the iOS bundle id from `app/iosApp/Configuration/Config.xcconfig`, the project name
from `settings.gradle.kts`.

The Apple team is never committed. For a local build make `app/iosApp/Configuration/Local.xcconfig` (git ignores it)
with one line, `TEAM_ID=<your Apple team id>`; CI passes `IOS_TEAM_ID`.

```bash
bundle install                                        # once (Gemfile: fastlane)
bundle exec fastlane android publish_store_listing_draft
bundle exec fastlane android release                  # APP_VERSION_NAME, APP_VERSION_CODE, KEYSTORE_*, PLAY_STORE_JSON_KEY
bundle exec fastlane ios publish_app_store_listing_draft
bundle exec fastlane ios publish_app_store_release_notes_draft
bundle exec fastlane ios release                      # signed IPA -> TestFlight (not distributed, not submitted)
```

## Lanes

| Lane | What it does |
|---|---|
| `android publish_store_listing_draft` | Uploads `metadata/android` (texts, images, screenshots) with `changes_not_sent_for_review` |
| `android release` | Builds the signed AAB and APK; uploads the AAB with the changelogs as a draft to internal testing and to closed testing (Alpha); release each in Play Console |
| `ios publish_app_store_listing_draft` | Uploads `metadata/ios` and `screenshots/` to the App Store version that is being edited, whatever its number |
| `ios publish_app_store_release_notes_draft` | Uploads only each locale's `release_notes.txt`; `APP_VERSION_NAME` names the version, and without it the one being edited is taken |
| `ios release` | Manual Apple Distribution signing, `build_app`, `upload_to_testflight` |

Every store change stays a draft until a human submits it for review.

## Metadata

The store listing is in English only (`en-US`), also when the app itself has more languages: texts in another language
would need screenshots in it.

- Android: `metadata/android/<locale>/{title,short_description,full_description}.txt`,
  `changelogs/default.txt` (Play's "What's New"; the version code comes from the CI run number, so a per-code
  file would never match).
- iOS: `metadata/ios/<locale>/{name,subtitle,description,promotional_text,keywords,release_notes,privacy_url,support_url}.txt`.
  The release-notes lane fails when a locale has an empty `release_notes.txt`, or when `metadata/ios/` holds anything
  but locale folders, so the category, the copyright line and the review notes are typed in App Store Connect.
- `privacy_url.txt` and `support_url.txt` point to `PRIVACY.md` and `SUPPORT.md` on `main`. Google Play has no file for the policy
  link: type it in Play Console > App content.
- iOS screenshots: `screenshots/<locale>/`, PNG or JPEG without transparency. `deliver` finds the device by the exact
  size in pixels (1320x2868 for the 6.9" iPhone; 1398x2034 and 2007x2853 for the outer and inner display of iPhone Duo),
  sorts by file name and takes at most 10 per device. Both displays of iPhone Duo count as one device.
- Android pictures: `metadata/android/<locale>/images/featureGraphic.png` (1024x500) and `images/phoneScreenshots/`
  (at most 8, sorted by file name). `supply` has no folder for foldables: upload those in Play Console by hand.
- The listing lanes upload everything in these folders, so only finished pictures belong here.

## Store listing from GitHub (`.github/workflows/store-listing.yml`)

`gh workflow run store-listing.yml -f store=all` (or Actions > Store listing > Run workflow; `google-play`, `app-store`
or `all`) runs the two listing lanes on `main`. Google Play takes a listing only when internal testing has a release; the
lane looks it up and does not change it.

## Which keys can be shared

The App Store Connect key, the Apple Distribution certificate and the Google service account are the account's, so
they can be the ones another app uses; the service account needs access to this app in Play Console. The provisioning
profile and the upload key belong to this app.

## Tag-driven releases (`.github/workflows/release.yml`)

Before the tag, change the version in two places: `app.version` in `gradle.properties` and `MARKETING_VERSION` in
`app/iosApp/Configuration/Config.xcconfig`. `scripts/check-version.sh` compares them on every pull request, and the release
stops before it builds anything when the tag is not `v` + `app.version`. Local builds show this version too.

`git tag v1.2.3 && git push origin v1.2.3` starts the Android and iOS jobs. The tag gives the version name, the
run number + 1000 the version code / build number: 1001 for the first run. The numbers below are left for bundles
uploaded by hand.

The first bundle of the app went up by hand (version code 1), so the job uploads by itself. When Play refuses a bundle all
the same, download the AAB from the run's artifacts and upload it in Play Console > Internal testing. Do not re-run a job
that has uploaded: the run number, and with it the version code, stays the same.

The signed APK goes to the GitHub release of the tag, for people who install without Google Play. It is attached also
when the upload to Play fails; without an APK the step fails. The APK is signed with the key in `KEYSTORE_BASE64`. For the
APK and the Play version to update each other, give Play the same key as the app signing key (Play Console > Play app signing > Change key)
before the first open testing or production release.

"What's New" goes up with every tag, as a draft. Google Play takes `changelogs/default.txt` with the bundle; type it by hand
with a bundle you upload yourself. For the App Store the last job names the version being edited like the tag, or makes it, and uploads
`release_notes.txt`; an app's first version has no "What's New", so fastlane skips the text then. Write both texts before
the tag.

Android secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`, `PLAY_STORE_JSON_KEY`.

iOS secrets: `IOS_TEAM_ID`, `IOS_DIST_CERT_P12`, `IOS_DIST_CERT_PASSWORD`, `IOS_PROVISIONING_PROFILE`,
`IOS_PROVISIONING_PROFILE_NAME`, `APP_STORE_CONNECT_KEY_ID`, `APP_STORE_CONNECT_ISSUER_ID`,
`APP_STORE_CONNECT_KEY_CONTENT` (base64 of the .p8).

The certificate must be an Apple Distribution certificate, and the profile must target the bundle id in
`Config.xcconfig`. CI creates a temporary keychain with a random password and removes it, with the profile,
in an `always()` step.
