<p align="center">
  <img src="from_community_vestalis.png" alt="From Community Vestalis" width="780">
</p>

<h1 align="center">GML: Get Out!</h1>

<p align="center">
  Клиентский NeoForge-мод для <b>одобренных</b> GML-серверов: пресеты серверов в JSON, кастомные пакеты логина,
  HMAC-подпись <code>X-Client-Signature</code>, authlib-мост, скины и загрузка сборок.
</p>

<p align="center">
  <img alt="Minecraft 1.21.1" src="https://img.shields.io/badge/Minecraft-1.21.1-62b47a">
  <img alt="NeoForge 21.1.x" src="https://img.shields.io/badge/NeoForge-21.1.x-f6a15c">
  <img alt="Client only" src="https://img.shields.io/badge/side-client--only-7fb8ff">
  <img alt="Vibecode" src="https://img.shields.io/badge/quality-vibecode-b78cff">
  <img alt="License" src="https://img.shields.io/badge/license-GPL--3.0--only-9d87b6">
</p>

> [!WARNING]
> **Это vibecode-мод.** Код собран с помощью ИИ, быстро и без обещаний «энтерпрайз-качества». Он проверен сборкой и
> тестами, но может ломаться на нестандартных серверах, конфигурациях и версиях модов. Используйте на свой риск,
> делайте резервные копии и не применяйте на серверах, где вам не разрешено использовать альтернативный клиент.

> [!IMPORTANT]
> Мод **не** обходит античит, баны, блокировки, лимиты аккаунтов или чужую авторизацию. Он не предназначен для
> доступа к серверам/аккаунтам без разрешения. Владелец сервера должен явно разрешать такой клиент.

---

## Что нового в 1.1.0

- Мод переименован в **GML: Get Out!**; возвращён старый значок **GML Bridge**.
- Убран предустановленный Inspirato: на первом запуске сервер **не выбран**.
- Добавлены **JSON-пресеты**: встроенные, локальные и удалённые (GitHub raw), с автообновлением.
- Можно держать **сколько угодно пресетов** в списке и переключать их одним нажатием (активен один).
- Добавлен экспорт текущих настроек в готовый `.json`-пресет.
- Добавлены **пакетные правила**: кастомное тело логина, merge-поля, response mapping, шаблонные заголовки/query,
  HMAC/SHA подписи (`X-Client-Signature` и любые другие имена), timestamp/nonce заголовки и path-pattern правила.
- Добавлен редактор `packets.json` прямо в игре с проверкой JSON и тестом подписи.
- Полная поддержка каталога и манифестов **Vestalis (18.12.2026)**: выбор сборки, фильтрация мусора, SHA-1,
  автоопределение адреса сервера из `servers.dat` и установка только отсутствующих модов.
- Добавлен **гайд первого запуска с нуля**: [`docs/GUIDE.md`](docs/GUIDE.md).
- Улучшены экраны настроек, входа, сервера и сборки: быстрый доступ к пресетам и пакетам.
- README, значок, `.gitignore`, CI и шаблоны пресетов подготовлены к публикации на GitHub.

---

## Возможности

| Возможность | Что делает |
|---|---|
| Пресеты | Установка нескольких `.json`, применение в один клик, встроенные/локальные/удалённые |
| GitHub auto-update | Загружает `index.json`/`preset.json` по raw-ссылке, проверяет обновления по интервалу |
| Экспорт пресета | Сохраняет текущий конфиг и `packets.json` в новый переносимый `.json` |
| Кастомный логин | Полная замена тела запроса или merge дополнительных полей |
| X-Client-Signature | HMAC-SHA256/SHA1, SHA256/SHA1/MD5, hex/base64/base64url, любое имя заголовка |
| Гибкие заголовки | Шаблонные headers/query для всех запросов и для path-pattern правил |
| Response mapping | Извлекает `accessToken`, `refreshCredential`, `player.*` из нестандартного JSON |
| Authlib-мост | Локальный Yggdrasil для скинов/сессий, proxy/local режимы |
| Скины и плащи | GML media + кэш + локально подписанные textures properties |
| Сборки сервера | Манифест, сравнение локальных модов, опциональные компоненты, BLAKE3, ZIP |
| Безопасность | Redaction логов, path safety, проверка хэшей, TLS по умолчанию |

---

## Главное меню

<p align="center">
  <img src="docs/screenshots/title-real.png" alt="GML: Get Out! в главном меню Minecraft" width="870">
</p>

В левом нижнем углу главного меню есть одна компактная кнопка **GML...**. Она не перекрывает ванильные кнопки,
`Настройки`, `Выйти из игры`, версию и copyright. По нажатию открывается отдельное меню:

