# HI Studio guide

[Home](../README.en.md) · [API reference](HYPER-ISLAND-API.en.md) · [Русский](HI-STUDIO.md)

## Permissions and compatibility

In the **System** tab, check that HI Studio has notification access and permission to post notifications. Android 13 and later request posting permission separately. Bluetooth requires the Nearby devices permission on recent Android versions. Check the HyperOS settings for Focus and Live Updates separately. A device that can show ordinary notifications may still lack island support.

### Interface language

Choose Russian, English, or the system language in **System → App language**. The choice applies to the whole interface immediately and survives a restart. Rule names, templates, and filters stay exactly as you entered them: they are user data, not interface labels. After changing the language, recheck any preset wording you rely on.

If notifications are delayed, check HyperOS background restrictions and the notification listener status in the **System** tab. Turning HI Studio off with its Control Center tile stops event processing and dismisses any islands it posted. To add the tile, edit Control Center and choose the HI Studio icon.

## Rules

A rule has an event source, filters, a priority, and appearance settings. For notifications you can filter by app, channel, keyword, regular expression, or progress. Android restricts clipboard access in the background, so this source is easier to test with HI Studio open.

| Source | Example |
|---|---|
| Notifications | Sign-in code, delivery, download, message |
| Battery and charging | Connecting to power and showing the current percentage |
| Bluetooth | Connecting and disconnecting devices |
| Network | Wi-Fi, mobile data, VPN, loss of connectivity |
| Sound and headset | Changing the sound mode or connecting a headset |
| Clipboard | Text that matches a regular expression |
| Unlock | Card shown when the device is unlocked |
| Timer | Countdown with pause, resume, and completion |

Rules with higher priority are evaluated first. **Stop running other rules** stops processing the event after a successful post. The repeat interval still allows content to update, but suppresses another pop-up within the specified interval. Charging updates reuse the same notification ID.

### Apps and channels

**Select apps and channels** opens a bottom sheet. Searching by label or package name and toggling **Show system apps** only change the visible rows. **All apps** selects current and future apps with all their channels; tapping again clears the entire selection. Uncheck an app to exclude it. The **All apps** control shows a partial selection when an app is excluded or its channels are limited. Saving an empty selection prevents the rule from matching notifications. **Reset** selects all apps and channels again.

Expand an app to choose its channels. Names and IDs come from the system through the notification listener and from notifications already seen; if the system does not return the list, the accumulated cache is shown, so an app's channels appear after its first notification. **Select all channels** sets `allChannels=true`: every current and future channel of the app is allowed; tapping it again keeps the app selected but blocks its channels. Checking individual channels creates an explicit set (`allChannels=false`) that does not allow channels created later. Notifications without a `channelId` pass only with all channels. Saved channels that no longer exist in the app are shown as unavailable so you can remove them, and the "selected of" count stays accurate.

Filters run in order: excluded packages, then the allowed app list, then the app's channel selection. If **Manual channelId filter** is also filled in, it must match too. The card selection and the older text filter intersect: a notification passes only when both conditions match. An explicit selection with an empty channel list means "the app is selected, but its channels are denied."

### Appearance and preview

| Mode | When to use it |
|---|---|
| **HyperOS island** | Customizable capsule areas, card, colors, actions, and system modules |
| **Media island** | A real player with an active `MediaSession` is the source. The player and system provide the controls |
| **Live Updates** | A system chip and card when notification promotion is allowed. Falls back to Focus if unsupported |
| **Custom JSON** | A manually written Focus template for experimenting with the format in the [API reference](HYPER-ISLAND-API.en.md) |

Tap a rule to open its editor. The **⋮** menu lets you test, duplicate, or delete the rule; timer rules also have a separate countdown action. You can create a rule from a built-in template or start from scratch.

Swipe the preview and settings horizontally to switch their pages independently. Tapping a tab also animates the transition in its own section.

