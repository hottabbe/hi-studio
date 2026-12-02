# Hyper Island: справочник по протоколу Xiaomi

[Главная](../README.md) · [Руководство](HI-STUDIO.md) · [English](HYPER-ISLAND-API.en.md)

Это описание формата уведомлений, а не официальный публичный API Xiaomi. Оно основано на реализации HI Studio, анализе SystemUI и `miui.systemui.plugin` из веток HyperOS 3–4 и отдельных проверках на HyperOS 4. Названия классов ниже помогают сопоставить поля с исследованной прошивкой; прошивочные файлы в проект не входят.

## 1. Как выбрать способ публикации

| Способ | Что отправляет приложение | Кто выбирает раскладку |
|---|---|---|
| **Focus** | Обычное Android-уведомление с extras `miui.focus.*` | Плагин Xiaomi по JSON `param_v2` |
| **Медиа** | `Notification.MediaStyle` с токеном активной `MediaSession` | Системный медиа-интерфейс |
| **Live Updates** | Запрос продвижения обычного `Notification.Builder` | Android и SystemUI Xiaomi |

Для Focus уведомление должно быть разрешено в Android, а приложение — допущено к показу Focus в настройках HyperOS. Наличие разрешений не означает, что модуль конкретной версии будет показан. Вид капсулы, жесты, порядок конкурирующих островов и поведение в шторке определяет система.

## 2. Focus: extras и пример запроса

| Ключ в `Notification.extras` | Тип | Назначение |
|---|---|---|
| `miui.focus.isFocus` | `Boolean` | Помечает уведомление как Focus |
| `miui.focus.param` | `String` | Один валидный JSON-объект с `param_v2` |
| `miui.focus.pics` | `Bundle` | Иконки `android.graphics.drawable.Icon` по ключам, на которые ссылается JSON |
| `miui.focus.actions` | `Bundle` | `Notification.Action` по ключам `miui.focus.action_1` и `miui.focus.action_2` |
| `miui.enableFloat`, `miui.island.firstFloat`, `miui.island.updateNoFloat` | `Boolean` | Всплытие, первое раскрытие и тихое обновление соответственно |
| `miui.island.glow.src` | `String` | `island_glow_view` или `island_glow_view_highlight`; HI Studio предлагает при `longVersionCode >= 183025700` |

Пример содержимого `miui.focus.param` для доставки. Для каждого поля `pic` передайте `Icon` под ключом `demo_icon` в пакете картинок:

```json
{
  "param_v2": {
    "scene": "template_v2",
    "ticker": "Доставка: в пути",
    "tickerPic": "demo_icon",
    "baseInfo": {
      "type": 1,
      "title": "Доставка",
      "content": "Курьер едет к вам"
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
          "textInfo": {"title": "Доставка"}
        },
        "imageTextInfoRight": {
          "type": 2,
          "textInfo": {"title": "В пути"}
        }
      },
      "smallIslandArea": {
        "picInfo": {"type": 1, "pic": "demo_icon"}
      }
    }
  }
}
```

Фрагмент публикации для приложения с уже созданным `channelId`, разрешением и ресурсом `R.drawable.ic_notification`:

```kotlin
val icon = Icon.createWithResource(context, R.drawable.ic_notification)
val extras = Bundle().apply {
    putBoolean("miui.focus.isFocus", true)
    putString("miui.focus.param", payload)
    putBundle("miui.focus.pics", Bundle().apply { putParcelable("demo_icon", icon) })
}
val notification = Notification.Builder(context, channelId)
    .setSmallIcon(R.drawable.ic_notification)
    .setContentTitle("Доставка")
    .setContentText("Курьер едет к вам")
    .addExtras(extras)
    .build()
context.getSystemService(NotificationManager::class.java).notify(notificationId, notification)
```

В режиме «Свой JSON» HI Studio пакует иконки под ключами `miui.focus.pic_left`, `miui.focus.pic_right`, `miui.focus.pic_small`, `miui.focus.pic_ticker`, `miui.focus.pic_aod`; наличие конкретного ключа зависит от настроек. Замените `demo_icon` на ключ из этого списка. `param_v2` поддерживается веткой `TemplateFactoryV3`, несмотря на её имя. Переименование обёртки в `param_v3` не требуется и не гарантирует разбор.

## 3. Капсулы (`param_v2.param_island`)

