package de.lennart.embyfuse.ui

import de.lennart.embyfuse.data.MediaStream

/** Per-title selection made on the detail page. Series store languages, movies/episodes store stream indexes. */
data class PlaybackChoice(
    val audioIndex: Int? = null,
    val subIndex: Int? = null, // -1 = off
    val audioLang: String? = null,
    val subLang: String? = null, // "" = off
)

class TrackPlan(val audio: Int?, val sub: Int?, val burn: Boolean)

fun isTextSub(s: MediaStream) = s.isTextSubtitle || s.isExternal

fun languageCode(streamLanguage: String?): String? {
    val l = streamLanguage?.lowercase()?.substringBefore('-') ?: return null
    return languages.firstOrNull { l in it.aliases }?.code ?: l
}

/** Combines the detail-page choice with the language settings into the tracks to start with. */
fun resolveTracks(streams: List<MediaStream>, choice: PlaybackChoice?): TrackPlan {
    val audios = streams.filter { it.type == "Audio" }
    val subs = streams.filter { it.type == "Subtitle" }

    fun commentary(s: MediaStream) = s.displayTitle?.contains("ommentar", ignoreCase = true) == true
    fun audioByLang(lang: String) = audios.firstOrNull { languageMatches(it.language, lang) && !commentary(it) }
        ?: audios.firstOrNull { languageMatches(it.language, lang) }
    fun subByLang(lang: String) = subs.filter { isTextSub(it) && languageMatches(it.language, lang) }
        .let { l -> l.firstOrNull { it.displayTitle?.contains("ull", ignoreCase = true) != true } ?: l.firstOrNull() }

    val aIdx = choice?.audioIndex
    val aLang = choice?.audioLang
    val audio = when {
        aIdx != null -> audios.firstOrNull { it.index == aIdx }
        aLang != null -> audioByLang(aLang)
        AppColors.audioLang.isNotEmpty() -> audioByLang(AppColors.audioLang)
        else -> null
    }
    val played = audio ?: audios.firstOrNull { it.isDefault } ?: audios.firstOrNull()

    val sIdx = choice?.subIndex
    val sLang = choice?.subLang
    val sub = when {
        sIdx != null -> if (sIdx < 0) null else subs.firstOrNull { it.index == sIdx }
        sLang != null -> if (sLang.isEmpty()) null else subByLang(sLang)
        AppColors.subLang.isEmpty() -> null
        AppColors.subsOnlyIfDifferent && languageMatches(played?.language, AppColors.subLang) -> null
        else -> subByLang(AppColors.subLang)
    }
    return TrackPlan(audio?.index, sub?.index, sub != null && !isTextSub(sub))
}