<p align="center">
  <img src="docs/screenshots/menu-real.png" alt="Меню GML: Get Out!" width="870">
</p>

В нём: вход, сборка, сервер, пресеты, пакетные правила, настройки и возврат назад.

---

## Быстрый старт

> Полная пошаговая инструкция для чистой установки, настройки пресета Vestalis, выбора сборки, установки модов и
> подключения к серверу: [`docs/GUIDE.md`](docs/GUIDE.md).

1. Установите **NeoForge 21.1.x** для **Minecraft 1.21.1** и Java 21.
2. Удалите старый `gmlbridge-1.0.0.jar`, если он есть, и положите `gml-get-out-1.1.0.jar` в папку `mods`.
3. Запустите игру, нажмите **GML...** в левом нижнем углу и выберите **GML: Вход** или **GML: Сервер**.
4. Нажмите **Пресеты**.
5. Выберите пресет из списка и нажмите **Поставить**.
6. Если пресет меняет authlib-сервер, перезапустите Minecraft.
7. Войдите в аккаунт (пароль + TOTP или access token).
8. Выберите профиль сборки на экране **Сервер** или **Сборка**, установите моды/файлы и подключитесь.

> На первом запуске `baseUrl` пустой. Это нормально: мод не выбирает сервер за вас. Пока пресет не применён,
> вход и authlib-мост не работают.

---

## Пресеты

Пресет — обычный JSON-файл. Он может содержать значения конфига и, опционально, целый `packets`-объект с
кастомным логином и подписью.

### Где лежат пресеты

| Слой | Путь | Приоритет |
|---|---|---|
| Встроенные в jar | `presets/*.json` в репозитории → `assets/gmlgetout/presets/` в jar | 1 |
| Удалённые (кэш GitHub) | `config/gmlgetout/presets/remote/*.json` | 2 |
| Локальные | `config/gmlgetout/presets/*.json` | 3 (перекрывает остальные) |

- Встроенные пресеты видны всем пользователям.
- Локальный файл с тем же `id` заменяет встроенный.
- Удалённые пресеты скачиваются из `sources.json` и кэшируются.
- Одновременно **активен один** пресет; остальные остаются установленными.
- При смене `backend.baseUrl` сохранённая сессия очищается, чтобы старый токен не ушёл на другой сервер.

### Экран пресетов

<p align="center">
  <img src="docs/screenshots/presets-real.png" alt="Экран пресетов GML: Get Out!" width="870">
</p>

Что умеет экран:

- показывает активный пресет, версию, слой (`ВСТРОЕН`, `ЛОКАЛЬНЫЙ`, `СЕТЬ`) и бейдж `ОБНОВЛЕНИЕ`;
- применяет выбранный пресет с подтверждением и предупреждениями;
- экспортирует текущую конфигурацию в новый `.json`;
- открывает папку пресетов;
- открывает редактор `packets.json`;
- добавляет GitHub-источник по URL;
- проверяет обновления вручную.

### Установить несколько пресетов

1. **Пресеты → Добавить** и вставьте raw-ссылку на `index.json` или на конкретный `preset.json`.
2. Дождитесь загрузки — все пресеты из индекса появятся в списке.
3. Или просто положите несколько `.json` в `config/gmlgetout/presets/` и перезапустите игру.
4. Выбирайте нужный и нажимайте **Поставить**. Старые пресеты никуда не исчезают.
5. Удалить локальный пресет — удалить его `.json` из папки; удалённый кэш лежит в
   `config/gmlgetout/presets/remote/`.

### Экспорт своего пресета

1. Настройте сервер вручную (URL, authlib, загрузки) или примените существующий пресет.
2. Откройте **Пресеты → Экспорт**.
3. Введите имя/ID.
4. Галочка **Включить секреты** добавляет `salt`, `customHwid`, пароли trust store и другие секретные поля.
   Если пресет должен работать у других людей с подписью, галочку нужно оставить включённой.
5. Файл появится в `config/gmlgetout/presets/<id>.json`.

> [!CAUTION]
> Экспорт с секретами содержит соль подписи и другие чувствительные значения. Не публикуйте такой файл, если соль
> не является публичной для вашего сообщества.

### Формат пресета

