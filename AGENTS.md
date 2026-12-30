# AGENTS.md — Deeplinker IntelliJ Plugin

## Проект

Плагин IntelliJ IDEA для запуска Android deeplink'ов через ADB.
Пакет `com.nikcapko.deeplinker`, id плагина `com.nikcapko.deeplinker`,
название **Deeplinker**. Минимальная платформа — 2025.3 (since-build 253).

## Стек и сборка

- Kotlin 2.2, JVM 21, Gradle 8.13, `org.jetbrains.intellij.platform` 2.10.5.
- UI на Swing, тема и шрифты — от IDE, свои цвета не задавать.
- JSON — Gson из платформы (без отдельных зависимостей).
- Проверки:

```bash
./gradlew test
./gradlew buildPlugin
```

Архив: `build/distributions/`. Для ручной проверки — `./gradlew runIde`.

## Структура

```
src/main/kotlin/com/nikcapko/deeplinker/
  model/DeeplinkData.kt       # FavoriteNode/Link/Folder, DeeplinkData, ImportResult
  model/DeeplinkJson.kt       # JSON версии 2 (export/import)
  model/DeeplinkXml.kt        # XML проекта .idea/deeplinks.xml
  storage/DeeplinkStorage.kt  # файл, .bak, атомарная запись, export/import
  storage/DeeplinkRepository.kt # project-сервис данных и слияние импорта
  settings/DeeplinkerSettings.kt    # PersistentStateComponent (путь к ADB)
  settings/DeeplinkerConfigurable.kt # Settings → Tools → Deeplinker
  adb/AdbService.kt           # поиск adb, devices -l, getprop, am start
  ui/DeeplinkerToolWindowFactory.kt
  ui/DeeplinkerPanel.kt       # Tool Window
  ui/FavoritesDropRules.kt    # правила drag&drop избранного
src/main/resources/META-INF/plugin.xml
src/test/kotlin/com/nikcapko/deeplinker/ # unit-тесты
```

## Правила

- Данные плагина — в файлах проекта: избранное `<проект>/.idea/deeplinks.xml`
  (компонент `Deeplinker`), история `<проект>/.idea/deeplinksHistory.xml`
  (компонент `DeeplinkerHistory`), состояние папок `<проект>/.idea/deeplinksState.xml`
  (компонент `DeeplinkerFolderStates`). Файлы независимы, чтобы изменения не
  перезаписывали друг друга.
- Перед записью сохранять `.bak`, писать через временный файл и `Files.move`.
- Формат XML менять только вместе с `DeeplinkXml` и тестами.
- Экспорт/импорт — JSON версии 2; его формат менять только вместе
  с `DeeplinkJson` и тестами.
- История: новые ссылки в начало, дубликаты не добавляются, существующие не перемещаются.
- Импорт объединяет данные: папки по имени, ссылки по паре (имя, deeplink), история без дублей;
  папки корня остаются выше ссылок.
- Команды ADB — только в фоне (`executeOnPooledThread`), UI-обновления — через `invokeLater`;
  проверять `disposed`. Внешние процессы запускать с таймаутом.
- После запуска deeplink'а запись в историю только при успехе.
- При изменении UI-состояния избранного сохранять через `persistFavorites()`;
  при программной перестройке дерева подавлять сохранение флагом `rebuildingFavorites`.
- Drag&drop избранного: папки переставляются и вкладываются в другие папки
  (не в себя и не внутрь своих потомков), ссылки переставляются и переносятся
  в папки; внутри любой папки папки всегда выше ссылок. Правила — в
  `FavoritesDropRules` и тестах.
- Слушатель репозитория в панели снимать в `dispose()`.
- Все пользовательские тексты — на русском.
- Не коммитить `build/`, `.gradle/`, `.intellijPlatform/`, `.kotlin/`, `.idea/`.
