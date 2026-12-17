package eu.kanade.tachiyomi.animeextension.es.veraninja

import eu.kanade.tachiyomi.animesource.model.AnimeFilter
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList

open class UriPartFilter(displayName: String, private val vals: Array<Pair<String, String>>) : AnimeFilter.Select<String>(displayName, vals.map { it.first }.toTypedArray()) {
    fun toUriPart() = vals[state].second
}

class TypeFilter :
    UriPartFilter(
        "Tipo",
        arrayOf(
            "Todos" to "anime",
            "Películas" to "pelicula",
        ),
    )

class GenreFilter :
    UriPartFilter(
        "Género",
        arrayOf(
            "Todos" to "",
            "Acción" to "accion",
            "Artes Marciales" to "artes-marciales",
            "Aventura" to "aventura",
            "BL" to "bl",
            "Carreras" to "carreras",
            "Ciencia Ficción" to "ciencia-ficcion",
            "Comedia" to "comedia",
            "Cosas de la vida" to "cosas-de-la-vida",
            "Deportes" to "deportes",
            "Detectives" to "detectives",
            "Drama" to "drama",
            "Ecchi" to "ecchi",
            "Escolares" to "escolares",
            "Espacial" to "espacial",
            "Familia" to "familia",
            "Fantasía" to "fantasia",
            "GL" to "gl",
            "Gore" to "gore",
            "Gourmet" to "gourmet",
            "Guerra y política" to "guerra-y-politica",
            "Harem" to "harem",
            "Histórico" to "historico",
            "Idol" to "idol",
            "Infantil" to "infantil",
            "Isekai" to "isekai",
            "Josei" to "josei",
            "Juegos Estrategia" to "juegos-estrategia",
            "Kids" to "kids",
            "Mahou Shoujo" to "mahou-shoujo",
            "Mecha" to "mecha",
            "Militar" to "militar",
            "Misterio" to "misterio",
            "Mitología" to "mitologia",
            "Música" to "musica",
            "Parodia" to "parodia",
            "Psicológico" to "psicologico",
            "Romance" to "romance",
            "Samurai" to "samurai",
            "Sci-Fi" to "sci-fi",
            "Seinen" to "seinen",
            "Shoujo" to "shoujo",
            "Shounen" to "shounen",
            "Slice of Life" to "slice-of-life",
            "Sobrenatural" to "sobrenatural",
            "Superpoderes" to "superpoderes",
            "Suspenso" to "suspenso",
            "Terror" to "terror",
            "Thriller" to "thriller",
            "Vampiros" to "vampiros",
            "Western" to "western",
        ),
    )

object VerAniNinjaFilters {
    fun getFilterList() = AnimeFilterList(
        AnimeFilter.Header("Los filtros se ignoran si se usa el buscador"),
        TypeFilter(),
        GenreFilter(),
    )
}
