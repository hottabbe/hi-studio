# Hyper Island: a guide to Xiaomi's notification protocol

[Home](../README.en.md) · [User guide](HI-STUDIO.en.md) · [Русский](HYPER-ISLAND-API.md)

This document describes an observed notification format, not an official public Xiaomi API. It is based on HI Studio's implementation, analysis of SystemUI and `miui.systemui.plugin` from HyperOS 3–4 branches, and selected tests on HyperOS 4. Class names below help map fields to the firmware that was studied; firmware files are not part of this project.

## 1. Choosing a publication path

| Path | What the app posts | Who chooses the layout |
|---|---|---|
| **Focus** | A regular Android notification with `miui.focus.*` extras | The Xiaomi plugin, based on the `param_v2` JSON |
| **Media** | `Notification.MediaStyle` with an active `MediaSession` token | The system media interface |
| **Live Updates** | A promotion request on a regular `Notification.Builder` | Android and Xiaomi SystemUI |

For Focus, notifications must be allowed in Android and the app must be permitted to show Focus notifications in HyperOS settings. Permissions do not guarantee that a module on a particular firmware version will render. The system decides the capsule appearance, gestures, priority among competing islands, and notification-shade behavior.

## 2. Focus: extras and a request example

| Key in `Notification.extras` | Type | Purpose |
|---|---|---|
| `miui.focus.isFocus` | `Boolean` | Marks the notification as Focus |
| `miui.focus.param` | `String` | One valid JSON object containing `param_v2` |
| `miui.focus.pics` | `Bundle` | `android.graphics.drawable.Icon` values keyed by names referenced from JSON |
| `miui.focus.actions` | `Bundle` | `Notification.Action` values keyed `miui.focus.action_1` and `miui.focus.action_2` |
| `miui.enableFloat`, `miui.island.firstFloat`, `miui.island.updateNoFloat` | `Boolean` | Floating display, first expansion, and quiet updates respectively |
| `miui.island.glow.src` | `String` | `island_glow_view` or `island_glow_view_highlight`; HI Studio offers this at `longVersionCode >= 183025700` |

Example `miui.focus.param` content for a delivery. Pass an `Icon` under the `demo_icon` key in the pictures bundle for every matching `pic` field:

```json
{
  "param_v2": {
    "scene": "template_v2",
    "ticker": "Delivery: on the way",
    "tickerPic": "demo_icon",
    "baseInfo": {
      "type": 1,
      "title": "Delivery",
      "content": "The courier is on the way"
    },
    "param_island": {
      "business": "takeout",
      "islandProperty": 1,
      "islandTimeout": 60,
      "expandedTime": 10,
      "bigIslandArea": {
        "imageTextInfoLeft": {
          "type": 1,
          "picInfo": {"type": 1, "pic": "demo_icon"},
          "textInfo": {"title": "Delivery"}
        },
        "imageTextInfoRight": {
          "type": 2,
          "textInfo": {"title": "On the way"}
        }
      },
      "smallIslandArea": {
        "picInfo": {"type": 1, "pic": "demo_icon"}
      }
    }
  }
}
```

Publication snippet for an app that already has a `channelId`, notification permission, and `R.drawable.ic_notification`:

```kotlin
val icon = Icon.createWithResource(context, R.drawable.ic_notification)
val extras = Bundle().apply {
    putBoolean("miui.focus.isFocus", true)
    putString("miui.focus.param", payload)
    putBundle("miui.focus.pics", Bundle().apply { putParcelable("demo_icon", icon) })
}
val notification = Notification.Builder(context, channelId)
    .setSmallIcon(R.drawable.ic_notification)
    .setContentTitle("Delivery")
    .setContentText("The courier is on the way")
    .addExtras(extras)
    .build()
context.getSystemService(NotificationManager::class.java).notify(notificationId, notification)
```

