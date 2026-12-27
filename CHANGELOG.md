## 1.10.0-custom (versionCode 32)

### Low-battery alarm
- Settings → Battery: enable or disable alerts, choose a threshold from 1–100% (default 10%), and select Notification only, Vibration, Alarm sound, or Alarm + vibration (default).
- Choose an Android alarm tone and a duration from 5–120 seconds (default 60 seconds). Test the selected signal for five seconds and stop it from the settings page or notification.
- Monitoring runs while the player is open or an external presentation display remains connected, including after leaving the player. A foreground notification shows that monitoring is active.
- Charging suppresses the warning. During one monitoring session it triggers once, then rearms after charging or recovery more than three percentage points above the threshold.
- Uses the system alarm volume and requests the phone speaker where available. Android routing, Do Not Disturb, notification permissions, and battery restrictions can affect delivery. Test with your glasses connected.
- This warning does not turn off DeX, disconnect the glasses, or cut USB power.

### Also included since 1.9.8
- Explicit Gyro On/Off button on the phone remote and in the 3D menu. Double tap now recenters the image without toggling the gyroscope.
- A proper gear button for 3D settings.
- Download SMB videos through the file context menu, with a system Save As dialog, progress, cancellation, and a foreground download notification. The source file stays unchanged; interrupted downloads do not resume automatically.

### Validation and compatibility
- Debug APK build and 105 unit tests pass. No physical phone, XR-display, or live SMB testing was performed for this release.
- Package: `com.neoxr.player.custom`. Installs alongside upstream NeoXR and updates earlier compatible custom builds.
- Based on [NeoXR 1.6](https://github.com/NeoXR-app/NeoXR/commit/00e7cf544de3bf4b55104ba91edc2d4dbdd416f5), distributed under [GPL-3.0](LICENSE). Complete corresponding source is provided.

---

# NeoXR 1.9.8-custom • 4 декабря 2026

База разработки — [NeoXR 1.6, коммит 00e7cf5](https://github.com/NeoXR-app/NeoXR/commit/00e7cf544de3bf4b55104ba91edc2d4dbdd416f5). Здесь собраны итоговые отличия сборки с versionCode 30 от этой версии.

## Установка

NeoXR Custom устанавливается рядом с официальным приложением. Настройки и список сайтов оригинала автоматически не переносятся.

## Очки и телефон

- При подключении очков главный экран, папки и списки видео остаются на телефоне. Видео выводится в очки. После закрытия плеера телефон возвращается к списку файлов.
- Когда основная панель скрыта, под показаниями гироскопа остаются три кнопки — назад на 10 секунд, пауза или воспроизведение и вперёд на 10 секунд. Они видны только на телефоне в режиме отдельного XR-дисплея.
- Заряд батареи отображается в правом верхнем углу с учётом выреза экрана. В портретной ориентации кнопка закрытия и подсказки жестов расположены ниже.

## Медиатека и сеть

- Избранные папки и видео собраны в отдельных разделах. Звёздочка рядом с путём в плеере позволяет добавить или убрать текущее видео. Сам файл сохраняется.
- История учитывает фактическое воспроизведение. Можно удалить отдельную запись или очистить историю за час, сутки, неделю либо всё время.
- В браузере файлов появились сортировка, плитки и список с регулируемым размером превью. Для локальных и SMB-файлов приложение извлекает кадр, если устройство поддерживает формат.
- Добавлены поиск SMB-серверов в локальной сети и редактирование отображаемых имён сетевых ярлыков.

## Воспроизведение

- Для каждого незавершённого видео сохраняется позиция. При открытии плеер показывает время и предлагает начать сначала или продолжить. До выбора звук и видео не запускаются. Просмотренные до конца ролики открываются с начала.
- Кнопки предыдущего и следующего файла расположены рядом с перемоткой. Под шкалой времени видны путь и имя файла. На шкале отмечена загруженная часть видео.
- Настройки просмотра можно запоминать отдельно для каждого файла. Общий сброс параметров файлов сохраняет избранное, историю и позиции просмотра.
- Исправлен вылет при открытии видео из-за обращения к кнопке перемотки до её инициализации.

## Стерео, звук и субтитры

- В меню 3D добавлена экспериментальная обработка стереопары. По умолчанию она отключена. Для SBS и OU можно выбрать Half или Full, изменить конвергенцию от −2 до +2% ширины изображения одного глаза и глубину от 50 до 150%.
- В Audio output можно оставить автоматический выбор Android или указать предпочтительный выход — динамик телефона, Bluetooth либо HDMI / XR. Доступность зависит от подключённых устройств.
- Размер субтитров регулируется от 16 до 120 sp, по умолчанию 40 sp. Вертикальная позиция меняется от −20 до 100%. Положительные значения поднимают текст.

## Оформление и справка

- Добавлены 20 цветовых схем со светлым и тёмным режимами. Цвет и режим сохраняются независимо. Можно менять насыщенность и скругление углов.
- В приложение встроено краткое руководство по управлению, сетевым папкам и работе с очками.

## Что убрали за время разработки

В 1.9.6 удалили ручную настройку глубины буфера из промежуточных сборок. В 1.9.8 плеер использует стандартную буферизацию. Индикатор загрузки остался.

