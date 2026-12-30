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

    fun build(
        cookies: String,
        defaultUserAgent: String,
        mediaUrl: String? = null,
        includeMovieBoxDefaults: Boolean = true
    ): MutableMap<String, String> {
        val headers = linkedMapOf("User-Agent" to defaultUserAgent)
        val isMovieBoxRequest = defaultUserAgent == MovieBoxWebContract.MEDIA_UA
        if (isMovieBoxRequest && includeMovieBoxDefaults) {
            // AnyFilm's player contract uses the ZokoAnime origin for this CDN family.
            val isHakunayCdn = mediaUrl?.contains("hakunaymatata", ignoreCase = true) == true
            val origin = if (isHakunayCdn) "https://zokoanime.video" else MovieBoxWebContract.ORIGIN
            headers["Referer"] = "$origin/"
            headers["Origin"] = origin
        }

        if (cookies.isNotBlank()) {
            val cookieValues = mutableListOf<String>()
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
                            "cookie" -> cookieValues.add(value)
                            else -> cookieValues.add(pair)
                        }
                    } else {
                        cookieValues.add(pair)
                    }
                }
            }
            if (cookieValues.isNotEmpty()) {
                headers["Cookie"] = cookieValues.joinToString("; ")
            }
        }
        return headers
    }
}
