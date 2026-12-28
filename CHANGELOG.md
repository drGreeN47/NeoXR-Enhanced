## NeoXR Enhanced 1.10.6-custom

### Compact playback controls
- Global settings gear at the **upper left**, battery at the upper right.
- One aligned transport row: **3D → Previous → −10 s → Play/Pause → +10 s → Next → Favorites**.
- A full-width timeline immediately underneath, with time labels at the ends.
- A compact footer for the scrolling path, CC, PIC and quality; the empty bottom area is removed.
- Matching outer dimensions for the side buttons and W/H/Z stepper groups, with aligned column tops and compact sizing on short landscape screens.

### Local video context menus
Long-press a local file in the browser, **Favorites videos** or **History** for **Rename, Move, Copy, Share, Favorites, File information and Delete**.

File information refreshes the available name, MB/GB size, path and dates from Android's provider. Local `content://` and `file://` items are recognized even when opened outside the built-in browser.

Copy uses the readable source and a system-selected destination folder. Mutations require writable document access; Android may ask you to select the exact source. Known paths, names and known sizes are checked. URI-specific grant mappings keep same-named files separate.

Delete requires confirmation. Copy does not overwrite existing names. Move checks the complete copy and unchanged source before deleting the original. Providers can refuse unsupported/read-only operations, and unavailable metadata is marked accordingly.

### Download and validation
**NeoXR-1.10.6-custom.apk**, versionCode 38, package `com.neoxr.player.custom`, signed compatibly with earlier custom builds.

Build, **110 unit tests**, and Android lint pass (0 lint errors; warnings remain). New tests cover source classification and exact-file selection. **No physical phone / XR layout or file-operation tests were performed.**

All earlier features, including the experimental mini player, remain included. Complete corresponding source, README and SHA-256 checksums are attached. Based on [NeoXR 1.6](https://github.com/NeoXR-app/NeoXR/commit/00e7cf544de3bf4b55104ba91edc2d4dbdd416f5), [GPL-3.0](https://github.com/drGreeN47/NeoXR-Enhanced/blob/main/LICENSE).


---

NeoXR 1.10.5-custom · versionCode 37

Fix Back navigation while the mini player is active: feed lists and web browser return to Home, and Back on Home backgrounds the app rather than re-opening the full player. Includes settings on all app pages and the experimental mini player from 1.10.4.

Validation: APK build, 105 unit tests and Android lint (0 errors). No physical-device testing performed.

---

## NeoXR Enhanced 1.10.4-custom

### Settings from every app page
- Top-right settings access in the player, file browser/dialogs, feed lists and web browser.
- Closing settings returns to the page that opened them. Playback is retained while settings are open.
- The regular global 3D override updates the active renderer while adjusting its value.
- The player battery label and settings gear have separate space.

### Experimental mini player
Enable **Settings → Mini player when going back** (off by default). Back from a playing video, or the new Minimize button, opens a draggable mini window over NeoXR's browsing pages, including Home.

The window has Play/Pause, Expand and **X to close the video completely**. Tap the picture/title to return to full playback at the same position. Selecting another video replaces the current stream.

On the phone, playback uses a small single-eye rendering surface. With a separate XR display, full-size video stays in the glasses and a single-eye preview appears on the phone. The XR preview is capped at approximately 15 fps; source resolution and primary output dimensions are unchanged. It uses the same decoder and GL thread, without CPU frame copies.

**XR preview is experimental.** Secondary-surface support and performance vary by graphics driver; an unavailable preview leaves the glasses playback running. No physical phone/XR or mini-window interaction testing was performed.

The mini window stays inside NeoXR. Playback outside the app follows the separate **Background playback** setting; no system-overlay permission is requested.

### Download and validation
Install **NeoXR-1.10.4-custom.apk**, versionCode 36, package `com.neoxr.player.custom`. Signed compatibly with earlier custom builds.

Build, **105 unit tests**, and Android lint pass (0 lint errors; warnings remain). Device-specific EGL and Activity lifecycle behavior still require hardware testing.

Complete corresponding source, README and SHA-256 checksums are attached. Based on [NeoXR 1.6](https://github.com/NeoXR-app/NeoXR/commit/00e7cf544de3bf4b55104ba91edc2d4dbdd416f5), [GPL-3.0](https://github.com/drGreeN47/NeoXR-Enhanced/blob/main/LICENSE).


---

## NeoXR Enhanced 1.10.3-custom

### New main settings
- **Use fixed 3D value for all 3D videos:** a global -30…+30 value for the original 3D eye-shift control. Applies to SBS / OU, including previously saved videos. Disabled by default. Per-file values are preserved and restored when the override is off. Experimental Convergence and Depth are unchanged.
- **Battery-only phone screen:** after the normal four-second control timeout, a separate XR display's phone remote becomes black with only a white battery icon and charge percentage. Tap to reopen controls. Disabled by default. This is a black screen, not an Android screen lock.
- **Background playback:** retain playback when minimizing NeoXR or locking the phone, with an Android media notification and lock-screen/headset controls. Disabled by default. Play/Pause, ±10 seconds and Stop are available; tapping the notification returns to the player. Closing the file, Stop, disabling the setting or removing NeoXR from recents ends playback.

Phone-only background playback continues as **audio**. Video in XR glasses can continue while Android keeps the external display available; screen-lock / DeX behavior and power restrictions vary by device. This feature does not bypass the lock screen or guarantee external video on every phone. Battery warnings and playback-position checkpoints remain active.

### Also included since 1.10.0
- Automatic readable file sizes (MB / GB) in File information and size-sorted lists.
- **Invert vertical touch movement** for VR look-around swipes, saved globally.

### Download and validation
Install **NeoXR-1.10.3-custom.apk** (package `com.neoxr.player.custom`, versionCode 35). Updates compatible custom versions and installs alongside upstream NeoXR.

APK build and **105 unit tests pass**. No physical phone, lock-screen, XR, DeX or live SMB testing was performed for this release. Please test the new background and battery-only modes on your device.

Complete corresponding source, README and SHA-256 checksums accompany the APK. Based on [NeoXR 1.6](https://github.com/NeoXR-app/NeoXR/commit/00e7cf544de3bf4b55104ba91edc2d4dbdd416f5), distributed under [GPL-3.0](https://github.com/drGreeN47/NeoXR-Enhanced/blob/main/LICENSE).


---

## 1.10.2-custom (versionCode 34)

Settings > Invert vertical touch movement reverses vertical VR look-around swipes on the phone and XR remote. Off by default, saved globally. Gyro, horizontal movement and recentering are unchanged.

Build and 105 unit tests pass; no physical-device testing performed.

---

## 1.10.1-custom (versionCode 33)

File information and browser size details now automatically display readable decimal units such as 842 MB or 1.5 GB, with at most one decimal place. Unknown sizes are marked unavailable. Playback and battery-alarm behavior is unchanged.

Build and 105 unit tests pass; no physical-device testing performed.

---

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

