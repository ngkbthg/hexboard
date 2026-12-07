<h1 align="center"><img src="docs/wordmark.svg" width="420" alt="Hexboard"></h1>

A hexagonal keyboard for Android with built-in **Vietnamese Telex** input
(fork of [kronberger-droid/hexboard](https://github.com/kronberger-droid/hexboard)).
Swipe a key for capitals and extras, drag sideways to delete, select or move
the cursor, and make the layout your own.

<p align="center">
  <img src="docs/screenshots/dark.png" width="45%" alt="Hexboard in the dark theme">
  <img src="docs/screenshots/light.png" width="45%" alt="Hexboard in the light theme">
</p>

## Features

- **Vietnamese Telex.** Pure-Kotlin Telex engine (`TelexEngine`) with free tone
  placement (*Kiểu mới*), `InputConnection` context-sync across backspaces and
  cursor moves, strict vowel-modifier `w` (leaves `w`, `web`, `win`, `window`
  untouched), double-key undo for English words, and a toggle in Settings.
- **Swipes.** Up for a capital, and diagonals on the punctuation keys for
  quotes, brackets and more.
- **Long press.** Hold a key for its alternate character, shown in the text
  while you hold. Swipe up after the long press, or swipe up and hold, for
  its capital.
- **Drags.** Drag left on a key to delete, right to bring it back. The left
  space moves the cursor, enter selects. Drags speed up with the finger,
  keep going at the screen edge, and go by words after a second flick.
  Hold delete to repeat.
- **Emoji.** A panel with recents and skin tones.
- **Make it yours.** Light, dark or custom colors, keyboard size, and keymaps:
  presets, a visual editor, or plain text for any long press and swipe.
- **Private.** No network access, nothing typed is stored, and password fields
  get no previews, recall, or Telex transforms.

## Vietnamese Telex

- **Modifiers:** `aa → â`, `aw → ă`, `ee → ê`, `oo → ô`, `ow → ơ`, `uw → ư`,
  `uo + w → ươ`, and `dd → đ`. `w` acts strictly as a modifier when an eligible
  `a`, `o`, or `u` is present in the syllable (`w`, `tw`, `web`, `win`, `word`
  stay literal).
- **Tones (free placement):** `s` (sắc), `f` (huyền), `r` (hỏi), `x` (ngã),
  `j` (nặng), `z` (remove tone). Tones automatically follow modern orthography
  and re-anchor when `w` or a coda is typed later (e.g., `nuocsw → nước`).
- **Undo & English safety:** Repeating a modifier or tone key reverts it
  (`aaa → aa`, `ass → as`, `off → of`, `uoww → uow`), and non-Vietnamese
  syllables/URLs/emails auto-restore to raw ASCII.
- **Toggle ON / OFF:** Open **Hexboard (debug)** and switch **Vietnamese Telex**
  on the main settings screen (enabled by default; automatically bypassed in
  password and email fields).

## Install

Download the APK from the [latest release](https://github.com/ngkbthg/hexboard/releases/latest),
open it, then enable Hexboard from the app or the system's keyboard settings.
Debug APKs install side-by-side as **Hexboard (debug)**.

## Building

With Nix, the flake's devShell provides everything:

```sh
nix develop
gradle testDebugUnitTest assembleDebug
```

Without Nix, install these and the same commands (or `gradle test assembleDebug`
for all unit and mocked `InputConnection` integration tests) work:

- JDK 17 or newer
- Gradle 9 (there is no wrapper)
- The Android SDK with platform 36 and build-tools 36.1.0, with
  `ANDROID_HOME` pointing at it

The debug APK lands in `app/build/outputs/apk/debug/` and installs as
"Hexboard (debug)", beside a release.

## Credits & Inspirations

- [kronberger-droid/hexboard](https://github.com/kronberger-droid/hexboard),
  the upstream Hexboard project.
- [Typewise](https://www.typewise.app/), whose honeycomb layout this
  started from.
