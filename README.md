<div align="center">
  <img src="docs/icon.png" width="128" height="128" alt="Schedule" />
  <h1>Schedule</h1>
  <p><b>Расписание ДТК для Android</b> — быстрый и аккуратный клиент расписания.<br />
  Полностью на Java, без Gradle и сторонних UI-библиотек.</p>
  <p>
    <img src="https://img.shields.io/badge/Android-8.0%2B-FF8FB8?style=for-the-badge&logo=android&logoColor=111111" alt="Android 8.0+" />
    <img src="https://img.shields.io/badge/Java-100%25-7CFFB2?style=for-the-badge&logo=openjdk&logoColor=111111" alt="Java 100%" />
    <img src="https://img.shields.io/badge/version-1.0-FF8FB8?style=for-the-badge" alt="Версия 1.0" />
  </p>
</div>

---

## О проекте

**Schedule** — неофициальный клиент расписания для Android. Приложение загружает занятия с сайта [dtk-dz.ru](https://dtk-dz.ru/raspisanie-zanyatij-2/) и из публичной папки Яндекс.Диска, разбирает PDF/DOCX и показывает готовое расписание на выбранный день.

Проект вырос из Telegram-бота «Расписание ДТК»: логика парсинга, поиска групп и уведомлений переписана на Java, а интерфейс сделан нативным — с тёмным стеклом, тремя темами и плавными анимациями.

## Скриншоты

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/01-schedule-amoled.png" width="260" alt="Расписание — AMOLED" /><br /><b>Расписание</b><br /><sub>AMOLED · розовый акцент</sub></td>
    <td align="center"><img src="docs/screenshots/02-bells-amoled.png" width="260" alt="Звонки" /><br /><b>Звонки</b><br /><sub>пн, вт–пт и сб — разные сетки</sub></td>
    <td align="center"><img src="docs/screenshots/03-settings-amoled.png" width="260" alt="Настройки" /><br /><b>Настройки</b><br /><sub>тема, акцент, уведомления</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/04-dates-sheet.png" width="260" alt="Шторка «Все даты»" /><br /><b>Все даты</b><br /><sub>шторка со свайпом вниз</sub></td>
    <td align="center"><img src="docs/screenshots/05-settings-light.png" width="260" alt="Светлая тема" /><br /><b>Светлая тема</b><br /><sub>чистый белый фон</sub></td>
    <td align="center"><img src="docs/screenshots/06-schedule-light.png" width="260" alt="Расписание — светлая тема" /><br /><b>Расписание</b><br /><sub>светлая тема</sub></td>
  </tr>
  <tr>
    <td></td>
    <td align="center"><img src="docs/screenshots/07-settings-dark.png" width="260" alt="Тёмная тема" /><br /><b>Тёмная тема</b><br /><sub>тёмное стекло · розовый акцент</sub></td>
    <td></td>
  </tr>
</table>

## Возможности

- **Расписание на любой день** — лента дат, быстрые кнопки «Сегодня» и «Завтра», шторка «Все даты».
- **Умный поиск группы** — прощает опечатки: `кск4` → `КСК-4`, `221` → `22.1`.
- **Звонки** — три сетки (понедельник, вторник–пятница, суббота) с «Разговорами о важном».
- **Уведомления** — фоновая проверка и сообщение, когда в источниках появляется новый учебный день.
- **Три темы** — светлая, тёмная и AMOLED. **Шесть акцентов** — мятный, голубой, синий, фиолетовый, розовый и янтарный.
- **Собственное матовое стекло** — шапка и нижний док размывают прокручиваемый под ними контент (box-blur на Canvas), шторка дат размывает фон через `RenderEffect` на Android 12+. Без сторонних библиотек.
- **Живой интерфейс** — edge-to-edge, плавные переходы между экранами, пружинный отклик кнопок и перетаскиваемая пилюля в нижнем доке.
- **Оригинал документа** — можно открыть исходный PDF/DOCX, из которого взято расписание.
- **Всё сохраняется** — группа, тема, акцент и настройки уведомлений.

## Установка

1. Скачай APK на странице [Releases](https://github.com/p3r0r/schedule/releases/latest).
2. Разреши установку из неизвестных источников, если Android попросит.
3. APK подписан отладочным ключом — Play Protect может предупредить. Выбери «Всё равно установить».

**Требования:** Android 8.0 (API 26) или новее.

## Сборка

```powershell
powershell -ExecutionPolicy Bypass -File build.ps1
```

Понадобятся:

- JDK 17;
- Android SDK: Platform 34 и Build-Tools 34.0.0.

Пути к инструментам задаются переменными в начале `build.ps1` (по умолчанию — `%TEMP%\opencode\android-tools`). Поменяй их под свою установку.

Скрипт сам скачает зависимости (PDFBox-Android 2.0.27.0 и BouncyCastle 1.72), соберёт `Raspisanie.apk` и подпишет его отладочным ключом. Gradle не используется.

## Структура проекта

```text
schedule/
├── app/
│   ├── java/com/defu3/raspisanie/
│   │   ├── MainActivity.java      # экраны, нижний док, шторка дат
│   │   ├── Ui.java                # палитра, стекло, размытие, анимации
│   │   ├── Repo.java, Store.java  # данные и настройки
│   │   ├── Notifier.java, UpdateChecker.java
│   │   ├── ScheduleJobService.java, BootReceiver.java
│   │   ├── FileProvider.java, PdfBox.java
│   │   └── core/                  # парсеры PDF/DOCX, источники, поиск групп
│   ├── res/                       # иконки, темы, строки
│   └── assets/fonts/Inter.ttf
├── docs/
│   ├── icon.png
│   └── screenshots/
└── build.ps1
```

## Технологии

- **Java** — весь код приложения написан на Java.
- **Android SDK** — `minSdk 26`, `targetSdk 34`, тема `Theme.Material.NoActionBar`.
- **Canvas** — собственное матовое размытие, градиенты и анимации без внешних UI-библиотек.
- **PDFBox-Android 2.0.27.0** и **BouncyCastle 1.72** — разбор PDF и DOCX.
- **Inter** — шрифт интерфейса.

## Источники данных

- [dtk-dz.ru/raspisanie-zanyatij-2](https://dtk-dz.ru/raspisanie-zanyatij-2/) — основное расписание;
- публичная папка Яндекс.Диска — резервная копия.

Данные предоставляются как есть. Если оба источника недоступны, приложение показывает ошибку с кнопкой «Повторить».

## Дисклеймер

**Schedule** — неофициальный клиент. Он не связан с администрацией ДТК и не претендует на права на расписание или исходные документы.

---

<div align="center">
  <sub>Сделано с ♥ для студентов ДТК</sub>
</div>
