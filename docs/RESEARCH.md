# Research findings

Checked on 29 December 2026 by reading source files, not READMEs. Revisions:

| Project | Revision | Licence |
| --- | --- | --- |
| CardFarm-Android | 2772d8a | MIT |
| UpdogFarmer | 8f2d185 | GPL-3.0 |
| ArchiSteamFarm | 73ce3ec | Apache-2.0 |
| JavaSteam | 1.8.0 tag, compared with 563d415 (unreleased 1.8.1) | MIT |

GitHub issue trackers could not be read from the build environment, so issues were not reviewed.

## Where each feature lives in the references

| Feature | Reference |
| --- | --- |
| Sign-in, Steam Guard | CardFarm `SteamController.authenticate`, `resolveGuardAndPoll`; JavaSteam `SteamAuthentication`, `AuthSession` |
| Tokens | CardFarm `SessionStore`; JavaSteam `LogOnDetails.accessToken` (it takes the refresh token) |
| Game library | CardFarm `SteamController.fetchOwnedGames` (`Player.GetOwnedGames` over the Steam connection) |
| Idling | CardFarm `playGames`, UpdogFarmer `SteamService.playGames`, ASF `ArchiHandler.PlayGames` |
| Foreground service | CardFarm `SteamFarmService`, UpdogFarmer `SteamService` |
| Conflicting sessions | ASF `Bot.OnPlayingSessionState`, `Bot.OnLoggedOff`; JavaSteam `PlayingSessionStateCallback` |
| Rate limits | ASF `Bot.LoginCooldownInMinutes` (25) |

## Decisions

**JavaSteam 1.8.0 is the protocol library.** It is the newest tag and implements Steam's current
authentication session flow (password encrypted with a key from Steam, then a refresh token).
UpdogFarmer uses the older password logon and a Web API nonce, so its sign-in was not followed.

**Idling is one message.** All references send `CMsgClientGamesPlayed` with the App IDs, and an
empty list to stop. No game is launched. ArchiSteamFarm defines `MaxGamesPlayedConcurrently = 32`
and calls it a limit of the Steam network. UpdogFarmer uses 32 too. HourBoost enforces it.

**No Web API key.** `Player.GetOwnedGames` works over the signed-in connection and includes
free games (`include_free_sub`, as ASF asks for them), playtime and the time of the last session.

**Recently added, free and paid.** Steam's game list has no purchase data. HourBoost joins the licenses that
Steam sends after the logon (`LicenseListCallback`, with dates) with the package contents from
`SteamApps.picsGetProductInfo` (`appids`, `billingtype`).

**Conflicts.** JavaSteam documents that sending games while another client plays leads to a logoff
with `LoggedInElsewhere`. HourBoost pauses, never calls `kickPlayingSession`, and resumes 60 seconds
after the other device stops. After every logon it waits for Steam's `PlayingSessionStateCallback` before it
sends any game, as ArchiSteamFarm does since November 2026 (commit 949285ff). Up to version 2.2.0 it waited for
three seconds instead, which a slow report could outlast. JavaSteam 1.8.0 (and its code of 31 December 2026) never
delivers that callback: `EMsg.from(9600)` returns `ClientConcurrentSessionsBase`, which has the same number and comes
first. `PlayingReports` reads the message in its place. If the session is replaced twice within an hour it gives up, as
ArchiSteamFarm does.

**Own WebSocket transport.** In JavaSteam 1.8.0 `TcpConnection` polls its socket every 100 ms, and
`WebSocketConnection` (Ktor) can report a disconnect twice while `CMClient` dereferences a field that
the first report cleared. `OkHttpSteamConnection` avoids both. The unreleased JavaSteam code also moved
to OkHttp, and notes that Steam never answers WebSocket pings, so pings are off and the app watches the
heartbeat replies instead.

**Only three JavaSteam handlers.** `SteamClient` registers 16 handlers and disconnects when one of them throws.
`SteamFriends` creates its cache entries with `getDeclaredConstructor().newInstance()`. R8 had removed those
constructors from version 1.0.0, so the friends list ended every connection right after the logon. HourBoost now keeps
`SteamUser`, `SteamApps` and `SteamUnifiedMessages`, and a rule in `proguard-rules.pro` keeps the constructors as well.

**When to retry.** Like `Bot.OnLoggedOn` in ArchiSteamFarm, only results that are known to be temporary are retried
without end. Others stop after three attempts and show the reason.

**One client per connection attempt**, so late events of an old connection cannot change a new one.

**Bouncy Castle.** JavaSteam needs `RSA/None/PKCS1Padding`, which Android's reduced "BC" provider lacks.
CardFarm replaces that provider. HourBoost does not, because Android needs it for the key store behind TLS;
the emulator test showed the crash. JavaSteam looks for a SpongyCastle provider first, so the app offers a
small one under that name with four algorithms, last in the list.

**Storage.** CardFarm falls back to unencrypted preferences when the Keystore fails. HourBoost does
not: the session then stays in memory only.

**Foreground service type `specialUse`.** Android allows `dataSync` services six hours a day in the
background when an app targets Android 15 or later, and no other type describes this work.
See <https://developer.android.com/develop/background-work/services/fgs/timeout>.

**Wake lock.** Steam needs regular heartbeats and timers do not run while the processor sleeps, so a
partial wake lock is held during a session. It is released while there is no network.

**Build versions.** AGP 8.13.2 with API 36, Kotlin 2.2.21, and the library versions JavaSteam 1.8.0 was
built with. AGP 9.5 and API 37 exist, but moving to them is a separate step that needs a device test.

**ArchiSteamFarm checked again on 2 January 2027** (a868f16, 44 commits later). The logic that HourBoost follows did
not change. Steam has removed its TCP and UDP servers, so ArchiSteamFarm dropped them. HourBoost only uses WebSocket.

**QR sign-in.** JavaSteam's `beginAuthSessionViaQR` returns an address that ZXing draws as a code. Steam replaces the
address while it waits, and each new one is shown.

**Target hours.** Steam counts a running session with a delay, so the app adds the time it idled since then to the
playtime Steam reported, and takes off what Steam has added at each refresh.

## Licences

CardFarm-Android and JavaSteam are MIT, and ArchiSteamFarm is Apache-2.0. HourBoost adapts ideas from
them and contains no copied files. UpdogFarmer is GPL-3.0: it was read for behaviour only, and none of
its code is used. Copies of all three licences are in `licenses/`.
