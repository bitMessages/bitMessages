<p align="center">
  <img src="docs/assets/header.png" alt="bitMessages Header" width="100%">
</p>

# bitMessages

<p align="center">
  <strong>A decentralized offline messenger powered by Bluetooth mesh network.</strong><br>
  Texts and voice notes go directly from phone to phone without internet, cell towers, or central servers.
</p>

<p align="center">
  <a href="#-join-the-beta">
    <img src="https://img.shields.io/badge/Google_Play-Beta-3DDC84?style=for-the-badge&logo=googleplay&logoColor=white" alt="Google Play beta">
  </a>
  <a href="https://testflight.apple.com/join/V98KYF3M">
    <img src="https://img.shields.io/badge/TestFlight-Beta-0D96F6?style=for-the-badge&logo=apple&logoColor=white" alt="TestFlight beta">
  </a>
  <a href="https://github.com/bitMessages/bitMessages/releases/latest">
    <img src="https://img.shields.io/badge/Download_APK-GitHub_Releases-24292e?style=for-the-badge&logo=github&logoColor=white" alt="Download APK">
  </a>
</p>

---

> ⚠️ **Status:** Public beta on Android and iPhone. The app has not been independently security-audited, so do not rely on it for critical safety or high-risk communications. How it protects your messages, and what it does not protect: [whitepaper](WHITEPAPER.md).

## 🧪 Join the beta

### Android (10 or newer)

