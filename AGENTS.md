# AGENTS.md — FinGen-X (форк для личного пользования)

Инструкция для ИИ-агентов и будущих мейнтейнеров: как устроен этот проект,
как его собрать и что нельзя ломать.

> **ЖИВОЙ ДОКУМЕНТ — обновлять при КАЖДОМ изменении фич.** Любая доработка
> (новая функция, изменение поведения, новое разрешение, новый инвариант,
> новая ловушка сборки) не считается завершённой, пока этот файл не
> отражает актуальное состояние. Подробности — в разделе
> «Чек-лист при каждой доработке» в конце файла.

## Что это

Форк FinGen (учёт расходов, парсинг банковских SMS) на базе ветки `private`
репозитория XaBbl4/fingen (линейка версий 2.6.4.2-x.* с 4PDA). Оригинал:
YoshiOne/fingen. В ветке `toolchain-upgrade`: байткод Java 8, JDK 21,
Gradle 8.7, AGP 8.5.2, ButterKnife 10.2.3, Dagger 2.60.1,
PermissionsDispatcher 4.9.2, AndroidX без Jetifier (18 старых AAR преобразованы
автономным Jetifier и завендорены в `local-repo/`).

Отличия этой сборки от апстрима:
1. Модернизация под современный Android (targetSdk 34) — см. ниже инварианты.
2. Чтение push-уведомлений банков (NotificationListenerService).
3. Облачный бэкап через SAF (`backup/CloudBackupHelper`) вместо Dropbox —
   Dropbox SDK и пакет `dropbox/` удалены (SDK 3.0.6 не поддерживает
   короткоживущие токены, приватный API-ключ в сборку не входил).
   Папка выбирается системным диалогом (Google Диск, Яндекс и т.п.),
   URI хранится в prefs (`PREF_CLOUD_BACKUP_FOLDER_URI`), доступ закрепляется
   takePersistableUriPermission. Zip без доступа к хранилищу собирается
   `DBHelper.backupDBToCache()`.
4. Автозапуск слушателя пушей: `NotificationListenerService.requestRebind`
   в `FGApplication.onCreate` + пункт «Оптимизация батареи» в настройках
   (REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).
5. Debug-сборка собирается как ОСНОВНОЕ приложение: пакет
   `com.yoshione.fingen`, имя «Fingen-X». Поверх сборки 4PDA не встанет
   (другая подпись) — нужна переустановка с бэкапом/восстановлением.
6. PIN-защита: собственный пакет `lock/` (PinLockManager + PinActivity),
   портированный из форка note-do/fingen, вместо библиотеки lollipin 2.1.0
   (падала на современном Android).
   Хранение — salted SHA-256 в prefs; таймаут блокировки читается из
   `pin_lock_timeout` при каждом уходе в фон. Опциональная разблокировка
   по отпечатку (androidx.biometric, переключатель `pin_fingerprint` в
   Настройки → Безопасность). На экране разблокировки под клавиатурой —
   кнопка повторного вызова BiometricPrompt (`onFingerprintClick`,
   квадратная ячейка 80dp в сетке клавиатуры с векторной иконкой
   `drawable/ic_fingerprint`). PIN от lollipin НЕ мигрирует: при первом
   запуске флаг сбрасывается, пользователю показывается разовое
   уведомление (msg_pin_reset_notice, флаг PREF_PIN_RESET_NOTICE_PENDING),
   PIN задаётся заново. ToolbarActivity/ActivitySettings наследуют
   AppCompatActivity (PinCompatActivity больше не существует).
7. Журнал игнорируемых сообщений: SMS/пуши, отсеченные маркерами игнора
   (коды подтверждения), сохраняются в `log_Incoming_SMS` с флагом
   `Ignored=1` (миграция БД на версию 38 — ALTER TABLE, см. DBHelper).
   Во «Входящих» по умолчанию скрыты; переключатель «Показывать
   игнорируемые» в меню ActivitySmsList (pref `inbox_show_ignored`),
   в списке приглушены (alpha 0.45). Бейдж входящих считает только
   `getActiveModels()` (Ignored=0). Пункт контекстного меню «Игнорировать»
   (context_menu_sms_list.xml) на сообщении: переносит его в игнорируемые
   и добавляет текст тела как маркер игнора в ref_Sms_Parser_Patterns
   (UNIQUE ON CONFLICT REPLACE — дубликаты не плодятся).