```json
{
  "schemaVersion": 1,
  "id": "my-server",
  "name": "My Server",
  "description": "Сервер с X-Client-Signature",
  "version": "1.0.0",
  "author": "Community",
  "homepage": "https://example.invalid",
  "tags": ["gml", "hmac"],
  "reset": true,
  "autoUpdate": true,
  "sourceUrl": "https://raw.githubusercontent.com/OWNER/REPO/main/presets/my-server.json",
  "values": {
    "backend.baseUrl": "https://launcher.example.invalid",
    "auth.loginPath": "/api/v1/launcher/auth/login",
    "authlib.authlibUpstreamUrl": "{baseUrl}/api/v1/integrations/authlib/minecraft",
    "authlib.authlibEnabled": true,
    "authlib.useMixinAuthlibRedirect": true
  },
  "packets": {
    "schemaVersion": 1,
    "enabled": true,
    "login": {
      "bodyTemplate": "{\"Login\":\"{login}\",\"Password\":\"{password}\",\"Totp\":\"{totp}\"}",
      "mergeBody": {},
      "removeBodyFields": [],
      "responseMap": {
        "accessToken": "data.token",
        "refreshCredential": "data.refresh",
        "sessionId": "data.session.id",
        "player.login": "data.user.name"
      }
    },
    "signature": {
      "enabled": true,
      "algorithm": "hmac-sha256",
      "salt": "SERVER_SALT",
      "encoding": "hex",
      "input": "{method}\n{path}\n{timestamp}\n{nonce}\n{bodySha256}",
      "header": "X-Client-Signature",
      "value": "{signature}",
      "timestampHeader": "X-Client-Timestamp",
      "timestampFormat": "unix_millis",
      "nonceHeader": "X-Client-Nonce",
      "pathPatterns": []
    },
    "headers": {
      "X-Client-Version": "1.0"
    },
    "query": {},
    "rules": []
  }
}
```

| Поле | Описание |
|---|---|
| `id` | Уникальный slug `[a-z0-9._-]`, до 64 символов |
| `reset` | `true` — сначала сбросить конфиг к дефолтам, затем применить `values` |
| `autoUpdate` | Метаданные пресета; фактическое автообновление включается через `sources.json` / **Пресеты → Добавить** |
| `sourceUrl` | Прямая raw-ссылка на этот пресет (для публикации; добавьте её в `sources.json` для автообновления) |
| `values` | Плоская карта `секция.ключ` → значение, как в экспорте конфига |
| `packets` | Необязательный объект пакетных правил (см. ниже) |

`values` использует те же имена, что и `gmlgetout-client.toml` и экспорт конфига: `backend.baseUrl`,
`auth.loginPath`, `authlib.authlibUpstreamUrl`, `downloads.concurrency` и т.д. Неизвестный ключ — ошибка, чтобы
опечатка не привела к «молча неработающему» пресету.

### Как вшить свой дефолтный пресет в мод

В репозитории есть папка [`presets/`](presets/) — это **единственный источник** встроенных пресетов. Gradle
копирует её в jar. Ничего дублировать в `src/main/resources` не нужно.

1. Откройте `presets/default.json` и замените значения своим сервером. Или создайте `presets/my-server.json`.
2. Добавьте имя файла в `presets/index.json`:

```json
{
  "schemaVersion": 1,
  "presets": ["default.json", "my-server.json"]
}
```

3. Если стандартный чистый пресет не нужен, удалите `default.json` из списка (и из папки).
4. Соберите:

```bat
.\gradlew.bat build
```

5. Готовый jar: `build/libs/gml-get-out-1.1.0.jar`. Все пользователи увидят ваш пресет как **ВСТРОЕН**.

### Автообновление с GitHub

1. Загрузите папку `presets/` в репозиторий GitHub.
2. Откройте `presets/sources.json` и замените `OWNER/REPO`:

```json
{
  "schemaVersion": 1,
  "sources": [
    {
      "id": "github-default",
      "name": "GitHub presets",
      "url": "https://raw.githubusercontent.com/OWNER/REPO/main/presets/index.json",
      "enabled": true,
      "autoUpdate": true,
      "intervalMinutes": 360
    }
  ]
}
```

3. Соберите мод. При первом запуске этот файл скопируется в `config/gmlgetout/presets/sources.json`.
   Если файл уже существует, удалите его, чтобы новая встроенная версия скопировалась при следующем запуске.
4. При каждом обновлении пресета **поднимайте `version`** — тогда в игре появится бейдж `ОБНОВЛЕНИЕ`.
5. `presets.autoApplyUpdates` (по умолчанию `false`) может автоматически применять обновление активного пресета.
6. Проверка вручную: **Пресеты → Обновить**.

Поддерживаются:

