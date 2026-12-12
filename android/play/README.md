# RSSsplat Plus — Google Play edition

RSSsplat Plus is a separate app sold as a one-time paid download. Its application ID is `org.splatworks.rsssplat.plus`, its prepared candidate version is `1.0.1` / versionCode `2`, and its proposed US price is **$2.62**. That price targets at least **$2.22 before taxes and refunds** under an assumed combined 15% service fee. Confirm the actual fee program and market treatment in Play Console before setting the price. Regional currency conversion, tax inclusion and refunds change proceeds. No price is embedded in the application.

The direct-download app keeps `org.splatworks.rsssplat` and its existing signing identity. Plus uses separate Android private storage and can coexist with it. Shared native code is compiled with exactly one update adapter. The Play adapter opens the paid app's own Play listing; it contains no GitHub APK update checker, APK installer, external donation link or in-app billing SDK. Google Play handles the upfront purchase and delivery.

## Build and inspect the candidate

Requires Linux, Python 3, JDK 21 with compiler and jar-signing modules, and the existing pinned Android SDK cache. The Play pipeline downloads checksum-pinned official Maven AAPT2 and Google bundletool releases into the user cache; tool binaries are not bundled in the app. Tool versions and hashes are recorded in `toolchain-lock.json`.

```bash
python3 android/play/build.py
python3 android/play/verify.py
python3 -m unittest discover -s android/play -p 'test_*.py'
python3 android/play/pricing.py --proceeds 2.22 --fee-percent 15
```

The build produces these local files in `dist/play/`:

| File | Purpose |
| --- | --- |
| `RSSsplat-Plus-play-candidate.aab` | Upload-key-signed candidate for Play Console, after owner/account preparation |
| `RSSsplat-Plus-local-test.apks` | Bundle-generated split APK set for local emulator/device qualification |
| `RSSsplat-Plus-local-test.apk` | Universal local-test APK extracted from the same AAB |
| `upload-certificate.der` | Public certificate exported by the build; packaging also provides `upload-certificate.pem` for Play Console |
| `build-report.json`, `verification.json`, `SHA256SUMS.txt` | Exact identity, signatures, checks and digests |

The local-test APKs use the upload key for local testing. They are not Google Play-signed production downloads. Real Play delivery uses the app-signing key enrolled with Google; a purchase, Play-signature or Play Protect result is not established by these local builds. Do not publish the local-test APK as a free download of the paid app. Before installing the Play-signed edition on a device that has a locally signed Plus test build, export/sync any real reading data and remove that local test build if its signer differs. The free RSSSplat app can remain installed.

After the public privacy page is deployed and `readiness.py --check-live-policy` verifies it, run `python3 android/play/package.py` to create `dist/play/RSSsplat-Plus-submission-kit.zip`. The kit includes the AAB, public upload certificate, draft listing/declarations, store graphics, native screenshots and evidence. It excludes private keys and local-test APKs. Its status remains PREPARED_NOT_SUBMITTED until owner and store actions are complete.

## Signing custody

The build creates a distinct local upload key in `~/.local/share/rsssplat/android-play-upload/` with private directory/file permissions. Its password and keystore stay outside source and output packages. Back up this private directory through your own secure process before enrollment. Never commit or attach its password or `upload.p12`.

Google Play App Signing has not been enrolled by the build. The account owner must choose/enrol the production app-signing identity and register the supplied public upload certificate in Play Console. No private key has been sent to Google. The free APK's preview signer is retained for its own channel and is not repurposed as Plus's app-signing key.

## Test the delivered APKs

```bash
python3 android/play/check.py --serial emulator-5556 \
  --reset-synthetic-emulator --logs /tmp/rsssplat-plus-checks
```

This deliberately resets only Plus and its test package on an explicitly selected disposable emulator. It installs the split APK set generated from the signed AAB, then runs the existing parser, native reader, layout, dates, privacy recovery, feed refresh, folders and speech-state checks alongside Plus identity/storage/Play-intent checks. Test APKs remain separate from the app. The suite does not purchase an app or contact Play to pretend a successful transaction. Store navigation is intercepted by the instrumentation.

