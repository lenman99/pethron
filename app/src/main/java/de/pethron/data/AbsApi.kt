package de.pethron.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Audiobookshelf connection, stored per Emby user. */
class AbsStore(context: Context, private val session: SessionStore) {
    private val sp = context.getSharedPreferences("abs", Context.MODE_PRIVATE)
    private fun k(name: String) = "${session.userId}_$name"

    var url: String
        get() = sp.getString(k("url"), "") ?: ""
        set(v) = sp.edit().putString(k("url"), v).apply()
    var token: String
        get() = SecretBox.get(sp, k("token"))
        set(v) = SecretBox.put(sp, k("token"), v)

    var refreshToken: String
        get() = SecretBox.get(sp, k("refresh"))
        set(v) = SecretBox.put(sp, k("refresh"), v)

    val configured get() = session.userId.isNotEmpty() && url.isNotEmpty() && token.isNotEmpty()
}

class AbsLibrary(val id: String, val name: String, val isPodcast: Boolean)

class AbsItem(
    val id: String,
    val title: String,
    val author: String?,
    val duration: Double,
    val isPodcast: Boolean,
    val progress: Float = 0f,
)

class AbsSeries(val id: String, val name: String, val books: List<AbsItem>)

class AbsChapter(val title: String, val start: Double, val end: Double)

class AbsEpisode(val id: String, val title: String, val duration: Double, val progress: Float, val finished: Boolean)

class AbsDetail(
    val item: AbsItem,
    val libraryId: String?,
    val seriesId: String?,
    val seriesLabel: String?,
    val narrator: String?,
    val description: String?,
    val chapters: List<AbsChapter>,
    val episodes: List<AbsEpisode>,
    val currentTime: Double,
    val finished: Boolean,
)

class AbsTrack(val url: String, val startOffset: Double, val duration: Double)

class AbsPlay(
    val sessionId: String,
    val title: String,
    val author: String?,
    val tracks: List<AbsTrack>,
    val chapters: List<AbsChapter>,
    val duration: Double,
    val startTime: Double,
)