1. Join the [bitMessages testers group](https://groups.google.com/g/bitmessages) with the Google account you use in Google Play.
2. Open the [test link](https://play.google.com/apps/testing/com.yet1other.bit) and sign up as a tester.
3. Install [bitMessages from Google Play](https://play.google.com/store/apps/details?id=com.yet1other.bit). It can take a few minutes to show up after you join.

No Google Play? Download the APK from the [latest release](https://github.com/bitMessages/bitMessages/releases/latest).

### iPhone (iOS 18.5 or newer)

1. Install [TestFlight](https://apps.apple.com/app/testflight/id899247664) from the App Store.
2. Open the [TestFlight link](https://testflight.apple.com/join/V98KYF3M) and install bitMessages from there.

Found a bug? [Open an issue](https://github.com/bitMessages/bitMessages/issues/new/choose); two phones, their OS versions and the steps help most.

## 📱 Screenshots

| Direct Mesh Chat | Zero Server / Account | Live Area (Nearby) | Voice Notes | Instant Wipe |
| :---: | :---: | :---: | :---: | :---: |
| <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/02-phone-to-phone.png" width="180" alt="Phone to Phone"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/03-no-account.jpg" width="180" alt="No Account"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/05-everyone-nearby.jpg" width="180" alt="Live Area"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/06-voice.png" width="180" alt="Voice Notes"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/07-erase.png" width="180" alt="Instant Wipe"> |

## ✨ Features

- 🔐 **End-to-End Encryption:** Private chats are secured with the Noise Protocol (XX pattern using X25519, ChaCha20-Poly1305, and SHA-256). The database on your phone is encrypted with SQLCipher.
- 🎙️ **Rich Direct Messaging:** Send voice notes, replies, emoji reactions, edit messages, and delete for everyone.
- 📬 **Store-and-Forward Outbox:** Messages wait safely on your phone and automatically deliver when the recipient is back in Bluetooth range.
- 📢 **Live Area:** An open broadcast room for everyone nearby — signed for authenticity.
- 🚨 **Emergency Wipe:** Erase all local state, keys, and chat history with a long press on the title bar.
- 🌐 **Cross-Platform KMP:** Single Kotlin Multiplatform core shared between Android 10+ and iOS 18.5+.

## ⚠️ Known Limits

- Peer-to-peer relay through intermediate devices is tested in simulation mode (see [ADR-038](docs/architecture/adr/038-relay-directed-packets.md)).
- iOS background discovery restrictions are being optimized (see [ADR-059](docs/architecture/adr/059-ios-background.md)).
- Device address rotation for privacy against nearby listeners is under refinement (see [ADR-018](docs/architecture/adr/018-peer-id-and-announce-privacy.md)).

## 🛠️ Tech Stack & Architecture

- **UI Framework:** Compose Multiplatform & Jetpack Compose (Android), SwiftUI (iOS entry host).
- **Architecture & Navigation:** Decompose (component hierarchy & state retention) + MVIKotlin.
- **Dependency Injection:** Metro DI.
- **Bluetooth Transport:** Blue Falcon BLE library.
- **Cryptography:** Custom Noise Protocol implementation (`core/crypto`).

Full architectural specs, wire format details, and decision records can be found in [`docs/architecture`](docs/architecture/).
Real device benchmarking results are documented in [`docs/architecture/14-device-results.md`](docs/architecture/14-device-results.md).

## 📂 Project Structure

```text
bitMessages/
├── app/
│   ├── androidApp/       # Android entry point
│   └── iosApp/           # iOS entry point (SwiftUI shell, Xcode project)
├── shared/
│   ├── ui/               # Compose screens for both platforms
│   └── logic/            # Dependency graph, launch and wipe of the app
├── feature/              # One module per feature: components and stores, no UI
│   ├── root/  onboarding/  avatar/  block/  groups/  verify/
│   ├── chat/  profile/  wipe/  media/  pairing/
│   └── tab/              # main/  chats/  people/  outbox/  settings/
├── core/
│   ├── common/           # Dispatchers, logs, Decompose and MVIKotlin helpers
│   ├── domain/           # Entities, rules, repository interfaces
│   ├── data/             # Implementations of the repositories
│   ├── database/         # Encrypted SQLDelight database and its migrations
│   ├── resources/        # Strings, images, theme
│   ├── transport/        # Bluetooth links (Blue Falcon)
│   ├── mesh/             # Packets, fragments, relay
│   ├── crypto/           # Noise XX and the ciphers
│   ├── vault/            # Identity keys in the keystore of the phone
│   ├── protocol/         # Encrypted sessions, one per person
│   ├── messaging/        # Outbox, delivery, groups
│   ├── wipe/             # Emergency wipe
│   ├── audio/  media/    # Voice notes; photos and files
│   └── debugtools/  testing/
├── build-logic/          # Gradle convention plugins
├── config/  scripts/     # Code checks; formatter and other tools
├── docs/                 # Architecture, decision records (ADR), device results
└── fastlane/             # Store texts, screenshots and release lanes
```

What each module is for: [`AGENTS.md`](AGENTS.md#platforms-and-modules).

## 🚀 Building & Running

### Android

Build debug APK:
```bash
./gradlew :androidApp:assembleDebug
```

Run tests:
```bash
./gradlew testAndroidHostTest
```

### iOS

1. Open `app/iosApp/iosApp.xcodeproj` in Xcode.
2. Select your target device or simulator and run (`Cmd + R`).

## ⚙️ How It Works

The Bluetooth layer is powered by Blue Falcon. The binary protocol is our custom transport format and is independent of bitchat/Nostr protocols. Architecture, wire format, and decision records are located in [`docs/architecture`](docs/architecture/). Results from real phone tests are available in [`docs/architecture/14-device-results.md`](docs/architecture/14-device-results.md).

Most of the codebase was developed with assistance from Claude, as noted in the commit history.

## 🤝 Contributing

Read [`CONTRIBUTING.md`](CONTRIBUTING.md) first. The most useful bug report includes two phone models, OS versions, and detailed steps to reproduce.

## 📄 License

Licensed under [GPLv3](LICENSE) with an additional permission exception for official app store distribution ([LICENSE-EXCEPTION.md](LICENSE-EXCEPTION.md)).

How the app treats your data: [Privacy policy](PRIVACY.md). Questions and bugs: [Support](SUPPORT.md).

---

*Note: **bitMessages** is not affiliated with bitchat or with the original Bitmessage protocol from 2012.*