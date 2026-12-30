# Changelog

## 2.2.0

- When Steam does not answer a request for the game list, license details or titles although the connection is fine,
  the app asks once more. Before, the list stayed empty with an error.
- The simulated Steam server of the tests answers with a short delay, like the real one. An instant answer could get
  lost and made a test fail now and then.

## 2.1.0

- Games added by App ID or Steam link are at the top of the list, with their real title instead of "App 570".
- "All" and "none" are now one button that says "select" or "unselect".
- The about page says what the app does, shows its version and links to the page for reporting problems.
- The sign-in screen is shorter and centered. The full warning is still shown before the first sign-in and in the
  settings.
- The changes of every version are listed in the app, in English and Indonesian. Tap the version in the settings.
- The notes of a new version on GitHub are shown as tidy lines instead of raw Markdown.

## 2.0.0

### Fixed

- **The app no longer stays on "reconnecting" after the sign-in.** Version 1.0.0 lost the connection as soon as
  Steam sent the friends list, so every account with at least one friend or group was disconnected, reconnected and
  disconnected again, and the games never loaded. The release build had removed two constructors that the Steam
  library calls indirectly.
- Free games such as Dota 2 are listed even when you have not played them yet, and so is every other unplayed game.
- Steam now shows you online and in game while idling. Version 1.0.0 never told Steam that you were online, so the
  account looked offline. "Show me as playing on Steam" in the settings turns this off.
- The dark theme is now a clear slate blue, so it no longer looks almost like the black OLED theme.
- Search and "add" accept steamcommunity.com addresses as well as store addresses.
- The selection count and "start idle" are now at the top, where the screen no longer cuts them off.

### Connection

- The logic follows ArchiSteamFarm more closely: temporary answers from Steam are retried with growing pauses, a
  rate limit is waited out, and a logon that Steam keeps refusing stops after three attempts instead of looping.
- The reason of a lost connection is shown on the home screen and written to the diagnostic log.
- One unreadable message no longer ends the whole connection.
- Only the needed parts of the Steam library are active, so the app no longer asks for the details of every friend.

### Added

- Status light next to the title: red is not idling, yellow is connecting or waiting, green is idling.
- Tap the version to look for an update on GitHub, then update in the app or download it from GitHub. The app checks
  the size, checksum and signing key of a download before Android is asked to install it.
- English and Indonesian, independent of the phone's language.
- Theme, accent color and language can be changed on the sign-in screen.
- "About and sources" lists everything the app is made with. The build fails when a library is missing there.
- The app asks for notifications and unrestricted battery use, so that Android does not freeze a session.
- A clearer warning before the first sign-in: the app is unofficial, goes against Steam's rules, and is used at your
  own risk.
- New logo: an analog clock and a plus sign on a game controller.
- The Ubuntu font, and red as an accent color.

### Changed

- Light theme, red accent and English are the defaults. A theme or color you chose in version 1.0.0 is kept.

## 1.0.0

First version: Steam sign-in with Steam Guard, played games list, idling of up to 32 games, foreground
service, reconnection, time limit, manual App IDs and diagnostic log.
Compact terminal-style interface with OLED, dark and light themes and six accent colors.
Sorting by recently played, recently added, free, paid, playtime and title.
