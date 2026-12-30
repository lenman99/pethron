package de.pethron.data

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

class SessionStore(context: Context) {
    private val sp = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    val appVersion: String = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "0"

    var server: String
        get() = sp.getString("server", "") ?: ""
        set(v) = sp.edit().putString("server", v).apply()
    var token: String
        get() = SecretBox.get(sp, "token")
        set(v) = SecretBox.put(sp, "token", v)
    var userId: String
        get() = sp.getString("userId", "") ?: ""
        set(v) = sp.edit().putString("userId", v).apply()
    var userName: String
        get() = sp.getString("userName", "") ?: ""
        set(v) = sp.edit().putString("userName", v).apply()

    val deviceId: String
        get() = sp.getString("deviceId", null)
            ?: UUID.randomUUID().toString().also { sp.edit().putString("deviceId", it).apply() }

    /** Library order and hidden libraries (ids), stored per user. */
    var libOrder: List<String>
        get() = sp.getString("${userId}_libOrder", "")!!.split(",").filter { it.isNotEmpty() }
        set(v) = sp.edit().putString("${userId}_libOrder", v.joinToString(",")).apply()
    var libHidden: Set<String>
        get() = sp.getString("${userId}_libHidden", "")!!.split(",").filter { it.isNotEmpty() }.toSet()
        set(v) = sp.edit().putString("${userId}_libHidden", v.joinToString(",")).apply()

    var liveTv: Boolean
        get() = sp.getBoolean("liveTv", true)
        set(v) = sp.edit().putBoolean("liveTv", v).apply()
    var isAdmin: Boolean
        get() = sp.getBoolean("isAdmin", false)
        set(v) = sp.edit().putBoolean("isAdmin", v).apply()

    val loggedIn get() = token.isNotEmpty() && userId.isNotEmpty() && server.isNotEmpty()

    fun logout() {
        sp.edit().remove("token").remove("userId").remove("userName").remove("isAdmin").apply()
    }
}