| Поле | Роль |
|---|---|
| `bigIslandArea` | Две видимые зоны; слева обычно `imageTextInfoLeft.type = 1`, в исследованной версии также допускается `5` |
| `smallIslandArea` | Только `picInfo` или `combinePicInfo`, без собственного текстового поля |
| `business` | Категория, например `takeout`, `charging`, `music`, `timer`, `navigation`, `custom_service`; не даёт системных привилегий |
| `islandProperty` | Режим показа; значение `0` (только остров) HI Studio предлагает начиная с плагина `18.2.1.88.0` |
| `islandTimeout`, `expandedTime` | Длительность показа и раскрытия в секундах; это не Android `setTimeoutAfter` в миллисекундах |
| `islandPriority`, `islandOrder` | Приоритет и возможность поднять остров в очереди; окончательное решение у системы |
| `highlightColor`, `dismissIsland`, `shareData`, `appContentDescription` | Акцент, поведение сводки, данные для системного представления и описание |

В правой зоне выбирайте один модуль. Если положить одновременно `imageTextInfoRight` и числовой или прогресс-модуль, `imageTextInfoRight` может перекрыть его.

| Правый модуль | Поля и применение |
|---|---|
| `imageTextInfoRight` | `type`, `picInfo`, `textInfo`; `frontTitle` — подпись перед `title`. Для OTP 4–8 цифр используйте `title` как текст и опустите `frontTitle`, если название приложения уже слева |
| `progressTextInfo` | Текст и `progressInfo` для числового прогресса; HI Studio передаёт 0–100 |
| `sameWidthDigitInfo` | `digit` для текста `MM:SS` либо `timerInfo` для нативного отсчёта |
| `fixedWidthDigitInfo` | 1–3 цифры и не более одной точки; длинное значение может превратиться в прочерк |
| `picInfo` | Только картинка |

`TextInfo` может принимать `content`, `showHighlightColor` и `turnAnim`. В малой капсуле `combinePicInfo` с `progressInfo` позволяет рисовать кольцо вокруг иконки. Зарядка в HI Studio использует `imageTextInfoRight.type = 4` и системный `pic: "charger_mode"`; процент обновляется у того же уведомления без повторного всплытия.

### Обновления и таймеры

Для обновления используйте тот же Android ID (и тег, если используется). `param_v2.sequence` в HI Studio увеличивается: исследованный обработчик учитывает последовательность. Для тихого обновления выключите повторное всплытие и продвижение в очереди. `ticker`/`tickerPic` и `aodTitle`/`aodPic` задаются внутри `param_v2`; отдельный входной `miui.focus.ticker` приложению не требуется в исследованной ветке.

У `timerInfo` значения `timerWhen` (дедлайн), `timerSystemCurrent` (текущее системное время) и `timerTotal` (длительность) передаются в миллисекундах, тип `-1` соответствует отсчёту, `-2` — паузе в исследованном нативном формате. Для совместимости HI Studio ведёт активный встроенный отсчёт по монотонным часам приложения и публикует обновлённый `digit` под прежним ID; системный отсчёт сам по себе не следует считать гарантированным для стороннего приложения.

## 4. Развёрнутая карточка (`param_v2`)

Основной блок выбирается по приоритету: `animTextInfo` → `coverInfo` → `iconTextInfo` → `baseInfo` → `highlightInfo` → `chatInfo`. Чтобы показать чат или акцент, нельзя оставлять более приоритетный основной блок в том же payload.

| Поле | Что передавать |
|---|---|
| `baseInfo` | `type` (`1`/`2`), непустой `title`, `content`, опциональный `subContent`. Цвета: `colorTitle`/`colorTitleDark`, `colorContent`/`colorContentDark`, `colorSubContent`/`colorSubContentDark` |
| `chatInfo` | Непустой `title`, `content`, `picProfile` (ключ `Icon`), опциональный `appIconPkg` |
| `animTextInfo` | Элементы текста и `animIconInfo`, например `{"type":2,"src":"hourglass_big","autoplay":true}`. Имена ресурсов прошивки различаются; встречаются `alarmBig`, `stopwatch`, `voiceWaveBig`, `quick_scan_code`, `thinking` |
| `highlightInfo` | `type`, текст, `picFunction`, `subContent`; акцентный основной блок |
| `bgInfo` | `type`, `colorBg` или `picBg` (ключ изображения). Без настройки остаётся системный фон |
| `specialTitle`, `colorSpecialBg` | Бейдж внутри текстовой модели; наличие в разных размерах карточки зависит от вьюхолдера |
| `multiProgressInfo` | `progress` от 0 до 100, `points`, `color`; этапы в поддерживающем модуле |
| `competitionIconTextInfo` | Два набора `compIcon` / `subCompIcon`, `content` / `subContent`, `field` / `subField` |
| `highlightInfoV3` | `highLightText`, `highLightbgColor`, `primaryText`, опциональный `actionInfo` |

