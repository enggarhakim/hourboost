# Testing report

## Verified

- 50 unit tests pass (Kotlin 2.2.21, JVM). They run the session logic against a simulated Steam:
  sign-in with right and wrong codes, 32-game limit, start and stop, time limit, conflict with another
  device, backoff, rate limit, network loss and change, resume after process death, sign-out, log redaction,
  and filtering 10,000 games.
- The Steam adapter was type-checked against signatures taken from JavaSteam 1.8.0.

## Not verified yet

- A full Gradle build, Android Lint, APK size, memory, battery use and startup time.
- The device tests in `app/src/androidTest` (Keystore, RSA, app start, anonymous Steam logon).
- Anything with a real Steam account.

## To check on a phone with a real account

1. Sign in with each Steam Guard method you use, including one wrong code.
2. The game list matches Steam, including free games you have played.
3. Idle one game, then several. Your Steam profile shows them, and playtime grows.
4. Turn the screen off for an hour. Switch between Wi-Fi and mobile data. Use flight mode for a minute.
5. Start a game on a computer. HourBoost pauses, does not interrupt it, and resumes about a minute after.
6. Swipe the app away, then reopen it. The session is still running.
7. Sign out. The login screen appears and the notification is gone.
