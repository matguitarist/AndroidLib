package io.github.matguitarist.androidlib.download

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.Instant

class ReleaseTest {
    /** DownloadKit's cases (GitHubReleaseTests.swift): change both together. */
    @Test
    fun versionsCompareAsOnTheMac() {
        fun newer(a: String, b: String) = assertTrue("$a > $b", ReleaseVersion.isNewer(a, than = b) && ReleaseVersion.compare(b, a) < 0)
        newer("0.4.10", "0.4.9")
        newer("v0.45.0", "0.44.1")
        newer("0.5.0", "0.5.0-rc.1")
        newer("0.5.0-rc.2", "0.5.0-rc.1")
        newer("1.0.0-beta", "1.0.0-2")
        newer("1.2a", "1.0")
        newer("1.2a", "1.2")
        newer("1.2b", "1.2a")
        newer("1.2a10", "1.2a2")
        newer("0.5.0-rc10", "0.5.0-rc2")
        newer("1.0.0-alpha10", "1.0.0-alpha2")
        newer("1.0.0", "1.0.0-rc10")
        assertEquals(0, ReleaseVersion.compare("1.2", "1.2.0"))
        assertEquals(0, ReleaseVersion.compare("1.2.0+abc", "V1.2.0"))
        assertTrue(ReleaseVersion.compare("1.foo", "1.0") != 0)
        assertFalse(ReleaseVersion.isNewer("0.4.6", than = "0.4.6"))
        assertEquals("2.8.2", ReleaseVersion.trimmed("v2.8.2"))
    }

    @Test
    fun readsAReleaseWithNulls() {
        val hash = "AB".repeat(32)
        val release = GitHubRelease.decode(
            JSONObject(
                """{"tag_name":"v1.2.0","name":null,"body":"One\r\nTwo","html_url":"https://x","published_at":"2026-12-01T10:00:00Z",
                "prerelease":false,"draft":false,"assets":[
                {"name":"a.apk","browser_download_url":"https://x/a.apk","size":12,"digest":"sha256:$hash","content_type":null},
                {"name":"b.apk","browser_download_url":"https://x/b.apk","size":3,"digest":null}]}""",
            ),
        )
        assertEquals("v1.2.0", release.name)
        assertEquals("One\nTwo", release.notes)
        assertEquals(Instant.parse("2026-12-01T10:00:00Z"), release.published)
        assertEquals(hash.lowercase(), release.asset("a.apk")!!.sha256)
        assertNull(release.asset("a.apk")!!.contentType)
        assertNull(release.asset("b.apk")!!.sha256)
        assertTrue(release.isNewerThan("1.1.9") && !release.isNewerThan("1.2"))
    }

    @Test
    fun findsHashesInEveryLayout() {
        val a = "a".repeat(64)
        val b = "b".repeat(64)
        val list = "$a  app.apk\n$b *app.apk.zip\nSHA256 (other (1).apk) = $a\n"
        assertEquals(a, Sha256.find("app.apk", list))
        assertEquals(b, Sha256.find("app.apk.zip", list))
        assertEquals(a, Sha256.find("other (1).apk", list))
        assertNull(Sha256.find("missing", list))
        assertEquals(b, Sha256.find("app.apk", "$b\n", isSidecar = true))
        assertNull(Sha256.find("app.apk", "$b\n"))
        assertNull(Sha256.normalized("abc"))
    }

    @Test
    fun waitsOnlyWhenItCanHelp() {
        val policy = RetryPolicy(attempts = 4)
        assertEquals(1_000L, retryDelay(IOException("reset"), 1, policy))
        assertEquals(4_000L, retryDelay(DownloadException.Http(503, ""), 3, policy))
        assertNull(retryDelay(IOException("reset"), 4, policy))
        assertNull(retryDelay(DownloadException.Http(404, ""), 1, policy))
        assertNull(retryDelay(DownloadException.ChecksumMismatch("", ""), 1, policy))
        fun failure(status: Int, vararg headers: Pair<String, String>) = httpFailure("u", status, now = 1_000_000) { headers.toMap()[it] }
        assertEquals(20_000L, retryDelay(failure(429, "Retry-After" to "20"), 1, policy, now = 1_000_000))
        assertNull(retryDelay(failure(429, "Retry-After" to "3600"), 1, policy, now = 1_000_000))
        val limited = failure(403, "X-RateLimit-Remaining" to "0", "X-RateLimit-Reset" to "2000") as DownloadException.RateLimited
        assertEquals(2_000_000L, limited.untilMillis)
        assertTrue(failure(403) is DownloadException.Http)
        val dated = failure(503, "Retry-After" to "Wed, 21 Oct 2026 07:28:00 GMT")
        assertTrue(dated is DownloadException.Http)
    }
}
