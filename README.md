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

- **Vietnamese Telex.** Pure-Kotlin Telex input with *Kiểu mới* tones, strict `w`, and cursor context-sync.
- **PC editing & clipboard.** Optional hold shortcuts and an in-memory clipboard panel for quick pasting.
- **Swipes.** Up for a capital, and diagonals on split keys for quotes, brackets, and extras.
- **Long press.** Hold a key for its alternate character (or hold then swipe up for its capital).
- **Drags.** Drag left to delete, right to recall; left space moves the cursor, enter selects.
- **Emoji.** A panel with recently used emoji and skin tones.
- **Custom layouts.** Light, dark, or custom colors, size slider, QWERTY preset, and keymap editor.
- **Private.** No network access, nothing typed saved to disk, and sensitive/password fields bypassed.

## Vietnamese Telex

- **Modifiers:** `aa → â`, `aw → ă`, `ee → ê`, `oo → ô`, `ow → ơ`, `uw → ư`,
  open `uo + w → uơ` (`huơ`, `thuở`) promoting to `ươ` when a coda or glide
  follows (`nước`, `tươi`), `qu + ow → quơ`, and `dd → đ`. `w` modifies only an
  eligible `a`, `o`, or `u` (`w`, `tw`, `web`, `win`, `window` stay literal).
- **Tones (*Kiểu mới*):** `s` (sắc), `f` (huyền), `r` (hỏi), `x` (ngã), `j` (nặng),
  `z` (remove tone). Tones can be typed anywhere in the syllable and re-anchor
  when `w` or a coda follows (`nuocsw → nước`).
- **Context-sync:** Backspacing over whitespace or moving the cursor back to the
  end of a word re-hydrates the prefix so further modifiers/tones apply cleanly.
- **English words & undo:** Repeating a modifier or tone key reverts it and pauses
  Telex for that word (`aaa → aa`, `uoww → uow`). Because the second press of a
  tone key removes the tone (`of → ò`, `off → of`; `as → á`, `ass → as`), type
  the doubled letter **three times** when an English word ends in it
  (`offf → off`, `asss → ass`), or switch **Vietnamese Telex** off in Settings
  for long English sessions. Following Unikey-style free-position `dd`, words
  starting with `d` also trigger `đ` when another `d` follows (`did → đi`,
  `dad → đa`); press `d` one more time to revert (`didd → did`, `dadd → dad`).
  Non-Vietnamese syllables (`good`, `class`, `add`, `linux`, URLs, emails) stay
  or auto-restore to ASCII.
- **Toggle:** Controlled by **Vietnamese Telex** under **Telex & Shortcuts**
  (on by default; automatically bypassed in password and email fields).

## PC Editing Shortcuts & Clipboard

- **One-Tap Toggle:** Under **Telex & Shortcuts**, turn on **PC Editing
  Shortcuts (Hold A/Z/Y/X/C/V) & Clipboard** (**off by default** so it never
  silently changes upstream long presses).
- **Default bindings when enabled:**
  - `Hold A` → Select All (`selectall`)
  - `Hold Z` → Undo (`undo`)
  - `Hold Y` → Redo (`redo`)
  - `Hold X` → Cut (`cut`)
  - `Hold C` → Copy (`copy`)
  - `Hold V` → Paste (`paste`)
  - `Hold B` → Clipboard panel (`clipboard`)
  > **Note:** Enabling this toggle replaces the default `Hold A → ä` with
  > **Select All**. To keep `ä` on `A` (or move any shortcut), add an explicit
  > `[keys]` rule such as `a hold=ä` — custom `[keys]` rules always win.
- **Clipboard Panel:** Tap a clip to paste literally without Telex transforms,
  tap `★` to pin, `✕` to remove, or `Clear` for unpinned items. Up to 20
  plain-text entries (up to 65,536 chars each, marked `[Trimmed]` if longer)
  live strictly in memory—captured only while the keyboard is open (or when
  opening the Clipboard panel) with **PC Editing Shortcuts & Clipboard** enabled,
  and cleared immediately if turned off. Content-URI clips (images/files),
  password fields, and Android `EXTRA_IS_SENSITIVE` clips are ignored.
- **QWERTY Bottom-Space Keymap:** Under **Telex & Shortcuts**, toggle **Use
  QWERTY Bottom-Space Default Keymap** to switch from Typewise's honeycomb to
  QWERTY with bottom spaces and numpad symbols (`₫` on `€/$` down-right).
- **ExtraMath Layout:** Under **Telex & Shortcuts**, toggle **ExtraMath
  Layout** for QWERTY bottom-space with math operators (`±`, `×`, `÷`, `√`,
  `≠`, `≈`, `⇒`, `∑`, `∏`), logic/calculus/Greek symbols (`∧`, `∨`, `∩`, `∪`,
  `∫`, `∂`, `∇`, `∆`, `π`, `θ`, `λ`, `μ`), and digit superscripts, subscripts,
  and fractions.
  Hexboard's original typing and gesture settings live under **More**.

## Install

Download `hexboard-telex-*.apk` from the [latest release](https://github.com/ngkbthg/hexboard/releases/latest),
open it, then enable **Hexboard** in the app or system keyboard settings.

This fork uses its own application ID (`dev.ngkbthg.hexboard`) and release
signing key, so it installs cleanly alongside upstream Hexboard
(`dev.kronberger.hexboard`). If you installed an earlier fork build (using
`dev.kronberger.hexboard` or an earlier signing key), uninstall it first before
installing this release.

## Building

With the included Gradle 9.8.0 wrapper (only JDK 17+ and Android SDK platform 36
with build-tools 36.1.0 pointed to by `ANDROID_HOME` are needed):

```sh
./gradlew testDebugUnitTest assembleDebug
```

Or with Nix, where the flake's devShell provides the SDK, JDK, and Gradle:

```sh
nix develop
gradle testDebugUnitTest assembleDebug
```

Run `./gradlew test assembleDebug` to execute all unit and mocked
`InputConnection` integration tests. The debug APK lands in
`app/build/outputs/apk/debug/` and installs as `"Hexboard (debug)"` beside a
release build.

## Credits & Inspirations

- [kronberger-droid/hexboard](https://github.com/kronberger-droid/hexboard),
  the upstream Hexboard project.
- [Typewise](https://www.typewise.app/), whose honeycomb layout this
  started from.

## License

Licensed under the [MIT License](LICENSE), matching upstream Hexboard.
