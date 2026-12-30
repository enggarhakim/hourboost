<p align="center"><img src="docs/logo.svg" width="96" alt="HourBoost logo"></p>

# HourBoost

A small native Android app that idles games on your own Steam account, with a compact terminal-style
interface. It talks to Steam directly from the phone: no computer, server, root access or Web API key.

[**Download the latest APK**](https://github.com/enggarhakim/hourboost/releases/latest) (Android 8.0 or later)

![HourBoost screens: sign-in, idling, light theme and settings](docs/screens.png)

**Unofficial.** HourBoost is not affiliated with Valve. Raising playtime automatically goes against the
Steam Subscriber Agreement, and Steam may restrict your account for it. No tool can rule that out. You use
HourBoost at your own risk, and its maker is not responsible for any consequences.

## What it does

- Signs in with password and Steam Guard: email code, authenticator code or approval in the Steam app.
- Lists your games with search and an offline cache. No artwork is loaded.
- Sorts by recently played, recently added, free, paid, playtime or title.
- Shows you online and in game on Steam while idling, or keeps you hidden if you prefer.
- Light, dark and OLED themes with seven accent colors, in English and Indonesian.
- Status light: red is not idling, yellow is connecting or waiting, green is idling.
- Looks for updates on GitHub when you tap the version, and can install them.
- Idles up to 32 games at once, which is Steam's limit, with a local session timer.
- Keeps going with the screen off, reconnects by itself, and pauses while you play on another device.
- Optional time limit, games added by App ID, and a redacted diagnostic log.

## Privacy

Your password is used for one sign-in and never stored. The session is encrypted with a key in the
Android Keystore. There is no tracking, and the app contacts only
Steam, and GitHub when you look for an update.

## Known limitations

- Android and some manufacturers may still stop background apps. The app resumes when it is allowed to.
- The session timer is local. Only the playtime in the list comes from Steam, which may update it late.
- "Free" and "paid" describe how a game joined your account, not its current price.
- QR code sign-in is not included.
- Signing out deletes the session from the phone. To revoke it at Steam as well, use "Deauthorize all
  devices" in your Steam Guard settings.
- See [docs/TESTING.md](docs/TESTING.md) for what has and has not been tested.

## More

[BUILD.md](BUILD.md) · [CHANGELOG.md](CHANGELOG.md) · [docs/RESEARCH.md](docs/RESEARCH.md) ·
[THIRD_PARTY_NOTICES.txt](THIRD_PARTY_NOTICES.txt)

## Inspired by

| Project | What HourBoost learned from it | Licence |
| --- | --- | --- |
| [CardFarm-Android](https://github.com/UntrustedGuy/CardFarm-Android) | Using JavaSteam on Android: sign-in, game list, idling | [MIT](licenses/CardFarm-Android-MIT.txt) |
| [UpdogFarmer](https://github.com/steevp/UpdogFarmer) | Idling several games from an Android service | [GPL-3.0](licenses/UpdogFarmer-GPL-3.0.txt) |
| [ArchiSteamFarm](https://github.com/JustArchiNET/ArchiSteamFarm) | The connection logic: the 32-game limit, session conflicts, rate limits, when to retry and when to stop | [Apache-2.0](licenses/ArchiSteamFarm-Apache-2.0.txt) |

HourBoost contains no code copied from these projects. The Steam connection is provided by
[JavaSteam](https://github.com/Longi94/JavaSteam) ([MIT](licenses/JavaSteam-MIT.txt)). The app uses the
[Ubuntu fonts](https://design.ubuntu.com/font) ([UFL 1.0](licenses/Ubuntu-font-UFL-1.0.txt)). The About page in the
app lists everything else.

## Licence

HourBoost is available under the [MIT License](LICENSE).
