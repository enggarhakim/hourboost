package id.nggr.hourboost

import id.nggr.hourboost.ui.settings.CHANGELOG
import id.nggr.hourboost.update.Release
import id.nggr.hourboost.update.UpdateError
import id.nggr.hourboost.update.UpdateState
import id.nggr.hourboost.update.Updater
import id.nggr.hourboost.util.Clock
import id.nggr.hourboost.util.DiagnosticLog
import id.nggr.hourboost.util.Redactor
import java.nio.file.Files
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateTest {

    private val server = MockWebServer().apply { start() }
    private val folder = Files.createTempDirectory("updates").toFile()
    private val content = ByteArray(200_000) { it.toByte() }

    @After fun close() {
        server.close()
        folder.deleteRecursively()
    }

    private fun updater(installed: String = "1.0.0", installable: Boolean = true) = Updater(
        OkHttpClient(),
        installed,
        folder,
        DiagnosticLog(Redactor(), object : Clock {
            override fun monotonicMillis() = 0L
            override fun wallMillis() = 0L
        }),
        CoroutineScope(Dispatchers.Default),
        { installable },
        server.url("/latest").toString(),
    )

    private fun Updater.awaitResult() = runBlocking {
        withTimeout(5_000) {
            state.first { it !is UpdateState.Idle && it !is UpdateState.Checking && it !is UpdateState.Downloading }
        }
    }

    private fun release(sha256: String? = hash(content), size: Long = content.size.toLong()) = Release(
        "2.0.0", "", Release.PROJECT, Release.Apk("HourBoost-v2.0.0.apk", server.url("/apk").toString(), size, sha256),
    )

    private fun hash(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun serveApk() = server.enqueue(MockResponse.Builder().body(Buffer().write(content)).build())

    @Test fun `the changelog starts with this version`() {
        assertEquals(BuildConfig.VERSION_NAME, CHANGELOG.first().version)
        assertTrue(CHANGELOG.zipWithNext().all { (newer, older) -> Release.isNewer(newer.version, older.version) })
    }

    @Test fun `release notes are shown without Markdown`() {
        val notes = "**New**\n\n- Tap `version`\n---\n## More\nThe [changelog](https://example.com/a) has it"
        assertEquals(
            listOf("New", "Tap version", "More", "The changelog has it"),
            Release("1", notes, "", null).readableNotes(),
        )
    }

    @Test fun `versions are compared as numbers`() {
        assertTrue(Release.isNewer("2.0.0", "1.0.0"))
        assertTrue(Release.isNewer("2.10.0", "2.9.9"))
        assertTrue(Release.isNewer("2.0.1", "2.0"))
        assertFalse(Release.isNewer("2.0", "2.0.0"))
        assertFalse(Release.isNewer("1.9.9", "2.0.0"))
    }

    @Test fun `reads the release and picks the package for users`() {
        val release = Release.parse(ANSWER)!!
        assertEquals("2.1.0", release.version)
        assertEquals("HourBoost-v2.1.0.apk", release.apk?.name)
        assertEquals("ab12", release.apk?.sha256)
        assertNull("Another site", Release.parse(ANSWER.replace("github.com", "example.com")))
        assertNull(Release.parse("<html>"))
    }

    @Test fun `offers a newer version only`() {
        server.enqueue(MockResponse.Builder().body(ANSWER).build())
        server.enqueue(MockResponse.Builder().body(ANSWER).build())
        assertTrue(updater("2.0.0").apply { check() }.awaitResult() is UpdateState.Available)
        assertTrue(updater("2.1.0").apply { check() }.awaitResult() is UpdateState.UpToDate)
    }

    @Test fun `says why the check failed`() {
        server.enqueue(MockResponse.Builder().code(403).build())
        assertEquals(UpdateState.Failed(UpdateError.RATE_LIMITED), updater().apply { check() }.awaitResult())
        server.enqueue(MockResponse.Builder().code(500).build())
        assertEquals(UpdateState.Failed(UpdateError.OFFLINE), updater().apply { check() }.awaitResult())
    }

    @Test fun `downloads and verifies the package`() {
        serveApk()
        val result = updater().apply { download(release()) }.awaitResult() as UpdateState.Ready
        assertArrayEquals(content, result.file.readBytes())
    }

    @Test fun `rejects a changed, short or foreign package`() {
        for ((release, installable, error) in listOf(
            Triple(release(sha256 = hash(ByteArray(1))), true, UpdateError.DAMAGED),
            Triple(release(size = content.size + 1L), true, UpdateError.DAMAGED),
            Triple(release(size = 10L), true, UpdateError.DAMAGED),
            Triple(release(), false, UpdateError.OTHER_KEY),
        )) {
            serveApk()
            val result = updater(installable = installable).apply { download(release) }.awaitResult()
            assertEquals(error, (result as UpdateState.Failed).reason)
        }
    }

    private companion object {
        const val ANSWER = """{"tag_name":"v2.1.0","html_url":"https://github.com/enggarhakim/hourboost/releases/tag/v2.1.0",
            "body":"News","assets":[
            {"name":"HourBoost-v2.1.0-debug.apk","size":9,"browser_download_url":"https://github.com/enggarhakim/hourboost/releases/download/v2.1.0/HourBoost-v2.1.0-debug.apk"},
            {"name":"HourBoost-v2.1.0.apk","size":5,"digest":"sha256:ab12","browser_download_url":"https://github.com/enggarhakim/hourboost/releases/download/v2.1.0/HourBoost-v2.1.0.apk"}]}"""
    }
}
