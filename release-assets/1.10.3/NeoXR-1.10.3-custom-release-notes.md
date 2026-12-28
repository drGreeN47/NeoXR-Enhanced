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

APK build, **105 unit tests**, and Android lint pass (0 lint errors; existing warnings remain). No physical phone, lock-screen, XR, DeX or live SMB testing was performed for this release. Please test the new background and battery-only modes on your device.

Complete corresponding source, README and SHA-256 checksums accompany the APK. Based on [NeoXR 1.6](https://github.com/NeoXR-app/NeoXR/commit/00e7cf544de3bf4b55104ba91edc2d4dbdd416f5), distributed under [GPL-3.0](https://github.com/drGreeN47/NeoXR-Enhanced/blob/main/LICENSE).


Compatibility fixes: guard the alarm speaker preference on Android 8 / 8.1 and explicitly preserve only granted read/write storage permissions for downloads.
