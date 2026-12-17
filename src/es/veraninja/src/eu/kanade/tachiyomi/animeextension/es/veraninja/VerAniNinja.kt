package eu.kanade.tachiyomi.animeextension.es.veraninja

import android.util.Base64
import android.util.Log
import androidx.preference.PreferenceScreen
import aniyomi.lib.doodextractor.DoodExtractor
import aniyomi.lib.filemoonextractor.FilemoonExtractor
import aniyomi.lib.luluextractor.LuluExtractor
import aniyomi.lib.megaextractor.MegaExtractor
import aniyomi.lib.mixdropextractor.MixDropExtractor
import aniyomi.lib.mp4uploadextractor.Mp4uploadExtractor
import aniyomi.lib.okruextractor.OkruExtractor
import aniyomi.lib.playlistutils.PlaylistUtils
import aniyomi.lib.streamtapeextractor.StreamTapeExtractor
import aniyomi.lib.streamwishextractor.StreamWishExtractor
import aniyomi.lib.universalextractor.UniversalExtractor
import aniyomi.lib.uqloadextractor.UqloadExtractor
import aniyomi.lib.vidhideextractor.VidHideExtractor
import aniyomi.lib.voeextractor.VoeExtractor
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.util.asJsoup
import keiyoushi.annotation.Source
import keiyoushi.network.get
import keiyoushi.network.post
import keiyoushi.source.AniSource
import keiyoushi.source.model.SAnimeUpdate
import keiyoushi.utils.addListPreference
import keiyoushi.utils.getPreferencesLazy
import keiyoushi.utils.parseAs
import keiyoushi.utils.tryParse
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.nodes.Document
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

/**
 * veranime.ninja is a DooPlay (WordPress) site. Its episode pages only hold a "multiserver" iframe (darkanimes.com)
 * where the servers of each language (subtitled / Latino / Castellano) are listed, with their urls scrambled.
 */
