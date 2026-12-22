<p align="center">
  <img src="docs/logo.svg" width="96" alt="">
</p>

<h1 align="center">Giradischi</h1>

<p align="center">
  A Home screen widget for Android that shows and controls whatever is playing,<br>
  from any app: music, podcasts, videos.
</p>

<p align="center">
  <a href="https://github.com/francescoborri/giradischi/releases/latest"><b>Download the APK</b></a> ·
  <a href="README.it.md">Italiano</a>
</p>

---

<p align="center">
  <img src="docs/screenshots/app.png" width="300" alt="The app, with a preview of the widget">
  &nbsp;&nbsp;
  <img src="docs/screenshots/style-cover.png" width="420" alt="The Cover style of the widget">
</p>

## Features

- **Works with any media app** that shows media controls in its notification: YouTube Music, YouTube, podcast and radio apps, video players…
- **The cover becomes the background**, with an effect of your choice, so the widget changes colour with every song.
- **Six widget styles and five background styles**, plus a Normal, Poster or Serif font in three sizes, with titles on up to two lines, previewed live in the app.
- **A look for each app**: save styles, background and text as themes and choose which theme each app uses; the others keep the Default one.
- **Shows where the sound goes**: phone speaker, headphones, Bluetooth, casting.
- **"Resume on…"** when nothing is playing: one tap starts the last app again.
- **You choose which apps it shows**, so voice messages and videos in chats don't take over the widget.
- **Light, private and free**: no internet, no ads, no tracking, about 150 KB.
- English and Italian.

## Styles

| | |
|:-:|:-:|
| <img src="docs/screenshots/style-big-play.png" width="400"><br>Big play | <img src="docs/screenshots/style-minimal.png" width="400"><br>Minimal |
| <img src="docs/screenshots/style-cover.png" width="400"><br>Cover | <img src="docs/screenshots/style-disc.png" width="400"><br>Disc |
| <img src="docs/screenshots/style-line.png" width="400"><br>Line | <img src="docs/screenshots/style-buttons-right.png" width="400"><br>Buttons right |

## Backgrounds

| | |
|:-:|:-:|
| <img src="docs/screenshots/bg-film.png" width="400"><br>Film | <img src="docs/screenshots/bg-blurred.png" width="400"><br>Blurred |
| <img src="docs/screenshots/bg-side-fade.png" width="400"><br>Side fade | <img src="docs/screenshots/bg-solid.png" width="400"><br>Solid colour |
| <img src="docs/screenshots/bg-system.png" width="400"><br>System (follows your wallpaper colours) | |

## Themes

A theme is a style, a background and a font. Make as many as you like and pick one for each app: the widget changes look with the app that plays.

<p align="center">
  <img src="docs/screenshots/themes.png" width="380" alt="Choosing the theme for an app">
</p>

## Install

Giradischi needs **Android 13 or later**.

1. Download `giradischi-vX.Y.Z.apk` from the [latest release](https://github.com/francescoborri/giradischi/releases/latest) on your phone.
2. Open it. Android asks to allow installing apps from your browser or file manager: allow it for this install.
3. Open Giradischi and tap **Allow access** (see [Privacy](#privacy) for why).
4. Add the widget: touch and hold the Home screen → **Widgets** → **Giradischi**.

### If Play Protect blocks the install

On some phones Google Play Protect stops the install with "App blocked to protect your device". It does this for apps installed from a browser, chat or file manager that ask for notification access, which Giradischi needs to see what is playing (see [Privacy](#privacy)). You can install it in one of two ways:

- **Pause Play Protect for the install:** in the Play Store, tap your profile picture → **Play Protect** → ⚙ → turn off **Scan apps with Play Protect**. Install Giradischi, then **turn the scan back on right away**.
- **Install from a computer with [adb](https://developer.android.com/tools/adb):** turn on **USB debugging** in the phone's Developer options, connect it with a cable and run `adb install giradischi-vX.Y.Z.apk`. Turn USB debugging off afterwards.

### Updates

Giradischi doesn't use the internet, so it can't check for updates by itself. To be told about new versions, add this repository to [Obtainium](https://github.com/ImranR98/Obtainium), which follows GitHub releases and installs updates for you. Otherwise, watch the repository's releases on GitHub.

Each release also comes with a `.sha256` file, to check that the APK you downloaded is the published one.

## Privacy

Giradischi has **no internet permission**: it cannot send anything anywhere.

It asks for one thing, **notification access**. Android grants the list of media sessions (what is playing, and the play/pause buttons) only to apps with this access. Giradischi uses it for that alone: it doesn't read, keep or show your notifications. You can turn the access off at any time in the system settings.

It keeps on the phone only your settings and the title and cover of the last thing you played, for the "Resume on…" row.

## Build from source

You need JDK 21 or later and the Android SDK (platform 37).

```bash
git clone https://github.com/francescoborri/giradischi.git
cd giradischi
./gradlew assembleDebug
```

The APK is in `app/build/outputs/apk/debug/`. Debug builds are a separate app, **Giradischi Dev** (`io.github.francescoborri.giradischi.dev`), so they install next to the published one; with a phone connected, `./gradlew installDebug` builds and installs it. It also has a **Tools** screen (the wrench at the top left) with the live state of sessions and widgets, test states for the widget and a screenshot mode; none of it is in the release build.

Release builds are signed with a key read from the environment variables `GIRADISCHI_KEYSTORE`, `GIRADISCHI_KEYSTORE_PASSWORD`, `GIRADISCHI_KEY_ALIAS` and `GIRADISCHI_KEY_PASSWORD` (or Gradle properties with the same names); without them, `assembleRelease` signs with the debug key. Pushing a tag like `v1.2.3` builds, signs and publishes a release through GitHub Actions.

## Contributing

Bug reports and ideas are welcome in the [issues](https://github.com/francescoborri/giradischi/issues). For a bug, say which phone, Android version and media app you were using.

## License

Giradischi is free software, released under the [GNU General Public License v3.0](LICENSE).
