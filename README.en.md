<div align="center">

<img src="docs/images/editor-light.png" alt="HI Studio rule editor with a live island preview" width="720">

# HI Studio

**A no-root Hyper Island builder for Xiaomi HyperOS.**

[![Latest release](https://img.shields.io/github/v/release/hottabbe/hi-studio?style=flat-square&label=release)](https://github.com/hottabbe/hi-studio/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/hottabbe/hi-studio/total?style=flat-square)](https://github.com/hottabbe/hi-studio/releases)
[![Android](https://img.shields.io/badge/Android-12%2B-3ddc84?style=flat-square&logo=android&logoColor=white)](#compatibility)
[![HyperOS](https://img.shields.io/badge/HyperOS-3%20%7C%203.1%20%7C%204-ff6900?style=flat-square)](#compatibility)
[![License](https://img.shields.io/badge/license-MIT-blue?style=flat-square)](LICENSE)

[![RU](https://img.shields.io/badge/RU-Русский-2f81f7?style=flat-square)](README.md)
[![EN](https://img.shields.io/badge/EN-English-2f81f7?style=flat-square)](README.en.md)
[![Docs](https://img.shields.io/badge/docs-user%20guide-8957e5?style=flat-square)](docs/HI-STUDIO.en.md)
[![API](https://img.shields.io/badge/docs-Hyper%20Island%20API-8957e5?style=flat-square)](docs/HYPER-ISLAND-API.en.md)

[**Download APK**](https://github.com/hottabbe/hi-studio/releases/latest/download/HI-Studio.apk) ·
[Releases](https://github.com/hottabbe/hi-studio/releases) ·
[Documentation](docs/HI-STUDIO.en.md) ·
[Hyper Island API](docs/HYPER-ISLAND-API.en.md) ·
[Русский](README.md)

</div>

> [!IMPORTANT]
> The APK requires Android 12+ and notification access. Ordinary notifications do not guarantee island support: SystemUI and the HyperOS plugin decide. Download the APK from **Releases**; it is signed with HI Studio's permanent key and updates previous releases [signed with the same key](#signing-and-updates).

HI Studio turns notifications and system events into customizable **Hyper Island** cards: verification codes, messages, delivery, charging, Bluetooth, network events, and timers. It works without root, relies on the system island renderer, and does not replace SystemUI.

<table>
<tr>
<td width="50%" valign="top">

### Highlights

- **8 event sources** and ready-made presets.
- **Focus, media island, and Live Updates** for different jobs.
- **Live preview**: tap any element to jump to its setting.
- **Templates and regex**: `{title}`, `{regex_1}`, `{battery_pct}`, and more.
- **Privacy**: `******` masking on the lock screen.
- **Control Center tile**, event log, and JSON backups.
- **Russian and English UI**, or follow the system language.
- **Small APK**: about 1.2 MB instead of the 55 MB debug build.

</td>
<td width="50%" valign="top">

### Quick start

1. [Download `HI-Studio.apk`](https://github.com/hottabbe/hi-studio/releases/latest/download/HI-Studio.apk) and install it.
2. Open **HI Studio → System**, grant notification access and posting permission, and enable Focus or Live Updates in HyperOS if needed.
3. Open **Rules**, choose a preset, or create a rule.
4. Select **Test** to check the capsule, adjust the rule, and save.

</td>
</tr>
</table>

## Documentation

| Document | Contents |
|---|---|
| [**User guide**](docs/HI-STUDIO.en.md) · [Русский](docs/HI-STUDIO.md) | Rules, appearance, templates, privacy, logs, backups, diagnostics, and building |
| [**Hyper Island API reference**](docs/HYPER-ISLAND-API.en.md) · [Русский](docs/HYPER-ISLAND-API.md) | `param_v2`, capsules, card, modules, actions, Live Updates, and firmware limits |
| [Русский README](README.md) | Russian overview |

## Installation

APKs in GitHub Releases are signed with HI Studio's permanent release key. Installing over a build signed with a different key requires uninstalling the old version first. Export your rules from **System → Export settings** before switching, then import them after installing.

Requirements: **Android 12+ (API 31+)**. Building from source needs **Android SDK Platform 37**, **Build Tools 37.0.0**, and JDK 17+ (JDK 21 is recommended). The Gradle Wrapper is included.

```bash
./gradlew :app:assembleCompact   # compact APK, signed with HI_STUDIO_KEYSTORE* or the debug key
./gradlew :app:assembleRelease   # release APK, signed when the key environment is present
./gradlew :app:lintCompact :app:testDebugUnitTest
```

The APK is written to `app/build/outputs/apk/compact/` or `app/build/outputs/apk/release/`. See the [guide](docs/HI-STUDIO.en.md#building-signing-and-publishing) for key setup and automated publishing.

## Compatibility

| Component | Support |
|---|---|
| Android | 12+ to install; Live Updates require Android 16 QPR2+ |
| HyperOS | 3, 3.1, and 4; Global firmware without root |
| Devices | Tested on Xiaomi 2510DPC44G (HyperOS 4); others depend on SystemUI and the plugin |
| Root | Not required or used |

Available island modules depend on the device, region, SystemUI, and `miui.systemui.plugin` version. Check complex modules with **Test**. This is not an official Xiaomi SDK.

## Signing and updates

| Channel | File | Signature |
|---|---|---|
| GitHub Releases | `HI-Studio.apk` | HI Studio's permanent release key |
| Local build | `app-compact.apk` | The same key when `HI_STUDIO_KEYSTORE*` is set; otherwise the debug key |

Every `v*` tag runs [GitHub Actions](.github/workflows/release.yml): it builds `assembleRelease`, verifies the version, runs lint, and publishes the signed APK to Releases. Use `scripts/release-local.sh` for a manual fallback. The private key and passwords never enter the repository; CI receives them from GitHub Secrets.

## License

Source code is available under the [MIT License](LICENSE). Hyper Island and HyperOS are trademarks of Xiaomi. This project is independent and not endorsed by Xiaomi.
