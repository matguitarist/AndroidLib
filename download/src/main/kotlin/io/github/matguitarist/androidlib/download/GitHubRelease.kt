package io.github.matguitarist.androidlib.download

import android.net.Uri
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.Instant

/** A release on GitHub, or on a Gitea or Forgejo server through [latestAt] and [allAt]. */
data class GitHubRelease(
    val tag: String,
    val name: String,
    /** Markdown, as `:markdown` shows it. */
    val notes: String,
    val page: String,
    val published: Instant?,
    val isPrerelease: Boolean,
    val isDraft: Boolean,
    val assets: List<Asset>,
) {
    data class Asset(
        val name: String,
        val url: String,
        val size: Long,
        /** Lowercase hex, when GitHub publishes it. [GitHubRelease.checksum] looks further. */
        val sha256: String?,
        val contentType: String?,
    )

    /** The tag without its "v". */
    val version: String get() = ReleaseVersion.trimmed(tag)

    fun asset(name: String): Asset? = assets.firstOrNull { it.name == name }

    fun isNewerThan(installed: String): Boolean = ReleaseVersion.isNewer(tag, installed)

    /**
     * The SHA-256 of [asset]: GitHub's own, else a "<name>.sha256" file beside it, else its line in the release's
     * SHA256SUMS or checksums.txt. Null when the release publishes none: then don't install it.
     */
    suspend fun checksum(asset: Asset, options: DownloadOptions = DownloadOptions()): String? {
        asset.sha256?.let { return it }
        val sidecars = SIDECARS.mapNotNull { ending -> assets.firstOrNull { it.name.equals(asset.name + ending, ignoreCase = true) } }
        val lists = assets.filter { it.name.lowercase() in LISTS }
        for (file in sidecars + lists) {
            val text = Download.text(file.url, options, maxBytes = 1024 * 1024)
            Sha256.find(asset.name, text, isSidecar = file in sidecars)?.let { return it }
        }
        return null
    }

    companion object {
        private const val API = "https://api.github.com"
        private val SIDECARS = listOf(".sha256", ".sha256sum", ".sha256.txt")
        private val LISTS = setOf("sha256sums", "sha256sums.txt", "sha256sum.txt", "checksums.txt", "checksums.sha256")
        private val NEXT = Regex("""<([^>]+)>[^,]*;\s*rel="?next"?""")

        /** The latest full release. A repository without one answers 404. */
        suspend fun latest(owner: String, repo: String, token: String? = null, options: DownloadOptions = DownloadOptions()): GitHubRelease =
            latestAt("$API/repos/$owner/$repo/releases/latest", token, options)

        suspend fun byTag(owner: String, repo: String, tag: String, token: String? = null, options: DownloadOptions = DownloadOptions()): GitHubRelease =
            latestAt("$API/repos/$owner/$repo/releases/tags/${Uri.encode(tag)}", token, options)

        /** Newest first, up to [limit], pre-releases included. */
        suspend fun all(owner: String, repo: String, limit: Int = 30, token: String? = null, options: DownloadOptions = DownloadOptions()): List<GitHubRelease> =
            allAt("$API/repos/$owner/$repo/releases", limit, token, options)

        /** One release from its full API address. [token] only ever goes to api.github.com. */
        suspend fun latestAt(url: String, token: String? = null, options: DownloadOptions = DownloadOptions()): GitHubRelease {
            val body = Download.text(url, asking(url, token, options))
            return decoding(url) { decode(JSONObject(body)) }
        }

        suspend fun allAt(url: String, limit: Int = 30, token: String? = null, options: DownloadOptions = DownloadOptions()): List<GitHubRelease> {
            if (limit <= 0) return emptyList()
            val releases = ArrayList<GitHubRelease>()
            var next: String? = "$url?per_page=${limit.coerceAtMost(100)}"
            while (next != null && releases.size < limit) {
                val page: String = next
                val response = Download.response(page, asking(page, token, options))
                val batch = decoding(page) { JSONArray(response.body).let { list -> List(list.length()) { decode(list.getJSONObject(it)) } } }
                if (batch.isEmpty()) break
                releases += batch
                next = response.link?.let { NEXT.find(it) }?.groupValues?.get(1)
            }
            return releases.take(limit)
        }

        private fun asking(url: String, token: String?, options: DownloadOptions): DownloadOptions {
            val headers = HashMap(options.headers)
            headers.putIfAbsent("Accept", "application/vnd.github+json")
            if (!token.isNullOrBlank() && url.startsWith("$API/")) headers["Authorization"] = "Bearer $token"
            return options.copy(headers = headers)
        }

        private inline fun <T> decoding(url: String, body: () -> T): T = try {
            body()
        } catch (error: JSONException) {
            throw DownloadException.BadResponse(url, error)
        }

        internal fun decode(json: JSONObject): GitHubRelease {
            val tag = json.getString("tag_name")
            val assets = json.optJSONArray("assets") ?: JSONArray()
            return GitHubRelease(
                tag = tag,
                name = json.text("name").ifEmpty { tag },
                notes = json.text("body").replace("\r\n", "\n"),
                page = json.text("html_url"),
                published = runCatching { Instant.parse(json.text("published_at")) }.getOrNull(),
                isPrerelease = json.optBoolean("prerelease"),
                isDraft = json.optBoolean("draft"),
                assets = List(assets.length()) { index ->
                    val asset = assets.getJSONObject(index)
                    Asset(
                        name = asset.getString("name"),
                        url = asset.getString("browser_download_url"),
                        size = asset.optLong("size"),
                        sha256 = Sha256.normalized(asset.text("digest")),
                        contentType = asset.text("content_type").ifEmpty { null },
                    )
                },
            )
        }

        /** optString gives "null", the word, for a null. */
        private fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key)
    }
}
