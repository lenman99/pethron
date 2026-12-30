package de.pethron.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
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

/** Seerr connection per Emby user, so every user can optionally connect their own account. */
class SeerrStore(context: Context, private val session: SessionStore) {
    private val sp = context.getSharedPreferences("seerr", Context.MODE_PRIVATE)
    private fun k(name: String) = "${session.userId}_$name"

    var url: String
        get() = sp.getString(k("url"), "") ?: ""
        set(v) = sp.edit().putString(k("url"), v).apply()
    var apiKey: String
        get() = SecretBox.get(sp, k("key"))
        set(v) = SecretBox.put(sp, k("key"), v)
    var cookie: String
        get() = SecretBox.get(sp, k("cookie"))
        set(v) = SecretBox.put(sp, k("cookie"), v)

    val configured get() = session.userId.isNotEmpty() && url.isNotEmpty() && (apiKey.isNotEmpty() || cookie.isNotEmpty())

    fun clear() { url = ""; apiKey = ""; cookie = "" }
}

data class SeerrItem(
    val id: Int,
    val type: String, // "movie" | "tv"
    val title: String,
    val year: String?,
    val overview: String?,
    val posterPath: String?,
    val status: Int, // media status: 1 unknown, 2 pending, 3 processing, 4 partially available, 5 available
) {
    val statusLabel: String? get() = when (status) {
        2, 3 -> "Angefragt"; 4 -> "Teilweise verfügbar"; 5 -> "Verfügbar"; else -> null
    }
    /** Badge colour: requested red, partially available yellow, available green. */
    val statusColor: Long get() = when (status) { 4 -> 0xFFFFC107; 5 -> 0xFF43A047; else -> 0xFFE53935 }
    val posterUrl: String? get() = posterPath?.let { "https://image.tmdb.org/t/p/w342$it" }
}

class SeerrRequest(
    val id: Int, val status: Int, val type: String, val tmdbId: Int, val user: String, val item: SeerrItem?,
    val mediaStatus: Int = 1, // media status from the request: 4 partial, 5 available
) {
    val statusLabel get() = when {
        status == 3 -> "Abgelehnt"
        mediaStatus == 5 -> "Verfügbar"
        mediaStatus == 4 -> "Teilweise verfügbar"
        else -> "Angefragt"
    }
    val statusColor: Long get() = when {
        status == 3 -> 0xFF888888
        mediaStatus == 5 -> 0xFF43A047
        mediaStatus == 4 -> 0xFFFFC107
        else -> 0xFFE53935
    }
}

