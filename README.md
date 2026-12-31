<img src="fastlane/metadata/android/en-US/images/icon.png" alt="" width="64" height="64">

# VibeVoiceBoard

VibeVoiceBoard (the app: VibeVoice Keyboard) is an Android keyboard with built-in cloud dictation. It is a
**modified version of [HeliBoard](https://github.com/HeliBorg/HeliBoard)**, which is based on
[OpenBoard](https://github.com/openboard-team/openboard) and the AOSP keyboard, licensed under
GPL-3.0. Thank you to the HeliBoard, OpenBoard and AOSP authors. This fork is maintained separately and
is not the upstream project, so please do not report its problems there.

* **Typing runs on your device.**
* **Dictation needs an internet connection.** While you dictate, your audio is streamed to the
  `vibevoice.net` server and transcribed there. See the [privacy policy](https://vibevoice.net/privacy).
* **Free to try:** the first 10 minutes of dictation need no account. After that, a free account gives
  you 30 minutes per month. Paid plans add more.
* **The server is not open source.** This repository contains the keyboard app only.

Get it on [Google Play](https://play.google.com/store/apps/details?id=org.vibevoice.board), or read more at
[vibevoice.net/keyboard](https://vibevoice.net/keyboard).

## Table of Contents

- [Features](#features)
- [Voice input](#voice-input)
- [Building from source](#building-from-source)
- [Reporting problems](#reporting-problems)
- [Contributing](#contributing)
- [Links](#links)
- [License](#license)
- [Credits](#credits)

# Features
<ul>
  <li>Cloud speech-to-text via VibeVoice, reachable from the toolbar mic key or by long-pressing space</li>
  <li>Add dictionaries for suggestions and spell check</li>
  <ul>
    <li>build your own, or get them  <a href="https://codeberg.org/Helium314/aosp-dictionaries#dictionaries">here</a> (quality may vary)</li>
    <li>additional dictionaries for emojis or scientific symbols can be used to provide suggestions (similar to "emoji search")</li>
    <li>note that for Korean layouts, suggestions only work using <a href="https://github.com/openboard-team/openboard/commit/83fca9533c03b9fecc009fc632577226bbd6301f">this dictionary</a>, the tools in the dictionary repository are not able to create working dictionaries</li>
  </ul>
  <li>Customize keyboard themes (style, colors and background image)</li>
  <li>Emoji search (inline and separate, requires <a href="https://codeberg.org/Helium314/aosp-dictionaries">emoji dictionary</a>)</li>
  <ul>
    <li>can follow the system's day/night setting on Android 10+ (and on some versions of Android 9)</li>
    <li>can follow dynamic colors for Android 12+</li>
  </ul>
  <li>Customize keyboard <a href="layouts.md">layouts</a> (only available when disabling <i>use system languages</i>)</li>
  <li>Customize special layouts, like symbols, number,  or functional key layout</li>
  <li>Multilingual typing</li>
  <li>Clipboard history</li>
  <li>One-handed mode</li>
  <li>Split keyboard</li>
  <li>Number pad</li>
  <li>Backup and restore your settings and learned word / history data</li>
</ul>

# Voice input

The setup wizard fetches the free trial minutes, once per installation, so dictation works before you
have an account. To continue afterwards, open the keyboard settings, go to _VibeVoice typing_ and link
your account: the app shows a code that you enter in your browser.

* Start by tapping the VibeVoice logo in the toolbar, or by long-pressing the space bar.
* Tap the VibeVoice logo again, or tap the space bar, to stop.

# Building from source

You need JDK 17 or newer (CI uses 17; 21 works) and the Android SDK with platform 37 and NDK
28.0.13004108. The easiest way to get the SDK is [Android Studio](https://developer.android.com/studio).

```bash
git clone https://github.com/VibeVoice/VibeVoiceBoard.git
cd VibeVoiceBoard
git checkout feature/vibevoice-integration
export ANDROID_HOME=/path/to/android-sdk   # or set sdk.dir in local.properties
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`. It installs as `org.vibevoice.board.debug`, next to
the Play version. A build from source talks to the same `vibevoice.net` server.

# Reporting problems

Issues are disabled on this repository. Use the reporter inside the app: keyboard settings →
_VibeVoice typing_ → _Report a Bug_. It sends your description together with the app's diagnostic log to
`vibevoice.net`. The button works once you have trial minutes or a linked account.

# Contributing

Translations for everything inherited from HeliBoard are maintained upstream and arrive here through
merges; please do not edit those `values-*/strings.xml` files. English strings specific to this fork go in
`app/src/main/res/values/strings.xml`, their translations in `values-<locale>/strings_vibevoice.xml`.

[CONTRIBUTING.md](CONTRIBUTING.md) is inherited from HeliBoard. It is useful for finding your way around
the code, but what it says about pull requests, issues and network permissions refers to HeliBoard, not
to this fork.

# Links
* Info
  * [Layout documentation](layouts.md) (technical info regarding layout customization)
  * [VibeVoice integration guide](docs/vibevoice_integration_guide.md) (the transcription wire protocol)
  * [For creating custom dictionaries](https://codeberg.org/Helium314/aosp-dictionaries#wordlist-information) (see also top of the linked readme)
* Other
  * [Dictionaries](https://codeberg.org/Helium314/aosp-dictionaries)

# License

VibeVoiceBoard, as a fork of HeliBoard and OpenBoard, is licensed under GNU General Public License v3.0.

 > Permissions of this strong copyleft license are conditioned on making available complete source code of licensed works and modifications, which include larger works using a licensed work, under the same license. Copyright and license notices must be preserved. Contributors provide an express grant of patent rights.

See repo's [LICENSE](/LICENSE) file.

Since the app is based on Apache 2.0 licensed AOSP Keyboard, an [Apache 2.0](LICENSE-Apache-2.0) license file is provided.
HeliBoard's original icon (in `art/launcher_icon/`) is licensed under [Creative Commons BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). A [license file](LICENSE-CC-BY-SA-4.0) is also included.

# Credits
- HeliBoard and its contributors, the direct upstream of this fork
- HeliBoard icon by [Fabian OvrWrt](https://github.com/FabianOvrWrt) with contributions from The Eclectic Dyslexic
- [OpenBoard](https://github.com/openboard-team/openboard)
- [AOSP Keyboard](https://android.googlesource.com/platform/packages/inputmethods/LatinIME/)
- [LineageOS](https://review.lineageos.org/admin/repos/LineageOS/android_packages_inputmethods_LatinIME)
- [Simple Keyboard](https://github.com/rkkr/simple-keyboard)
- [Indic Keyboard](https://gitlab.com/indicproject/indic-keyboard)
- [FlorisBoard](https://github.com/florisboard/florisboard/)