8. Возврат результата калькулятора в AmountEditor реализован через
   `LocalBroadcastManager` (ACT_CALC_DONE), а не системный broadcast:
   CalculatorActivity отправляет локальный Intent, AmountEditor регистрирует
   CalcReciever, который после setAmount отписывается через тот же менеджер.
   Это исключает ограничения Android 14+ на доставку к RECEIVER_NOT_EXPORTED.
   Манифестный CalcReciever удалён; в x.16 адресации через setPackage было
   недостаточно, поэтому в x.17 доставка переведена внутрь процесса.
9. Встроенный список изменений («О программе») ведётся в
   `res/raw/changelog.xml` (английский) и `res/raw-ru/changelog.xml`
   (русский). При каждом новом релизе добавлять версию и пользовательские
   изменения в ОБА файла. Диалог после обновления использует те же ресурсы
   через `CurrentVersionChangeLogRecyclerView` и показывает только заголовок
   с `BuildConfig.VERSION_NAME` и его пункты. Отдельные `changelog_x.xml`
   удалены: вторую копию истории не заводить.
10. В параметрах подключения ФНС есть выключенная по умолчанию опция
    `PREF_FTS_IGNORE_INVALID_SSL`. Она ослабляет проверку цепочки
    сертификата и hostname только в `OkHttpClient` из `FtsRetrofitModule`;
    при выключенной опции используются системный `X509TrustManager` и
    стандартный `HostnameVerifier`. Настройка читается при каждой
    TLS-проверке и не требует перезапуска. Не распространять ослабление
    на другие сетевые клиенты.

Рабочая папка над проектом: `..` — там лежат патчи (`fingen-x-*.patch`),
APK и `fingen-x-plans.md` (план доработок, сверяйся с ним).

## Тулчейн (Windows, Git Bash)

