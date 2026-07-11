# MalinaCollector

MalinaCollector - плагин зон сбора предметов для Paper/Purpur. Администратор создаёт зоны, игроки собирают или сдают предметы в пределах зоны, а плагин считает прогресс по этапам и сохраняет данные в YAML.

Автор: `MEvgeniy`

## Совместимость

- Paper/Purpur: `1.16.5-26.2`
- Java для JAR: `16+`
- Для новых серверов используй Java, которую требует само ядро. Например, Paper/Purpur `26.2` может требовать Java новее `16`.
- Spigot и Folia не заявлены как совместимые.

Плагин собирается как compatibility JAR: байткод Java 16, Paper API 1.16.5 как базовый API сборки и `api-version: '1.16'` в `plugin.yml`. Голограммы работают через ArmorStand, без Display Entity API, чтобы сохранить совместимость с Minecraft 1.16.5.

PlaceholderAPI и ProtocolLib необязательны. Без них основной функционал зон, прогресса, команд и YAML-хранилища продолжает работать.

## Сборка

```powershell
.\mvnw.cmd clean package
```

Для публичного релиза можно указать хэш коммита:

```powershell
.\mvnw.cmd clean package -Dbuilt.from.revision="<хэш коммита>"
```

Готовые файлы:

- `target/MalinaCollector-26.4.11-paper-1.16.5-26.2.jar`
- `target/MalinaCollector-26.4.11-paper-1.16.5-26.2.jar.sha256`

## Установка

1. Останови сервер.
2. Скопируй `MalinaCollector-26.4.11-paper-1.16.5-26.2.jar` в `plugins`.
3. Запусти Paper/Purpur.
4. Проверь файлы в `plugins/MalinaCollector`: `config.yml`, `config_default_zones.yml`, `messages.yml`.
5. Выдай администраторам нужные права `malinacollector.command.*` или используй `op`.

Зоны хранятся в `plugins/MalinaCollector/zones/<zoneId>.yml`. Прогресс хранится в `plugins/MalinaCollector/progress/<zoneId>.progress.yml`.

## Команды

- `/malinacollector` - основная команда плагина.
- `/mc` и `/mcollector` - алиасы основной команды.
- `/mc create <global|personal> <name>` - создать новую зону и войти в режим редактирования.
- `/mc edit <zoneId|name>` - открыть существующую зону для редактирования.
- `/mc save` - сохранить активную edit-сессию.
- `/mc cancel` - отменить активную edit-сессию.
- `/mc remove <zoneId|name>` - удалить зону.
- `/mc list` - показать список зон.
- `/mc info <zoneId|name>` - показать информацию о зоне.
- `/mc hologram <zoneId|name> <on|off>` - включить или выключить встроенную голограмму зоны.
- `/mc reload` - перечитать конфиги, зоны, прогресс и runtime.

## Права

По умолчанию все права доступны операторам сервера (`op`).

- `malinacollector.command.use`
- `malinacollector.command.create`
- `malinacollector.command.edit`
- `malinacollector.command.save`
- `malinacollector.command.cancel`
- `malinacollector.command.remove`
- `malinacollector.command.list`
- `malinacollector.command.info`
- `malinacollector.command.hologram`
- `malinacollector.command.reload`

## Настройка

Основные настройки находятся в `config.yml`: интервалы сканирования, сохранение прогресса, wand, PlaceholderAPI parsing и параметры runtime.

Шаблоны новых зон настраиваются в `config_default_zones.yml`. Там задаются режим зоны, предметы, этапы, голограмма, сообщения, команды и события.

Сообщения команд и runtime меняются в `messages.yml`. Текст поддерживает legacy-цвета, hex-цвета вида `{#RRGGBB}` и базовые цветовые MiniMessage-теги, которые конвертируются в совместимый legacy-формат.

Legacy-файл `collector.db` используется только для одноразовой миграции старого SQLite-прогресса, если такой файл найден. После миграции рабочий прогресс хранится в YAML.

## Проверка перед публикацией

Перед релизом `26.4.11` были выполнены:

- `.\mvnw.cmd clean package`
- сборка с `-Dbuilt.from.revision=<хэш коммита>`;
- проверка `plugin.yml` внутри JAR;
- проверка `META-INF/MANIFEST.MF` внутри JAR;
- проверка `major version 60` у всех классов JAR;
- проверка, что JAR не содержит `src`, `.java`, `target`, `runtime-test`, логи, zones/progress и временные данные;
- ручная проверка запуска на Paper `1.16.5` с Java `16`;
- ручная проверка `/mc`, `/mc list`, `/mc reload`, автосоздания конфигов и отсутствия ошибок плагина в логах.

Перед установкой на production желательно дополнительно проверить серверную ветку, на которой будет работать плагин, особенно Paper/Purpur `26.2`.