- `index.json` с массивом `presets` (строки или объекты `{ "url": "..." }`);
- относительные пути внутри индекса — они разрешаются относительно URL индекса;
- прямой `preset.json`;
- GitHub-ссылки вида `github.com/user/repo/blob/branch/file.json` — автоматически превращаются в raw.

---

## Пакетные правила и X-Client-Signature

Некоторые серверы принимают нестандартный пакет логина и требуют заголовок вроде `X-Client-Signature`, который
считается HMAC-подписью с серверной солью. Этот мод умеет:

- полностью заменить тело логина (`login.bodyTemplate`);
- добавить/переопределить поля в стандартном теле (`login.mergeBody`);
- удалить лишние поля (`login.removeBodyFields`);
- разобрать нестандартный ответ (`login.responseMap`);
- добавить шаблонные заголовки и query-параметры;
- посчитать HMAC/SHA подпись и положить её в любой заголовок;
- добавить timestamp/nonce заголовки;
- ограничить подпись path-pattern'ами и отдельными правилами.

### Редактор

<p align="center">
  <img src="docs/screenshots/packets-real.png" alt="Редактор пакетных правил" width="870">
</p>

Открыть: **Пресеты → Пакеты** или **Настройки → Пакеты**. Редактор:

- показывает `config/gmlgetout/packets.json`;
- проверяет JSON и семантику правил;
- строит тестовый запрос и показывает итоговые заголовки;
- умеет форматировать JSON и сбрасывать к безопасным значениям.

Подпись не пишется в лог. Соль маскируется в debug-экране. Но помните: если соль лежит в пресете на GitHub, её
увидят все.

### Полная схема `packets.json`

```json
{
  "schemaVersion": 1,
  "enabled": true,
  "login": {
    "bodyTemplate": "",
    "mergeBody": {},
    "removeBodyFields": [],
    "responseMap": {
      "accessToken": "data.token",
      "player.login": "data.user.name"
    }
  },
  "session": {
    "enabled": false,
    "method": "GET",
    "bodyTemplate": "",
    "responseMap": {}
  },
  "signature": {
    "enabled": true,
    "algorithm": "hmac-sha256",
    "salt": "SERVER_SALT",
    "saltEncoding": "utf8",
    "encoding": "hex",
    "input": "{method}\n{path}\n{timestamp}\n{nonce}\n{bodySha256}",
    "header": "X-Client-Signature",
    "value": "{signature}",
    "timestampHeader": "X-Client-Timestamp",
    "timestampFormat": "unix_millis",
    "nonceHeader": "X-Client-Nonce",
    "pathPatterns": []
  },
  "headers": {
    "X-Client-Version": "1.0"
  },
  "query": {
    "client": "gml-get-out"
  },
  "rules": [
    {
      "name": "только логин",
      "enabled": true,
      "methods": ["POST"],
      "pathPattern": "**/auth/login",
      "headers": {
        "X-Login-Trace": "{nonce}"
      },
      "query": {},
      "signature": true
    }
  ]
}
```

#### `signature`

| Поле | Значения |
|---|---|
| `enabled` | `true` включает подпись |
| `algorithm` | `hmac-sha256`, `hmac-sha1`, `sha256`, `sha1`, `md5` |
| `salt` | Соль/ключ HMAC. **Секрет.** |
| `saltEncoding` | `utf8` (по умолчанию, ключ = байты строки) или `hex` (ключ = HEX-декодированные байты) |
| `encoding` | `hex`, `base64`, `base64url` |
| `input` | Шаблон строки, которую подписываем. `\n` превращается в перенос строки |
| `header` | Имя заголовка, например `X-Client-Signature` |
| `value` | Шаблон значения, обычно `{signature}` или `v1={signature}` |
| `timestampHeader` | Необязательный заголовок с timestamp |
| `timestampFormat` | `unix_seconds`, `unix_millis`, `iso8601` |
| `nonceHeader` | Необязательный заголовок со случайным nonce |
| `pathPatterns` | Пустой массив = все запросы; иначе только совпавшие пути |

`pathPatterns` использует glob: `*` — любые символы кроме `/`, `**` — любые символы включая `/`.

#### `session`

Необязательная замена стандартного `GET`-запроса сессии. Нужна для бэкендов, где проверка токена — это
`POST` с телом и своим форматом ответа (например, Vestalis `checkToken`).

| Поле | Значения |
|---|---|
| `enabled` | `true` включает кастомный запрос сессии |
| `method` | `GET`, `POST`, `PUT`, `PATCH`, `DELETE` |
| `bodyTemplate` | JSON-шаблон тела. Доступны `{accessToken}`, `{refreshCredential}`, `{sessionId}`, `{hwid}` и обычные переменные |
| `responseMap` | Маппинг ответа в `SessionResponse` (`accessToken`, `expiresAt`, `userUuid`, `login`, …) |