class AbsApi(private val store: AbsStore, private val deviceId: () -> String) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()

    val configured get() = store.configured
    suspend fun ping() { call("GET", "/ping") }
    val url get() = store.url

    fun disconnect() { store.url = ""; store.token = ""; store.refreshToken = "" }

    private fun normalize(input: String): String = Net.normalizeServer(input)

    /** Credentials for the Audiobookshelf server only (media playback and covers). */
    fun authRules(): List<AuthRule> = listOf(AuthRule(Net.origin(store.url), "Authorization", "Bearer ${store.token}"))

    private val refreshLock = kotlinx.coroutines.sync.Mutex()

    /** Newer servers hand out short-lived access tokens plus a refresh token; trade the latter for a new pair. */
    private suspend fun refresh(failed: String): Boolean = refreshLock.withLock {
        if (store.token != failed) return@withLock true // another call already refreshed
        val rt = store.refreshToken
        if (rt.isEmpty()) return@withLock false
        runCatching {
            val o = request("POST", "/auth/refresh", emptyMap(), null, store.url, "", mapOf("x-refresh-token" to rt)) as? JsonObject
            val user = o?.get("user") as? JsonObject
            val at = (user?.get("accessToken") as? JsonPrimitive)?.contentOrNull ?: return@runCatching false
            store.token = at
            (user["refreshToken"] as? JsonPrimitive)?.contentOrNull?.let { store.refreshToken = it }
            true
        }.getOrDefault(false)
    }

    private suspend fun call(
        method: String, path: String, params: Map<String, String> = emptyMap(), body: JsonElement? = null,
        base: String = store.url, token: String = store.token,
    ): JsonElement = try {
        request(method, path, params, body, base, token)
    } catch (e: HttpStatusException) {
        if (e.code == 401 && token.isNotEmpty() && base == store.url && refresh(token)) request(method, path, params, body, base, store.token) else throw e
    }

    private class HttpStatusException(val code: Int, msg: String) : IOException(msg)

    private suspend fun request(
        method: String, path: String, params: Map<String, String>, body: JsonElement?,
        base: String, token: String, headers: Map<String, String> = emptyMap(),
    ): JsonElement = withContext(Dispatchers.IO) {
        val u = (base + path).toHttpUrl().newBuilder().apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        val b = Request.Builder().url(u).apply { if (token.isNotEmpty()) header("Authorization", "Bearer $token") }
        headers.forEach { (k, v) -> b.header(k, v) }
        val req = if (method == "POST") b.post((body?.toString() ?: "{}").toRequestBody("application/json".toMediaType())).build() else b.get().build()
        client.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw HttpStatusException(r.code, "HTTP ${r.code}" + if (text.isNotBlank() && text.length < 120) ": $text" else "")
            if (text.isBlank() || !text.trimStart().startsWith("{") && !text.trimStart().startsWith("[")) JsonNull else Json.parseToJsonElement(text)
        }
    }

    suspend fun connectWithLogin(server: String, user: String, password: String) {
        var base = normalize(server)
        val body = buildJsonObject { put("username", user); put("password", password) }
        val hdr = mapOf("x-return-tokens" to "true")
        var r = request("POST", "/login", emptyMap(), body, base, "", hdr)
        // A http->https redirect turns the POST into a GET and yields no JSON; retry directly with https.
        if (r !is JsonObject && base.startsWith("http://")) {
            val https = "https://" + base.removePrefix("http://")
            val r2 = runCatching { request("POST", "/login", emptyMap(), body, https, "", hdr) }
            // A real answer from the https server (e.g. 401 for wrong credentials) is more useful than the redirect symptom.
            r2.exceptionOrNull()?.let { throw it }
            val v = r2.getOrNull()
            if (v is JsonObject) { r = v; base = https }
        }
        val user = (r as? JsonObject)?.get("user") as? JsonObject
        // Newer servers return accessToken/refreshToken, older ones a permanent token.
        val token = listOf("accessToken", "token").firstNotNullOfOrNull { (user?.get(it) as? JsonPrimitive)?.contentOrNull }
            ?: throw IOException("Keine gültige Antwort vom Server – URL prüfen (evtl. https:// oder Port angeben)")
        store.url = base; store.token = token
        store.refreshToken = (user?.get("refreshToken") as? JsonPrimitive)?.contentOrNull.orEmpty()
    }

    suspend fun connectWithToken(server: String, token: String) {
        val base = normalize(server)
        call("GET", "/api/me", base = base, token = token.trim())
        store.url = base; store.token = token.trim()
        store.refreshToken = ""
    }

    private fun str(o: JsonObject?, k: String) = (o?.get(k) as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
    private fun num(o: JsonObject?, k: String) = (o?.get(k) as? JsonPrimitive)?.doubleOrNull

    private fun parseItem(o: JsonObject, progress: Float = 0f): AbsItem {
        val media = o["media"] as? JsonObject
        val meta = media?.get("metadata") as? JsonObject
        val recent = o["recentEpisode"] as? JsonObject
        val podcast = (o["mediaType"] as? JsonPrimitive)?.contentOrNull == "podcast"
        return AbsItem(
            id = str(o, "id").orEmpty(),
            title = recent?.let { str(it, "title") } ?: str(meta, "title").orEmpty(),
            author = if (podcast) str(meta, "author") else str(meta, "authorName") ?: str(meta, "author"),
            duration = num(media, "duration") ?: 0.0,
            isPodcast = podcast,
            progress = progress,
        )
    }

    suspend fun libraries(): List<AbsLibrary> =
        call("GET", "/api/libraries").jsonObject["libraries"]?.jsonArray.orEmpty().map {
            val o = it.jsonObject
            AbsLibrary(str(o, "id").orEmpty(), str(o, "name").orEmpty(), str(o, "mediaType") == "podcast")
        }

    private suspend fun progressMap(): Map<String, Float> = runCatching {
        call("GET", "/api/me").jsonObject["mediaProgress"]?.jsonArray.orEmpty().associate {
            val o = it.jsonObject
            (str(o, "libraryItemId").orEmpty() + (str(o, "episodeId") ?: "")) to (num(o, "progress")?.toFloat() ?: 0f)
        }
    }.getOrDefault(emptyMap())

    suspend fun items(libraryId: String, query: String = ""): List<AbsItem> {
        val progress = progressMap()
        if (query.isNotBlank()) {
            val o = call("GET", "/api/libraries/$libraryId/search", mapOf("q" to query, "limit" to "40")).jsonObject
            return (o["book"]?.jsonArray.orEmpty() + o["podcast"]?.jsonArray.orEmpty()).mapNotNull {
                (it.jsonObject["libraryItem"] as? JsonObject)?.let { li -> parseItem(li, progress[str(li, "id")] ?: 0f) }
            }
        }
        val o = call("GET", "/api/libraries/$libraryId/items", mapOf("limit" to "200", "sort" to "media.metadata.title", "minified" to "1")).jsonObject
        return o["results"]?.jsonArray.orEmpty().map { parseItem(it.jsonObject, progress[str(it.jsonObject, "id")] ?: 0f) }
    }

    suspend fun series(libraryId: String): List<AbsSeries> {
        val progress = progressMap()
        val o = call("GET", "/api/libraries/$libraryId/series", mapOf("limit" to "500", "sort" to "name", "minified" to "1")).jsonObject
        return o["results"]?.jsonArray.orEmpty().mapNotNull {
            val so = it.jsonObject
            fun seq(b: JsonObject): Double {
                val v = b["seriesSequence"]
                val txt = if (v is JsonObject) str(v, "sequence") else (v as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.contentOrNull
                return txt?.toDoubleOrNull() ?: Double.MAX_VALUE
            }
            val books = so["books"]?.jsonArray.orEmpty().map { b -> b.jsonObject }.sortedBy { b -> seq(b) }
                .map { b -> parseItem(b, progress[str(b, "id")] ?: 0f) }
            if (books.isEmpty()) null else AbsSeries(str(so, "id").orEmpty(), str(so, "name").orEmpty(), books)
        }
    }

    /** For every series whose latest finished book is followed by an untouched one, that next book. */
    suspend fun nextInSeries(libraryId: String): List<AbsItem> =
        series(libraryId).mapNotNull { s ->
            val last = s.books.indexOfLast { it.progress >= 0.97f }
            s.books.getOrNull(last + 1)?.takeIf { last >= 0 && it.progress < 0.01f }
        }

    suspend fun seriesById(libraryId: String, seriesId: String): AbsSeries? = series(libraryId).firstOrNull { it.id == seriesId }

    suspend fun inProgress(): List<AbsItem> {
        val progress = progressMap()
        return call("GET", "/api/me/items-in-progress").jsonObject["libraryItems"]?.jsonArray.orEmpty().map {
            val o = it.jsonObject
            val key = str(o, "id").orEmpty() + ((o["recentEpisode"] as? JsonObject)?.let { e -> str(e, "id") } ?: "")
            parseItem(o, progress[key] ?: 0f)
        }
    }

    private fun parseChapters(a: JsonArray?) = a.orEmpty().map {
        val o = it.jsonObject
        AbsChapter(str(o, "title").orEmpty(), num(o, "start") ?: 0.0, num(o, "end") ?: 0.0)
    }

    suspend fun detail(id: String): AbsDetail {
        val o = call("GET", "/api/items/$id", mapOf("expanded" to "1", "include" to "progress")).jsonObject
        val media = o["media"] as? JsonObject
        val meta = media?.get("metadata") as? JsonObject
        val prog = o["userMediaProgress"] as? JsonObject
        val episodes = media?.get("episodes")?.jsonArray.orEmpty().map {
            val e = it.jsonObject
            val eid = str(e, "id").orEmpty()
            val ep = runCatching { call("GET", "/api/me/progress/$id/$eid").jsonObject }.getOrNull()
            AbsEpisode(
                eid, str(e, "title").orEmpty(),
                num(e, "duration") ?: num(e["audioFile"] as? JsonObject, "duration") ?: 0.0,
                num(ep, "progress")?.toFloat() ?: 0f,
                (ep?.get("isFinished") as? JsonPrimitive)?.booleanOrNull == true,
            )
        }.reversed()
        val ser = (meta?.get("series") as? JsonArray)?.firstOrNull()?.let { it as? JsonObject }
        return AbsDetail(
            item = parseItem(o, num(prog, "progress")?.toFloat() ?: 0f),
            libraryId = str(o, "libraryId"),
            seriesId = str(ser, "id"),
            seriesLabel = ser?.let { str(it, "name") + (str(it, "sequence")?.takeIf { q -> q.isNotBlank() }?.let { q -> " · Band $q" } ?: "") },
            narrator = str(meta, "narratorName"),
            description = str(meta, "description"),
            chapters = parseChapters(media?.get("chapters") as? JsonArray),
            episodes = episodes,
            currentTime = num(prog, "currentTime") ?: 0.0,
            finished = (prog?.get("isFinished") as? JsonPrimitive)?.booleanOrNull == true,
        )
    }

    suspend fun startPlay(id: String, episodeId: String? = null): AbsPlay {
        val body = buildJsonObject {
            put("deviceInfo", buildJsonObject { put("clientName", "Pethron"); put("deviceId", deviceId()) })
            put("forceDirectPlay", true)
            put("forceTranscode", false)
            put("supportedMimeTypes", buildJsonArray {
                listOf("audio/flac", "audio/mpeg", "audio/mp4", "audio/aac", "audio/ogg", "audio/opus", "audio/x-m4b", "audio/x-m4a").forEach { add(JsonPrimitive(it)) }
            })
        }
        val path = "/api/items/$id/play" + (episodeId?.let { "/$it" } ?: "")
        val o = call("POST", path, body = body).jsonObject
        val tracks = o["audioTracks"]?.jsonArray.orEmpty().map {
            val t = it.jsonObject
            AbsTrack(
                store.url + str(t, "contentUrl").orEmpty(),
                num(t, "startOffset") ?: 0.0, num(t, "duration") ?: 0.0,
            )
        }
        if (tracks.isEmpty()) throw IOException("Keine Audiodateien")
        return AbsPlay(
            sessionId = str(o, "id").orEmpty(),
            title = str(o, "displayTitle").orEmpty(),
            author = str(o, "displayAuthor"),
            tracks = tracks,
            chapters = parseChapters(o["chapters"] as? JsonArray),
            duration = num(o, "duration") ?: tracks.sumOf { it.duration },
            startTime = num(o, "currentTime") ?: 0.0,
        )
    }

    suspend fun sync(sessionId: String, currentTime: Double, listened: Double, duration: Double, close: Boolean = false) {
        val body = buildJsonObject { put("currentTime", currentTime); put("timeListened", listened); put("duration", duration) }
        runCatching { call("POST", "/api/session/$sessionId/" + if (close) "close" else "sync", body = body) }
    }

    fun coverUrl(id: String, width: Int = 400) = "${store.url}/api/items/$id/cover?width=$width"
}
