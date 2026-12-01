package de.lennart.embyfuse.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AuthResult(
    @SerialName("AccessToken") val accessToken: String,
    @SerialName("User") val user: UserDto,
)

@Serializable
data class UserDto(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String = "",
)

@Serializable
data class ItemsResponse(
    @SerialName("Items") val items: List<BaseItem> = emptyList(),
    @SerialName("TotalRecordCount") val total: Int = 0,
)

@Serializable
data class UserData(
    @SerialName("PlaybackPositionTicks") val playbackPositionTicks: Long = 0,
    @SerialName("PlayedPercentage") val playedPercentage: Double? = null,
    @SerialName("Played") val played: Boolean = false,
    @SerialName("UnplayedItemCount") val unplayedItemCount: Int? = null,
    @SerialName("IsFavorite") val isFavorite: Boolean = false,
)

@Serializable
data class MediaStream(
    @SerialName("Index") val index: Int = 0,
    @SerialName("Type") val type: String = "",
    @SerialName("Codec") val codec: String? = null,
    @SerialName("Language") val language: String? = null,
    @SerialName("DisplayTitle") val displayTitle: String? = null,
    @SerialName("IsExternal") val isExternal: Boolean = false,
    @SerialName("IsDefault") val isDefault: Boolean = false,
    @SerialName("Channels") val channels: Int? = null,
    @SerialName("IsTextSubtitleStream") val isTextSubtitle: Boolean = false,
    @SerialName("Width") val width: Int? = null,
    @SerialName("Height") val height: Int? = null,
)

@Serializable
data class Chapter(
    @SerialName("StartPositionTicks") val startTicks: Long = 0,
    @SerialName("Name") val name: String? = null,
    @SerialName("ImageTag") val imageTag: String? = null,
    @SerialName("MarkerType") val markerType: String? = null,
)

@Serializable
data class MediaSource(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String? = null,
    @SerialName("Container") val container: String? = null,
    @SerialName("Size") val size: Long? = null,
    @SerialName("MediaStreams") val mediaStreams: List<MediaStream> = emptyList(),
    @SerialName("TranscodingUrl") val transcodingUrl: String? = null,
    @SerialName("LiveStreamId") val liveStreamId: String? = null,
) {
    /** Human-readable version label, e.g. "Name · 1080p · HEVC · 4.2 GB". */
    val label: String
        get() {
            val v = mediaStreams.firstOrNull { it.type == "Video" }
            return listOfNotNull(
                name?.takeIf { it.isNotBlank() },
                v?.height?.let { "${it}p" },
                v?.codec?.uppercase(),
                size?.let { "%.1f GB".format(it / 1_073_741_824.0) },
            ).joinToString(" · ").ifEmpty { id }
        }
}

@Serializable
data class NameRef(@SerialName("Name") val name: String = "")

@Serializable
data class Person(
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = "",
    @SerialName("Role") val role: String? = null,
    @SerialName("Type") val type: String = "",
    @SerialName("PrimaryImageTag") val imageTag: String? = null,
)

@Serializable
data class BaseItem(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String = "",
    @SerialName("Type") val type: String = "",
    @SerialName("CollectionType") val collectionType: String? = null,
    @SerialName("Overview") val overview: String? = null,
    @SerialName("ProductionYear") val year: Int? = null,
    @SerialName("CommunityRating") val rating: Double? = null,
    @SerialName("OfficialRating") val officialRating: String? = null,
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("SeriesName") val seriesName: String? = null,
    @SerialName("SeriesId") val seriesId: String? = null,
    @SerialName("SeriesPrimaryImageTag") val seriesPrimaryImageTag: String? = null,
    @SerialName("IndexNumber") val indexNumber: Int? = null,
    @SerialName("ParentIndexNumber") val parentIndexNumber: Int? = null,
    @SerialName("ImageTags") val imageTags: Map<String, String> = emptyMap(),
    @SerialName("BackdropImageTags") val backdropImageTags: List<String> = emptyList(),
    @SerialName("ParentBackdropItemId") val parentBackdropItemId: String? = null,
    @SerialName("ParentBackdropImageTags") val parentBackdropImageTags: List<String> = emptyList(),
    @SerialName("Genres") val genres: List<String> = emptyList(),
    @SerialName("UserData") val userData: UserData? = null,
    @SerialName("MediaSources") val mediaSources: List<MediaSource> = emptyList(),
    @SerialName("Chapters") val chapters: List<Chapter> = emptyList(),
    @SerialName("Tags") val tags: List<String> = emptyList(),
    @SerialName("ParentLogoItemId") val parentLogoItemId: String? = null,
    @SerialName("ParentLogoImageTag") val parentLogoImageTag: String? = null,
    @SerialName("People") val people: List<Person> = emptyList(),
    @SerialName("TagItems") val tagItems: List<NameRef> = emptyList(),
    @SerialName("GenreItems") val genreItems: List<NameRef> = emptyList(),
    @SerialName("ChannelNumber") val channelNumber: String? = null,
    @SerialName("CurrentProgram") val currentProgram: BaseItem? = null,
    @SerialName("StartDate") val startDate: String? = null,
    @SerialName("EndDate") val endDate: String? = null,
) {
    val allTags: List<String>
        get() = (tags + tagItems.map { it.name }).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    val isPlayable get() = type == "Movie" || type == "Episode"
    val runtimeMinutes get() = runTimeTicks?.let { (it / 600_000_000L).toInt() }
    val progress: Float
        get() {
            val ud = userData ?: return 0f
            val total = runTimeTicks ?: return 0f
            if (total <= 0 || ud.playbackPositionTicks <= 0) return 0f
            return (ud.playbackPositionTicks.toFloat() / total).coerceIn(0f, 1f)
        }
    val episodeLabel: String?
        get() = if (type == "Episode" && indexNumber != null)
            "S${parentIndexNumber ?: 1}E$indexNumber" else null
}

@Serializable
data class PlaybackInfo(
    @SerialName("MediaSources") val mediaSources: List<MediaSource> = emptyList(),
    @SerialName("PlaySessionId") val playSessionId: String? = null,
)
