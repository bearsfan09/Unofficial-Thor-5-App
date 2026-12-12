# Unofficial Thor 5 App - compatible with ATN

<img src="icon.png" width="120" alt="App icon">

An independent, free Android app for ATN Thor 5 thermal scopes. No ATN account or login needed. Contains no ATN code, logos or artwork. Not affiliated with or endorsed by ATN. Use at your own risk: it can delete files from the scope's SD card when you ask it to.

**Can't log in to ATN Connect 5?** If the official app says "Something isn't right" at sign-in, or won't sign in with your ATN ID or Google, this app still gets your videos and photos off the scope. It talks straight to the scope over its own Wi-Fi and never touches ATN's servers.

- Lists the recordings on the scope over its Wi-Fi, with thumbnails
- Downloads selected or all files, resumes partial downloads
- Convert tab: rewrap (no re-encode) or re-encode to H.264/HEVC with fps and bitrate choices; shows source and target specs
- Optional delete from the scope's SD card after a file is safely saved, or delete selected files (with a confirmation)
- Live stream button on the Controls tab: watch what the scope sees, full screen in landscape, with a shortcut to Smart View so it can be mirrored to a TV
- "Scope controls" tab shows the scope's own settings page (http://192.168.42.1)
- Settings: originals and converted folders (default Movies/Thor5 Originals and Movies/Thor5), 30 themes, 20 app icons

## Screenshots

| Scope | Convert | Convert options | Controls |
|:---:|:---:|:---:|:---:|
| <img src="screenshots/1-scope.jpg" width="190" alt="Scope tab listing recordings on the scope"> | <img src="screenshots/2-convert.jpg" width="190" alt="Convert tab listing videos on the phone"> | <img src="screenshots/3-convert-options.jpg" width="190" alt="Convert options with format, frame rate and bitrate"> | <img src="screenshots/4-controls.jpg" width="190" alt="The scope's own control page inside the app"> |
| **Themes** | **Settings** | **Woodland theme** | **Not connected** |
| <img src="screenshots/5-themes.jpg" width="190" alt="Theme picker with 30 looks"> | <img src="screenshots/6-settings.jpg" width="190" alt="Folder and auto delete settings"> | <img src="screenshots/7-convert-woodland.jpg" width="190" alt="Convert tab in the Woodland theme"> | <img src="screenshots/8-not-connected.jpg" width="190" alt="Scope tab before joining the scope's Wi-Fi"> |

## Use
1. On the scope: Wireless > Wifi Mode = AP.
2. Join the scope's Wi-Fi on the phone (password atnsmarthd). Choose to stay connected without internet.
3. Open the app. It pins itself to the Wi-Fi so it works even with mobile data on.

## How it talks to the scope
It uses the scope's own plain, unencrypted Wi-Fi commands. They are written up in [PROTOCOL.md](PROTOCOL.md) so anyone can build on them.

## Build
Needs a JDK and the Android SDK (platform 35, build-tools 35.0.0). Run `./build.sh`. No Gradle.

## Install
Download the APK from `release/` (or the Releases page), open it on your phone and allow installing from that source.

## Compatibility
- Tested on one scope: Thor 5 XD LRF 4-40x, firmware 5.3.11.1193 (the factory firmware, never updated), with a Samsung phone.
- Confirmed working on that scope: listing, downloading, rewrap convert, the Controls page, live stream video, and mirroring the live stream to a TV with Samsung Smart View while the phone stays on the scope's Wi-Fi. Live stream sound, re-encoding and delete from scope are not confirmed yet.
- May not work with every firmware. Newer or older firmware could change the Wi-Fi commands, and that has not been tested.
- Needs Android 10 or newer.
- Should work on other Thor 5 models, and probably other ATN 5-series scopes that use Connect 5, but that is untested. If you try it on another model or firmware, please open an issue saying what worked and what didn't.

## Why this exists
The official app's sign-in stopped working for the author in late 2026, which locked them out of their own recordings. They reported it through the Play Store and the chat on ATN's website in early December 2026 and had no response as of December 11. This app was vibe coded with Claude to get the recordings back.

## License
MIT, see [LICENSE](LICENSE).
