# Levyra for macOS

Levyra Desktop runs natively on the Mac. It uses the same library, playback
engine, lyrics, queue, downloads and 42 languages as the Windows and Linux
apps, plus Mac-specific integration: the menu bar, Command-key shortcuts, Now
Playing and media keys, Keychain-protected sessions, and CoreAudio output with
an optional exclusive DAC mode.

## Download

| Mac | Download | Requirements |
|---|---|---|
| Apple Silicon (M1 and later) | [Levyra 3.2.5.1 for macOS](https://github.com/marcocebrian/Levyra-mac/releases/tag/desktop-macos-v3.2.5.1) (`LEVYRA-macOS-3.2.5.1-arm64.dmg`) | macOS 12 Monterey or later |
| Intel | Not published yet; the `Desktop macOS Build` workflow produces Intel DMGs as CI artifacts | macOS 12 Monterey or later |

The DMG bundles libVLC and its own Java runtime, so you don't need to install
VLC or Java.

> [!WARNING]
> **This build is not signed with an Apple Developer ID and is not notarized.**
> It is only ad-hoc signed. macOS Gatekeeper will block it the first time you
> open it, with a message like *"Levyra" can't be opened because Apple cannot
> check it for malicious software* or *"Levyra" is damaged*. Only install it if
> you trust this source, and check the SHA-256 checksum listed on the release
> page first.

### Install and first launch

1. Check the download:
   ```bash
   shasum -a 256 ~/Downloads/LEVYRA-macOS-3.2.5.1-arm64.dmg
   ```
   Compare the output with the checksum on the release page.
2. Open the DMG and drag **Levyra** into **Applications**.
3. Open Levyra from Applications. When macOS blocks it, open
   **System Settings → Privacy & Security**, scroll to the message about
   Levyra, and click **Open Anyway**. Confirm with your password or Touch ID.
   On macOS 14 and earlier you can also Control-click the app, choose **Open**,
   then **Open** again.
4. If macOS says the app is damaged, remove the download quarantine flag and
   open it again:
   ```bash
   xattr -dr com.apple.quarantine /Applications/Levyra.app
   ```

You only need to do this once per installed version.

## What's included

- **Native menu bar and shortcuts.** Playback, Now Playing, Home, Settings and
  full screen are in the menu bar. Keyboard shortcuts use Command where Windows
  and Linux use Ctrl.
- **Now Playing and media keys.** Track metadata and artwork appear in Control
  Center and on the lock screen, and the play/pause, next and previous keys and
  AirPods controls work while Levyra is in the background.
- **Theme-aware window.** The titlebar follows Levyra's light or dark theme.
- **Now Playing screen.** Blurred artwork background, accents taken from the
  artwork, and a translucent lyrics and queue panel.
- **Output selector in the player bar.** It lists CoreAudio devices, including
  AirPlay outputs, and lets you refresh the list, turn exclusive mode on and
  pick a sample rate.
- **Secure sessions.** YouTube Music sign-in data is encrypted with a key
  stored in the macOS Keychain.
- **`levyra://` links** open in the app.

## Exclusive DAC mode

Exclusive mode gives Levyra sole access to an external DAC or audio interface
and plays at the track's own sample rate instead of letting macOS resample it.

1. Open **Settings → Audio**, or the output selector in the player bar.
2. Choose your DAC or interface as the output device.
3. Turn on **Exclusive DAC mode**.

While it is active:

- Levyra reads the track's sample rate and switches the DAC to it before
  playback starts. The DAC's original rate is restored when exclusive playback
  ends.
- Other apps can't play sound through that device.
- The player shows **Exclusive DAC active**.

Good to know:

- If a device or driver refuses exclusive access or the requested sample rate,
  Levyra falls back to shared CoreAudio output and tells you.
- The Mac's built-in speakers always use shared output, because exclusive mode
  can silence them.
- CoreAudio decides the device's integer or float format. Levyra shows the bit
  depth but has no separate bit-depth setting.
- Exclusive mode is macOS-only. Windows and Linux keep their existing output
  settings.

## Updates, data and uninstalling

- **Updates:** automatic updates are turned off on macOS until signed and
  notarized builds are available. To update, download the new DMG and replace
  the app in Applications.
- **Your data:** library, settings, downloads and artwork cache are stored in
  `~/Library/Application Support/Levyra`.
- **Uninstall:** quit Levyra, move `/Applications/Levyra.app` to the Bin, and
  delete `~/Library/Application Support/Levyra` if you also want to remove your
  library and downloads.

## Build it yourself

Requirements: JDK 21, VLC in `/Applications/VLC.app` (or set `LEVYRA_VLC_APP`),
and Xcode Command Line Tools.

```bash
cd desktop
./gradlew :app:packageReleaseDmg
```

The DMG is written to `desktop/app/build/compose/binaries/main-release/dmg/`.
Local builds are ad-hoc signed unless `LEVYRA_MAC_SIGN_IDENTITY` is set. See
[desktop/README.md](../desktop/README.md) for full build and packaging details.
