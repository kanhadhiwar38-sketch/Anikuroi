package com.example.data.network
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLEncoder
import java.security.MessageDigest

object MovieBoxPlaybackDiagnostics {
 @Volatile private var detailStatus="not requested"
 @Volatile private var searchMatch="not attempted"
 @Volatile private var streamCounts="not parsed"
 @Volatile private var lastUpstreamError="none"
 @Volatile private var lastPlayerError="none"
 @Volatile private var lastHttp429="none"
 @Volatile private var retryCount=0
 @Volatile private var selectedStream="none"
 @Volatile private var retryAfterMs=0L
 fun recordSelectedStream(url:String,quality:String,retries:Int=retryCount){
  val host=runCatching{URI(url).host?:"unknown"}.getOrDefault("unknown")
  val path=runCatching{URI(url).rawPath.orEmpty()}.getOrDefault("")
  retryCount=retries
  selectedStream="quality=$quality host=$host path=$path".take(300)
 }
 fun recordHttp429(url:String,responseHeaders:Map<String,List<String>>,requestHeaders:Map<String,String>,retries:Int=retryCount,selected:String=selectedStream){
  val host=runCatching{URI(url).host?:"unknown"}.getOrDefault("unknown")
  val useful=responseHeaders.filterKeys{key->!key.equals("Set-Cookie",true)&&!key.equals("Set-Cookie2",true)&&!key.equals("Authorization",true)}
  val req="Referer=${requestHeaders.entries.firstOrNull{it.key.equals("Referer",true)}?.value?:"missing"}; Origin=${requestHeaders.entries.firstOrNull{it.key.equals("Origin",true)}?.value?:"missing"}; User-Agent=${requestHeaders.entries.firstOrNull{it.key.equals("User-Agent",true)}?.value?:"missing"}; Cookie=${if(requestHeaders.keys.any{it.equals("Cookie",true)})"present (redacted)" else "none"}"
  retryCount=retries
  selectedStream=selected.take(300)
  retryAfterMs=com.example.download.DownloadHeaders.retryAfterMs(responseHeaders)
  lastHttp429="HTTP 429 host=$host retryCount=$retryCount retryAfterMs=$retryAfterMs selectedStream=$selectedStream responseHeaders=$useful requestHeaders={$req}"
  lastPlayerError=lastHttp429.take(400)
 }
 fun recordDetailStatus(value:String){detailStatus=value.take(240)}
 fun recordSearchMatch(value:String){searchMatch=value.take(240)}
 fun recordStreamCounts(total:Int,rejected:Int,accepted:Int){streamCounts="data.streams=$total accepted=$accepted rejected=$rejected"}
 fun recordUpstreamError(value:String){lastUpstreamError=value.take(400)}
 fun recordPlayerError(value:String){lastPlayerError=value.take(400)}
 fun snapshot(subjectId:String):String="subject=$subjectId; detail=$detailStatus; webSearch=$searchMatch; $streamCounts; retryCount=$retryCount; selectedStream=$selectedStream; retryAfterMs=$retryAfterMs; lastUpstreamError=$lastUpstreamError; lastHttp429=$lastHttp429; lastExoPlayerError=$lastPlayerError"
}

/**
 * MovieBox public web playback contract, ported from the working legacy playback implementation
 * (`core/src/moviebox.rs`).
 *
 * The Android mobile API (`/wefeed-mobile-bff/subject-api/play-info/v2`) now returns only a
 * 23-second anti-piracy placeholder (`macdn.aoneroom.com/.../b164fbfb4347792950bdfbfb563d39d9.mp4`)
 * for normal requests. The public web API returns the real full-length MP4 streams and per-stream
 * captions. Media bytes from that CDN require `Referer: https://movieboxhd.net/`, otherwise the
 * CDN answers HTTP 429.
 */
object MovieBoxWebContract {
    const val WEB_API = "https://h5-api.aoneroom.com"
    const val ORIGIN = "https://movieboxhd.net"
    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    const val MEDIA_UA = "MovieBoxPro/16.2.1 (Android 14; com.community.mbox.in)"
    const val MEDIA_COOKIE = "Referer=https://movieboxhd.net/;Origin=https://movieboxhd.net"

    private val DUMMY_MARKERS = listOf(
        "macdn.aoneroom.com",
        "b164fbfb4347792950bdfbfb563d39d9",
        "please_update",
        "update_app",
    )

    fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { String.format("%02x", it) }
    }

    /** `X-Client-Token` for the web guest session: `<seconds>,<md5(reversed seconds)>`. */
    fun webClientToken(nowMs: Long = System.currentTimeMillis()): String {
        val seconds = (nowMs / 1000L).toString()
        return "$seconds,${md5Hex(seconds.reversed())}"
    }

    /** The known placeholder/preview trap URLs that must never be reported as a full source. */
    fun isPlaceholderUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        if (lower.isEmpty()) return true
        return DUMMY_MARKERS.any { lower.contains(it) }
    }

    fun isPreviewOrPlaceholderUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return isPlaceholderUrl(lower) ||
            lower.contains("/preview/") ||
            lower.contains("/low/") ||
            lower.contains("preview=true") ||
            lower.contains("is_preview=1")
    }

    fun isHttpsUrl(raw: String?): Boolean {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text.length > 4096) return false
        return try {
            val uri = URI(text)
            uri.scheme.equals("https", ignoreCase = true) &&
                !uri.host.isNullOrBlank() &&
                uri.userInfo.isNullOrEmpty()
        } catch (_: Exception) {
            false
        }
    }

    /** Accepts only the provider's own detail path segment, e.g. `call-me-bae-hindi-Ig3hyhM07l4`. */
    fun detailPathFromDetailUrl(detailUrl: String?): String? {
        val raw = detailUrl?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val after = when {
            raw.contains("/detail/") -> raw.substringAfter("/detail/")
            !raw.contains("://") && !raw.contains('/') -> raw
            else -> raw.substringAfterLast('/')
        }
        val path = after.substringBefore('?').substringBefore('#').trim('/')
        if (path.isEmpty() || path.length > 240) return null
        val allowed = path.all { ch ->
            ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '-' || ch == '_'
        }
        return path.takeIf { allowed && it.any { ch -> ch.isLetter() } }
    }

    fun buildPlayPath(subjectId: String, season: Int, episode: Int, detailPath: String): String {
        val se = season.coerceAtLeast(0)
        val ep = episode.coerceAtLeast(0)
        return "/wefeed-h5api-bff/subject/play?subjectId=${encode(subjectId)}&se=$se&ep=$ep" +
            "&detailPath=${encode(detailPath)}&streamSignType=1"
    }

    fun buildCaptionPath(subjectId: String, streamId: String): String =
        "/wefeed-h5api-bff/subject/caption?subjectId=${encode(subjectId)}&id=${encode(streamId)}"

    fun buildSearchPath(): String = "/wefeed-h5api-bff/subject/search"

    fun buildSearchBody(keyword: String): String = JSONObject()
        .put("keyword", keyword)
        .put("page", 1)
        .put("perPage", 24)
        .put("subjectType", 0)
        .toString()

    /** Search terms to try when a title's mobile detail has no `detailUrl`. */
    fun searchKeywords(title: String): List<String> {
        val clean = title.trim()
        if (clean.isEmpty()) return emptyList()
        val withoutTags = clean
            .replace(Regex("\\s*[\\[\\(][^\\]\\)]*[\\]\\)]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return listOf(clean, withoutTags).filter { it.isNotEmpty() }.distinct().take(3)
    }

    /** Exact ID first, then conservative normalized-title matching for CAM/Hindi/dub variants. */
    fun detailPathForSubject(searchResponse:JSONObject,subjectId:String,targetTitle:String?=null,expectedSubjectType:Int?=null):String? {
        val target=subjectId.trim()
        if(target.isEmpty())return null
        val data=searchResponse.optJSONObject("data")
        val items=data?.optJSONArray("items")?:data?.optJSONArray("list")?:return null
        val wanted=normalizedTitleTokens(targetTitle.orEmpty())
        var fallback:Pair<Double,String>?=null
        for(index in 0 until items.length()){
            val item=items.optJSONObject(index)?:continue
            val itemType = item.opt("subjectType").takeUnless { it == null || it == JSONObject.NULL }
                ?: item.opt("type").takeUnless { it == null || it == JSONObject.NULL }
            val parsedType = itemType?.toString()?.toDoubleOrNull()?.toInt()
            if (expectedSubjectType != null && parsedType != null && parsedType != expectedSubjectType) continue
            val id=textId(item.opt("subjectId")).ifEmpty{textId(item.opt("id"))}
            val detail=item.str("detailPath")?:item.str("detailUrl")
            val path=detailPathFromDetailUrl(detail)?:continue
            if(id==target){MovieBoxPlaybackDiagnostics.recordSearchMatch("exact subjectId match");return path}
            val candidateTitle=item.str("title")?:item.str("name")?:item.str("subjectName")?:""
            val candidate=normalizedTitleTokens(candidateTitle)
            if(wanted.isNotEmpty()&&candidate.isNotEmpty()){
                val score=wanted.intersect(candidate).size.toDouble()/maxOf(wanted.size,candidate.size).toDouble()
                val single=wanted.size==1&&candidate.contains(wanted.first())
                if((score>=0.60||single)&&(fallback==null||score>fallback!!.first))fallback=score to path
            }
        }
        val match=fallback
        if(match!=null){MovieBoxPlaybackDiagnostics.recordSearchMatch("normalized title match; subjectId variant; score=${match.first}");return match.second}
        MovieBoxPlaybackDiagnostics.recordSearchMatch("no exact subjectId or safe title match")
        return null
    }
    private fun normalizedTitleTokens(raw:String):Set<String>{
        val clean=raw.lowercase()
            .replace(Regex("""\[[^]]*]|\([^)]*\)""")," ")
            .replace(Regex("""\b(cam|hdcam|hindi|english|dual audio|dubbed|dub|subbed|sub|uncut|proper|webrip|web-dl|hdrip|480p|720p|1080p|2160p)\b""")," ")
            .replace(Regex("""[^a-z0-9]+""")," ").trim()
        return clean.split(Regex("""\s+""")).filter{it.length>=2}.toSet()
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    fun parsePlay(root: JSONObject, season: Int = 0, episode: Int = 0): MovieBoxWebPlay {
        if (root.has("code")) {
            val code = root.opt("code")?.toString()?.toIntOrNull()
            if (code != null && code != 0 && code != 200) {
                return MovieBoxWebPlay(emptyList(), emptyList())
            }
        }
        val data = root.optJSONObject("data") ?: root
        if (data.has("hasResource") && !data.optBoolean("hasResource", true)) {
            return MovieBoxWebPlay(emptyList(), emptyList())
        }
        if (flagTrue(data, "limited") || flagTrue(data, "vipLocked")) {
            return MovieBoxWebPlay(emptyList(), emptyList(), restricted = true)
        }
        val array=data.optJSONArray("streams") ?: data.optJSONArray("streamList")
            ?: data.optJSONArray("resources") ?: data.optJSONArray("list")
            ?: run { MovieBoxPlaybackDiagnostics.recordStreamCounts(0,0,0); return MovieBoxWebPlay(emptyList(),emptyList()) }
        val streams=mutableListOf<MovieBoxWebStream>()
        var rejected=0
        for(index in 0 until array.length()){
            val stream=array.optJSONObject(index)
            if(stream==null){rejected++;continue}
            if (flagTrue(stream,"vipLocked") || flagTrue(stream,"isVipLocked") ||
                flagTrue(stream,"isLocked") || flagTrue(stream,"needVip") || flagTrue(stream,"vipOnly") ||
                hasDrm(stream.opt("drm")) || hasDrm(stream.opt("drmType")) || flagTrue(stream,"drmProtected")) {
                rejected++; continue
            }
            if(episodeMismatch(stream,season,episode)){rejected++;continue}
            val rawUrl=stream.str("url")?:stream.str("playUrl")?:stream.str("src")?:stream.str("downloadUrl")
            if(rawUrl.isNullOrBlank()){rejected++;continue}
            val url=rawUrl.trim()
            if(!isHttpsUrl(url)||isPreviewOrPlaceholderUrl(url)){rejected++;continue}
            if(streams.any{it.url==url}){rejected++;continue}
            val resolution = resolutionOf(stream)
            val label = resolution?.let { "${it}p" }
                ?: stream.str("quality")?.trim()?.takeIf { it.isNotEmpty() }
                ?: stream.str("label")?.trim()?.takeIf { it.isNotEmpty() }
                ?: "Source"
            val id = textId(stream.opt("id"))
            val size = stream.str("size") ?: resolution?.let { "${it}p" } ?: ""
            // Preserve only explicit upstream media request headers. The app never
            // manufactures cookies; these values are passed through to the data source.
            val mediaHeaders = stream.optJSONObject("headers")
                ?: stream.optJSONObject("requestHeaders")
            val headerDirectives = mediaHeaders?.let { headers ->
                val allowed = setOf("user-agent", "referer", "origin", "cookie")
                headers.keys().asSequence().mapNotNull { key ->
                    val value = headers.opt(key)?.toString()?.trim().orEmpty()
                    if (key.lowercase() in allowed && value.isNotEmpty() &&
                        !value.contains('\n') && !value.contains('\r') &&
                        (key.equals("cookie", ignoreCase = true) || !value.contains(';'))
                    ) "${key}=${value}" else null
                }.toList()
            }.orEmpty()
            val upstreamCookie = stream.str("cookie") ?: stream.str("signCookie") ?: ""
            val preservedMediaHeaders = (listOf(upstreamCookie).filter { it.isNotBlank() } + headerDirectives)
                .joinToString("; ")
            streams.add(
                MovieBoxWebStream(
                    id = id,
                    url = url,
                    quality = label,
                    resolution = resolution ?: 0,
                    size = size,
                    cookie = preservedMediaHeaders,
                )
            )
        }
        // Keep every valid resolved entry: a later CDN host may still be healthy
        // when the preferred host is rate-limited.
        val ordered = streams.sortedWith(
            compareByDescending<MovieBoxWebStream> { it.resolution }
                .thenByDescending { it.size.toLongOrNull() ?: 0L }
        )
        MovieBoxPlaybackDiagnostics.recordStreamCounts(array.length(),rejected,ordered.size)
        return MovieBoxWebPlay(ordered,emptyList(),candidateCount=array.length(),rejectedCount=rejected)
    }

    fun parseCaptions(root: JSONObject): List<MovieBoxWebCaption> {
        val data = root.optJSONObject("data") ?: root
        val array = data.optJSONArray("captions") ?: return emptyList()
        val captions = mutableListOf<MovieBoxWebCaption>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val url = (item.str("url") ?: item.str("src"))?.trim().orEmpty()
            if (!isHttpsUrl(url)) continue
            if (captions.any { it.url == url }) continue
            val lan = item.str("lan") ?: item.str("lang") ?: item.str("language") ?: "und"
            val lanName = item.str("lanName")?.trim()?.takeIf { it.isNotEmpty() }
                ?: item.str("label")?.trim()?.takeIf { it.isNotEmpty() }
                ?: item.str("name")?.trim()?.takeIf { it.isNotEmpty() }
                ?: lan
            captions.add(MovieBoxWebCaption(lan = lan, lanName = lanName, url = url))
        }
        return captions
    }

    private fun JSONObject.str(key: String): String? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key)
        if (value == null || value == JSONObject.NULL) return null
        return value.toString()
    }

    private fun textId(value: Any?): String {
        if (value == null || value == JSONObject.NULL) return ""
        val text = if (value is Number) {
            val longValue = value.toLong()
            if (longValue != 0L || value.toDouble() == 0.0) longValue.toString() else value.toString()
        } else {
            value.toString().trim()
        }
        return text.takeIf { it.isNotEmpty() && it.length <= 64 && it.all { ch -> ch in '0'..'9' } } ?: ""
    }

    private fun flagTrue(obj: JSONObject, key: String): Boolean {
        if (!obj.has(key) || obj.isNull(key)) return false
        val value = obj.opt(key) ?: return false
        return when (value) {
            is Boolean -> value
            is Number -> value.toInt() == 1
            else -> value.toString().trim().equals("true", ignoreCase = true)
        }
    }

    private fun hasDrm(value: Any?): Boolean {
        if (value == null || value == JSONObject.NULL) return false
        return when (value) {
            is Boolean -> value
            is Number -> value.toInt() != 0
            is String -> value.trim().lowercase() !in setOf("", "false", "0", "none", "null", "off")
            else -> true
        }
    }

    private fun episodeMismatch(stream: JSONObject, season: Int, episode: Int): Boolean {
        if (episode > 0) {
            val ep = number(stream, "episode", "episodeNumber", "ep")
            if (ep != null && ep != episode) return true
        }
        if (season > 0) {
            val se = number(stream, "season", "seasonNumber", "se")
            if (se != null && se != season) return true
        }
        return false
    }

    private fun number(stream: JSONObject, vararg keys: String): Int? {
        for (key in keys) {
            if (!stream.has(key) || stream.isNull(key)) continue
            val value = stream.opt(key) ?: continue
            when (value) {
                is Number -> return value.toInt()
                is String -> value.trim().toDoubleOrNull()?.let { return it.toInt() }
            }
        }
        return null
    }

    private fun resolutionOf(stream: JSONObject): Int? {
        number(stream, "resolution")?.takeIf { it in 1..4320 }?.let { return it }
        stream.str("resolutions")?.let { raw ->
            val best = raw.split(',')
                .mapNotNull { part -> part.trim().trimEnd('p', 'P').toIntOrNull() }
                .filter { it in 1..4320 }
                .maxOrNull()
            if (best != null) return best
        }
        (stream.opt("resolutions") as? JSONArray)?.let { array ->
            val best = (0 until array.length())
                .mapNotNull { i -> array.optInt(i, 0).takeIf { it in 1..4320 } }
                .maxOrNull()
            if (best != null) return best
        }
        stream.str("quality")?.trim()?.trimEnd('p', 'P')?.toIntOrNull()
            ?.takeIf { it in 1..4320 }?.let { return it }
        number(stream, "height")?.takeIf { it in 1..4320 }?.let { return it }
        return null
    }
}

