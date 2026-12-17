package eu.kanade.tachiyomi.animeextension.es.dwanime

import android.util.Base64
import android.util.Log
import androidx.preference.PreferenceScreen
import aniyomi.lib.megaextractor.MegaExtractor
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
import keiyoushi.source.AniSource
import keiyoushi.source.model.SAnimeUpdate
import keiyoushi.utils.addListPreference
import keiyoushi.utils.getPreferencesLazy
import keiyoushi.utils.parseAs
import keiyoushi.utils.toJsonString
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.io.IOException
import java.text.Normalizer
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

/**
 * dw-anime.net is a WordPress blog of download links: every post is an anime (or one season of it) with a
 * table of episodes per version (subtitled / Latino / Castellano) and MediaFire / Mega files per quality.
 * The links go through a "soralink" shortener whose first response already holds the target.
 */
@Source
abstract class DwAnime :
    AniSource(),
    ConfigurableAnimeSource {

    // shortcut: the site has no popularity ranking, so "popular" is its list of recent posts
    override val supportsLatest = false

    private val preferences by getPreferencesLazy()

    private val megaExtractor by lazy { MegaExtractor(client, headers) }

    // ============================== Catalog ===============================

    override suspend fun getPopularAnime(page: Int): AnimesPage = getPage(archiveUrl("ultimos-posts", page))

    override suspend fun getSearchAnime(page: Int, query: String, filters: AnimeFilterList): AnimesPage {
        if (query.isNotBlank()) {
            val url = if (page > 1) "$baseUrl/page/$page/" else "$baseUrl/"
            return getPage(url.toHttpUrl().newBuilder().addQueryParameter("s", query).build())
        }
        val genre = filters.filterIsInstance<GenreFilter>().firstOrNull()?.toUriPart().orEmpty()
        val tag = filters.filterIsInstance<TagFilter>().firstOrNull()?.toUriPart().orEmpty()
        return getPage(
            when {
                genre.isNotEmpty() -> archiveUrl("category/$genre", page)
                tag.isNotEmpty() -> archiveUrl("tag/$tag", page)
                else -> archiveUrl("ultimos-posts", page)
            },
        )
    }

    override fun getFilterList(): AnimeFilterList = DwAnimeFilters.getFilterList()

    private fun archiveUrl(path: String, page: Int): HttpUrl = (if (page > 1) "$baseUrl/$path/page/$page/" else "$baseUrl/$path/").toHttpUrl()

    private suspend fun getPage(url: HttpUrl): AnimesPage {
        val document = client.get(url, headers).use { it.asJsoup() }
        val animes = document.select(CARD_SELECTOR).map { card ->
            SAnime.create().apply {
                setUrlWithoutDomain(card.selectFirst("a")!!.absUrl("href"))
                title = card.selectFirst(".post-title")!!.text()
                thumbnail_url = card.selectFirst("img.post-thumbnail")?.absUrl("src")
            }
        }
        return AnimesPage(animes, document.selectFirst(NEXT_PAGE_SELECTOR) != null)
    }

    // =========================== Details/Episodes =========================

    // The episodes are in the page of the post, the genres and the status only in its WordPress terms
    override suspend fun fetchAnimeUpdate(
        anime: SAnime,
        episodes: List<SEpisode>,
        fetchDetails: Boolean,
        fetchEpisodes: Boolean,
    ): SAnimeUpdate {
        if (!fetchDetails && !fetchEpisodes) return SAnimeUpdate(anime = anime, episodes = episodes)

        val document = client.get("$baseUrl${anime.url}", headers).use { it.asJsoup() }
        val newEpisodes = if (fetchEpisodes) parseEpisodes(document, anime.url) else episodes
        return SAnimeUpdate(
            anime = if (fetchDetails) parseDetails(document, anime) else anime,
            episodes = newEpisodes,
        )
    }

    private suspend fun parseDetails(document: Document, anime: SAnime): SAnime {
        val slug = anime.url.trim('/')
        val terms = client.get(
            "$baseUrl/wp-json/wp/v2/posts".toHttpUrl().newBuilder()
                .addQueryParameter("slug", slug)
                .addQueryParameter("_embed", "wp:term")
                .addQueryParameter("_fields", "id,_links,_embedded")
                .build(),
            headers,
        ).use { it.parseAs<List<PostDto>>() }.firstOrNull()?.embedded?.terms.orEmpty()
        val categories = terms.getOrNull(0).orEmpty().map { it.name }
        val tags = terms.getOrNull(1).orEmpty().map { it.name }

        return SAnime.create().apply {
            url = anime.url
            title = document.selectFirst("h1.featured-title")!!.text()
            thumbnail_url = document.selectFirst("img.featured-poster")?.absUrl("src") ?: anime.thumbnail_url
            genre = categories.joinToString().ifEmpty { null }
            status = if (tags.any { it.contains("emisi", ignoreCase = true) }) SAnime.ONGOING else SAnime.UNKNOWN
            description = buildString {
                document.selectFirst(".synopsis-text")?.text()?.let { append(it) }
                document.select(".featured-content ul.wp-block-list > li").forEach { info ->
                    if (isNotEmpty()) append("\n")
                    append(info.text())
                }
            }.ifEmpty { null }
            initialized = true
        }
    }

    // One episode per "Capitulo N" row, whatever the version; the versions it exists in go to the scanlator
    private fun parseEpisodes(document: Document, animeUrl: String): List<SEpisode> {
        val versions = linkedMapOf<String, Pair<Episode, MutableList<String>>>()
        document.select(ACCORDION_SELECTOR).forEach { accordion ->
            val version = versionOf(accordion.selectFirst("summary")?.text()) ?: return@forEach
            accordion.select("tr").forEach { row ->
                val episode = episodeOf(row) ?: return@forEach
                versions.getOrPut(episode.key) { episode to mutableListOf() }.second.add(version.label)
            }
        }
        if (versions.isEmpty()) throw IOException("Could not find the episode list. Check if there are any in WebView.")

        return versions.values.map { (episode, labels) ->
            SEpisode.create().apply {
                url = "${animeUrl.trimEnd('/')}/?ep=${episode.key}"
                name = episode.name
                episode_number = episode.number
                scanlator = labels.distinct().joinToString()
            }
        }.sortedByDescending { it.episode_number }
    }

    // ============================ Hosters/Videos ==========================

    // One Hoster per version and server named "SUB <server>" / "DUB <server>", with a file per quality
    override suspend fun fetchHosterList(episode: SEpisode): List<Hoster> {
        val url = "$baseUrl${episode.url}".toHttpUrl()
        val key = url.queryParameter("ep") ?: throw IOException("Episode not found")
        val document = client.get(url.newBuilder().removeAllQueryParameters("ep").build(), headers).use { it.asJsoup() }
        val dubLanguage = preferences.getString(PREF_DUB_KEY, PREF_DUB_DEFAULT)!!

        return document.select(ACCORDION_SELECTOR).flatMap { accordion ->
            val version = versionOf(accordion.selectFirst("summary")?.text())
                ?.takeIf { it.type == TYPE_SUB || it.language == dubLanguage }
                ?: return@flatMap emptyList()
            val row = accordion.select("tr").firstOrNull { episodeOf(it)?.key == key } ?: return@flatMap emptyList()

            filesOf(row).groupBy({ it.first }, { it.second }).map { (server, files) ->
                Hoster(hosterUrl = files.first().url, hosterName = "${version.type} $server", internalData = files.toJsonString())
            }
        }.sortHosters()
    }

    // The row lists "HDL: MediaFire Mega  HD: MediaFire Mega  FHD: ...": each link belongs to the quality before it
    private fun filesOf(row: Element): List<Pair<String, FileLinkDto>> {
        var quality = ""
        return row.select(".chapter-links").firstOrNull()?.children().orEmpty().mapNotNull { node ->
            when {
                node.tagName() == "strong" -> quality = node.text().removeSuffix(":").trim().uppercase(Locale.ROOT)
                node.hasClass("srv") -> {
                    val server = when {
                        node.text().contains("mediafire", ignoreCase = true) -> SERVER_MEDIAFIRE
                        node.text().contains("mega", ignoreCase = true) -> SERVER_MEGA
                        else -> null // VIP and Google Drive links are not supported
                    }
                    if (server != null) return@mapNotNull server to FileLinkDto(quality, node.absUrl("href"))
                }
            }
            null
        }
    }

    override fun List<Hoster>.sortHosters(): List<Hoster> {
        val type = preferences.getString(PREF_TYPE_KEY, PREF_TYPE_DEFAULT)!!
        return sortedByDescending { it.hosterName.startsWith(type) }
    }

    override suspend fun fetchVideoList(hoster: Hoster): List<Video> {
        val type = hoster.hosterName.substringBefore(' ')
        val server = hoster.hosterName.substringAfter(' ')
        val errors = mutableListOf<Exception>()

        val videos = hoster.internalData.parseAs<List<FileLinkDto>>().flatMap { file ->
            // The qualities are separate files: one that failed must not hide the others
            try {
                val label = "$type ${file.quality} (${QUALITIES[file.quality] ?: "?"})"
                val target = directUrl(file.url)
                if (server == SERVER_MEGA) {
                    megaExtractor.videosFromUrl(target, "$label - ")
                } else {
                    listOf(mediaFireVideo(target, "$label - $server"))
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w(TAG, "${file.quality} $server failed: ${e.message}")
                errors += e
                emptyList()
            }
        }
        if (videos.isEmpty()) errors.firstOrNull()?.let { throw it }
        return videos
    }

    override fun List<Video>.sortVideos(): List<Video> {
        val quality = preferences.getString(PREF_QUALITY_KEY, PREF_QUALITY_DEFAULT)!!
        return sortedWith(
            compareByDescending<Video> { it.videoTitle.contains(quality) }
                .thenByDescending { RESOLUTION_REGEX.find(it.videoTitle)?.groupValues?.get(1)?.toIntOrNull() ?: 0 },
        )
    }

    // The link shortener page holds the file in base64 (`"link":"aHR0..."`); only MediaFire and Mega files are accepted
    private suspend fun directUrl(href: String): String {
        val url = href.toHttpUrlOrNull() ?: throw IOException("Invalid link")
        if (url.isFileHost()) return href
        if (url.scheme != "https" || url.host != SHORTENER_HOST) throw IOException("Unsupported link host: ${url.host}")

        val page = client.get(url, headers.newBuilder().set("Referer", "$baseUrl/").build()).use { it.body.string() }
        val encoded = LINK_REGEX.find(page)?.groupValues?.get(1) ?: throw IOException("File link not found")
        val target = String(Base64.decode(encoded, Base64.DEFAULT))
        if (target.toHttpUrlOrNull()?.isFileHost() != true) throw IOException("Unsupported file host")
        return target
    }

    private fun HttpUrl.isFileHost() = scheme == "https" &&
        (host == "mega.nz" || host == "mediafire.com" || host.endsWith(".mediafire.com"))

    // The MediaFire page of the file has the direct download link in its button
    private suspend fun mediaFireVideo(url: String, title: String): Video {
        val button = client.get(url, headers).use { it.asJsoup() }.selectFirst("a#downloadButton")
            ?: throw IOException("MediaFire file unavailable")
        val link = button.attr("href").takeIf { it.startsWith("http") }
            ?: String(Base64.decode(button.attr("data-scrambled-url"), Base64.DEFAULT))
        if (link.toHttpUrlOrNull()?.host?.endsWith(".mediafire.com") != true) throw IOException("MediaFire link not found")
        return Video(
            videoUrl = link,
            videoTitle = title,
            headers = Headers.headersOf("Referer", "https://www.mediafire.com/"),
        )
    }

    // ============================== Helpers ===============================

    private class Version(val type: String, val language: String, val label: String)

    // The accordion title says the version ("Versión Latino", "Sub Español MP4 8bits"...), typos included ("Audio Ltino");
    // MKV 10-bit files are left out
    private fun versionOf(summary: String?): Version? {
        val title = summary?.lowercase(Locale.ROOT) ?: return null
        return when {
            "mkv" in title -> null
            "castell" in title -> Version(TYPE_DUB, "CASTELLANO", "CAS")
            LATINO_REGEX.containsMatchIn(title) -> Version(TYPE_DUB, "LATINO", "LAT")
            "sub" in title -> Version(TYPE_SUB, "JAPONES", "SUB")
            else -> null
        }
    }

    private class Episode(val key: String, val name: String, val number: Float)

    // A "Capitulo N" row, or a movie / special row ("Película", "Especial") keyed by its label; the label spelling
    // changes between versions ("Película" / "Pelicula"), so the key ignores accents and case
    private fun episodeOf(row: Element): Episode? {
        val label = row.selectFirst(".chapter-td")?.text()?.trim().orEmpty()
        if (label.isEmpty() || SKIPPED_ROW_REGEX.containsMatchIn(label)) return null

        val number = EPISODE_REGEX.find(label)?.groupValues?.get(1)?.toBigDecimalOrNull()?.stripTrailingZeros()?.toPlainString()
        if (number != null) return Episode(number, "Episodio $number", number.toFloatOrNull() ?: 0F)
        return Episode(Normalizer.normalize(label, Normalizer.Form.NFD).replace(NON_ALPHANUMERIC_REGEX, "").lowercase(Locale.ROOT), label, 1F)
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
        private const val TAG = "DwAnime"

        private const val CARD_SELECTOR = "article.post-item"
        private const val NEXT_PAGE_SELECTOR = "a.next.page-numbers"
        private const val ACCORDION_SELECTOR = "details.chapter-accordion"

        private const val SHORTENER_HOST = "disentes.com"
        private const val SERVER_MEDIAFIRE = "MediaFire"
        private const val SERVER_MEGA = "Mega"

        private const val TYPE_SUB = "SUB"
        private const val TYPE_DUB = "DUB"

        // What the site's labels stand for (HDL is the light 720p file)
        private val QUALITIES = mapOf("HDL" to "720p", "HD" to "720p", "FHD" to "1080p")

        private val EPISODE_REGEX = Regex("""(?i)cap[ií]tulo\s*(\d+(?:\.\d+)?)""")
        private val LATINO_REGEX = Regex("""l[a-z]{0,2}tino|\blat\b""")
        private val SKIPPED_ROW_REGEX = Regex("""(?i)carpeta|enlace|vip|multi""")
        private val NON_ALPHANUMERIC_REGEX = Regex("""[^A-Za-z0-9]""")
        private val LINK_REGEX = Regex(""""link":"([A-Za-z0-9+/=]+)"""")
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
