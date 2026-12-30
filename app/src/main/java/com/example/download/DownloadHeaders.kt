package com.example.download

import com.example.data.network.MovieBoxWebContract

/**
 * Request headers for stream downloads. Keep MovieBox defaults aligned with
 * PlayerScreen's ExoPlayer request headers so CDN requests use the same contract.
 */
object DownloadHeaders {
    const val MOVIEBOX_UA = "MovieBoxPro/16.2.1 (Android 14; com.community.mbox.in)"
    const val ANIFAM_UA = "okhttp/4.12.0"
    const val CASTLE_UA = "okhttp/4.9.0"

    private val ANIFAM_HOSTS = listOf(
        "anifam", "zokoanime", "dramahot", "shiora", "embermeadow", "megaplay",
        "laggedduringcutscene", "anipixcdn"
    )

    private val CASTLE_HOSTS = listOf(
        "fcxmb.com", "hls_mps", "hwnou.com"
    )

    fun isAniFamUrl(url: String): Boolean =
        ANIFAM_HOSTS.any { url.contains(it, ignoreCase = true) }

    fun isCastleUrl(url: String): Boolean =
        CASTLE_HOSTS.any { url.contains(it, ignoreCase = true) }

    fun defaultUserAgent(url: String): String = when {
        isCastleUrl(url) -> CASTLE_UA
        isAniFamUrl(url) -> ANIFAM_UA
        else -> MovieBoxWebContract.MEDIA_UA
    }

    fun build(cookies: String, defaultUserAgent: String): MutableMap<String, String> {
        val headers = linkedMapOf("User-Agent" to defaultUserAgent)
        val isMovieBoxRequest = defaultUserAgent == MovieBoxWebContract.MEDIA_UA
        if (isMovieBoxRequest) {
            headers["Referer"] = "${MovieBoxWebContract.ORIGIN}/"
            headers["Origin"] = MovieBoxWebContract.ORIGIN
        }

        if (cookies.isNotBlank()) {
            val extraCookies = mutableListOf<String>()
            cookies.split(";").forEach { rawPair ->
                val pair = rawPair.trim()
                if (pair.isNotEmpty()) {
                    val separator = pair.indexOf('=')
                    if (separator > 0) {
                        val key = pair.substring(0, separator).trim()
                        val value = pair.substring(separator + 1).trim()
                        when (key.lowercase()) {
                            "user-agent" -> headers["User-Agent"] = value
                            "referer" -> headers["Referer"] = value
                            "origin" -> headers["Origin"] = value
                            "cookie" -> headers["Cookie"] = value
                            else -> extraCookies.add(pair)
                        }
                    } else {
                        extraCookies.add(pair)
                    }
                }
            }
            if (extraCookies.isNotEmpty()) {
                headers["Cookie"] = extraCookies.joinToString("; ")
            }
        }
        return headers
    }
}
