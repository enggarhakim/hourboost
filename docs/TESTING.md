# Testing report

## Verified

On GitHub Actions, for every push:

- The debug and release packages build, and Android Lint reports no errors.
- 90 unit tests pass. Some run the whole app logic and the Steam library against a simulated Steam server over an
  encrypted connection, including an account with a friend and a group, which version 1.0.0 could not handle.
  Others cover the update check and download. The session logic is tested with sign-in with right and wrong
  codes, 32-game limit, start and stop, time limit, conflict with another device, backoff, rate limit,
  network loss and change, resume after process death, sign-out, log redaction, filtering 10,000 games, every sort
  order, and the text contrast of every theme and accent.
- 6 device tests pass on an Android 14 emulator, against the shrunk release build:
  - The session is encrypted with the Android Keystore, and changed data is rejected.
  - The encryption for the Steam password works.
  - The real Steam network answers an anonymous logon over the app's own connection, and package
    contents can be read.
  - The foreground service starts, and stops when it is not needed.
  - Every screen opens, with a library of 2,000 games.

Size: about 4.9 MB for the release package and 22 MB for the debug package.

## Not verified

- Sign-in, game list and idling with a real Steam account.
- Long sessions with the screen off, battery use, memory use, and behaviour on real phones.

## To check on a phone with a real account

1. Sign in with each Steam Guard method you use, including one wrong code, and with a QR code: scanned from
   another phone, and with "open in steam" on the same phone.
2. The game list matches Steam, including free games such as Dota 2 that you have not played.
3. Idle one game, then several. Your Steam profile shows them, and playtime grows.
4. Turn the screen off for an hour. Switch between Wi-Fi and mobile data. Use flight mode for a minute.
5. Start a game on a computer. HourBoost pauses, does not interrupt it, and resumes about a minute after.
6. Swipe the app away, then reopen it. The session is still running.
7. Sign out. The login screen appears and the notification is gone.
