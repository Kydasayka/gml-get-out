# GML: Get Out! 1.1.0 — «Get Out!»

Клиентский NeoForge-мод для **одобренных** GML-серверов: JSON-пресеты с автообновлением, кастомные пакеты логина,
HMAC-подпись `X-Client-Signature`, authlib-мост, скины и загрузка сборок.

> **Это vibecode-мод.** Код собран с помощью ИИ, проверен сборкой и тестами, но поставляется без гарантий.
> Используйте только на серверах, где владелец явно разрешает альтернативный клиент.

## Требования

| Компонент | Версия |
|---|---|
| Minecraft | 1.21.1 |
| NeoForge | 21.1.x (проверено на 21.1.259) |
| Java | 21 |
| Сторона | клиент |

## Установка

1. Удалите старый `gmlbridge-1.0.0.jar`, если он лежит в `mods`.
2. Положите `gml-get-out-1.1.0.jar` в папку `mods`.
3. Запустите Minecraft.
4. В главном меню нажмите компактную кнопку **GML...** в левом нижнем углу.
5. Откройте **Пресеты серверов**, выберите пресет и нажмите **Поставить**.
6. Если пресет меняет authlib-сервер, перезапустите Minecraft.
7. Войдите через **GML: Вход**, выберите профиль сборки и установите/скачайте файлы.