Ветка `toolchain-upgrade`: Gradle 8.7, AGP 8.5.2, JDK 21,
compileSdk 36, build-tools 36.1.0. minSdk 21, targetSdk 34 и байткод Java 8
сохранены. `android.enableJetifier=false`: 18 старых AAR один раз преобразованы
автономным Jetifier и завендорены в `local-repo/`, у 15 локальных POM
support-зависимости заменены на AndroidX-координаты. Не перезаписывать эти
AAR/POM исходными upstream-версиями и не возвращать глобальную подстановку
зависимостей. Внешний `eu.davidea:flipview` заменён внутренним
`widgets/FlipView`; его XML-атрибуты и ресурсы анимации удалены из layout.
ButterKnife обновлён до 10.2.3, Dagger — до 2.60.1,
PermissionsDispatcher — до 4.9.2 (группа `com.github.permissions-dispatcher`).
На Pixel 8 Pro проверены установка поверх, главный экран, список транзакций,
сводка, долги, настройки и «О программе»; ошибок классов, ресурсов и SQLite
в журнале нет. Повторное сохранение транзакции в этой сборке по просьбе
пользователя не выполнялось.
В `<TOOLCHAIN>` (напр. `%USERPROFILE%\.android-app-building\toolchain\`):
- `jdk-21` — JDK для этой ветки; `jdk-8` нужен только старой ветке `private`.
- `sdk/platforms/android-36`, `sdk/build-tools/36.1.0`.
- `local.properties` в корне проекта содержит `sdk.dir` — не коммитить в апстрим.

dl.google.com недоступен, поэтому Maven-зеркала aliyun прописаны в корневом
`build.gradle`. Gradle wrapper скачивается с services.gradle.org; зеркало
tencent для дистрибутива Gradle отвечало HTTP 616 и не используется.
`gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar` и
`gradle-wrapper.properties` отслеживаются в Git и нужны для воспроизводимой
сборки после чистого клонирования — не добавлять их обратно в `.gitignore`.

**R8 и Retrofit.** Полный режим R8 выключен через
`android.enableR8.fullMode=false`: AGP 8.5 сокращал generic-сигнатуры методов
ФНС `Single<Response<Ticket>>` до `Single`, из-за чего Retrofit сначала ронял
`TicketApiModule` с `ClassCastException`, а после сохранения интерфейса —
`RxJava2CallAdapterFactory` при загрузке QR-чека. В `app/proguard-rules.pro`
дополнительно сохранены `com.yoshione.fingen.fts.api.**`, `Signature` и
`Exceptions`; не включать full mode без повторной проверки DEX и ФНС.
На Pixel 8 Pro после исправления проверено открытие новых расхода, дохода и
перевода без `FATAL EXCEPTION`; сохранение транзакций в автотесте не
выполнялось. При последующем сканировании чека оба запроса ФНС вернули
`200 OK`, ответ с позициями обработан без нового падения процесса.

**SQLite и страницы 16 KB.** `io.requery:sqlite-android:3.20.0` заменён на
`com.github.requery:sqlite-android:3.49.0` (JitPack уже подключён), minSdk 21
сохранён. В 64-битных `libsqlite3x.so` все LOAD-сегменты имеют выравнивание
`0x4000`; `zipalign -c -P 16 4` проходит. Это исправляет причину системного
RELRO/16 KB-предупреждения, но после обновления обязательно проверить запуск
существующей БД на телефоне. 32-битные ABI сохраняют выравнивание 4 KB — это
допустимо, требование 16 KB относится к arm64-v8a и x86_64.

**Запись транзакций и блокировки SQLite.** `TransactionsDAO.createModel()`
синхронизирован: сначала берётся блокировка DAO, затем открывается SQLite-транзакция.
Собственные транзакции в `TransactionsDAO.createModel()` и `BaseDAO.createItem()`
закрываются через `finally`, иначе исключение оставляет единственное соединение
занятым и приводит к ANR. Служебный курсор в `BaseDAO.init()` также закрывается
через `finally`. `DBHelper.updateFullNames()` обрабатывает nullable имя и
`SearchString`: у новой транзакции поисковая строка может быть NULL. Перегрузка
`updateFullNames(..., rowId)` обновляет только изменённую запись для
неиерархических сущностей; для категорий и других иерархий остаётся полный
проход, поскольку полные имена потомков тоже могут измениться. Старый метод
без `rowId` нужен импорту и обслуживанию БД. Это устранило причину
`CursorWindow: Window is full` при сохранении. WAL не включать: приложение
использует временные таблицы, которые не должны распределяться между разными
соединениями. На Pixel 8 Pro проверены создание расхода с первого нажатия и его
удаление через UI с восстановлением остатка; FATAL EXCEPTION, ANR, CursorWindow
и исключений SQLite нет.

Отдельная старая ошибка Evernote `android-job`: `JobProxy14/JobProxy19` может
логировать NPE `cancel() called with a null PendingIntent`. Она не связана с
CursorWindow или AndroidX; переход на WorkManager — отдельная задача.

## Сборка

```bash
cd fingen-x
export JAVA_HOME="<TOOLCHAIN>\\jdk-21"
./gradlew :app:assembleProdDebug --no-daemon
# APK: app/build/outputs/apk/prod/debug/app-prod-debug.apk
```

Проверка результата:
```bash
AAPT="<TOOLCHAIN>\\sdk\\build-tools\\36.1.0\\aapt.exe"
"$AAPT" dump badging app/build/outputs/apk/prod/debug/app-prod-debug.apk | grep -E "package|targetSdk"
"$AAPT" dump xmltree app/build/outputs/apk/prod/debug/app-prod-debug.apk AndroidManifest.xml | grep <что-проверяем>
```

Известные безобидные предупреждения R8: `Missing class:
com.andexert.library.RippleAnimationListener`, `...gcm.GcmTaskService`.

## Подпись и релизы

**Релиз выпускать ТОЛЬКО по явной команде пользователя после тестирования.**
Промежуточные сборки для проверки компиляции и тестов не являются релизом:
не повышать для них версию, не создавать теги и не объявлять о выпуске.

Релиз подписывается ключом `fingen-x.jks` в корне (в .gitignore, НЕ
публиковать!). Это копия debug-ключа машины разработчика — выбрано
осознанно: подпись совпадает с уже установленными сборками, обновления
ставятся поверх. Отпечаток для контроля:
SHA-256 `91:e5:32:33:12:95:1e:b0:ae:be:15:f6:7d:47:95:e5:ce:4e:6e:4b:11:57:58:d6:60:e1:d1:81:f3:dd:db:6e`.
**Бэкап ключа обязателен** (лежит рядом с проектом:
`../fingen-x-keystore-backup.jks`) — потеря ключа = конец обновлениям.

Механика: `keystore.properties` в корне (в .gitignore) включает
`signingConfigs.config` для release (см. начало `app/build.gradle`;
требуются ВСЕ ключи, пустые значения допустимы). `storeFile` резолвится
относительно модуля `app/` — поэтому `storeFile=../fingen-x.jks`.

Выпуск релиза:
1. Поднять `versionCode`/`versionName` в `app/build.gradle`
   (нумерация продолжает линейку XaBbl4: 2.6.4.2-x.11, x.12, ...).
2. `./gradlew :app:assembleProdRelease` →
   `app/build/outputs/apk/prod/release/app-prod-release.apk`.
3. Проверить: aapt (пакет/версия/targetSdk) и
   `apksigner verify --print-certs` (отпечаток == указанному выше).
4. Коммит, тег `v<versionName>` (напр. `v2.6.4.2-x.11`), перенос в
   WSL-клон, пользователь пушит ветку и тег.

## Критические инварианты — НЕ ЛОМАТЬ

**Зависимости и сеть.** Артефакты `colorpicker`, `support-preference`,
`support-spinner` завендорены в `local-repo/` (на публичных репо их нет или
они flaky). `RippleView` (com.andexert.library) завендорен исходником в
`app/src/main/java/com/andexert/library/` — jitpack-артефакт недоступен.

**compileSdk 36 в ветке `toolchain-upgrade`.** AGP 8.5.2 выдаёт warning,
что официально проверен до 34, но проверочная сборка успешна. Старое
ограничение aapt2/compileSdk 33 относится только к ветке `private` с AGP 4.0.1.

**targetSdk 34.** При правках соблюдать правила Android 12–14:
- компонент с intent-filter — всегда явный `android:exported`;
- любой `PendingIntent` — с `FLAG_IMMUTABLE`/`FLAG_MUTABLE`;
- `registerReceiver` для не-системных action — с `RECEIVER_EXPORTED`
  (FGApplication: action приходят извне, напр. fingennotify) или
  `RECEIVER_NOT_EXPORTED`; калькулятор использует LocalBroadcastManager;
- уведомления — канал (NotificationHelper) + runtime-запрос POST_NOTIFICATIONS;
- файлы на /sdcard — только через `FileUtils.ensureStorageAccess()`
  (MANAGE_EXTERNAL_STORAGE), проверки WRITE_EXTERNAL_STORAGE на R+ мертвы;
- точные будильники — есть USE_EXACT_ALARM (android-job им пользуется).

## Push-уведомления (как устроено)

`services/FingenNotificationListenerService` слушает пуши, извлекает текст
(EXTRA_BIG_TEXT → EXTRA_TEXT → EXTRA_TEXT_LINES → EXTRA_TITLE), отсекает
group-summary/ongoing, дедуп 10 с. Сопоставление с банком: отправитель,
у которого `phoneNo` == имя пакета приложения (напр. `ru.sberbankmobile`).
Текст уходит в `SMSReceiver.parseSMS()` — дальше общий конвейер шаблонов.

UI: выбор приложения — кнопка-сетка в `FragmentSenderEdit` (подставляет пакет
в поле номера); настройки — `prefs_general.xml`, экран `sms_screen`
(переключатель + доступ к уведомлениям), обработчик в `FragmentSettings`.
Для списка приложений нужен QUERY_ALL_PACKAGES (уже в манифесте).

## Установка на телефон (sideload, Android 15+)

SMS и Notification Listener — «ограниченные настройки» для sideload:
Настройки → Приложения → Fingen-X → ⋮ → «Разрешить ограниченные
настройки», затем выдать разрешения. Либо ставить через `adb install` —
тогда ограничения нет. Play Protect: «Подробнее → Всё равно установить».

## Стиль правок

- Комментарии в коде — по-русски, как в апстриме.
- Пакетные правки удобно делать python-скриптом с точными replace + assert
  count (примеры в истории чата), git diff → патч в `../fingen-x-*.patch`.
- Git ругается на LF→CRLF — игнорировать, в репо остаётся LF.

## Чек-лист при каждой доработке

Выполнять ПОСЛЕ того, как фича собрана и проверена:

1. **AGENTS.md** — обновить этот файл:
   - новая функция / изменение поведения → пункт в «Отличия этой сборки
     от апстрима» и/или отдельный раздел (как «Push-уведомления»);
   - новое разрешение в манифесте → упомянуть, зачем оно;
   - новое ограничение, грабля или приём сборки → в «Критические
     инварианты» или «Тулчейн»;
   - изменился способ установки/настройки на телефоне → раздел
     «Установка на телефон».
2. **`../fingen-x-plans.md`** — отметить выполненные пункты, внести новые.
3. **Патч** — `git add -A && git diff --cached > ../fingen-x-push-feature.patch`
   (патч должен содержать ВСЕ изменения, включая AGENTS.md).
4. **APK** — свежий артефакт скопировать в `../fingen-x-main.apk`
   (перезаписать), старые промежуточные APK не накапливать.
5. В ответе пользователю — ссылка на APK и список, что изменилось
   с точки зрения пользователя (не файлов).