class SeerrApi(private val store: SeerrStore) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()

    /** Follows redirects (e.g. http→https) while keeping method and body; OkHttp would turn a POST into a GET. */
    private fun exec(first: Request): okhttp3.Response {
        var req = first
        repeat(5) {
            val r = client.newCall(req).execute()
            if (r.code !in listOf(301, 302, 303, 307, 308)) return r
            val next = r.header("Location")?.let { req.url.resolve(it) }
            r.close()
            if (next == null || next.host != req.url.host) throw IOException("Ungültige Weiterleitung")
            if (req.url.isHttps && !next.isHttps) throw IOException("Weiterleitung auf unverschlüsseltes http:// abgelehnt")
            req = req.newBuilder().url(next).build()
        }
        throw IOException("Zu viele Weiterleitungen")
    }

    private fun baseOf(r: okhttp3.Response): String = r.request.url.toString().substringBefore("/api/v1")

    val configured get() = store.configured
    suspend fun ping() { call("GET", "/status") }
    val url get() = store.url
    fun disconnect() = store.clear()

    private fun normalize(input: String): String {
        return Net.normalizeServer(input).removeSuffix("/api/v1")
    }

    private fun auth(b: Request.Builder, key: String, cookie: String): Request.Builder = b.apply {
        if (key.isNotEmpty()) header("X-Api-Key", key)
        if (cookie.isNotEmpty()) header("Cookie", cookie)
    }

    private fun errorOf(code: Int, body: String): String {
        val msg = runCatching { Json.parseToJsonElement(body).jsonObject["message"]?.jsonPrimitive?.contentOrNull }.getOrNull()
        return "HTTP $code" + (msg?.let { ": $it" } ?: "")
    }

    private suspend fun call(
        method: String, path: String, params: Map<String, String> = emptyMap(), body: String? = null,
    ): JsonElement = withContext(Dispatchers.IO) {
        val u = (store.url + "/api/v1" + path).toHttpUrl().newBuilder()
            .apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        val b = auth(Request.Builder().url(u), store.apiKey, store.cookie)
        val req = when (method) {
            "POST" -> b.post((body ?: "").toRequestBody("application/json".toMediaType())).build()
            else -> b.get().build()
        }
        exec(req).use { r ->
            val text = r.body?.string().orEmpty()
            if (r.isSuccessful) store.url = baseOf(r)
            if (!r.isSuccessful) throw IOException(errorOf(r.code, text))
            if (text.isBlank()) JsonNull else Json.parseToJsonElement(text)
        }
    }

    /** Signs in with the Emby credentials of the current user. */
    suspend fun connectWithLogin(server: String, user: String, password: String) = withContext(Dispatchers.IO) {
        val base = normalize(server)
        val body = buildJsonObject { put("username", user); put("password", password) }.toString()
        var failure: String? = null
        for (path in listOf("/api/v1/auth/jellyfin", "/api/v1/auth/emby")) {
            val req = Request.Builder().url(base + path).post(body.toRequestBody("application/json".toMediaType())).build()
            exec(req).use { r ->
                if (r.isSuccessful) {
                    val cookie = r.headers("Set-Cookie").joinToString("; ") { it.substringBefore(';') }
                    if (cookie.isEmpty()) throw IOException("Seerr hat kein Sitzungs-Cookie geliefert")
                    store.url = baseOf(r); store.apiKey = ""; store.cookie = cookie
                    return@withContext
                }
                failure = errorOf(r.code, r.body?.string().orEmpty())
                if (r.code != 404) throw IOException(failure)
            }
        }
        throw IOException(failure ?: "Anmeldung fehlgeschlagen")
    }

    suspend fun connectWithKey(server: String, key: String) {
        val base = normalize(server)
        val old = Triple(store.url, store.apiKey, store.cookie)
        store.url = base; store.apiKey = key.trim(); store.cookie = ""
        try {
            call("GET", "/auth/me")
        } catch (e: Exception) {
            store.url = old.first; store.apiKey = old.second; store.cookie = old.third
            throw e
        }
    }

    private fun parse(o: JsonObject, defaultType: String? = null): SeerrItem? {
        val type = (o["mediaType"] as? JsonPrimitive)?.contentOrNull ?: defaultType ?: return null
        if (type != "movie" && type != "tv") return null
        fun s(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
        val id = (o["id"] as? JsonPrimitive)?.intOrNull ?: return null
        val date = if (type == "movie") s("releaseDate") else s("firstAirDate")
        val status = ((o["mediaInfo"] as? JsonObject)?.get("status") as? JsonPrimitive)?.intOrNull ?: 1
        return SeerrItem(
            id, type, (if (type == "movie") s("title") else s("name")).orEmpty(),
            date?.take(4)?.takeIf { it.isNotBlank() }, s("overview"), s("posterPath"), status,
        )
    }

    private fun results(e: JsonElement, defaultType: String? = null): List<SeerrItem> =
        (e.jsonObject["results"] as? JsonArray)?.mapNotNull { parse(it.jsonObject, defaultType) }.orEmpty()

    suspend fun discover(kind: String, page: Int = 1): List<SeerrItem> {
        val (path, type) = when (kind) {
            "movies" -> "/discover/movies" to "movie"
            "tv" -> "/discover/tv" to "tv"
            "upcoming" -> "/discover/movies/upcoming" to "movie"
            else -> "/discover/trending" to null
        }
        return results(call("GET", path, mapOf("page" to page.toString())), type)
    }

    suspend fun search(query: String): List<SeerrItem> =
        results(call("GET", "/search", mapOf("query" to query, "page" to "1")))

    class Season(val number: Int, val name: String, val episodes: Int, val status: Int)
    class Details(val item: SeerrItem, val seasons: List<Season>, val requestedBy: List<String> = emptyList())

    private fun userName(u: JsonObject?): String? =
        listOf("displayName", "jellyfinUsername", "username", "email").firstNotNullOfOrNull {
            (u?.get(it) as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.contentOrNull?.takeIf { n -> n.isNotBlank() }
        }

    suspend fun details(type: String, id: Int): Details {
        val o = call("GET", "/$type/$id").jsonObject
        val item = parse(o, type) ?: throw IOException("Ungültige Antwort")
        val statuses = ((o["mediaInfo"] as? JsonObject)?.get("seasons") as? JsonArray)
            ?.associate {
                val so = it.jsonObject
                ((so["seasonNumber"] as? JsonPrimitive)?.intOrNull ?: -1) to ((so["status"] as? JsonPrimitive)?.intOrNull ?: 1)
            }.orEmpty()
        val seasons = (o["seasons"] as? JsonArray)?.mapNotNull {
            val so = it.jsonObject
            val n = (so["seasonNumber"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null
            if (n == 0) return@mapNotNull null
            Season(
                n, (so["name"] as? JsonPrimitive)?.contentOrNull ?: "Staffel $n",
                (so["episodeCount"] as? JsonPrimitive)?.intOrNull ?: 0, statuses[n] ?: 1,
            )
        }.orEmpty()
        val by = ((o["mediaInfo"] as? JsonObject)?.get("requests") as? JsonArray).orEmpty()
            .mapNotNull { userName((it as? JsonObject)?.get("requestedBy") as? JsonObject) }.distinct()
        return Details(item, seasons, by)
    }

    suspend fun request(type: String, id: Int, seasons: List<Int>?) {
        val body = buildJsonObject {
            put("mediaType", type); put("mediaId", id)
            if (type == "tv") put("seasons", JsonArray((seasons ?: emptyList()).map { JsonPrimitive(it) }))
        }.toString()
        call("POST", "/request", body = body)
    }

    suspend fun myRequests(): List<SeerrRequest> {
        val arr = call("GET", "/request", mapOf("take" to "40", "skip" to "0", "sort" to "added", "filter" to "all"))
            .jsonObject["results"] as? JsonArray ?: return emptyList()
        return arr.map {
            val o = it.jsonObject
            val media = o["media"] as? JsonObject
            val type = (o["type"] as? JsonPrimitive)?.contentOrNull ?: (media?.get("mediaType") as? JsonPrimitive)?.contentOrNull ?: "movie"
            val tmdb = (media?.get("tmdbId") as? JsonPrimitive)?.intOrNull ?: 0
            SeerrRequest(
                (o["id"] as? JsonPrimitive)?.intOrNull ?: 0, (o["status"] as? JsonPrimitive)?.intOrNull ?: 1, type, tmdb,
                userName(o["requestedBy"] as? JsonObject).orEmpty(), null,
                (media?.get("status") as? JsonPrimitive)?.intOrNull ?: 1,
            )
        }
    }

    suspend fun decide(requestId: Int, approve: Boolean) {
        call("POST", "/request/$requestId/" + if (approve) "approve" else "decline")
    }
}