> На первом запуске сервер не выбран. Это сделано специально: мод больше не подставляет Inspirato.
>
> Полный пошаговый гайд первого запуска с нуля (Prism Launcher, пресет Vestalis, сборка, сервер и решение проблем):
> [`docs/GUIDE.md`](https://github.com/Kydasayka/gml-get-out/blob/v1.1.0/docs/GUIDE.md).

## Что нового

- Полный редизайн главного меню: одна кнопка **GML...** открывает компактное меню и не перекрывает ванильные
  `Настройки`, `Выйти из игры`, версию и copyright.
- Возвращён старый значок **GML Bridge** (синяя иконка) для значка мода и логотипа в списке модов.
- Добавлен гайд первого запуска с нуля: `docs/GUIDE.md` (установка, пресет Vestalis, вход, профили, моды, сервер,
  частые проблемы).
- JSON-пресеты:
  - встроенные (`presets/`);
  - локальные (`config/gmlgetout/presets/`);
  - удалённые GitHub raw (`index.json` или `preset.json`);
  - несколько установленных пресетов, один активный;
  - автообновление с ETag/304 и кэшем индекса;
  - экспорт текущего конфига в готовый `.json`.
- Пакетные правила:
  - полная замена тела логина;
  - merge/remove полей;
  - response mapping;
  - шаблонные headers/query;
  - HMAC-SHA256/SHA1, SHA256/SHA1/MD5;
  - `X-Client-Signature` с настраиваемой солью;
  - timestamp/nonce заголовки;
  - path-pattern правила;
  - поля тела логина доступны в шаблоне подписи.
- Встроенный редактор `packets.json` с проверкой JSON и тестом подписи.
- Готовый пресет **Vestalis (18.12.2026)**: вход `signin`, сессия `checkToken`, `X-Client-Signature` v3
  (HMAC-SHA256, HEX-ключ), authlib через access token, каталог сборок Vestalis и без GML game-session.
- Добавлена поддержка каталога и манифеста сборок Vestalis: `backend.catalogMode=vestalis`, список профилей
  `/api/v1/profiles`, файлы профиля `/api/v1/profiles/info`, выбор сборки на экранах **Сервер** и **Сборка**
  (кнопка **Профиль**), сравнение/установка модов и загрузка по режимам, SHA-1-проверка файлов и скачивание с
  `/api/v1/file/{sourceId}`.
- Манифест Vestalis автоматически фильтруется: остаются `mods/`, `config/`, `defaultconfigs/`,
  `configureddefaults/`, `kubejs/`, `scripts/`, `resourcepacks/`, `shaderpacks/`, `datapacks/`, `data/`,
  `local/`, `tacz/`, `global_packs/`, `openloader/`, `patchouli_books/` и `servers.dat`; `shared data/`
  (`assets/objects`, runtime), `libraries/`, `client/`, `logs/`, `saves/`, кэши и лицензии отбрасываются.
- Добавлена настройка `backend.profileInfo*` для параметров запроса `/api/v1/profiles/info` и маршруты
  `backend.profileListPath` / `backend.profileInfoPath` / `backend.profileFilePath`.
- В `packets.json`/логах добавлено маскирование поля `userAccessToken`.
- Исправлена сборка на Linux/macOS: каталог ключей authlib получает права `0700` (`rwx------`) вместо `0600`,
  поэтому `TextureSigner` работает на Ubuntu-раннерах GitHub Actions; тест `PathSafetyTest` сделан
  кроссплатформенным.
- Ссылки репозитория обновлены на `https://github.com/Kydasayka/gml-get-out`, встроенный источник автообновления
  пресетов в `presets/sources.json` включён.
- Исправлена установка отсутствующих модов: `Установить отсутствующие` теперь берёт только `mods/*.jar` и не
  считает ошибками конфиги, ресурспаки, шейдерпаки, датапаки и `servers.dat` (раньше для профиля Aeronautics
  выводилось 2757 ошибок); остальные файлы скачиваются через `Скачать сборку`.
- Исправлено чтение ключа authlib у Vestalis: поле `signaturePublicKey` теперь распознаётся наравне с
  `signaturePublickey`, поэтому пропадают предупреждения `GML authlib public key is unavailable`.
- Добавлено автоопределение адреса сервера из `servers.dat` выбранного профиля Vestalis: на экране **Сервер**
  поле адреса заполняется адресом профиля (для Aeronautics — `keks.vestalis.xyz:25570`), а не остаётся
  `localhost:25565`. Ключ кэша манифеста поднят до `vestalis-manifest-v2-*.json`, чтобы старые кэши без адреса
  сервера не использовались.
- Кастомный запрос сессии (`session` в `packets.json`), `saltEncoding=hex`, опция `authlib.requireGameSession`
  и подпись запросов authlib-прокси.
- Исправлено наложение подписей `TOTP / Access token`.
- Лицензия изменена на **GNU GPL v3.0 only** (`GPL-3.0-only`); файл `LICENSE` приведён к каноническому тексту GPL-3.0,
  чтобы GitHub показывал лицензию `GPL-3.0`, а не `Other` (уведомление проекта перенесено в `NOTICE`).

## Скриншоты

![Главное меню](https://raw.githubusercontent.com/Kydasayka/gml-get-out/v1.1.0/docs/screenshots/title-real.png)

![Меню GML](https://raw.githubusercontent.com/Kydasayka/gml-get-out/v1.1.0/docs/screenshots/menu-real.png)

![Пресеты](https://raw.githubusercontent.com/Kydasayka/gml-get-out/v1.1.0/docs/screenshots/presets-real.png)

## Файлы релиза

- `gml-get-out-1.1.0.jar` — сам мод;
- `gml-get-out-1.1.0-sources.jar` — исходники для IDE;
- `SHA256SUMS.txt` — контрольные суммы;
- `GML-Get-Out-1.1.0.zip` — полный пакет с README, `GUIDE.md`, лицензией, пресетами и скриншотами.

## Контрольные суммы

Смотрите `SHA256SUMS.txt` в ассетах релиза. Проверка:

```bash
sha256sum -c SHA256SUMS.txt
```

## Лицензия и исходники

Проект распространяется по **GPL-3.0-only**. Полный текст — в [`LICENSE`](https://github.com/Kydasayka/gml-get-out/blob/v1.1.0/LICENSE).

Исходный код релиза: <https://github.com/Kydasayka/gml-get-out/tree/v1.1.0>

Арт `from_community_vestalis.png` — от сообщества Vestalis; кредит сохраняется. Minecraft — торговая марка
Mojang Studios / Microsoft. NeoForge — отдельный проект.

## Ограничения

- Только клиент.
- Нет hot-load модов: после установки/выключения модов нужен перезапуск.
- Browser PKCE остаётся заготовкой.
- `responseMap` применяется к логину; refresh/session ожидают стандартные поля GML.
- Один активный пресет за раз.
- У Vestalis нет GML game-session/heartbeat: вход на сервер идёт через authlib по access token.
- Мод не обходит античит, баны, авторизацию или правила серверов.