После успешного `checkToken` мод сохраняет новый `accessToken`, если сервер его вернул.

#### `login.bodyTemplate`

Полный JSON-шаблон тела логина. Подставляются переменные, строки JSON-экранируются. Пример:

```json
"bodyTemplate": "{\n  \"Login\": \"{login}\",\n  \"Password\": \"{password}\",\n  \"Totp\": \"{totp}\",\n  \"ProtocolVersion\": {protocolVersion}\n}"
```

Если `bodyTemplate` пустой, используется стандартное тело GML; `mergeBody` добавляет/переопределяет поля.
`removeBodyFields` удаляет поля верхнего уровня.

#### `login.responseMap`

Ключ — поле модели `LoginResponse`, значение — путь в ответе сервера. Поддерживаются вложенные объекты и индексы
массивов (`data.items.0.token`).

```json
"responseMap": {
  "accessToken": "data.token",
  "refreshCredential": "data.refresh",
  "player.login": "data.user.name",
  "player.userUuid": "data.user.uuid"
}
```

Если путь не найден, поле не трогается. `player.*` собирается в объект `player`.

#### Переменные шаблонов

| Переменная | Где доступна | Значение |
|---|---|---|
| `{login}` | login, подпись | Логин |
| `{password}` | login, подпись | Пароль |
| `{totp}` / `{twoFactorCode}` | login, подпись | 2FA |
| `{accessToken}` | login, session, подпись | Access token |
| `{refreshCredential}` | session | Refresh credential, если есть |
| `{sessionId}` | session | ID сессии, если есть |
| `{proofPublicKey}` | login, подпись | Ed25519 public key |
| `{proofKeyAlgorithm}` | login, подпись | `ED25519` |
| `{machineClientKind}` | login, подпись | `GML_LAUNCHER` |
| `{protocolVersion}` | login, подпись | Число протокола |
| `{rememberDeviceRequested}` | login, подпись | `true`/`false` |
| `{secureStorageAvailable}` | login, подпись | `true`/`false` |
| `{deviceLabel}` | login, подпись | Метка устройства |
| `{platform}` | login, подпись | `windows-x64` и т.п. |
| `{launcherVersion}` | login, подпись | Версия лаунчера |
| `{hwid}` | везде | HWID |
| `{method}` | везде | HTTP-метод |
| `{path}` | везде | Путь без query |
| `{fullPath}` | везде | Путь + query |
| `{url}` | везде | Полный URL |
| `{query}` | везде | Raw query |
| `{body}` | везде | Тело как строка |
| `{bodySha256}` | везде | SHA-256 тела (hex) |
| `{timestamp}` | везде | Timestamp в `timestampFormat` |
| `{timestampMillis}` / `{timestampSeconds}` | везде | Unix timestamp |
| `{nonce}` | везде | Случайный 128-битный hex |
| `{random}` | везде | UUID |
| `{version}` | везде | Версия мода |
| `{signature}` | signature value | Готовая подпись |

Поля JSON-тела также доступны в шаблонах подписи: для `{"Login":"alice"}` работают `{Login}` и `{login}`.
Если тело нестандартное, используйте точные имена его полей. Неизвестные `{переменные}` остаются как есть,
чтобы JSON-скобки не ломались.

### Пример: X-Client-Signature с солью

1. Откройте `presets/example-x-client-signature.json` — там готовый шаблон.
2. Замените `backend.baseUrl`, `salt`, пути и тело на значения сервера.
3. Поставьте `"packets": { "enabled": true, "signature": { "enabled": true } }`.
4. Проверьте через **Пакеты → Тест**.
5. Примените пресет и войдите.

Если сервер подписывает строку иначе, измените `signature.input`. Например, только тело:

```json
"input": "{bodySha256}"
```

Или `method + path + timestamp`:

```json
"input": "{method}\n{path}\n{timestamp}"
```

Точный формат диктует сервер. Соль должна совпадать байт-в-байт.

### Готовый пресет Vestalis (18.12.2026)

В `presets/vestalis-2026-12-18.json` лежит пресет, собранный по дампу
`VestDumps\Vest-Alligator\capture`:

- backend: `https://gmlfr.vestalis.xyz`;
- вход: `POST /api/v1/integrations/auth/signin` с телом
  `{"2FACode":"","accessToken":"","login":"...","password":"..."}`;
