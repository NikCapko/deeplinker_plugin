# Deeplinker

Плагин для IntelliJ IDEA: запуск Android deeplink'ов через ADB прямо из IDE.
Данные проекта хранятся в `.idea/deeplinks.xml`.

## Возможности

- выбор подключённого устройства (серийник, модель, версия Android) и обновление списка;
- запуск deeplink'а по Enter или кнопке с зелёным треугольником;
- конструктор параметров ссылки под полем ввода: хост, путь и query-параметры;
- история запусков: клик — подставить в поле, двойной клик — запустить;
- избранное: папки и ссылки, создание папки, переименование, удаление,
  клик — подставить в поле, двойной клик — запустить, запоминание раскрытых папок,
  перетаскивание для изменения порядка и переноса ссылок в папки;
- настройка пути к ADB.

## Требования

- IntelliJ IDEA 2025.3+ (или Android Studio на той же платформе);
- `adb` из Android platform-tools — в `PATH`, `ANDROID_HOME`/`ANDROID_SDK_ROOT`
  или указанный в настройках.

## Сборка и установка

```bash
cd deeplinks_plugin
./gradlew test
./gradlew buildPlugin
```

Архив плагина появится в `build/distributions/`. Установка:
Settings → Plugins → ⚙ → Install Plugin from Disk… → выбрать архив → перезапустить IDE.

Запуск в песочнице для разработки:

```bash
./gradlew runIde
```

## Использование

1. Откройте Tool Window **Deeplinker** (обычно внизу).
2. Нажмите «Обновить» и выберите устройство.
3. Введите deeplink и нажмите Enter.
4. Кнопка со звёздочкой справа от запуска сохраняет ссылку в корень избранного.
5. Правый клик по избранному — переименовать, удалить; по пустому месту — новая папка.

## Настройки и данные

- Settings → Tools → Deeplinker — путь к `adb`. Пустое значение включает автопоиск.
- Избранное: `<проект>/.idea/deeplinks.xml`, резервная копия — `deeplinks.xml.bak`.
- История: `<проект>/.idea/deeplinksHistory.xml`, резервная копия — `deeplinksHistory.xml.bak`.
- Состояние папок «свёрнуто/развёрнуто»: `<проект>/.idea/deeplinksState.xml`,
  чтобы сворачивание папок и новые запуски не меняли `deeplinks.xml`.
- Настройки: `<конфиг IDE>/options/deeplinker.xml`.

Избранное (`deeplinks.xml`):

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project version="4">
  <component name="Deeplinker">
    <favorites>
      <folder name="Работа">
        <link name="Профиль" deeplink="myapp://open/profile" />
      </folder>
      <link name="Корзина" deeplink="myapp://open/cart" />
    </favorites>
  </component>
</project>
```

История (`deeplinksHistory.xml`):

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project version="4">
  <component name="DeeplinkerHistory">
    <deeplink value="myapp://open/profile" />
  </component>
</project>
```

Состояние папок (`deeplinksState.xml`):

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project version="4">
  <component name="DeeplinkerFolderStates">
    <folder name="Работа" expanded="false" />
  </component>
</project>
```

## Ограничения MVP

- Нет действий в редакторе и Run Configuration.
- Своя тема не используется — интерфейс следует теме IDE.
