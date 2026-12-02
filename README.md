<div align="center">

<img src="docs/images/editor-light.png" alt="HI Studio: редактор правила с живым предпросмотром" width="720">

# HI Studio

**Конструктор островов Xiaomi HyperOS без root.**

[![Последний релиз](https://img.shields.io/github/v/release/hottabbe/hi-studio?style=flat-square&label=release)](https://github.com/hottabbe/hi-studio/releases/latest)
[![Скачивания](https://img.shields.io/github/downloads/hottabbe/hi-studio/total?style=flat-square)](https://github.com/hottabbe/hi-studio/releases)
[![Android](https://img.shields.io/badge/Android-12%2B-3ddc84?style=flat-square&logo=android&logoColor=white)](#совместимость)
[![HyperOS](https://img.shields.io/badge/HyperOS-3%20%7C%203.1%20%7C%204-ff6900?style=flat-square)](#совместимость)
[![License](https://img.shields.io/badge/license-MIT-blue?style=flat-square)](LICENSE)

[![RU](https://img.shields.io/badge/RU-Русский-2f81f7?style=flat-square)](README.md)
[![EN](https://img.shields.io/badge/EN-English-2f81f7?style=flat-square)](README.en.md)
[![Docs](https://img.shields.io/badge/docs-руководство-8957e5?style=flat-square)](docs/HI-STUDIO.md)
[![API](https://img.shields.io/badge/docs-Hyper%20Island%20API-8957e5?style=flat-square)](docs/HYPER-ISLAND-API.md)

[**Скачать APK**](https://github.com/hottabbe/hi-studio/releases/latest/download/HI-Studio.apk) ·
[Все релизы](https://github.com/hottabbe/hi-studio/releases) ·
[Документация](docs/HI-STUDIO.md) ·
[API Hyper Island](docs/HYPER-ISLAND-API.md) ·
[English](README.en.md)

</div>

> [!IMPORTANT]
> Для установки APK нужен Android 12+ и включённый доступ к уведомлениям. Наличие обычных уведомлений не гарантирует поддержку острова: её определяют SystemUI и плагин HyperOS. Скачивайте APK из раздела **Releases**: он подписан и обновляется поверх предыдущих версий [того же ключа](#подпись-и-обновления).

HI Studio превращает уведомления и системные события в настраиваемые карточки **Hyper Island**: коды подтверждения, сообщения, доставка, зарядка, Bluetooth, сеть и таймер. Работает без root, использует системную отрисовку острова и не заменяет SystemUI.

<table>
<tr>
<td width="50%" valign="top">

### Возможности

- **8 источников событий** и готовые пресеты.
- **Focus, медиа-остров и Live Updates** — выбор под задачу.
- **Живой предпросмотр**: нажатие на элемент открывает его настройку.
- **Шаблоны и regex**: `{title}`, `{regex_1}`, `{battery_pct}` и другие.
- **Приватность**: маска `******` на экране блокировки.
- **Плитка Центра управления**, журнал и резервные копии JSON.
- **Русский и английский интерфейс** либо язык системы.
- **Компактный APK**: около 1,2 МБ вместо 55 МБ debug-сборки.

</td>
<td width="50%" valign="top">

### Быстрый старт

1. [Скачайте `HI-Studio.apk`](https://github.com/hottabbe/hi-studio/releases/latest/download/HI-Studio.apk) и установите его.
2. Откройте **HI Studio → Система**, выдайте доступ к уведомлениям и разрешение на их публикацию. При необходимости включите Focus или Live Updates в настройках HyperOS.
3. Откройте **Правила**, выберите пресет или создайте правило.
4. Нажмите **Тест** и проверьте капсулу. Настройте правило и сохраните.

</td>
</tr>
</table>

## Документация

| Документ | О чём |
|---|---|
| [**Руководство пользователя**](docs/HI-STUDIO.md) · [English](docs/HI-STUDIO.en.md) | Правила, оформление, шаблоны, приватность, журнал, резервные копии, диагностика и сборка |
| [**Справочник по API Hyper Island**](docs/HYPER-ISLAND-API.md) · [English](docs/HYPER-ISLAND-API.en.md) | `param_v2`, капсулы, карточка, модули, действия, Live Updates и ограничения прошивок |
| [README на английском](README.en.md) | English overview and download |

## Установка

APK из GitHub Releases подписан постоянным ключом HI Studio. Первая установка поверх сборки, подписанной другим ключом, потребует удалить старую версию. Резервную копию правил можно заранее сохранить в **Система → Экспорт настроек** и восстановить после установки.

Требования: **Android 12+ (API 31+)**, **Android SDK Platform 37** и **Build Tools 37.0.0** только для сборки из исходников. Для локальной сборки нужен JDK 17+; используйте входящий в репозиторий Gradle Wrapper.

```bash
./gradlew :app:assembleCompact   # компактный APK, подписанный ключом из окружения или debug-ключом
./gradlew :app:assembleRelease   # APK для релиза; подписывается ключом из окружения
./gradlew :app:lintCompact :app:testDebugUnitTest
```

APK появится в `app/build/outputs/apk/compact/` или `app/build/outputs/apk/release/`. Инструкции по ключам и автоматической публикации — в [руководстве](docs/HI-STUDIO.md#сборка-подпись-и-публикация).

## Совместимость

| Компонент | Поддержка |
|---|---|
| Android | 12+ для установки; Live Updates требуют Android 16 QPR2+ |
| HyperOS | 3, 3.1 и 4; Global-прошивки без root |
| Устройства | Проверено на Xiaomi 2510DPC44G (HyperOS 4); другие модели зависят от SystemUI и плагина |
| Root | Не требуется и не используется |

Доступность конкретных модулей острова зависит от модели, региона, версии SystemUI и `miui.systemui.plugin`. Сложные модули проверяйте кнопкой **Тест**; проект не является официальным SDK Xiaomi.

## Подпись и обновления

| Канал | Файл | Подпись |
|---|---|---|
| GitHub Releases | `HI-Studio.apk` | постоянный релизный ключ HI Studio |
| Локальная сборка | `app-compact.apk` | тот же ключ, если заданы переменные `HI_STUDIO_KEYSTORE*`, иначе debug-ключ |

Каждый тег `v*` запускает [GitHub Actions](.github/workflows/release.yml): сборка `assembleRelease`, проверка версии, lint и публикация подписанного APK в Releases. Для повторной публикации вручную используйте `scripts/release-local.sh`. Закрытый ключ и пароли не хранятся в репозитории; в CI они передаются через GitHub Secrets.

## Лицензия

Исходный код распространяется по лицензии [MIT](LICENSE). Hyper Island и HyperOS — товарные знаки Xiaomi. Проект не связан с Xiaomi и не поддерживается ею.