- **Appearance** — display mode and styling. Switch between **Small**, **Large**, and **Card** in the pinned preview. Tap an element or a row below the preview to open its settings. In the **Value and label** layout, use the swap button or long-press and drag one side to the other.
- **Trigger** — rule name, event source, and conditions. Notifications support app selection, quick filters, and a regular-expression tester with editable sample text.
- **Behavior** — rule order and repeats, privacy, and island and card behavior. Swipe the scales to adjust values and double-tap to reset them.

The template editor lets you add, replace, and reorder text and variable blocks. The add panel opens the searchable variable catalog and reference. **Test** posts a real sample notification; media mode requires a running player. Use **Test** to check how complex system modules render, since the firmware decides their appearance.

Select **Start timer** from the rule menu. A test run uses its own ID and does not reset an active countdown. The timer runs in the app process and is not restored after the process is stopped or the device restarts.

The island uses the native HyperOS `timerInfo`, so the system clock and hourglass animate without reposting the notification every second. Pause and resume are available from the card, and finishing removes the island.

Use **HyperOS card** to configure the main block, badge, background, and additional modules. Use **Card buttons** to configure the action and available button parameters. The card accent can be set independently from the island accent: a blank value follows the island, while an explicit card color never changes the capsule. The image and avatar depend on the data supplied by the source. Live Updates has separate settings for the chip and text.

### Variables and regular expressions

| Data | Variables |
|---|---|
| Notification | `{title}`, `{text}`, `{subtext}`, `{bigtext}`, `{app_name}`, `{pkg}`, `{channel}` |
| Captured values | `{regex_1}`, `{regex_2}`, … |
| Progress | `{progress}`, `{progress_max}`, `{progress_pct}` |
| Charging | `{battery_pct}`, `{battery_temp}`, `{charging_status}` |
| System data | `{bt_device}`, `{net_type}`, `{ringer_mode}`, `{clipboard}`, `{timer}`, `{time}` |

Example: use the expression `(?:код|code)\D{0,30}(\d{4,8})` and the template `Code: {regex_1}`. Only nonempty captured values are numbered, so an empty alternative does not shift the index. For notifications, the search can run against the title and body together, with line breaks replaced by spaces, or against individual lines. To require a match, enable the corresponding rule filter. Substitution runs once: event text containing a literal `{time}` does not trigger a second substitution.

### Multiple regular expressions

A rule stores a `regexFilters` list. Expressions are checked strictly from top to bottom; the first match wins and stops the check, and its nonempty groups become `{regex_1}`, `{regex_2}`. Use **Up** and **Down** to change the order, keeping specific patterns above general ones. The **Only notifications with a progress bar**, **Ongoing notifications only**, and manual `channelId` checks run before the expression list.

Leave **Name** blank to let the editor describe the expression in the app language (English or Russian), for example “Number of 4–8 digits.” The description appears in the list and as a field hint, and updates as you edit the pattern. An entered name takes precedence.

Each expression has its own **Words in the notification** and **Stop words**. When words are set, the expression is checked only if the text contains at least one of them. A found stop word skips only that expression; the others keep checking. The general **Apply general notification words** and **Apply general stop words** toggles run before the expression list and can reject the whole notification. **Only if matched** (`requireRegexMatch`) requires at least one expression to match; deleting the last expression makes the editor clear this flag.

**Sample text** runs the same pipeline as the rule and shows the result for every expression: matched, no match, skipped by words or a stop word, empty, or invalid. The sample is not saved into the rule.

Older rules with a single `regexPattern` keep working: on load it becomes a `legacy-regex` filter and participates in the same order. Those rules also keep the built-in OTP code fallback when the normal expression does not match or yields no capture groups. Export writes both `regexFilters` and the first pattern to `regexPattern` for compatibility with older versions; on import the `regexFilters` array takes precedence.

## Privacy, logs, and backups

