## NeoXR Enhanced 1.12.0

This release combines the player redesign from 1.11 with a new home screen and settings navigation.

- Resume unfinished videos from Continue watching. Favorite videos and history use the same 16:9 thumbnails.
- Collapse and reorder home sections under Settings → Home screen. Empty sections can be hidden. Network stays available for adding a first source.
- Cache local and SMB thumbnails on the device, with a 64 MB disk limit and a manual clear option.
- Search settings by category or keyword. During playback, open the gear and select Audio tracks & subtitles for the current video.
- Adjust width, height and zoom separately. The player groups 2D, SBS and OU in a separate panel and uses compact controls in landscape.
- The browser scale slider is now above the file list. A blank bottom strip protects against accidental taps while revealing Android navigation.

### Installation and testing

Download **NeoXR-1.12.0-custom.apk** for Android 8.0+ (arm64). This debug-signed custom build uses the same signing certificate as the previous Enhanced release. Package `com.neoxr.player.custom`, version code 41.

113 unit tests passed. Android lint reported 0 errors and 151 warnings. Device-specific XR, SMB and navigation behavior was not independently tested on hardware.

Based on [NeoXR](https://github.com/NeoXR-app/NeoXR). Distributed under [GPL-3.0](LICENSE). The corresponding source archive and SHA-256 checksums are attached.