Для дополнительной зоны приоритет: `textButton` → `highlightInfoV3` → `multiProgressInfo` → `competitionIconTextInfo` → `progressInfo`. Не полагайтесь на одновременную отрисовку нескольких модулей одной зоны. Опциональные цвета по возможности указывайте парой для светлой и тёмной тем. Изображения нормализуйте по размеру: `Bundle` передаётся через Binder.

### Кнопки

В `param_v2.actions` объект `{"action":"miui.focus.action_1","type":0}` связывается с настоящим `Notification.Action` в `miui.focus.actions`. В исследованной ветке поддерживаются два ключа. `type = 0` — иконка, `1` — прогресс, `2` — текст. Возможны `actionTitle`, `actionBgColor`, `actionBgColorDark` и `clickWithCollapse`. Некоторые нативные значки, например `action_copy` и `action_close`, выбираются через `icon_name` в extras самого `Notification.Action`. Действие выполняет `PendingIntent`, а не JSON.

## 5. Android Live Updates и медиа

- **Live Updates.** HI Studio проверяет системную поддержку и `NotificationManager.canPostPromotedNotifications()`. На API 37 проверка поддержки платформенная; на Android 16 QPR2 (API 36.1) дополнительно нужны метаданные `miui.island_support_liveupdate` в SystemUI. Запрос использует `POST_PROMOTED_NOTIFICATIONS`, `setRequestPromotedOngoing(true)` и `setShortCriticalText(...)`. HI Studio ограничивает короткий текст семью символами. Плагин может сам преобразовать текст и `smallIcon` в остров; пользовательская Focus-раскладка при этом не гарантируется. `ProgressStyle` влияет на карточку Android, а перенос сегментов в капсулу не подтверждён.
- **Медиа.** Используется `MediaStyle` с токеном исходного плеера. Надпись `business: "music"` сама по себе не создаёт рабочий системный плеер. Переиспользование действий допускается при наличии исходной сессии и уведомления.

## 6. Диагностика, ограничения и проверенные результаты

Исследованный публичный провайдер `content://miui.statusbar.notification.public` принимает `ContentResolver.call`:

| Метод | Параметр `extras` | Результат |
|---|---|---|
| `canShowFocus` | `package` — собственный пакет вызывающего приложения | `Bundle["canShowFocus"]` |
| `getIslandExpanded` | HI Studio также передаёт собственный `package` | `Bundle["islandExpanded"]`; глобальное состояние любого острова, не состояние конкретного правила |

Наличие провайдера и обоих методов зависит от прошивки. HI Studio кэширует чтение `getIslandExpanded` на одну секунду и использует результат для тихого обновления.

Наблюдавшиеся ограничения: самостоятельные Focus RemoteViews и `miui.focus.param.custom`, системные колбэки состояния и прямые клики ограничены разрешениями или списками системных пакетов. Третья кнопка, произвольные жесты и собственная отрисовка системной капсулы в HI Studio не заявлены.

На Xiaomi 2510DPC44G с HyperOS 4 наблюдался живой отсчёт в тестовой капсуле; для `chatInfo`, `multiProgressInfo` и бейджа проверялось наличие полей в опубликованном уведомлении, не полная матрица отрисовки. Сравнение двух значений, картинка фона, разные анимации и акценты требуют отдельной визуальной проверки на целевой сборке.

Рекомендуемый порядок диагностики: сначала базовый JSON с одной зоной и `baseInfo`, затем один дополнительный модуль за раз. Сравните результат кнопки «Тест», вкладки «Логи» и поведение системного острова; используйте вымышленные значения вместо чужих уведомлений. Реализация: `HyperIslandPayloadBuilder` в [HyperIslandStudio.kt](../app/src/main/java/com/hyperos/islandstudio/HyperIslandStudio.kt) и [IslandNativeModules.kt](../app/src/main/java/com/hyperos/islandstudio/IslandNativeModules.kt).