- сессия: `POST /api/v1/integrations/auth/checkToken` с `{"accessToken":"..."}` и сохранением нового токена;
- подпись `X-Client-Signature: v3:<unix_seconds>:<nonce>:<hmac_sha256>`;
  ключ хранится в пресете как HEX (`saltEncoding=hex`), сообщение — `<ts>:<nonce>:<X-HWID>:Vestalis`;
- заголовки как у `Vestalis-Launcher-Rust/2026.12.4`, лишние `X-GML-Launcher-*` подавляются;
- HWID: режим `vestalis` — берёт `%LOCALAPPDATA%\Vestalis\Launcher\data\device.dat`, если он есть, иначе
  создаёт стабильный `<32 hex>-<32 hex>` в `config/gmlgetout/hwid-vestalis`;
- каталог сборок (`backend.catalogMode=vestalis`): `GET /api/v1/profiles` даёт список профилей
  (`Aeronautics`, `CreateYans6`, `TEST`), `POST /api/v1/profiles/info` — файлы выбранной сборки
  (для этого запроса `Authorization` передаётся без префикса `Bearer`), скачивание идёт с
  `/api/v1/file/{sourceId}` и проверяется по SHA-1 из манифеста;
- в манифест попадают только полезные файлы профиля: `mods/`, `config/`, `defaultconfigs/`,
  `configureddefaults/`, `kubejs/`, `scripts/`, `resourcepacks/`, `shaderpacks/`, `datapacks/`, `data/`,
  `local/`, `tacz/`, `global_packs/`, `openloader/`, `patchouli_books/` и `servers.dat`; `shared data/`
  (`assets/objects`, runtime), `libraries/`, `client/` (версии и jar), `logs/`, `saves/`, кэши, лицензии и
  служебные файлы автоматически отбрасываются;
- профиль выбирается на экране **Сервер** (кнопка профиля) или на экране **Сборка** (кнопка **Профиль**);
  сравнение, установка модов и режимы загрузки `mods-only` / `profile-only` / `full-manifest` работают с файлами
  выбранной сборки Vestalis;
- кнопка **«Установить отсутствующие»** в **Сборке** ставит в `mods` только отсутствующие `.jar`-моды и больше
  не выдаёт ошибки на конфиги/ресурспаки/шейдерпаки; остальные файлы профиля скачиваются кнопкой
  **«Скачать сборку»**;
- адрес сервера берётся из `servers.dat` выбранного профиля и подставляется в поле **Адрес** на экране
  **Сервер** (для Aeronautics — `keks.vestalis.xyz:25570`, с пропуском скрытых записей);
- authlib-ключ Vestalis читается из поля `signaturePublicKey` (наравне со стандартным `signaturePublickey`), поэтому
  предупреждения `GML authlib public key is unavailable` в логе больше не появляются;
- authlib: `/api/v1/integrations/authlib/minecraft`, вход на сервер по access token без GML game-session;
- `skinDomains` Vestalis, `autoRefresh=false`, `autoCreateGameSession=false`.

Применить: **Пресеты → Vestalis (18.12.2026) → Поставить**, затем перезапустить Minecraft, если менялся
authlib-сервер.

> Токен Vestalis привязан к `X-HWID`. Не меняйте `hwidMode` между входом и запросами, иначе сервер вернёт
> `Device binding mismatch`. По умолчанию пресет использует `hwidMode=vestalis` и стабильный HWID.
>
> GML game-session/heartbeat у Vestalis нет, поэтому пресет отключает их (`authlib.requireGameSession=false`) и
> работает через access token. Каталог, манифест и загрузки при этом доступны; настройки каталога вынесены в
> `backend.catalogMode`, `backend.profileListPath`, `backend.profileInfoPath`, `backend.profileFilePath` и
> `backend.profileInfo*` и задаются пресетом.

---

## Кастомные виджеты

<p align="center">
  <img src="docs/screenshots/login-real.png" alt="Кнопка пресетов на экране входа" width="870">
</p>

| Виджет | Где | Что делает |
|---|---|---|
| **GML...** | Главное меню | Открывает компактное меню разделов |
| **Пресеты** | Меню, Вход, Сервер, Настройки | Открывает браузер пресетов |
| **Список пресетов** | Пресеты | Карточки с версией, тегами, источником и бейджами `АКТИВЕН`/`ОБНОВЛЕНИЕ` |
| **Поле источника** | Пресеты | Добавляет GitHub raw URL без перезапуска |
| **Экспорт** | Пресеты | Сохраняет текущий конфиг и `packets.json` в новый `.json` |
| **Пакеты** | Пресеты, Настройки | Открывает редактор `packets.json` |
| **Тест подписи** | Редактор пакетов | Строит пример запроса и показывает заголовки |
| **Prompt-диалог** | Пресеты | Ввод имени/ID, URL и галочки «включить секреты» |
| **Строка инструментов** | Настройки | Сброс, пресеты, пакеты, debug, Java runtime |

