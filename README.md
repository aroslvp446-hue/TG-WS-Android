# TG WS Android

Android-порт [tg-ws-proxy](https://github.com/Flowseal/tg-ws-proxy) — локального
MTProto-прокси для Telegram, который работает через WebSocket и Cloudflare.

Оригинальный Python-код запускается внутри приложения через
[Chaquopy](https://chaquo.com/chaquopy/), а нативный интерфейс написан на Kotlin
(Material 3).

## Скачать

Готовый APK: [Releases](https://github.com/aroslvp446-hue/TG-WS-Android/releases).

## Возможности

- Локальный MTProto-прокси на `127.0.0.1` с настраиваемым портом.
- Кнопка «Открыть в Telegram» — сразу открывает `tg://proxy` со сгенерированным
  секретом.
- Копирование ссылки `tg://proxy` в буфер обмена.
- Работа в foreground-сервисе с уведомлением и wake lock.
- Экран логов с цветовой индикацией состояния.
- Тёмная тема, русская и английская локализация.

## Требования

- Android 8.0 (API 26) и выше.
- Архитектура `arm64-v8a`.
- Для сборки: JDK 17, Android SDK (platform 35), Python 3.14 с `pip` и `venv`
  в `PATH` (Chaquopy использует его при сборке).

## Сборка

Проект можно собирать на Linux, macOS, Windows и в Termux.

### Android Studio

Откройте корневую папку проекта и запустите сборку (`Build > Make Project`).
Файл `local.properties` с путём к SDK создастся автоматически.

### Командная строка

```bash
./gradlew :app:assembleDebug
```

Готовый APK: `app/build/outputs/apk/debug/app-debug.apk`.

Опции сборки (пропускаются через `-P`):

- `buildPython` — путь или имя интерпретатора Python. По умолчанию `python3`
  (Windows — `python`), можно задать через переменную окружения `BUILD_PYTHON`.
- `pythonVersion` — версия Python в Chaquopy. По умолчанию `3.14`; должна
  совпадать с версией `buildPython`.

```bash
./gradlew :app:assembleDebug \
  -PbuildPython=/opt/homebrew/bin/python3.14 \
  -PpythonVersion=3.14
```

### Termux

В Termux системный `aapt2` из Maven на `aarch64` не запускается, поэтому нужно
один раз указать путь к `aapt2` из Android SDK:

```bash
echo "android.aapt2FromMavenOverride=$PREFIX/bin/aapt2" >> ~/.gradle/gradle.properties
```

После этого сборка запускается так же: `./gradlew :app:assembleDebug`.
Путь к Android SDK задаётся в `local.properties` (`sdk.dir=...`).

## Установка и использование

1. Установите APK (разрешите установку из неизвестных источников).
2. Откройте приложение, при необходимости измените порт.
3. Нажмите «Запустить» и разрешите уведомления.
4. Нажмите «Открыть в Telegram» — прокси добавится в Telegram автоматически.

Если Telegram не подключается, запустите прокси и посмотрите логи на главном
экране.

## Структура проекта

```
app/src/main/java/com/flowseal/tgwsproxy/
  App.kt          — инициализация Python
  MainActivity.kt — интерфейс
  ProxyService.kt — foreground-сервис
  PyBridge.kt     — мост Kotlin ↔ Python
app/src/main/python/
  android_entry.py — точка входа для Android
  proxy/           — Python-код tg-ws-proxy
```

## Ограничения

- Собрана только `arm64-v8a` (Chaquopy + Python под нужную ABI).
- Пакет `cryptography` недоступен для Android/Python 3.14, поэтому AES-CTR
  реализован через `javax.crypto`.
- Debug-сборка подписана debug-ключом; для публикации нужен release-keystore.

## Благодарности

- [Flowseal/tg-ws-proxy](https://github.com/Flowseal/tg-ws-proxy) — оригинальный
  прокси.
- [Chaquopy](https://chaquo.com/chaquopy/) — Python в Android.

## Лицензия

MIT, см. [LICENSE](LICENSE).
