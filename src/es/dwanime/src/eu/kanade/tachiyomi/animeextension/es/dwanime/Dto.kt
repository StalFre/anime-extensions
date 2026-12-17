package eu.kanade.tachiyomi.animeextension.es.dwanime

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The WordPress post of an anime, with its terms embedded (`_embed=wp:term`). */
@Serializable
class PostDto(
    @SerialName("_embedded") val embedded: EmbeddedDto,
)

@Serializable
class EmbeddedDto(
    /** Two groups: the categories (genres) and the tags (status, audio, quality...). */
    @SerialName("wp:term") val terms: List<List<TermDto>>,
)

@Serializable
class TermDto(val name: String)

/** One file of an episode: a quality of a server, behind the site's link shortener. */
@Serializable
class FileLinkDto(
    val quality: String,
    val url: String,
)
