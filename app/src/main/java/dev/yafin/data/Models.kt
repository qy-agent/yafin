package dev.yafin.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Session(
    val serverUrl: String,
    val userId: String,
    val userName: String,
    val accessToken: String,
    val deviceId: String,
    val serverName: String = "Jellyfin",
) {
    override fun toString() = "Session(serverUrl=$serverUrl, userId=$userId, userName=$userName, " +
        "accessToken=***, deviceId=$deviceId, serverName=$serverName)"

    fun authorization(): String = "MediaBrowser Client=\"Yafin\", Device=\"Android\", " +
        "DeviceId=\"$deviceId\", Version=\"0.1.8\", Token=\"$accessToken\""
}

@Serializable
data class AuthenticationResult(
    @SerialName("User") val user: User = User(),
    @SerialName("AccessToken") val token: String = "",
) {
    override fun toString() = "AuthenticationResult(user=$user, token=***)"
}

@Serializable
data class User(
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = "",
)

@Serializable
data class PublicSystemInfo(
    @SerialName("ServerName") val serverName: String = "Jellyfin",
)

@Serializable
data class ItemPage(
    @SerialName("Items") val items: List<LibraryItem> = emptyList(),
    @SerialName("TotalRecordCount") val total: Int = 0,
)

@Serializable
data class LibraryItem(
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = "",
    @SerialName("Type") val type: String = "Movie",
    @SerialName("CollectionType") val collectionType: String? = null,
    @SerialName("Overview") val overview: String? = null,
    @SerialName("ProductionYear") val year: Int? = null,
    @SerialName("CommunityRating") val rating: Double? = null,
    @SerialName("OfficialRating") val officialRating: String? = null,
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("ImageTags") val imageTags: Map<String, String> = emptyMap(),
    @SerialName("BackdropImageTags") val backdropTags: List<String> = emptyList(),
    @SerialName("ParentBackdropItemId") val parentBackdropId: String? = null,
    @SerialName("ParentBackdropImageTags") val parentBackdropTags: List<String> = emptyList(),
    @SerialName("SeriesId") val seriesId: String? = null,
    @SerialName("SeriesName") val seriesName: String? = null,
    @SerialName("SeriesPrimaryImageTag") val seriesPrimaryImageTag: String? = null,
    @SerialName("SeasonId") val seasonId: String? = null,
    @SerialName("IndexNumber") val index: Int? = null,
    @SerialName("ParentIndexNumber") val seasonIndex: Int? = null,
    @SerialName("UserData") val userData: UserData = UserData(),
    @SerialName("Genres") val genres: List<String> = emptyList(),
    @SerialName("People") val people: List<Person> = emptyList(),
    @SerialName("MediaSources") val mediaSources: List<MediaSource> = emptyList(),
) {
    val isSeries: Boolean get() = type == "Series"
    val isEpisode: Boolean get() = type == "Episode"
    val durationMs: Long get() = (runTimeTicks ?: 0L) / 10_000
    val resumeMs: Long get() = userData.positionTicks / 10_000
    val displayName: String get() = if (isEpisode && !seriesName.isNullOrBlank()) seriesName else name
    val episodeLabel: String get() = listOfNotNull(
        seasonIndex?.let { "第 ${it} 季" }, index?.let { "第 ${it} 集" },
    ).joinToString(" · ")
}

@Serializable
data class UserData(
    @SerialName("PlaybackPositionTicks") val positionTicks: Long = 0,
    @SerialName("PlayedPercentage") val playedPercentage: Double? = null,
    @SerialName("Played") val played: Boolean = false,
    @SerialName("IsFavorite") val favorite: Boolean = false,
)

@Serializable
data class Person(
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = "",
    @SerialName("Role") val role: String? = null,
    @SerialName("Type") val type: String = "Actor",
    @SerialName("PrimaryImageTag") val imageTag: String? = null,
)

@Serializable
data class PlaybackInfo(
    @SerialName("MediaSources") val sources: List<MediaSource> = emptyList(),
    @SerialName("PlaySessionId") val playSessionId: String = "",
    @SerialName("ErrorCode") val errorCode: String? = null,
)

@Serializable
data class MediaSource(
    @SerialName("Id") val id: String = "",
    @SerialName("Path") val path: String? = null,
    @SerialName("Protocol") val protocol: String? = null,
    @SerialName("Container") val container: String? = null,
    @SerialName("Bitrate") val bitrate: Long? = null,
    @SerialName("Name") val name: String? = null,
    @SerialName("IsRemote") val isRemote: Boolean = false,
    @SerialName("SupportsDirectPlay") val supportsDirectPlay: Boolean = false,
    @SerialName("SupportsDirectStream") val supportsDirectStream: Boolean = false,
    @SerialName("SupportsTranscoding") val supportsTranscoding: Boolean = false,
    @SerialName("DirectStreamUrl") val directStreamUrl: String? = null,
    @SerialName("TranscodingUrl") val transcodingUrl: String? = null,
    @SerialName("RequiredHttpHeaders") val requiredHeaders: Map<String, String> = emptyMap(),
    @SerialName("MediaStreams") val streams: List<MediaStream> = emptyList(),
    @SerialName("DefaultAudioStreamIndex") val audioIndex: Int? = null,
    @SerialName("DefaultSubtitleStreamIndex") val subtitleIndex: Int? = null,
)

@Serializable
data class MediaStream(
    @SerialName("Index") val index: Int = 0,
    @SerialName("Type") val type: String = "",
    @SerialName("Codec") val codec: String? = null,
    @SerialName("Language") val language: String? = null,
    @SerialName("DisplayTitle") val displayTitle: String? = null,
    @SerialName("Title") val title: String? = null,
    @SerialName("IsDefault") val isDefault: Boolean = false,
    @SerialName("IsForced") val isForced: Boolean = false,
    @SerialName("IsExternal") val isExternal: Boolean = false,
    @SerialName("IsTextSubtitleStream") val isText: Boolean = false,
    @SerialName("SupportsExternalStream") val supportsExternal: Boolean = false,
    @SerialName("DeliveryUrl") val deliveryUrl: String? = null,
    @SerialName("Width") val width: Int? = null,
    @SerialName("Height") val height: Int? = null,
)
