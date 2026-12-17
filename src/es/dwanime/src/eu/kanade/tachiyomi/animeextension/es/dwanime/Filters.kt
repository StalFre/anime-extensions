package eu.kanade.tachiyomi.animeextension.es.dwanime

import eu.kanade.tachiyomi.animesource.model.AnimeFilter
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList

open class UriPartFilter(displayName: String, private val vals: Array<Pair<String, String>>) : AnimeFilter.Select<String>(displayName, vals.map { it.first }.toTypedArray()) {
    fun toUriPart() = vals[state].second
}

class GenreFilter :
    UriPartFilter(
        "Género",
        arrayOf(
            "Todos" to "",
            "Acción" to "accion",
            "Artes Marciales" to "artes-marciales",
            "Aventura" to "aventura",
            "Ciencia Ficción" to "ciencia-ficcion",
            "Colegial" to "colegial",
            "Comedia" to "comedia",
            "Cosas de la Vida" to "cosas-de-la-vida",
            "Crimen organizado" to "crimen-organizado",
            "Deportes" to "deportes",
            "Demencia" to "demencia",
            "Demonios" to "demonios",
            "Drama" to "drama",
            "Ecchi" to "ecchi",
            "Erotica" to "erotica",
            "Espacial" to "espacial",
            "Fantasía" to "fantasia",
            "Gastronomía" to "gastronomia",
            "Gore" to "gore",
            "Harem" to "harem",
            "Histórico" to "historico-2",
            "Isekai" to "isekai",
            "Josei" to "josei",
            "Juegos" to "juegos",
            "Magia" to "magia",
            "Mecha" to "mecha",
            "Militar" to "militar",
            "Misterio" to "misterio",
            "Mitología" to "mitologia",
            "Musical" to "musical",
            "Parodia" to "parodia",
            "Policial" to "policial",
            "Psicológico" to "psicologico",
            "Reencarnación" to "reencarnacion",
            "Romance" to "romance",
            "Samurai" to "samurai",
            "Seinen" to "seinen",
            "Shoujo" to "shoujo",
            "Shoujo Ai" to "shoujo-ai",
            "Shounen" to "shounen",
            "Shounen Ai" to "shounen-ai",
            "Sobrenatural" to "sobrenatural",
            "Superpoderes" to "superpoderes",
            "Suspenso" to "suspenso",
            "Terror" to "terror",
            "Thriller" to "thriller",
            "Vampiros" to "vampiros",
            "Yuri" to "yuri",
        ),
    )

class TagFilter :
    UriPartFilter(
        "Etiqueta",
        arrayOf(
            "Todas" to "",
            "Película" to "pelicula",
            "Sin censura" to "sin-censura",
            "Audio latino" to "audio-latino",
            "Audio castellano" to "audio-castellano",
        ),
    )

object DwAnimeFilters {
    fun getFilterList() = AnimeFilterList(
        AnimeFilter.Header("Los filtros se ignoran si se usa el buscador"),
        GenreFilter(),
        TagFilter(),
    )
}