In **Custom JSON** mode, HI Studio packs icons under `miui.focus.pic_left`, `miui.focus.pic_right`, `miui.focus.pic_small`, `miui.focus.pic_ticker`, and `miui.focus.pic_aod`; which keys exist depends on the settings. Replace `demo_icon` with one of those keys. `param_v2` is handled by the `TemplateFactoryV3` branch despite that class's name. Renaming the wrapper to `param_v3` is unnecessary and does not guarantee parsing.

## 3. Capsules (`param_v2.param_island`)

| Field | Role |
|---|---|
| `bigIslandArea` | Two visible areas; the left one is usually `imageTextInfoLeft.type = 1`, and the studied version also accepts `5` |
| `smallIslandArea` | Only `picInfo` or `combinePicInfo`; it has no text field of its own |
| `business` | Category such as `takeout`, `charging`, `music`, `timer`, `navigation`, or `custom_service`; it grants no system privileges |
| `islandProperty` | Display mode; value `0` (island only) is offered by HI Studio from plugin `18.2.1.88.0` |
| `islandTimeout`, `expandedTime` | Display and expansion time in seconds, not the Android `setTimeoutAfter` value in milliseconds |
| `islandPriority`, `islandOrder` | Priority and permission to move the island up the queue; the system makes the final decision |
| `highlightColor`, `dismissIsland`, `shareData`, `appContentDescription` | Accent, summary behavior, data for the system view, and accessibility description |

Use one module in the right area. If `imageTextInfoRight` and a numeric or progress module are both present, `imageTextInfoRight` may cover the other.

| Right module | Fields and use |
|---|---|
| `imageTextInfoRight` | `type`, `picInfo`, `textInfo`; `frontTitle` is a label before `title`. For a 4–8 digit OTP, put the code in `title` and omit `frontTitle` if the app name is already on the left |
| `progressTextInfo` | Text and `progressInfo` for numeric progress; HI Studio passes 0–100 |
| `sameWidthDigitInfo` | `digit` for `MM:SS` text, or `timerInfo` for a native countdown |
| `fixedWidthDigitInfo` | 1–3 digits and at most one dot; a longer value may turn into a dash |
| `picInfo` | Image only |

`TextInfo` can carry `content`, `showHighlightColor`, and `turnAnim`. In the small capsule, `combinePicInfo` with `progressInfo` draws a ring around the icon. HI Studio's charging island uses `imageTextInfoRight.type = 4` with the system `pic: "charger_mode"`; the percentage updates under the same notification ID without popping the island again.

### Updates and timers

Update using the same Android notification ID (and tag, if one is used). HI Studio increments `param_v2.sequence`, because the studied handler considers ordering. For a quiet update, disable floating again and queue promotion. Set `ticker`/`tickerPic` and `aodTitle`/`aodPic` inside `param_v2`; in the studied branch the app does not need to send a separate input `miui.focus.ticker`.

In `timerInfo`, `timerWhen` (deadline), `timerSystemCurrent` (current system time), and `timerTotal` (duration) are in milliseconds. Type `-1` is a running countdown and `-2` is a paused timer in the studied native format. For compatibility, HI Studio keeps an active in-app countdown on the monotonic clock and publishes an updated `digit` under the same ID; the system countdown alone should not be considered guaranteed for a third-party app.

## 4. Expanded card (`param_v2`)

The main block is chosen by priority: `animTextInfo` → `coverInfo` → `iconTextInfo` → `baseInfo` → `highlightInfo` → `chatInfo`. To show a chat or highlight block, do not leave a higher-priority main block in the same payload.