Скриншоты лежат в [`docs/screenshots/`](docs/screenshots/). Это реальные экраны dev-клиента Minecraft 1.21.1
(NeoForge 21.1.259, GUI scale 2, русский язык), а не макеты.

---

## Экраны

- **GmlMainMenuScreen** — компактное меню, открываемое кнопкой **GML...** с главного экрана.
- **GmlLoginScreen** — URL, кнопка пресетов, логин/пароль/TOTP, access token, HWID, сохранённая сессия,
  refresh/logout, срок жизни токена, ошибки API.
- **GmlPresetsScreen** — встроенные/локальные/удалённые пресеты, применение, экспорт, источники, обновления.
- **GmlPacketsScreen** — редактор `packets.json`, проверка, тест подписи, форматирование, сброс.
- **GmlServerScreen** — профиль (в том числе выбор сборки Vestalis из каталога), манифест, игровая сессия, быстрый вход, пресеты.
- **GmlPackScreen** — установленные/манифест/сравнение, поиск, фильтры, иконки, опциональные компоненты, установка модов из выбранной сборки.
- **GmlDownloadScreen** — папка, режим, платформа, опции ZIP, прогресс, отмена.
- **GmlSettingsScreen** — все ключи конфига по категориям, пресеты, пакеты, export/import, проверка, runtime.
- **GmlDebugScreen** — последние redacted HTTP-запросы, Copy as cURL, Retry, Clear.

---

## Конфигурация и пути

| Что | Путь |
|---|---|
| Основной конфиг | `config/gmlgetout-client.toml` |
| Ранний bootstrap | `config/gmlgetout-bootstrap.properties` |
| Пресеты | `config/gmlgetout/presets/` |
| Удалённые пресеты | `config/gmlgetout/presets/remote/` |
| Источники | `config/gmlgetout/presets/sources.json` |
| Активный пресет | `config/gmlgetout/presets/active.json` |
| Пакетные правила | `config/gmlgetout/packets.json` |
| Сессия | `config/gmlgetout/session.json` (по умолчанию) |
| Скины | `config/gmlgetout/skins/` |
| Кэш | `config/gmlgetout/cache/` |
| Загрузки | `%APPDATA%/GMLGetOut/downloads` (по умолчанию, вне `.minecraft`) |

Настройки пресетов в TOML:

```toml
[presets]
autoUpdate = true
autoApplyUpdates = false
updateIntervalMinutes = 360
includeBuiltin = true
```

`autoApplyUpdates` выключен по умолчанию: обновление пресета не должно незаметно менять сервер. Включите, если
доверяете источнику.

---

## Сборка

Требования: JDK 21, Gradle wrapper, интернет для зависимостей.

```bat
.\gradlew.bat build
.\gradlew.bat test
.\gradlew.bat runClient
```

- `build` собирает jar и запускает unit/mock-HTTP тесты.
- `test` включает новые тесты пакетных правил, пресетов и удалённого индекса.
- `runClient` запускает dev-клиент с `-Dmixin.debug.export=true`.

Готовый jar: `build/libs/gml-get-out-1.1.0.jar`.
BLAKE3 (`io.github.rctcwyvrn:blake3:1.3`) вшит через Jar-in-Jar.

### Релиз

```powershell
powershell -ExecutionPolicy Bypass -File .\docs\make-release.ps1
```

Скрипт собирает проект и создаёт отдельный пакет в `release/`: jar, sources, `LICENSE`, `NOTICE`, README,
CHANGELOG, release notes, пресеты, скриншоты, `SHA256SUMS.txt` и готовый `.zip`. Папка `release/` не коммитится.

Пошаговая публикация на GitHub: [`docs/PUBLISHING.md`](docs/PUBLISHING.md).
Гайд первого запуска: [`docs/GUIDE.md`](docs/GUIDE.md).
Текст релиза: [`docs/RELEASE_NOTES_v1.1.0.md`](docs/RELEASE_NOTES_v1.1.0.md).

### Структура проекта

