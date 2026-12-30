<p align="center">
  <img src="docs/assets/header.png" alt="bitMessages Header" width="100%">
</p>

# bitMessages

<p align="center">
  <strong>A decentralized offline messenger powered by Bluetooth mesh network.</strong><br>
  Texts and voice notes go directly from phone to phone without internet, cell towers, or central servers.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Google_Play-Coming_Soon-3DDC84?style=for-the-badge&logo=googleplay&logoColor=white" alt="Google Play">
  <img src="https://img.shields.io/badge/App_Store-Coming_Soon-000000?style=for-the-badge&logo=apple&logoColor=white" alt="App Store">
  <a href="https://github.com/bitMessages/bitMessages/releases">
    <img src="https://img.shields.io/badge/Download_APK-GitHub_Releases-24292e?style=for-the-badge&logo=github&logoColor=white" alt="Download APK">
  </a>
</p>

---

> ⚠️ **Status:** In active development. There is no public beta yet. The app has not been independently security-audited, so do not rely on it for critical safety or high-risk communications. How it protects your messages, and what it does not protect: [whitepaper](WHITEPAPER.md).

## 📱 Screenshots

| Direct Mesh Chat | Zero Server / Account | Live Area (Nearby) | Voice Notes | Instant Wipe |
| :---: | :---: | :---: | :---: | :---: |
| <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/02-phone-to-phone.png" width="180" alt="Phone to Phone"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/03-no-account.jpg" width="180" alt="No Account"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/05-everyone-nearby.jpg" width="180" alt="Live Area"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/06-voice.png" width="180" alt="Voice Notes"> | <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/07-erase.png" width="180" alt="Instant Wipe"> |

## ✨ Features

- 🔐 **End-to-End Encryption:** Private chats are secured with the Noise Protocol (XX pattern using X25519, ChaCha20-Poly1305, and BLAKE2b/SHA-256).
- 🎙️ **Rich Direct Messaging:** Send voice notes, replies, emoji reactions, edit messages, and delete for everyone.
- 📬 **Store-and-Forward Outbox:** Messages wait safely on your phone and automatically deliver when the recipient is back in Bluetooth range.
- 📢 **Live Area:** An open broadcast room for everyone nearby — signed for authenticity.
- 🚨 **Emergency Wipe:** Erase all local state, keys, and chat history with a long press on the title bar.
- 🌐 **Cross-Platform KMP:** Single Kotlin Multiplatform core shared between Android 10+ and iOS 18.5+.

## ⚠️ Known Limits

- Local SQLite database encryption is deferred (see [ADR-006](docs/architecture/adr/006-database-encryption-deferred.md)).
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
bit/
├── app/
│   ├── androidApp/       # Android Application entry, Activity, & Manifest
│   └── iosApp/           # iOS SwiftUI host application
├── composeApp/           # Shared Compose UI screens, components, and themes
├── core/
│   ├── bluetooth/        # Blue Falcon BLE transport, scanning & advertising
│   ├── crypto/           # Noise Protocol (XX pattern) E2EE engine
│   ├── database/         # Local SQLDelight/Room persistence & outbox storage
│   ├── model/            # Shared domain entities & UI state models
│   └── protocol/         # Custom binary packet codec & TLV serialization
├── feature/
│   ├── chat/             # Direct messaging UI, voice notes, reactions & outbox
│   ├── live/             # Live Area broadcast channel UI
│   └── settings/         # App settings & emergency wipe flow
├── docs/                 # Architecture documentation, ADRs, & benchmarks
└── fastlane/             # Store metadata & automated screenshot pipelines
```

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