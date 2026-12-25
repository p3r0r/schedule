<div align="center">
  <img src="docs/icon.png" width="128" height="128" alt="Schedule" />
  <h1>Schedule</h1>
  <p><b>Расписание ДТК для Android и iPhone</b> — для студентов и преподавателей.</p>
  <p><a href="https://p3r0r.github.io/schedule/"><b>Открыть на iPhone</b></a> · <a href="ios/README.md">Подробная инструкция для iPhone</a> · <a href="https://github.com/p3r0r/schedule/releases/latest">Скачать APK для Android</a></p>
  <p>
    <img src="https://img.shields.io/badge/Android-8.0%2B-FF8FB8?style=for-the-badge&logo=android&logoColor=111111" alt="Android 8.0+" />
    <img src="https://img.shields.io/badge/Java-100%25-7CFFB2?style=for-the-badge&logo=openjdk&logoColor=111111" alt="Java 100%" />
    <img src="https://img.shields.io/badge/version-2.0-FF8FB8?style=for-the-badge" alt="Версия 2.0" />
  </p>
</div>

---

## О проекте

**Schedule** — неофициальный клиент расписания. Обе версии загружают занятия с сайта [dtk-dz.ru](https://dtk-dz.ru/raspisanie-zanyatij-2/) и из публичной папки Яндекс.Диска, разбирают PDF/DOCX и показывают расписание на выбранный день.

В версии **2.0** объединены два приложения:

- **Teachers'** — расписание преподавателя: поиск по фамилии и инициалам, пары на день, кабинет и группы;
- **Students'** — расписание студенческой группы: пары, преподаватели и кабинеты.

Режимы переключаются **тапом по заголовку в шапке**: `Teachers'` ↔ `Students'`. Под заголовком есть подсказка, что именно это и делает. Выбранный преподаватель, группа, тема и акцент сохраняются.

## iPhone: установка через Safari

1. На iPhone открой [p3r0r.github.io/schedule/](https://p3r0r.github.io/schedule/) в **Safari**.
2. Нажми **«Поделиться» → «На экран „Домой“»**. Если доступен переключатель **«Открывать как веб-приложение»**, оставь его включённым и нажми **«Добавить»**.
3. Открой новую иконку на экране «Домой». Выбери свою группу или нажми на `Students'` в шапке, чтобы выбрать преподавателя.

Это веб-приложение (PWA): App Store, компьютер и свой сервер для использования не нужны. Для новых расписаний нужен интернет; уже открытые дни можно смотреть без сети, пока iOS хранит данные.

**[Полная инструкция: установка, первый запуск, офлайн, обновление и решение проблем →](ios/README.md)** · **[Исходный код iPhone-версии](ios/)**

## Скриншоты Android

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/08-teachers-amoled.png" width="260" alt="Режим Teachers' — расписание преподавателя" /><br /><b>Teachers'</b><br /><sub>пары, кабинеты и группы преподавателя</sub></td>
    <td align="center"><img src="docs/screenshots/09-students-amoled.png" width="260" alt="Режим Students' — расписание группы" /><br /><b>Students'</b><br /><sub>расписание студенческой группы</sub></td>
    <td align="center"><img src="docs/screenshots/02-bells-amoled.png" width="260" alt="Звонки" /><br /><b>Звонки</b><br /><sub>пн, вт–пт и сб — разные сетки</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/03-settings-amoled.png" width="260" alt="Настройки" /><br /><b>Настройки</b><br /><sub>тема, акцент, уведомления</sub></td>
    <td align="center"><img src="docs/screenshots/04-dates-sheet.png" width="260" alt="Шторка «Все даты»" /><br /><b>Все даты</b><br /><sub>шторка со свайпом вниз</sub></td>
    <td align="center"><img src="docs/screenshots/05-settings-light.png" width="260" alt="Светлая тема" /><br /><b>Светлая тема</b><br /><sub>чистый белый фон</sub></td>
  </tr>
  <tr>
    <td></td>
    <td align="center"><img src="docs/screenshots/06-schedule-light.png" width="260" alt="Расписание — светлая тема" /><br /><b>Расписание</b><br /><sub>светлая тема</sub></td>
    <td align="center"><img src="docs/screenshots/07-settings-dark.png" width="260" alt="Тёмная тема" /><br /><b>Тёмная тема</b><br /><sub>тёмное стекло · розовый акцент</sub></td>
  </tr>
</table>

## Возможности Android

- **Два режима в одном приложении** — `Teachers'` и `Students'`. Переключение — тап по заголовку в шапке, под ним подсказка. Выбор в каждом режиме сохраняется.
- **Расписание на любой день** — лента дат с автопрокруткой к выбранной дате, быстрые кнопки «Сегодня» и «Завтра», шторка «Все даты».
- **Умный поиск преподавателя** — по фамилии, инициалам и даже с опечаткой: `семенова`, `семенова ен`, `семеново` → `Семенова Е.Н.`.
- **Поиск группы** — по названию: `КСК-4`, `22.1` и т. п.
- **Пары преподавателя** — номер, время, предмет, кабинет и группы, с которыми он работает.
- **Пары группы** — номер, время, предмет, преподаватель и кабинет.
- **Звонки** — три сетки (понедельник, вторник–пятница, суббота) с «Разговорами о важном».
- **Уведомления** — фоновая проверка новых учебных дней; текст зависит от текущего режима.
- **Три темы** — светлая, тёмная и AMOLED. **Шесть акцентов** — мятный, голубой, синий, фиолетовый, розовый и янтарный.
- **Собственное матовое стекло** — шапка и нижний док размывают прокручиваемый под ними контент (box-blur на Canvas), шторка дат размывает фон через `RenderEffect` на Android 12+. Без сторонних библиотек. Нижний док и активная пилюля — одинаковые капсулы.
- **Живой интерфейс** — edge-to-edge, плавные переходы между экранами, пружинный отклик кнопок и перетаскиваемая пилюля в нижнем доке.
- **Оригинал документа** — можно открыть исходный PDF/DOCX, из которого взято расписание.
- **Всё сохраняется** — режим, преподаватель, группа, тема, акцент и настройки уведомлений.

## Установка на Android

1. Скачай APK на странице [Releases](https://github.com/p3r0r/schedule/releases/latest) (релиз `v2.0`, файл `Schedule-2.0.apk`).
2. Разреши установку из неизвестных источников, если Android попросит.
3. APK подписан отладочным ключом — Play Protect может предупредить. Выбери «Всё равно установить».

**Требования:** Android 8.0 (API 26) или новее.

> Версия 2.0 — объединённое приложение с новым пакетом `com.defu3.teachers`. Если у тебя установлена старая версия 1.0 (`Расписание ДТК`), удали её перед установкой, чтобы не было двух приложений.

## Сборка Android

```powershell
powershell -ExecutionPolicy Bypass -File build.ps1
```

Понадобятся:

- JDK 17;
- Android SDK: Platform 34 и Build-Tools 34.0.0.

Пути к инструментам задаются переменными в начале `build.ps1` (по умолчанию — `%TEMP%\opencode\android-tools`). Поменяй их под свою установку.

Скрипт сам скачает зависимости (PDFBox-Android 2.0.27.0 и BouncyCastle 1.72), соберёт `TeachersSchedule.apk` и подпишет его отладочным ключом. Gradle не используется.

## Структура проекта

```text
schedule/
├── app/
│   ├── java/com/defu3/teachers/
│   │   ├── MainActivity.java      # экраны, режимы Teachers'/Students', шапка, док, шторка дат
│   │   ├── Ui.java                # палитра, стекло, размытие, анимации
│   │   ├── Repo.java, Store.java  # данные, кэши и настройки
│   │   ├── Notifier.java, UpdateChecker.java
│   │   ├── ScheduleJobService.java, BootReceiver.java
│   │   ├── FileProvider.java, PdfBox.java
│   │   └── core/                  # парсеры PDF/DOCX, TeacherParser, источники, поиск групп
│   ├── res/                       # иконки, темы, строки
│   └── assets/fonts/Inter.ttf
├── ios/                           # iPhone: PWA, тесты и инструкция
├── docs/
│   ├── icon.png
│   └── screenshots/
└── build.ps1
```

## Технологии Android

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
  <sub>Сделано с ♥ для студентов и преподавателей ДТК</sub>
</div>