```text
presets/                                  встроенные пресеты (копируются в jar)
  index.json
  default.json
  vestalis-2026-12-18.json
  example-x-client-signature.json
  sources.json
  README.md
docs/screenshots/                         реальные скриншоты интерфейса
docs/PUBLISHING.md                        чек-лист публикации релиза
docs/GUIDE.md                             гайд первого запуска с нуля
docs/RELEASE_NOTES_v1.1.0.md              текст GitHub Release
docs/make-release.ps1                     сборка релизного пакета
src/main/java/ru/gml/gmlgetout/
  GmlBridge.java                          граф сервисов
  GmlBridgeMod.java                       точка входа
  preset/                                 Preset, PresetStore, PresetService
  packet/                                 PacketRules, PacketSigner
  api/                                    endpoints, HTTP-клиент, модели
  auth/                                   логин, refresh, proof, сессия
  authlib/                                локальный Yggdrasil и скины
  pack/                                   манифест, сравнение, загрузка, ZIP
  mixin/                                  ранний authlib bootstrap
  config/                                 ModConfigSpec, импорт/экспорт
  ui/                                     экраны и кастомные виджеты
  util/                                   HTTP, JSON, redaction, IO
src/main/resources/
  META-INF/neoforge.mods.toml
  gmlgetout.mixins.json
  gmlgetout.png
  assets/gmlgetout/lang/{en_us,ru_ru}.json
  assets/gmlgetout/icon.png
```

---

## Безопасность

- TLS проверяется по умолчанию. `tlsMode=insecure` — только для локальной разработки, экран показывает красное
  предупреждение.
- Authlib-мост слушает loopback. `authlibAllowNonLoopback=true` выставляет токены в сеть — не включайте без
  необходимости.
- Токены, пароли, TOTP, proof-подписи, `X-HWID` и `X-Client-Signature` маскируются в логах, debug-экране и
  Copy as cURL.
- Соль подписи не пишется в лог, но она хранится в `packets.json` и может быть экспортирована в пресет.
- Пресеты — это код конфигурации. Устанавливайте только те источники, которым доверяете.
- Загрузки пишутся только в `downloadRoot`, проходят path-safety, проверку хэшей и atomic move.
- Мод не обходит античит/баны/авторизацию и не предназначен для этого.

---

## Известные ограничения

- Только клиент; серверная часть не регистрируется.
- Нет hot-load модов: после установки/выключения модов нужен перезапуск.
- Browser PKCE остаётся заготовкой: используйте пароль/TOTP или access token.
- Полная проверка подписи манифеста выключена, пока не задан публичный ключ.
- `responseMap` применяется к логину; refresh/session по-прежнему ожидают стандартные поля GML.
- Один активный пресет за раз (но установлено может быть много).
- Автообновление скачивает только JSON; исполняемый код из пресета не запускается.
- Некоторые серверы могут требовать дополнительные нестандартные поля — их можно добавить через `mergeBody` или
  `rules`, но универсальной кнопки «поддержать любой сервер» нет.

---

## Благодарности

- Арт в шапке: **From Community Vestalis** (`from_community_vestalis.png`).
- Вдохновение и тестирование: сообщество GML/Vestalis.
- Этот проект — vibecode: собран с помощью ИИ, проверен сборкой и тестами, но без гарантий.

## Лицензия

Проект распространяется по **GNU General Public License v3.0 only** (`GPL-3.0-only`).

Вы можете использовать, изучать, изменять и распространять мод на условиях GPLv3. При распространении
изменённых версий нужно сохранить лицензию, указать изменения и предоставить исходный код. Полный текст лицензии —
в файле [`LICENSE`](LICENSE). Поле `license` в `neoforge.mods.toml` — `GPL-3.0-only`.

> Арт `from_community_vestalis.png` предоставлен сообществом Vestalis. Если вы перепубликуете проект,
> сохраните кредит автору арта. Это не ограничивает права GPL на код, но является просьбой сообщества.

---

<details>
<summary><b>English summary</b></summary>

**GML: Get Out!** is a client-only NeoForge 1.21.1 mod for approved GML servers. It adds installable JSON presets
(built-in, local and GitHub raw with auto-update), a packet-rules editor for custom login bodies, headers, query
parameters, response mapping and HMAC `X-Client-Signature`, plus the original authlib bridge, skins and pack downloader.

This is a **vibecode** project: AI-assisted, tested by the build and unit tests, but provided without warranty. Do not
use it to bypass anti-cheat, bans, authorization or server rules. Only connect to servers whose owner explicitly allows
an alternative client.

Build with `./gradlew build`; the jar is `build/libs/gml-get-out-1.1.0.jar`. Presets live in `presets/`, configuration
in `config/gmlgetout/`. The community artwork is by **Vestalis**. First-use guide from scratch (Russian):
[`docs/GUIDE.md`](docs/GUIDE.md).

</details>