data class MovieBoxWebStream(
    val id: String,
    val url: String,
    val quality: String,
    val resolution: Int,
    val size: String,
    val cookie: String = "",
)

data class MovieBoxWebCaption(val lan: String, val lanName: String, val url: String)

data class MovieBoxWebPlay(
    val streams:List<MovieBoxWebStream>,
    val captions:List<MovieBoxWebCaption>,
    val restricted:Boolean=false,
    val candidateCount:Int=0,
    val rejectedCount:Int=0,
)

// Public web resolver with guest-token bootstrap and one refresh retry.
// Kept as the single bridge used by MovieRepository for MovieBox fallback playback.
object MovieBoxWebPlaybackClient {
    @Volatile private var bearerToken: String? = null
    @Volatile private var bearerExpiresAt = 0L

    private val client: okhttp3.OkHttpClient by lazy {
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
            .writeTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    private fun guestBearer(force: Boolean = false): String? {
        if (!force) {
            bearerToken?.takeIf { System.currentTimeMillis() < bearerExpiresAt }?.let { return it }
        }
        return try {
            val request = okhttp3.Request.Builder()
                .url(MovieBoxWebContract.WEB_API + "/wefeed-h5api-bff/home")
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .header("X-Client-Info", "{\"timezone\":\"Asia/Kolkata\"}")
                .header("X-Request-Lang", "en")
                .header("x-site-domain", "")
                .header("Referer", MovieBoxWebContract.ORIGIN + "/")
                .header("Origin", MovieBoxWebContract.ORIGIN)
                .header("User-Agent", MovieBoxWebContract.USER_AGENT)
                .header("X-Client-Token", MovieBoxWebContract.webClientToken())
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    MovieBoxPlaybackDiagnostics.recordUpstreamError("web guest bootstrap HTTP ${response.code}")
                    return null
                }
                val token = try {
                    JSONObject(response.header("x-user").orEmpty()).optString("token")
                } catch (_: Exception) {
                    ""
                }
                if (token.isBlank()) {
                    MovieBoxPlaybackDiagnostics.recordUpstreamError("web guest bootstrap missing x-user token")
                    return null
                }
                bearerToken = token
                bearerExpiresAt = System.currentTimeMillis() + 30 * 60 * 1000L
                token
            }
        } catch (e: Exception) {
            MovieBoxPlaybackDiagnostics.recordUpstreamError(
                "web guest bootstrap ${e.javaClass.simpleName}: ${e.message}"
            )
            null
        }
    }

    fun resolve(
        subjectId: String,
        title: String,
        detailUrl: String?,
        season: Int,
        episode: Int,
        forceFresh: Boolean = false,
        expectedSubjectType: Int = 0
    ): com.example.data.model.PlayInfo? {
        val safeId = subjectId.trim()
        if (safeId.isEmpty()) return null

        fun request(
            path: String,
            method: String = "GET",
            body: String? = null,
            detailPath: String? = null
        ): JSONObject? {
            var bearer = guestBearer(forceFresh)
            for (attempt in 0..1) {
                try {
                    val builder = okhttp3.Request.Builder()
                        .url(MovieBoxWebContract.WEB_API + path)
                        .header("Accept", "application/json")
                        .header("Content-Type", "application/json")
                        .header("X-Client-Info", "{\"timezone\":\"Asia/Kolkata\"}")
                        .header("X-Request-Lang", "en")
                        .header("x-site-domain", "")
                        .header(
                            "Referer",
                            if (detailPath.isNullOrBlank()) MovieBoxWebContract.ORIGIN + "/"
                            else MovieBoxWebContract.ORIGIN + "/detail/" + detailPath
                        )
                        .header("Origin", MovieBoxWebContract.ORIGIN)
                        .header("User-Agent", MovieBoxWebContract.USER_AGENT)
                    if (!bearer.isNullOrBlank()) builder.header("Authorization", "Bearer $bearer")
                    if (method == "POST") {
                        builder.post(
                            (body ?: "{}").toRequestBody("application/json; charset=utf-8".toMediaType())
                        )
                    }
                    client.newCall(builder.build()).execute().use { response ->
                        val text = response.body?.string().orEmpty()
                        val expired = response.code == 401 ||
                            text.contains("JWT token has expired", ignoreCase = true) ||
                            text.contains("\"code\":401") ||
                            text.contains("\"code\": 401")
                        if (expired && attempt == 0) {
                            bearer = guestBearer(true)
                            if (bearer.isNullOrBlank()) {
                                MovieBoxPlaybackDiagnostics.recordUpstreamError(
                                    "web API HTTP ${response.code}; token refresh failed"
                                )
                                return null
                            }
                        } else {
                            if (!response.isSuccessful) {
                                MovieBoxPlaybackDiagnostics.recordUpstreamError(
                                    "web API HTTP ${response.code} for ${path.substringBefore('?')}"
                                )
                                return null
                            }
                            if (text.isBlank() || text.length > 4 * 1024 * 1024) {
                                MovieBoxPlaybackDiagnostics.recordUpstreamError(
                                    "web API empty/oversized body for ${path.substringBefore('?')}"
                                )
                                return null
                            }
                            return JSONObject(text)
                        }
                    }
                } catch (e: Exception) {
                    MovieBoxPlaybackDiagnostics.recordUpstreamError(
                        "web API ${path.substringBefore('?')}: ${e.javaClass.simpleName}: ${e.message}"
                    )
                    return null
                }
            }
            return null
        }

        var detailPath = if (forceFresh) null else MovieBoxWebContract.detailPathFromDetailUrl(detailUrl)
        if (detailPath != null) MovieBoxPlaybackDiagnostics.recordSearchMatch("detailUrl supplied")
        if (detailPath == null) {
            for (keyword in MovieBoxWebContract.searchKeywords(title)) {
                val search = request(
                    MovieBoxWebContract.buildSearchPath(),
                    "POST",
                    MovieBoxWebContract.buildSearchBody(keyword)
                ) ?: continue
                detailPath = MovieBoxWebContract.detailPathForSubject(
                    search, safeId, title, expectedSubjectType
                )
                if (detailPath != null) break
            }
        }
        val resolvedDetailPath = detailPath ?: run {
            MovieBoxPlaybackDiagnostics.recordSearchMatch("no detailPath found for subject/title")
            return null
        }
        val playJson = request(
            MovieBoxWebContract.buildPlayPath(safeId, season, episode, resolvedDetailPath),
            detailPath = resolvedDetailPath
        ) ?: return null
        val parsed = MovieBoxWebContract.parsePlay(playJson, season, episode)
        if (parsed.streams.isEmpty()) {
            MovieBoxPlaybackDiagnostics.recordStreamCounts(parsed.candidateCount, parsed.rejectedCount, 0)
            val apiCode = playJson.opt("code")?.toString() ?: "missing"
            MovieBoxPlaybackDiagnostics.recordUpstreamError(
                "web play API code=$apiCode restricted=${parsed.restricted}; no accepted streams"
            )
            return null
        }
        val streams = parsed.streams.map {
            com.example.data.model.StreamItem(
                quality = it.quality,
                url = it.url,
                size = it.size,
                // Leave absent media cookies empty. Player/download data sources apply
                // host-specific default headers; injecting the generic MovieBox directive
                // here would override the hakunaymatata CDN's ZokoAnime origin policy.
                cookie = it.cookie
            )
        }
        val captions = MovieBoxWebContract.parseCaptions(playJson).map {
            com.example.data.model.SubtitleItem(language = it.lanName, url = it.url)
        }
        return com.example.data.model.PlayInfo(streamList = streams, subTitleList = captions)
    }
}