Physical phones, speech synthesis/audio, TalkBack, minimum API 26 runtime, real cloud-provider behavior, paid Play installation, Play-generated signatures and Store updates require separate qualification. Internal-track testing is a preparation step, not production approval.

## Writable storage and migration

Android already uses app-private writable directories. `ReaderStore` opens its database through `Context.openOrCreateDatabase`; language packs, image/media caches and preferences use the application's private storage. Plus does not write beside an installed executable or ask for broad filesystem access. User-selected OPML and sync files are accessed through Android's document provider.

The free and paid app have different IDs and private directories. Installing Plus does not overwrite or automatically read the free app's database. Export/import OPML to transfer subscriptions and topic folders. OPML does not transfer saved article bodies, read flags or stars. To transfer supported reading-state metadata, connect both apps to the same optional writable sync file and sync them in turn; refresh Plus to obtain article content. Keep the free app until you have verified the migration. Real provider delivery remains subject to provider behavior and needs device testing.

## Store assets

`python3 android/play/render-listing.py` uses Pillow and the existing vector mark to export a 512 px icon and 1024×500 feature graphic, with editable SVG sources. `python3 android/play/capture-listing.py --serial emulator-5556 --reset-synthetic-emulator` captures three actual native screens with authored sample content into `dist/play/listing/`. Capture resets only synthetic Plus app data on the selected disposable emulator; it is not a customer migration operation. Screenshot instrumentation is excluded from release code. Review the images and listing draft before upload.

## Owner and Play Console setup

Use `python3 android/play/readiness.py --check-live-policy` for a report that separates local evidence from the following remaining actions:

1. Create/verify the publisher account and choose the public publisher name and support email. These values remain unset in `edition.json` until supplied by the owner.
2. Complete the payments profile, payout bank information and tax details in Google's own account flow. Confirm applicable service fees. Enrol in an eligible reduced-fee program where appropriate; the 15% assumption is not an account-enrollment claim.
3. Create the Plus listing with the exact application ID and paid-upfront model. Set the proposed US price in Play Console after confirming fees; review regional prices. **Do not first publish the app as free:** Google's paid/free rules do not allow converting an app that has been offered free into a paid app under the same package name.
4. Enrol Play App Signing and register the upload certificate. Retain the private upload-key backup. Upload the AAB to an internal test track before production.
5. Complete Data safety, audience/content rating, privacy and any news-app declarations based on actual app behavior. `store-listing.json` and `data-safety-review.json` are drafts, not submitted forms or policy certification.
6. Have testers install through Play and check purchase/delivery, offline reopening, migration and updates. Google permits paid apps to be installed free from an internal test track. Do not change the public app to free simply to run that test.
7. Meet the account-specific production-access requirements. New personal accounts covered by Google's policy require at least 12 closed testers opted in continuously for 14 days before applying for production access; internal tests do not replace that requirement.
8. Review the final listing and submit through the verified owner account. No app has been submitted by these build tools.

## Pricing and licensing

The requested proceeds target is recorded in `edition.json`. The calculator rounds the price up to the lowest cent meeting the target before tax/refund adjustments. For a $2.22 target, a 15% fee estimates $2.62, a 25% fee estimates $2.96, and a 30% fee estimates $3.18. Final transaction treatment and reporting belong to Play Console.

The project's MIT license and copyright notice are preserved and are included in the application. MIT permits commercial sale and redistribution; selling a Store edition does not make the existing code proprietary. This setup does not create a subscription, a new feature paywall or a promise of future premium features.

## Primary references

- [Build app bundles with bundletool and sign with jarsigner](https://developer.android.com/build/building-cmdline)
- [Play App Signing and upload keys](https://developer.android.com/studio/publish/app-signing)
- [App prices and paid/free changes](https://support.google.com/googleplay/android-developer/answer/6334373)
- [Current service fee structure](https://support.google.com/googleplay/android-developer/answer/112622)
- [Payments profile](https://support.google.com/googleplay/android-developer/answer/7161426)
- [Test tracks and paid internal testing](https://support.google.com/googleplay/android-developer/answer/9845334)
- [Personal-account closed testing](https://support.google.com/googleplay/android-developer/answer/14151465)
- [Data safety declarations](https://support.google.com/googleplay/android-developer/answer/10787469)