@Source
abstract class VerAniNinja :
    AniSource(),
    ConfigurableAnimeSource {

    override val supportsLatest = true

    private val preferences by getPreferencesLazy()

    private val dateFormat = SimpleDateFormat("MMM dd, yyyy", Locale.ENGLISH)

    private val voeExtractor by lazy { VoeExtractor(client, headers) }
    private val streamWishExtractor by lazy { StreamWishExtractor(client, headers) }
    private val vidHideExtractor by lazy { VidHideExtractor(client, headers) }
    private val filemoonExtractor by lazy { FilemoonExtractor(client) }
    private val mp4uploadExtractor by lazy { Mp4uploadExtractor(client) }
    private val uqloadExtractor by lazy { UqloadExtractor(client) }
    private val streamTapeExtractor by lazy { StreamTapeExtractor(client) }
    private val mixDropExtractor by lazy { MixDropExtractor(client) }
    private val playlistUtils by lazy { PlaylistUtils(client, headers) }
    private val universalExtractor by lazy { UniversalExtractor(client) }
    private val luluExtractor by lazy { LuluExtractor(client, headers) }
    private val doodExtractor by lazy { DoodExtractor(client) }
    private val okruExtractor by lazy { OkruExtractor(client) }
    private val megaExtractor by lazy { MegaExtractor(client, headers) }

    // ============================== Catalog ===============================

    override suspend fun getPopularAnime(page: Int): AnimesPage = getPage(listUrl("tendencias", page))

    override suspend fun getLatestUpdates(page: Int): AnimesPage = getPage(listUrl("anime", page))

    override suspend fun getSearchAnime(page: Int, query: String, filters: AnimeFilterList): AnimesPage {
        if (query.isNotBlank()) {
            return getPage(listUrl("", page).newBuilder().addQueryParameter("s", query).build())
        }
        val type = filters.filterIsInstance<TypeFilter>().firstOrNull()?.toUriPart() ?: "anime"
        val genre = filters.filterIsInstance<GenreFilter>().firstOrNull()?.toUriPart().orEmpty()
        return getPage(listUrl(if (genre.isNotEmpty()) "genero/$genre" else type, page))
    }

    override fun getFilterList(): AnimeFilterList = VerAniNinjaFilters.getFilterList()

    private fun listUrl(path: String, page: Int): HttpUrl {
        val base = if (path.isEmpty()) baseUrl else "$baseUrl/$path"
        return (if (page > 1) "$base/page/$page/" else "$base/").toHttpUrl()
    }

    private suspend fun getPage(url: HttpUrl): AnimesPage {
        val document = client.get(url, headers).use { it.asJsoup() }
        // Lists show posters on `article.item`, search results are `.result-item` rows
        val animes = document.select("article.item, .result-item").mapNotNull { card ->
            val link = card.selectFirst("a[href*=/anime/], a[href*=/pelicula/]") ?: return@mapNotNull null
            SAnime.create().apply {
                setUrlWithoutDomain(link.absUrl("href"))
                title = card.selectFirst("h3, .title a")?.text()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                thumbnail_url = card.selectFirst("img")?.absUrl("src")?.replace("/w185/", "/w342/")
            }
        }
        return AnimesPage(animes, document.selectFirst(".pagination a:has(#nextpagination)") != null)
    }

    // =========================== Details/Episodes =========================

    // Details and episodes share the same page, so it is fetched only once
    override suspend fun fetchAnimeUpdate(
        anime: SAnime,
        episodes: List<SEpisode>,
        fetchDetails: Boolean,
        fetchEpisodes: Boolean,
    ): SAnimeUpdate {
        if (!fetchDetails && !fetchEpisodes) return SAnimeUpdate(anime = anime, episodes = episodes)

        val document = client.get("$baseUrl${anime.url}", headers).use { it.asJsoup() }
        return SAnimeUpdate(
            anime = if (fetchDetails) parseDetails(document, anime) else anime,
            episodes = if (fetchEpisodes) parseEpisodes(document, anime.url) else episodes,
        )
    }

    private fun parseDetails(document: Document, anime: SAnime): SAnime = SAnime.create().apply {
        url = anime.url
        title = document.selectFirst(".sheader h1")?.text() ?: anime.title
        // The page links a 185px poster; the same image exists in a larger size
        thumbnail_url = document.selectFirst(".sheader .poster img")?.absUrl("src")
            ?.replace("/w185/", "/w500/")
            ?: anime.thumbnail_url
        genre = document.select(".sheader .sgeneros a").joinToString { it.text() }.ifEmpty { null }
        description = buildString {
            document.selectFirst("#info .wp-content")?.text()?.let { append(it) }
            document.select("#info .custom_fields").forEach { field ->
                if (isNotEmpty()) append("\n")
                append(field.text())
            }
        }.ifEmpty { null }
        initialized = true
    }

    // One list per season; a movie page has none and is a single episode
    private fun parseEpisodes(document: Document, animeUrl: String): List<SEpisode> {
        val rows = document.select("#seasons ul.episodios li")
        if (rows.isEmpty()) {
            return listOf(
                SEpisode.create().apply {
                    url = animeUrl
                    name = "Película"
                    episode_number = 1F
                },
            )
        }
        return rows.mapNotNull { row ->
            val link = row.selectFirst(".episodiotitle a") ?: return@mapNotNull null
            val (season, number) = row.selectFirst(".numerando")?.text()?.split("-")?.map { it.trim() }
                ?.takeIf { it.size == 2 } ?: return@mapNotNull null
            SEpisode.create().apply {
                setUrlWithoutDomain(link.absUrl("href"))
                // "Season N x E" lets the app group the episodes by season
                name = "Season $season x $number"
                episode_number = number.toFloatOrNull() ?: 0F
                date_upload = dateFormat.tryParse(row.selectFirst(".date")?.text()?.replace(".", ""))
            }
        }.reversed()
    }

    // ============================ Hosters/Videos ==========================

    // One Hoster per language and server, named "SUB <server>" / "DUB <server>"
    override suspend fun fetchHosterList(episode: SEpisode): List<Hoster> {
        val pageUrl = "$baseUrl${episode.url}"
        val document = client.get(pageUrl, headers).use { it.asJsoup() }
        val dubLanguage = preferences.getString(PREF_DUB_KEY, PREF_DUB_DEFAULT)!!

        val hosters = document.select("li.dooplay_player_option").flatMap { option ->
            val body = FormBody.Builder()
                .add("action", "doo_player_ajax")
                .add("post", option.attr("data-post"))
                .add("nume", option.attr("data-nume"))
                .add("type", option.attr("data-type"))
                .build()
            val embed = client.post(
                "$baseUrl/wp-admin/admin-ajax.php",
                headers.newBuilder().set("Referer", pageUrl).build(),
                body,
            ).use { it.parseAs<EmbedDto>() }.embedUrl

            if (embed.toHttpUrlOrNull()?.host?.endsWith(MULTISERVER_HOST) == true) {
                multiserverHosters(embed, pageUrl, dubLanguage)
            } else {
                listOf(Hoster(hosterUrl = embed, hosterName = "$TYPE_SUB ${embed.toHttpUrl().host}"))
            }
        }
        if (hosters.isEmpty()) throw IOException("No servers available for this language. Try the other one in the settings.")
        return hosters.sortHosters()
    }

    private suspend fun multiserverHosters(embed: String, referer: String, dubLanguage: String): List<Hoster> {
        val page = client.get(embed, headers.newBuilder().set("Referer", referer).build()).use { it.asJsoup() }
        val config = page.select("script").map { it.data().trim() }.firstOrNull { it.startsWith("{\"ok\"") }?.parseAs<PlayerConfigDto>()
            ?: throw IOException("Server list not found")

        return config.langs.flatMap { lang ->
            val (type, language) = when (lang.code.uppercase(Locale.ROOT)) {
                "SUB" -> TYPE_SUB to ""
                "LAT" -> TYPE_DUB to "LATINO"
                "CAS", "CAST", "ES" -> TYPE_DUB to "CASTELLANO"
                else -> return@flatMap emptyList()
            }
            if (type == TYPE_DUB && language != dubLanguage) return@flatMap emptyList()

            lang.items.mapNotNull { server ->
                val url = unscramble(server.url, config.pk)
                // VOE mirrors change domain all the time, but their download link keeps the real one
                val voeId = server.dl.takeIf { it.isNotEmpty() }?.let { unscramble(it, config.pk) }
                    ?.takeIf { it.startsWith(VOE_DOWNLOAD) }?.substringAfterLast('/')
                val target = if (voeId != null) "https://voe.sx/e/$voeId" else url
                if (target.toHttpUrlOrNull() == null) return@mapNotNull null
                Hoster(hosterUrl = target, hosterName = "$type ${server.name}")
            }
        }
    }

    private fun unscramble(value: String, key: String): String {
        val bytes = Base64.decode(value, Base64.DEFAULT)
        return String(ByteArray(bytes.size) { (bytes[it].toInt() xor key[it % key.length].code).toByte() })
    }

    override fun List<Hoster>.sortHosters(): List<Hoster> {
        val type = preferences.getString(PREF_TYPE_KEY, PREF_TYPE_DEFAULT)!!
        // Servers with a dedicated extractor first: the generic one needs a WebView and is slow
        return sortedWith(
            compareByDescending<Hoster> { it.hosterName.startsWith(type) }
                .thenBy { hostFamily(it.hosterUrl.toHttpUrl().host) == Family.OTHER },
        )
    }

    // Dispatch by host: the server names are not reliable (an "OK.ru" entry can be a Lulu mirror)
    override suspend fun fetchVideoList(hoster: Hoster): List<Video> {
        val url = hoster.hosterUrl
        val type = hoster.hosterName.substringBefore(' ')
        val server = hoster.hosterName.substringAfter(' ')
        val host = url.toHttpUrl().host
        val prefix = "$type $server - "

        return try {
            when (hostFamily(host)) {
                Family.VOE -> voeExtractor.videosFromUrl(url, prefix)
                Family.WISH -> streamWishExtractor.videosFromUrl(url) { "$prefix$it" }
                Family.VIDHIDE -> vidHideExtractor.videosFromUrl(url) { "$prefix$it" }
                Family.FILEMOON -> filemoonExtractor.videosFromUrl(url, prefix = prefix, headers = headers)
                Family.MP4UPLOAD -> mp4uploadExtractor.videosFromUrl(url, headers, prefix)
                Family.UQLOAD -> uqloadExtractor.videosFromUrl(url, prefix)
                Family.STREAMTAPE -> listOfNotNull(streamTapeExtractor.videoFromUrl(url, "$prefix$server"))
                Family.MIXDROP -> mixDropExtractor.videosFromUrl(url, prefix = prefix)
                Family.LULU -> luluExtractor.videosFromUrl(url, prefix)
                Family.DOOD -> doodExtractor.videosFromUrl(url, "$prefix$server")
                Family.OKRU -> okruExtractor.videosFromUrl(url, prefix)
                Family.MEGA -> megaExtractor.videosFromUrl(url, prefix)
                Family.HLS -> playlistUtils.extractFromHls(url, videoNameGen = { "$prefix$it" })
                Family.OTHER -> universalExtractor.videosFromUrl(url, headers, prefix = prefix)
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "$server failed: ${e.message}")
            throw e
        }.distinctBy { it.videoUrl }
    }

    private enum class Family { VOE, WISH, VIDHIDE, FILEMOON, MP4UPLOAD, UQLOAD, STREAMTAPE, MIXDROP, LULU, DOOD, OKRU, MEGA, HLS, OTHER }

    private fun hostFamily(host: String): Family = when {
        "voe" in host -> Family.VOE
        "wish" in host || host == "vibuxer.com" -> Family.WISH
        "earnvid" in host || "morencius" in host || "vidhide" in host -> Family.VIDHIDE
        "filemo" in host || host.startsWith("byse") -> Family.FILEMOON
        "mp4upload" in host -> Family.MP4UPLOAD
        "uqload" in host -> Family.UQLOAD
        "streamtape" in host -> Family.STREAMTAPE
        "mixdrop" in host || "mxdrop" in host -> Family.MIXDROP
        "lulu" in host || host == "lplaygo.com" || host == "luplaylu.com" -> Family.LULU
        "dood" in host -> Family.DOOD
        host == "ok.ru" -> Family.OKRU
        host == "mega.nz" -> Family.MEGA
        "zilla-networks" in host -> Family.HLS
        else -> Family.OTHER
    }

    override fun List<Video>.sortVideos(): List<Video> {
        val quality = preferences.getString(PREF_QUALITY_KEY, PREF_QUALITY_DEFAULT)!!
        return sortedWith(
            compareByDescending<Video> { it.videoTitle.contains(quality) }
                .thenByDescending { RESOLUTION_REGEX.find(it.videoTitle)?.groupValues?.get(1)?.toIntOrNull() ?: 0 },
        )
    }

    // ============================== Settings ==============================

    override fun setupPreferenceScreen(screen: PreferenceScreen) {
        screen.addListPreference(
            key = PREF_TYPE_KEY,
            title = "Audio (SUB o DUB, lo cambia el switch de la app)",
            entries = TYPE_LIST,
            entryValues = TYPE_LIST,
            default = PREF_TYPE_DEFAULT,
            summary = "%s",
        )
        screen.addListPreference(
            key = PREF_DUB_KEY,
            title = "Idioma del doblaje (DUB)",
            entries = DUB_LIST,
            entryValues = DUB_LIST,
            default = PREF_DUB_DEFAULT,
            summary = "%s",
        )
        screen.addListPreference(
            key = PREF_QUALITY_KEY,
            title = "Calidad preferida",
            entries = QUALITY_LIST,
            entryValues = QUALITY_LIST,
            default = PREF_QUALITY_DEFAULT,
            summary = "%s",
        )
    }

    companion object {
        private const val TAG = "VerAniNinja"

        private const val MULTISERVER_HOST = "darkanimes.com"
        private const val VOE_DOWNLOAD = "https://voe.sx/"

        private const val TYPE_SUB = "SUB"
        private const val TYPE_DUB = "DUB"

        private val RESOLUTION_REGEX = Regex("""(\d{3,4})p""")

        private const val PREF_TYPE_KEY = "preferred_type"
        private const val PREF_TYPE_DEFAULT = "SUB"
        private val TYPE_LIST = listOf("SUB", "DUB")

        private const val PREF_DUB_KEY = "dub_lang"
        private const val PREF_DUB_DEFAULT = "LATINO"
        private val DUB_LIST = listOf("LATINO", "CASTELLANO")

        private const val PREF_QUALITY_KEY = "preferred_quality"
        private const val PREF_QUALITY_DEFAULT = "1080"
        private val QUALITY_LIST = listOf("1080", "720")
    }
}
