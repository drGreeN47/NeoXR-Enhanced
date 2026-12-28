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

