package eu.kanade.tachiyomi.animeextension.es.veraninja

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Answer of the DooPlay player endpoint: the page that holds the servers of an episode. */
@Serializable
class EmbedDto(
    @SerialName("embed_url") val embedUrl: String,
)

/** Configuration of the "multiserver" page (darkanimes.com), embedded in the page as JSON. */
@Serializable
class PlayerConfigDto(
    /** Key that unscrambles the server urls of this page. */
    val pk: String,
    val langs: List<LangDto>,
)

@Serializable
class LangDto(
    /** SUB, LAT, CAS... */
    val code: String,
    val items: List<ServerDto>,
)

@Serializable
class ServerDto(
    val name: String,
    /** Embed url, XOR-scrambled with [PlayerConfigDto.pk] and base64 encoded. */
    val url: String,
    /** Download page of the file; empty for most servers. */
    val dl: String,
)
