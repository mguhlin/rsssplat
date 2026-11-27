# RSSSplat preview release evidence

Final artifacts and SHA-256 digests are recorded in docs/release-manifest.json and the release SHA256SUMS.txt. The portable desktop ZIP has an empty data folder and six optional text packs; English is built in. No user subscriptions, articles, backups or signing keys are packaged.

| Check | Result and scope |
| --- | --- |
| Go race tests and vet | PASS, application/core/storage and native desktop build tags |
| Full Linux amd64 and Windows amd64 call-graph vulnerability scans | PASS, no vulnerabilities reported after x/net and Wails updates |
| Production npm dependency audit | PASS, zero findings after KaTeX 0.18.2 update |
| Seven-language UI | PASS, seven initial locales plus live preference change, RTL and unchanged feed titles |
| Linux native app | PASS, fresh temporary database and actual Wails window/service startup |
| Windows amd64/arm64 | BUILT; native Windows execution NOT RUN |
| Final Android artifact | PASS_SCOPED, signed bytes checked by VCC APK preflight; details in docs/android-verification.json |
| Installed Android 16 emulator | PASS, 12 parser/installed-app tests, persistence, read/star state and rejected inputs |
| Android document providers | PASS, actual native picker OPML import/export, resulting XML and folder preservation |
| Android language and layout | PASS, Spanish/Arabic/English switching, RTL, 150% system font and landscape |
| Physical phones, TalkBack, minimum API 26 runtime, store account/listing readiness | NOT RUN; preview is not store-qualified |

The final Android APK contains Java bytecode and no native .so libraries. Only INTERNET permission is declared, cleartext/debugging/backup are disabled, and the launcher is the only exported component. Signature and ZIP alignment checks passed. Static evidence is not a full security or privacy certification.

The upstream App Store Compliance Guard v2.5.3 was run in a network-isolated, read-only source sandbox. It found zero critical source risks. Its remaining high finding expects a Gradle R8 release configuration, while this small preview is built directly with javac/D8; this and closed-testing/publisher/store declarations remain separate Play-production work. VCC includes original checks informed by the playbook, without copying/installing its hooks or rules.

## Four gates

Task/design/accessibility: conditional preview; task and native provider checks passed, with physical-device and assistive-technology gaps. Privacy: local storage and described recipients, minimal permissions, clear-data route and provider-copy limits reviewed; no compliance claim. Security: source/core tests, sanitized article handling, dependency repairs and scoped final-APK checks passed. Recoverable delivery: checksummed packages, explicit data locations, native OPML interchange and private preview signing custody; platform qualification limits remain visible.