class EmbyApi(private val session: SessionStore) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .addNetworkInterceptor(AuthInterceptor { authRules() })
        .build()
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

    val base: String get() = session.server.trimEnd('/') + "/emby"
    private val uid get() = session.userId

    /** Credentials for the configured server only; used by [AuthInterceptor] for every request hop. */
    fun authRules(): List<AuthRule> = listOf(AuthRule(Net.origin(session.server), "X-Emby-Token", session.token))

    private fun authHeader(): String =
        "MediaBrowser Client=\"Pethron\", Device=\"${Build.MODEL.replace("\"", "")}\", " +
            "DeviceId=\"${session.deviceId}\", Version=\"${session.appVersion}\""

    private fun url(path: String, vararg params: Pair<String, Any?>): HttpUrl {
        val b = (base + path).toHttpUrl().newBuilder()
        params.forEach { (k, v) -> if (v != null) b.addQueryParameter(k, v.toString()) }
        return b.build()
    }

    private fun request(url: HttpUrl): Request.Builder = Request.Builder().url(url)
        .header("X-Emby-Authorization", authHeader())
        .apply { if (session.token.isNotEmpty()) header("X-Emby-Token", session.token) }

    private suspend fun <T> exec(req: Request, parse: (String) -> T): T =
        withContext(Dispatchers.IO) {
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                parse(r.body?.string().orEmpty())
            }
        }

    private suspend inline fun <reified T> get(path: String, vararg params: Pair<String, Any?>): T =
        exec(request(url(path, *params)).build()) { json.decodeFromString<T>(it) }

    private suspend fun post(path: String, body: String = "{}", vararg params: Pair<String, Any?>) {
        val rb = body.toRequestBody("application/json".toMediaType())
        exec(request(url(path, *params)).post(rb).build()) { }
    }

    // ---- Auth ----

    suspend fun login(server: String, user: String, password: String) {
        val s = normalizeServer(server)
        val body = buildJsonObject { put("Username", user); put("Pw", password) }
            .toString().toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url("$s/emby/Users/AuthenticateByName")
            .header("X-Emby-Authorization", authHeader())
            .post(body).build()
        val res = exec(req) { json.decodeFromString<AuthResult>(it) }
        session.server = s
        session.token = res.accessToken
        session.userId = res.user.id
        session.userName = res.user.name
        refreshPolicy()
    }

    private fun normalizeServer(input: String): String {
        return Net.normalizeServer(input).removeSuffix("/emby")
    }

    // ---- Browse ----

    suspend fun views(): List<BaseItem> =
        get<ItemsResponse>("/Users/$uid/Views").items

    suspend fun resume(): List<BaseItem> =
        get<ItemsResponse>(
            "/Users/$uid/Items/Resume", "Limit" to 12, "MediaTypes" to "Video", "Fields" to FIELDS,
            "EnableImageTypes" to IMAGE_TYPES,
        ).items

    suspend fun nextUp(seriesId: String? = null, limit: Int = 12): List<BaseItem> =
        get<ItemsResponse>(
            "/Shows/NextUp", "UserId" to uid, "SeriesId" to seriesId, "Limit" to limit,
            "Fields" to FIELDS, "EnableImageTypes" to IMAGE_TYPES,
        ).items

    suspend fun latest(parentId: String, limit: Int = 16): List<BaseItem> =
        get("/Users/$uid/Items/Latest", "ParentId" to parentId, "Limit" to limit, "Fields" to FIELDS)

    suspend fun items(
        parentId: String? = null,
        types: String? = null,
        recursive: Boolean = true,
        sortBy: String = "SortName",
        sortOrder: String = "Ascending",
        start: Int = 0,
        limit: Int = 60,
        search: String? = null,
        personId: String? = null,
    ): ItemsResponse = get(
        "/Users/$uid/Items",
        "ParentId" to parentId, "IncludeItemTypes" to types, "Recursive" to recursive,
        "SortBy" to sortBy, "SortOrder" to sortOrder, "StartIndex" to start, "Limit" to limit,
        "SearchTerm" to search, "PersonIds" to personId, "Fields" to FIELDS, "EnableImageTypes" to IMAGE_TYPES,
    )

    /** Looks up a library title by its TMDB id (used to jump from Seerr to the local movie/series). */
    suspend fun findByTmdb(type: String, tmdbId: Int): BaseItem? = get<ItemsResponse>(
        "/Users/$uid/Items", "AnyProviderIdEquals" to "tmdb.$tmdbId", "Recursive" to true,
        "IncludeItemTypes" to if (type == "tv") "Series" else "Movie", "Limit" to 1, "Fields" to FIELDS,
    ).items.firstOrNull()

    suspend fun item(id: String): BaseItem =
        get("/Users/$uid/Items/$id", "Fields" to "$FIELDS,MediaSources,Chapters,People")

    suspend fun seasons(seriesId: String): List<BaseItem> =
        get<ItemsResponse>("/Shows/$seriesId/Seasons", "UserId" to uid, "Fields" to FIELDS).items

    suspend fun episodes(seriesId: String, seasonId: String?): List<BaseItem> =
        get<ItemsResponse>(
            "/Shows/$seriesId/Episodes", "UserId" to uid, "SeasonId" to seasonId,
            "Fields" to "$FIELDS,MediaSources",
        ).items

    suspend fun playbackInfo(id: String): PlaybackInfo {
        val rb = "{}".toRequestBody("application/json".toMediaType())
        val u = url("/Items/$id/PlaybackInfo", "UserId" to uid, "IsPlayback" to true, "AutoOpenLiveStream" to true)
        return exec(request(u).post(rb).build()) { json.decodeFromString<PlaybackInfo>(it) }
    }

    suspend fun themeSongs(id: String): List<BaseItem> =
        get<ItemsResponse>("/Items/$id/ThemeSongs", "UserId" to uid, "InheritFromParent" to true).items

    // ---- Live TV ----

    /** Channel ids matching a server-side category filter (IsMovie, IsNews, ...). */
    suspend fun channelIds(filter: String): Set<String> = runCatching {
        get<ItemsResponse>(
            "/LiveTv/Channels", "UserId" to uid, "Limit" to 1000, filter to true, "EnableImages" to false,
        ).items.map { it.id }.toSet()
    }.getOrDefault(emptySet())

    /** Tags/genres live on the library item, so merge them in by id. */
    suspend fun channelTags(): Map<String, List<String>> = runCatching {
        get<ItemsResponse>(
            "/Users/$uid/Items", "IncludeItemTypes" to "TvChannel,LiveTvChannel", "Recursive" to true,
            "Fields" to "Tags,TagItems,Genres,GenreItems", "Limit" to 2000, "EnableImages" to false,
        ).items.associate { it.id to it.allTags }
    }.getOrDefault(emptyMap())

    suspend fun channels(favoritesOnly: Boolean): List<BaseItem> =
        get<ItemsResponse>(
            "/LiveTv/Channels", "UserId" to uid, "AddCurrentProgram" to true, "Limit" to 500,
            "IsFavorite" to if (favoritesOnly) true else null, "EnableFavoriteSorting" to true,
            "EnableImageTypes" to "Primary", "Fields" to "Overview,Tags,TagItems,Genres,GenreItems", "EnableUserData" to true,
        ).items

    /** Asks the server to open the channel as an HLS transcode stream. */
    suspend fun livePlaybackInfo(id: String): PlaybackInfo {
        val profile = """{"DeviceProfile":{"MaxStreamingBitrate":20000000,"TranscodingProfiles":[""" +
            """{"Container":"ts","Type":"Video","AudioCodec":"aac","VideoCodec":"h264","Context":"Streaming","Protocol":"hls"}],""" +
            """"DirectPlayProfiles":[]}}"""
        val rb = profile.toRequestBody("application/json".toMediaType())
        val u = url("/Items/$id/PlaybackInfo", "UserId" to uid, "IsPlayback" to true, "AutoOpenLiveStream" to true)
        return exec(request(u).post(rb).build()) { json.decodeFromString<PlaybackInfo>(it) }
    }

    suspend fun closeLive(liveStreamId: String) =
        post("/LiveStreams/Close", "{}", "LiveStreamId" to liveStreamId)

    /** Resolves a (relative) transcoding URL returned by the server. */
    fun absoluteStream(path: String): String {
        return when {
            path.startsWith("http://") || path.startsWith("https://") -> path
            path.startsWith("/emby/") -> session.server.trimEnd('/') + path
            else -> base + (if (path.startsWith("/")) path else "/$path")
        }
    }

    fun liveHlsUrl(channelId: String, sourceId: String, liveStreamId: String?): String = withKey(
        url(
            "/Videos/$channelId/master.m3u8", "MediaSourceId" to sourceId, "LiveStreamId" to liveStreamId,
            "VideoCodec" to "h264", "AudioCodec" to "aac", "DeviceId" to session.deviceId,
        )
    )

    fun audioUrl(id: String): String = withKey(url("/Audio/$id/stream", "Static" to true))

    fun bifUrl(id: String, width: Int?, sourceId: String? = null): String =
        withKey(url("/Videos/$id/index.bif", "Width" to width, "MediaSourceId" to sourceId))

    // ---- State ----

    suspend fun report(
        kind: String, itemId: String, sourceId: String, positionMs: Long,
        playSessionId: String?, paused: Boolean,
    ) {
        val body = buildJsonObject {
            put("ItemId", itemId)
            put("MediaSourceId", sourceId)
            put("PositionTicks", positionMs * 10_000)
            put("IsPaused", paused)
            put("CanSeek", true)
            put("PlayMethod", "DirectStream")
            if (playSessionId != null) put("PlaySessionId", playSessionId)
        }.toString()
        post("/Sessions/Playing$kind", body)
    }

    suspend fun setPlayed(id: String, played: Boolean) {
        val u = url("/Users/$uid/PlayedItems/$id")
        val req = if (played) request(u).post("".toRequestBody()).build() else request(u).delete().build()
        exec(req) { }
    }

    // ---- Item actions ----

    private suspend fun rawGet(path: String, vararg params: Pair<String, Any?>): JsonElement =
        exec(request(url(path, *params)).build()) { Json.parseToJsonElement(it) }

    private suspend fun send(method: String, path: String, body: String? = null, vararg params: Pair<String, Any?>) {
        val b = request(url(path, *params))
        val req = when (method) {
            "DELETE" -> b.delete().build()
            else -> b.post((body ?: "").toRequestBody("application/json".toMediaType())).build()
        }
        exec(req) { }
    }

    private suspend fun sendForJson(path: String, body: String, vararg params: Pair<String, Any?>): JsonElement =
        exec(request(url(path, *params)).post(body.toRequestBody("application/json".toMediaType())).build()) {
            if (it.isBlank()) JsonArray(emptyList()) else Json.parseToJsonElement(it)
        }

    suspend fun setFavorite(id: String, favorite: Boolean) =
        send(if (favorite) "POST" else "DELETE", "/Users/$uid/FavoriteItems/$id")

    /** Clears the resume position (and so the "Continue watching" entry) but keeps the played state. */
    suspend fun removeFromResume(id: String, wasPlayed: Boolean) {
        val hidden = runCatching { send("POST", "/Users/$uid/Items/$id/HideFromResume", "", "Hide" to true) }.isSuccess
        if (!hidden) {
            setPlayed(id, false)
            if (wasPlayed) setPlayed(id, true)
        }
    }

    suspend fun refreshItem(id: String, replaceAll: Boolean) = send(
        "POST", "/Items/$id/Refresh", "",
        "Recursive" to true, "MetadataRefreshMode" to "FullRefresh", "ImageRefreshMode" to "FullRefresh",
        "ReplaceAllMetadata" to replaceAll, "ReplaceAllImages" to replaceAll,
    )

    suspend fun deleteItem(id: String) = send("DELETE", "/Items/$id")

    suspend fun rawItem(id: String): JsonObject = rawGet("/Users/$uid/Items/$id").jsonObject

    suspend fun updateItem(id: String, item: JsonObject) = send("POST", "/Items/$id", item.toString())

    suspend fun collections(): List<BaseItem> = items(types = "BoxSet", limit = 200).items
    suspend fun playlists(): List<BaseItem> = items(types = "Playlist", limit = 200).items

    suspend fun addToPlaylist(playlistId: String, itemId: String) =
        send("POST", "/Playlists/$playlistId/Items", "", "Ids" to itemId, "UserId" to uid)

    suspend fun createPlaylist(name: String, itemId: String) =
        send("POST", "/Playlists", "", "Name" to name, "Ids" to itemId, "MediaType" to "Video", "UserId" to uid)

    suspend fun addToCollection(collectionId: String, itemId: String) =
        send("POST", "/Collections/$collectionId/Items", "", "Ids" to itemId)

    suspend fun createCollection(name: String, itemId: String) =
        send("POST", "/Collections", "", "Name" to name, "Ids" to itemId)

    suspend fun remoteSearch(item: BaseItem, name: String, year: Int?): List<JsonObject> {
        val kind = when (item.type) { "Series" -> "Series"; "BoxSet" -> "BoxSet"; else -> "Movie" }
        val body = buildJsonObject {
            put("SearchInfo", buildJsonObject { put("Name", name); if (year != null) put("Year", year) })
            put("ItemId", item.id)
            put("IncludeDisabledProviders", true)
        }.toString()
        return sendForJson("/Items/RemoteSearch/$kind", body).jsonArray.map { it.jsonObject }
    }

    suspend fun applyRemoteResult(id: String, result: JsonObject) =
        send("POST", "/Items/RemoteSearch/Apply/$id", result.toString(), "ReplaceAllImages" to true)

    // ---- Admin ----

    suspend fun ping() { rawGet("/System/Info/Public") }

    /** Reads admin and Live-TV permissions with a single request. */
    suspend fun refreshPolicy(): Pair<Boolean, Boolean> {
        runCatching {
            val policy = rawGet("/Users/$uid").jsonObject["Policy"]?.jsonObject
            session.isAdmin = policy?.get("IsAdministrator")?.jsonPrimitive?.booleanOrNull == true
            session.liveTv = policy?.get("EnableLiveTvAccess")?.jsonPrimitive?.booleanOrNull != false
        }
        return session.isAdmin to session.liveTv
    }

    suspend fun systemInfo(): JsonObject = rawGet("/System/Info").jsonObject
    suspend fun scheduledTasks(): List<JsonObject> =
        rawGet("/ScheduledTasks", "IsHidden" to false).jsonArray.map { it.jsonObject }
    suspend fun startTask(id: String) = send("POST", "/ScheduledTasks/Running/$id")
    suspend fun stopTask(id: String) = send("DELETE", "/ScheduledTasks/Running/$id")
    suspend fun users(): List<JsonObject> = rawGet("/Users").jsonArray.map { it.jsonObject }
    suspend fun activeSessions(): List<JsonObject> = rawGet("/Sessions").jsonArray.map { it.jsonObject }
    suspend fun activityLog(limit: Int = 50): List<JsonObject> =
        rawGet("/System/ActivityLog/Entries", "Limit" to limit).jsonObject["Items"]?.jsonArray?.map { it.jsonObject }.orEmpty()
    suspend fun virtualFolders(): List<JsonObject> = rawGet("/Library/VirtualFolders").jsonArray.map { it.jsonObject }
    suspend fun scanLibrary() = send("POST", "/Library/Refresh")
    suspend fun restartServer() = send("POST", "/System/Restart")

    suspend fun setUserDisabled(userId: String, disabled: Boolean) {
        val user = rawGet("/Users/$userId").jsonObject
        val policy = user["Policy"]?.jsonObject ?: throw IOException("Keine Policy")
        val updated = JsonObject(policy + ("IsDisabled" to JsonPrimitive(disabled)))
        send("POST", "/Users/$userId/Policy", updated.toString())
    }

    fun userImageUrl(userId: String, tag: String?): String? =
        tag?.let { withKey(url("/Users/$userId/Images/Primary", "maxWidth" to 120, "tag" to it)) }

    // ---- URLs ----

    // Credentials are sent as headers by [AuthInterceptor], never in the URL.
    private fun withKey(u: HttpUrl): String = u.toString()

    /** The container extension (like the official Emby apps send) helps the player pick the right extractor. */
    fun streamUrl(id: String, sourceId: String, container: String? = null): String = withKey(
        url("/Videos/$id/stream" + (container?.substringBefore(',')?.takeIf { it.matches(Regex("[A-Za-z0-9]{2,5}")) }?.let { ".${it.lowercase()}" } ?: ""), "Static" to true, "MediaSourceId" to sourceId, "DeviceId" to session.deviceId)
    )

    fun hlsUrl(
        id: String, sourceId: String, playSessionId: String?,
        audioIndex: Int? = null, burnSubIndex: Int? = null,
    ): String = withKey(
        url(
            "/Videos/$id/master.m3u8", "MediaSourceId" to sourceId, "VideoCodec" to "h264",
            "AudioCodec" to "aac", "TranscodingMaxAudioChannels" to 2,
            "MaxStreamingBitrate" to 12_000_000, "PlaySessionId" to playSessionId,
            "DeviceId" to session.deviceId, "AudioStreamIndex" to audioIndex,
            "SubtitleStreamIndex" to burnSubIndex,
            "SubtitleMethod" to if (burnSubIndex != null) "Encode" else null,
        )
    )

    fun chapterImageUrl(itemId: String, index: Int, tag: String): String =
        imageUrl(itemId, "Chapter/$index", tag, 320)

    fun subtitleUrl(id: String, sourceId: String, index: Int, ext: String): String =
        withKey(url("/Videos/$id/$sourceId/Subtitles/$index/0/Stream.$ext"))

    fun imageUrl(id: String, type: String, tag: String?, maxWidth: Int): String = withKey(
        url("/Items/$id/Images/$type", "maxWidth" to maxWidth, "tag" to tag, "quality" to 90)
    )

    fun posterUrl(item: BaseItem, width: Int = 400): String? = when {
        item.imageTags["Primary"] != null -> imageUrl(item.id, "Primary", item.imageTags["Primary"], width)
        item.seriesId != null && item.seriesPrimaryImageTag != null ->
            imageUrl(item.seriesId, "Primary", item.seriesPrimaryImageTag, width)
        else -> null
    }

    fun landscapeUrl(item: BaseItem, width: Int = 700): String? = when {
        item.type == "Episode" && item.imageTags["Primary"] != null ->
            imageUrl(item.id, "Primary", item.imageTags["Primary"], width)
        item.backdropImageTags.isNotEmpty() -> imageUrl(item.id, "Backdrop", item.backdropImageTags[0], width)
        item.imageTags["Thumb"] != null -> imageUrl(item.id, "Thumb", item.imageTags["Thumb"], width)
        item.parentBackdropItemId != null && item.parentBackdropImageTags.isNotEmpty() ->
            imageUrl(item.parentBackdropItemId, "Backdrop", item.parentBackdropImageTags[0], width)
        else -> posterUrl(item, width)
    }

    fun logoUrl(item: BaseItem, width: Int = 700): String? = when {
        item.imageTags["Logo"] != null -> imageUrl(item.id, "Logo", item.imageTags["Logo"], width)
        item.parentLogoItemId != null && item.parentLogoImageTag != null ->
            imageUrl(item.parentLogoItemId, "Logo", item.parentLogoImageTag, width)
        else -> null
    }

    fun backdropUrl(item: BaseItem, width: Int = 1280): String? = when {
        item.type == "Episode" && item.imageTags["Primary"] != null -> imageUrl(item.id, "Primary", item.imageTags["Primary"], width)
        item.backdropImageTags.isNotEmpty() -> imageUrl(item.id, "Backdrop", item.backdropImageTags[0], width)
        item.parentBackdropItemId != null && item.parentBackdropImageTags.isNotEmpty() ->
            imageUrl(item.parentBackdropItemId, "Backdrop", item.parentBackdropImageTags[0], width)
        else -> landscapeUrl(item, width)
    }

    /** Blocking download; [onProgress] is called with (bytesDone, totalBytes). */
    suspend fun download(url: String, target: File, onProgress: (Long, Long) -> Unit) =
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url(url).header("X-Emby-Token", session.token).build()
            client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                val body = r.body ?: throw IOException("Leere Antwort")
                val total = body.contentLength()
                var done = 0L
                body.byteStream().use { input ->
                    target.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            onProgress(done, total)
                        }
                    }
                }
            }
        }

    companion object {
        const val FIELDS = "Overview,PrimaryImageAspectRatio,Genres,ProductionYear,CommunityRating,OfficialRating,RunTimeTicks"
        const val IMAGE_TYPES = "Primary,Backdrop,Thumb,Logo"
    }
}