| Field | What to send |
|---|---|
| `baseInfo` | `type` (`1`/`2`), a nonempty `title`, `content`, and optional `subContent`. Colors: `colorTitle`/`colorTitleDark`, `colorContent`/`colorContentDark`, `colorSubContent`/`colorSubContentDark` |
| `chatInfo` | A nonempty `title`, `content`, `picProfile` (an `Icon` key), and optional `appIconPkg` |
| `animTextInfo` | Text fields and `animIconInfo`, for example `{"type":2,"src":"hourglass_big","autoplay":true}`. Firmware resource names vary; seen names include `alarmBig`, `stopwatch`, `voiceWaveBig`, `quick_scan_code`, and `thinking` |
| `highlightInfo` | `type`, text, `picFunction`, and `subContent`; an emphasized main block |
| `bgInfo` | `type`, `colorBg`, or `picBg` (an image key). Without it, the system background remains |
| `specialTitle`, `colorSpecialBg` | A badge in a text model; support in different card sizes depends on the view holder |
| `multiProgressInfo` | `progress` from 0 to 100, `points`, and `color`; staged progress in a supporting module |
| `competitionIconTextInfo` | Two sets of `compIcon` / `subCompIcon`, `content` / `subContent`, and `field` / `subField` |
| `highlightInfoV3` | `highLightText`, `highLightbgColor`, `primaryText`, and optional `actionInfo` |

The additional area priority is `textButton` → `highlightInfoV3` → `multiProgressInfo` → `competitionIconTextInfo` → `progressInfo`. Do not expect several modules in one area to render at once. When possible, supply light and dark variants for every optional color. Normalize image sizes: the bundle crosses a Binder boundary.

### Buttons

In `param_v2.actions`, an object such as `{"action":"miui.focus.action_1","type":0}` is linked to a real `Notification.Action` in `miui.focus.actions`. The studied branch supports two keys. `type = 0` is an icon, `1` is progress, and `2` is text. `actionTitle`, `actionBgColor`, `actionBgColorDark`, and `clickWithCollapse` are available. Some native glyphs, such as `action_copy` and `action_close`, are selected through `icon_name` in the `Notification.Action` extras. The `PendingIntent`, not the JSON, executes the action.

## 5. Android Live Updates and media

- **Live Updates.** HI Studio checks system support and `NotificationManager.canPostPromotedNotifications()`. On API 37 support is checked at the platform level; on Android 16 QPR2 (API 36.1) SystemUI must also expose the `miui.island_support_liveupdate` metadata. The request uses `POST_PROMOTED_NOTIFICATIONS`, `setRequestPromotedOngoing(true)`, and `setShortCriticalText(...)`. HI Studio limits the short text to seven characters. The plugin may turn the text and `smallIcon` into an island; a custom Focus layout is not guaranteed in that mode. `ProgressStyle` affects the Android card, and carrying its segments into the capsule is unconfirmed.
- **Media.** `MediaStyle` uses the source player's token. A `business: "music"` label alone does not create a working system player. Reusing actions is possible when the source session and notification exist.

## 6. Diagnostics, limits, and tested results

The public provider `content://miui.statusbar.notification.public` accepts `ContentResolver.call`:

| Method | `extras` parameter | Result |
|---|---|---|
| `canShowFocus` | `package` — the calling app's own package | `Bundle["canShowFocus"]` |
| `getIslandExpanded` | HI Studio also sends its own `package` | `Bundle["islandExpanded"]`; global state of any island, not a specific rule |

Provider availability and support for both methods vary by firmware. HI Studio caches `getIslandExpanded` for one second and uses the result for quiet updates.

Observed limits: custom Focus RemoteViews and `miui.focus.param.custom`, system state callbacks, and direct-click intents are restricted by permissions or system-package allowlists. HI Studio does not claim a third button, arbitrary gestures, or custom rendering of the system capsule.

On a Xiaomi 2510DPC44G running HyperOS 4, the test capsule showed a live countdown. For `chatInfo`, `multiProgressInfo`, and the badge, the presence of fields in the posted notification was verified, but not the full rendering matrix. Two-value comparison, background artwork, different animations, and accent variants still need visual checks on the target build.

Suggested troubleshooting order: start with a minimal JSON containing one area and `baseInfo`, then add one module at a time. Compare **Test**, the **Logs** tab, and the actual system island; use invented values instead of other people's notifications. Implementation: `HyperIslandPayloadBuilder` in [HyperIslandStudio.kt](../app/src/main/java/com/hyperos/islandstudio/HyperIslandStudio.kt) and [IslandNativeModules.kt](../app/src/main/java/com/hyperos/islandstudio/IslandNativeModules.kt).
