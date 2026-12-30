package id.nggr.hourboost

import id.nggr.hourboost.data.local.LibraryCodec
import id.nggr.hourboost.data.model.Game
import id.nggr.hourboost.data.model.SortOrder
import id.nggr.hourboost.steam.authentication.RefreshToken
import id.nggr.hourboost.steam.connection.ReconnectPolicy
import id.nggr.hourboost.steam.idle.IdleLimits
import id.nggr.hourboost.steam.idle.IdlePhase
import id.nggr.hourboost.steam.idle.IdleState
import id.nggr.hourboost.steam.library.GameFilter
import id.nggr.hourboost.steam.library.OwnedPackage
import id.nggr.hourboost.steam.library.Ownership
import id.nggr.hourboost.steam.session.ConnectionStatus
import id.nggr.hourboost.steam.session.Indicator
import id.nggr.hourboost.steam.session.SteamState
import id.nggr.hourboost.steam.session.indicator
import id.nggr.hourboost.util.DiagnosticLog
import id.nggr.hourboost.util.Durations
import id.nggr.hourboost.util.Redactor
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {

    private val games = listOf(
        Game(570, "Dota 2", 5_000, lastPlayedAt = 30),
        Game(10, "Counter-Strike", 600, lastPlayedAt = 10),
        Game(5701, "alpha Protocol", 0, lastPlayedAt = 0),
        Game(400, "Portal", 600, lastPlayedAt = 20),
    )

    @Test fun `every order lists games without playtime`() {
        for (order in SortOrder.entries) {
            assertTrue(order.name, GameFilter.apply(games, "", order).any { it.playtimeMinutes == 0 })
        }
    }

    @Test fun `a page address finds its game`() {
        for (page in listOf("https://steamcommunity.com/app/570", "https://store.steampowered.com/app/570/Dota_2/")) {
            assertTrue(page, GameFilter.apply(games, page, SortOrder.TITLE).any { it.appId == 570 })
        }
    }

    @Test fun `search matches titles and App IDs`() {
        assertEquals(listOf(10), GameFilter.apply(games, "  STRIKE ", SortOrder.TITLE).map { it.appId })
        assertEquals(setOf(570, 5701), GameFilter.apply(games, "570", SortOrder.TITLE).map { it.appId }.toSet())
        assertTrue(GameFilter.apply(games, "nothing", SortOrder.TITLE).isEmpty())
    }

    @Test fun `every sort order is stable`() {
        assertEquals(listOf(5701, 10, 570, 400), GameFilter.apply(games, "", SortOrder.TITLE).map { it.appId })
        assertEquals(listOf(570, 10, 400, 5701), GameFilter.apply(games, "", SortOrder.PLAYTIME).map { it.appId })
        assertEquals(listOf(570, 400, 10, 5701), GameFilter.apply(games, "", SortOrder.RECENTLY_PLAYED).map { it.appId })
    }

    @Test fun `ownership orders list the right games first and include unplayed ones`() {
        val owned = Ownership.apply(
            games,
            listOf(
                OwnedPackage(addedAt = 100, free = false, appIds = listOf(10, 400)),
                OwnedPackage(addedAt = 300, free = true, appIds = listOf(400)),
                OwnedPackage(addedAt = 200, free = true, appIds = listOf(5701, 12345)),
            ),
        ).associateBy { it.appId }
        assertEquals("Played without a license", true, owned.getValue(570).free)
        assertEquals("One paid package is enough", false, owned.getValue(400).free)
        assertEquals("The first license counts", 100L, owned.getValue(400).addedAt)

        val list = owned.values.toList()
        fun ids(order: SortOrder) = GameFilter.apply(list, "", order).map { it.appId }
        assertEquals(listOf(5701, 10, 400, 570), ids(SortOrder.RECENTLY_ADDED))
        assertEquals(listOf(570, 5701, 10, 400), ids(SortOrder.FREE))
        assertEquals(listOf(10, 400, 570, 5701), ids(SortOrder.PAID))
        assertEquals(listOf(570, 400, 10, 5701), ids(SortOrder.RECENTLY_PLAYED))
    }

    @Test fun `manual App IDs never duplicate library games`() {
        val merged = GameFilter.withManual(games, setOf(570, 999))
        assertEquals(1, merged.count { it.appId == 570 })
        assertTrue(merged.single { it.appId == 999 }.addedManually)
        assertEquals("Unlisted", GameFilter.withManual(games, setOf(999), mapOf(999 to "Unlisted")).last().title)
    }

    @Test fun `games added by hand are on top in every order`() {
        val merged = GameFilter.withManual(games, setOf(5701, 999))
        for (order in SortOrder.entries) {
            assertEquals(order.name, setOf(5701, 999), GameFilter.apply(merged, "", order).take(2).map { it.appId }.toSet())
        }
    }

    @Test fun `App ID input is validated`() {
        assertEquals(570, GameFilter.parseAppId(" 570 "))
        assertEquals(570, GameFilter.parseAppId("https://store.steampowered.com/app/570/Dota_2/"))
        assertEquals(570, GameFilter.parseAppId("https://steamcommunity.com/app/570"))
        for (bad in listOf("", "0", "-5", "abc", "99999999999", "https://example.com/app/570")) {
            assertNull(bad, GameFilter.parseAppId(bad))
        }
    }

    @Test fun `idle list is cleaned and limited`() {
        assertEquals(listOf(3, 1), IdleLimits.sanitize(listOf(3, 0, 1, 3, -1)))
        assertEquals(32, IdleLimits.sanitize((1..500).toList()).size)
    }

    @Test fun `large library is filtered quickly`() {
        val large = List(10_000) { Game(it + 1, "Game number ${it * 7919 % 10_000}", it % 3_000, it.toLong()) }
        val start = System.nanoTime()
        repeat(10) { GameFilter.apply(large, "9", SortOrder.PLAYTIME) }
        val average = (System.nanoTime() - start) / 10 / 1_000_000
        assertTrue("Average was $average ms", average < 200)
    }

    @Test fun `library survives being stored`() {
        val tricky = games.map { it.copy(addedAt = 9, free = it.appId == 570) } +
            Game(7, "Tab\there\nand \"quotes\" 日本語", 1, 2)
        val copy = LibraryCodec.decode(LibraryCodec.encode(LibraryCodec.Snapshot(42, 99, tricky)))!!
        assertEquals(42L, copy.steamId)
        assertEquals(99L, copy.savedAt)
        assertEquals(tricky.dropLast(1), copy.games.dropLast(1))
        assertNull(copy.games.last().free)
        assertEquals("Tab here and \"quotes\" 日本語", copy.games.last().title)
    }

    @Test fun `damaged library cache is tolerated`() {
        assertNull(LibraryCodec.decode(""))
        assertNull(LibraryCodec.decode("something else"))
        assertEquals(1, LibraryCodec.decode("hourboost-library-3\t1\t2\n10\t5\t0\t0\t\tGood\nbroken\nx\t1\t1\t0\t\tBad")!!.games.size)
    }

    @Test fun `backoff grows, stays within bounds and never overflows`() {
        val exact = ReconnectPolicy(jitter = 0.0)
        assertEquals(listOf(2_000L, 4_000L, 8_000L), (0..2).map(exact::delayFor))
        assertEquals(300_000L, exact.delayFor(1_000_000))
        val jittered = ReconnectPolicy()
        for (failure in 0..100) assertTrue(jittered.delayFor(failure) in 1_000L..300_000L)
    }

    @Test fun `durations are readable`() {
        assertEquals("00:00:00", Durations.clock(-5))
        assertEquals("01:01:01", Durations.clock(3_661_999))
        assertEquals("30:00:00", Durations.clock(30 * 3_600_000L))
        assertEquals("2027-01-15", Durations.date(1_800_000_000, ZoneOffset.UTC))
        assertEquals("-", Durations.date(0))
        assertEquals("45 min", Durations.playtime(45))
        assertEquals("1.5 h", Durations.playtime(90))
        assertEquals("1,234 h", Durations.playtime(1_234 * 60))
    }

    @Test fun `unreadable tokens are treated as opaque`() {
        for (token in listOf("", "abc", "a.b.c", "a.!!!.c")) {
            assertNull(RefreshToken.expiresAt(token))
            assertFalse(RefreshToken.isExpired(token, 1))
        }
    }

    @Test fun `redactor removes identifiers`() {
        val redactor = Redactor().apply { protect("My Name"); protect("ab") }
        val cleaned = redactor.clean(
            "my name eyJhbGciOi.eyJzdWIi.c2ln a.b@example.com 76561198000000000 [U:1:12345] " +
                "STEAM_0:1:12345 10.0.0.12 ${"A1b2".repeat(10)} about",
        )
        assertEquals("[redacted] [redacted] [redacted] [redacted] [redacted] [redacted] [redacted] [redacted] about", cleaned)
    }

    @Test fun `log is bounded and cleans secrets that were registered late`() {
        val redactor = Redactor()
        val log = DiagnosticLog(redactor, FakeClock { 0 }, capacity = 3)
        repeat(5) { log.add("t", "line $it latesecret") }
        redactor.protect("latesecret")
        val lines = log.export().lines()
        assertEquals(3, lines.size)
        assertTrue(lines.first().contains("line 2"))
        assertFalse(log.export().contains("latesecret"))
    }

    @Test fun `the light is red without idling, yellow while waiting and green while running`() {
        fun light(status: ConnectionStatus, phase: IdlePhase = IdlePhase.STOPPED) =
            SteamState(status = status, idle = IdleState(phase, listOf(10))).indicator
        assertEquals(Indicator.STOPPED, light(ConnectionStatus.ONLINE))
        assertEquals(Indicator.STOPPED, light(ConnectionStatus.OFFLINE))
        assertEquals(Indicator.WAITING, light(ConnectionStatus.RECONNECTING))
        assertEquals(Indicator.WAITING, light(ConnectionStatus.RECONNECTING, IdlePhase.RECOVERING))
        assertEquals(Indicator.WAITING, light(ConnectionStatus.ONLINE, IdlePhase.BLOCKED))
        assertEquals(Indicator.RUNNING, light(ConnectionStatus.ONLINE, IdlePhase.RUNNING))
    }
}
