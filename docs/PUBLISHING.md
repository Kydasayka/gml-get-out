# Публикация релиза GML: Get Out!

Этот чек-лист готовит версию **1.1.0** к публикации на GitHub. Он же подходит для следующих версий с заменой
номера версии.

## 0. Что уже готово

- Лицензия **GPL-3.0-only** и файл `LICENSE`.
- `NOTICE` с кредитом арта Vestalis.
- README с реальными скриншотами.
- Гайд первого запуска с нуля: `docs/GUIDE.md`.
- Релизные заметки: `docs/RELEASE_NOTES_v1.1.0.md`.
- Локальный git-репозиторий с историей и тегом `v1.1.0`.
- GitHub Actions: `.github/workflows/build.yml` собирает jar и создаёт релиз по тегу `v*`.
- Скрипт сборки релизного пакета: `docs/make-release.ps1`.

## 1. Проверьте ссылки репозитория

В проекте уже указан репозиторий **`Kydasayka/gml-get-out`**:

- `NOTICE` — ссылка на исходники и уведомление проекта;
- `presets/sources.json` — URL GitHub raw-индекса и `"enabled": true`;
- `docs/RELEASE_NOTES_v1.1.0.md` — ссылки на скриншоты, гайд и исходники;
- `README.md` — примеры `raw.githubusercontent.com/Kydasayka/gml-get-out/...`.

Если вы публикуете форк под другим аккаунтом/именем, замените `Kydasayka/gml-get-out` на свой `OWNER/REPO`.

`LICENSE` должен оставаться каноническим текстом GPL-3.0 без добавленных строк: иначе GitHub определяет лицензию как
`Other` вместо `GPL-3.0`.

Проверка:

```powershell
Select-String -Path NOTICE,README.md,presets\sources.json,docs\RELEASE_NOTES_v1.1.0.md -Pattern 'Kydasayka/gml-get-out'
```

## 2. Вшейте свой серверный пресет (опционально)

- Отредактируйте `presets/default.json` или создайте `presets/my-server.json`.
- Добавьте файл в `presets/index.json`.
- Если не хотите поставлять чистый default — удалите `default.json` из индекса и папки.
- Для сервера с `X-Client-Signature` используйте `presets/example-x-client-signature.json` как шаблон,
  заполните `backend.baseUrl`, `packets.signature.salt`, `signature.input` и включите `packets.enabled`.

Подробный гайд — в `README.md` и `presets/README.md`.

## 3. Проверьте версию

Версия должна совпадать везде:

- `gradle.properties` → `mod_version=1.1.0`;
- `GmlBridgeMod.VERSION` → `1.1.0`;
- `src/main/resources/META-INF/neoforge.mods.toml` → `version = "1.1.0"`;
- `README.md` → имя jar `gml-get-out-1.1.0.jar`;
- тег git → `v1.1.0`;
- файл заметок → `docs/RELEASE_NOTES_v1.1.0.md`.

## 4. Соберите и протестируйте

```bat
.\gradlew.bat clean build
```

Проверьте:

- сборка успешна;
- все тесты зелёные;
- `build/libs/gml-get-out-1.1.0.jar` существует;
- при необходимости запустите `.\gradlew.bat runClient` и проверьте экраны вручную.

## 5. Соберите релизный пакет

```powershell
powershell -ExecutionPolicy Bypass -File .\docs\make-release.ps1
```

Появится:

```text
release/
  GML-Get-Out-1.1.0/
    gml-get-out-1.1.0.jar
    gml-get-out-1.1.0-sources.jar
    LICENSE
    NOTICE
    README.md
    GUIDE.md
    CHANGELOG.md
    RELEASE_NOTES.md
    PUBLISHING.md
    SHA256SUMS.txt
    docs/GUIDE.md
    docs/RELEASE_NOTES_v1.1.0.md
    docs/screenshots/*.png
    presets/*.json
  GML-Get-Out-1.1.0.zip
  SHA256SUMS.txt
```

`release/` не коммитится в git — это готовый набор для загрузки в GitHub Releases.

## 6. Создайте репозиторий на GitHub

```bat
git remote add origin https://github.com/USER/REPO.git
git push -u origin main
```

Проверьте, что в репозитории нет `build/`, `run/`, `release/`, токенов и приватных ключей.

Рекомендуемое описание репозитория:

```text
Client-only NeoForge 1.21.1 mod: JSON server presets, custom GML login packets,
HMAC X-Client-Signature, authlib bridge, skins and pack downloads.
```

Темы GitHub: `minecraft`, `minecraft-mod`, `neoforge`, `neoforge-mod`, `gml`, `authlib`, `presets`, `1.21.1`.

## 7. Поставьте тег и запустите релиз

```bat
git tag -f -a v1.1.0 -m "GML: Get Out! 1.1.0"
git push origin v1.1.0
```

Тег запускает GitHub Actions. Workflow:

1. собирает проект;
2. готовит `release-assets` (jar, sources, checksums, архив, README, LICENSE, NOTICE, пресеты, скриншоты);
3. создаёт GitHub Release с телом из `docs/RELEASE_NOTES_v1.1.0.md` и прикрепляет файлы.

Если Actions отключены — создайте релиз вручную и прикрепите файлы из `release/GML-Get-Out-1.1.0/`
и `release/GML-Get-Out-1.1.0.zip`.

## 8. Проверьте релиз

- [ ] На странице релиза есть jar, sources, `SHA256SUMS.txt` и zip.
- [ ] Заголовок релиза: `GML: Get Out! 1.1.0`.
- [ ] Тег `v1.1.0` указывает на правильный коммит.
- [ ] Ссылка на исходники в `LICENSE` и release notes работает.
- [ ] Raw-ссылка из `presets/sources.json` открывает `index.json`.
- [ ] На чистом профиле Minecraft 1.21.1 + NeoForge 21.1.x мод запускается по шагам `GUIDE.md`.
- [ ] В главном меню есть кнопка `GML...`, меню открывается, пресеты применяются.
- [ ] Значок мода и логотип в списке модов — старый синий `GML Bridge`.
- [ ] `GUIDE.md` есть в корне релизного пакета, в `docs/GUIDE.md` и внутри `.zip`.
- [ ] GitHub в строке репозитория определяет лицензию как `GPL-3.0` (файл `LICENSE` — чистый канонический текст).
- [ ] `sha256sum -c SHA256SUMS.txt` проходит.

## 9. Следующая версия

1. Поднимите версию в `gradle.properties`, `GmlBridgeMod.VERSION` и `neoforge.mods.toml`.
2. Добавьте `docs/RELEASE_NOTES_vX.Y.Z.md`.
3. Обновите README/CHANGELOG.
4. Соберите, проверьте, создайте тег `vX.Y.Z` и push.
5. Workflow сам выберет файл заметок по имени тега.