- **Hide notification on the lock screen** is a per-rule setting. A protected island replaces a code or other value with `******` and omits actions and sensitive visual elements from the masked card. This protects the notification HI Studio posts; the source notification has separate visibility settings.
- **Logs** shows recent events and lets you filter by outcome. Tap an entry to see details and its JSON. You can create a rule from an eligible notification, with the source app and channel already filled in. Protected rules hide content and JSON. Clearing the history does not delete the log file.
- **Keep logs** is a separate switch in the **System** tab. The JSONL log file contains the time, event type, and, where applicable, the source and rule ID. It does not record notification bodies or codes. The file rotates at about 2 MiB and retains one previous segment. Export saves both segments if present.
- **Export / Import settings** uses a single JSON file with the rule array and global switches. Import requires confirmation and **replaces** the current rules and settings; save your own copy before importing. The [bundled configuration](hi-studio-merged-config.json) loads on first launch and after clearing app storage. It contains one combined OTP rule with nine expressions and five other rules. Updating normally preserves the current rules and settings. Keep backups private: templates and filters may contain data you entered manually. The `HyperIslandStudio` format marker and schema version `1` are retained so older backups can still be read.

## If the island does not appear

1. In the **System** tab, check the global switch or tile, permissions, and island type.
2. Select **Test**, then check a real event. If the test succeeds, check whether the rule is enabled, its filters and priority, and the **Logs** tab.
3. For Focus, check Xiaomi's Focus notification setting. For media, check for an active session. For Live Updates, check permission to post promoted notifications and firmware support.
4. If one module fails, check whether the basic card works and check the `miui.systemui.plugin` version. Some firmware versions ignore unknown fields.

## Building and project layout

You need JDK 17 or later (the project also builds on JDK 21), Android SDK Platform 37, and Build Tools 37.0.0. Set `ANDROID_HOME` or configure `sdk.dir` locally. The repository includes the Gradle Wrapper.

```bash
./gradlew :app:assembleCompact :app:lintCompact
./gradlew :app:testDebugUnitTest --tests '*IslandPayloadTest' --tests '*ClockProtocolTest'
./gradlew :app:assembleRelease
```

`compact` is an optimized build for manual installation. When `HI_STUDIO_KEYSTORE`, `HI_STUDIO_KEYSTORE_PASSWORD`, `HI_STUDIO_KEY_ALIAS`, and `HI_STUDIO_KEY_PASSWORD` are set, it is signed with the release key; otherwise it uses the debug key. `release` uses the same key when those variables are present and stays unsigned without them. `debug` is for development and is substantially larger. The `compact` and `release` builds use R8, shrink unused resources, and compress DEX files and native libraries.

### Building, signing, and publishing

GitHub Actions publishes an APK for every `v*` tag (see `.github/workflows/release.yml`): it checks that the tag matches `versionName`, runs `:app:assembleRelease :app:lintRelease`, and attaches the signed `HI-Studio.apk` to the release. The stable link `releases/latest/download/HI-Studio.apk` always points to the latest version.

CI requires these repository secrets:

| Secret | Value |
|---|---|
| `HI_STUDIO_KEYSTORE_B64` | The JKS file in base64 without line breaks |
| `HI_STUDIO_KEYSTORE_PASSWORD` | Keystore password |
| `HI_STUDIO_KEY_ALIAS` | Key alias, normally `hi-studio` |
| `HI_STUDIO_KEY_PASSWORD` | Key password |

Create the key once and keep it outside the repository. Losing it means future APKs cannot update an installed copy without uninstalling it. For a local fallback use `scripts/release-local.sh`; it reads `~/.config/hi-studio/keystore.properties` and publishes through `gh`. Before tagging, increment `versionCode` and `versionName` in `app/build.gradle.kts`, update the README and docs, then create the `vX.Y.Z` tag.

`app/src/main` contains the Android manifest, resources, and Kotlin/Compose code. `HyperIslandStudio.kt` brings together the main models, event processing, Focus posting, storage, and the editor. `IslandEventSupport.kt` builds a display model from an event, and `TemplateBlocks.kt` handles template blocks. `IslandRuntime.kt` manages the lifecycle and timer; `IslandPrivacy.kt` handles masking; `IslandSettings.kt` and `IslandSettingsUi.kt` handle global settings, the tile, and logs. `IslandNativeModules.kt`, `IslandMedia.kt`, and `LiveUpdates.kt` handle firmware integrations.
