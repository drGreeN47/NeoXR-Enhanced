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

