## NeoXR Enhanced 1.10.5-custom

Supersedes 1.10.4 with corrected Back navigation: feed lists and web browser return to Home while the mini player stays active. Back on Home backgrounds NeoXR instead of expanding the hidden full-screen player.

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
Install **NeoXR-1.10.5-custom.apk**, versionCode 37, package `com.neoxr.player.custom`. Signed compatibly with earlier custom builds.

Build, **105 unit tests**, and Android lint pass (0 lint errors; warnings remain). Device-specific EGL and Activity lifecycle behavior still require hardware testing.

Complete corresponding source, README and SHA-256 checksums are attached. Based on [NeoXR 1.6](https://github.com/NeoXR-app/NeoXR/commit/00e7cf544de3bf4b55104ba91edc2d4dbdd416f5), [GPL-3.0](https://github.com/drGreeN47/NeoXR-Enhanced/blob/main/LICENSE).

